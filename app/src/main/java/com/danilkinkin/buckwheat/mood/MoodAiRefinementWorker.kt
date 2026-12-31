package com.danilkinkin.buckwheat.mood

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.danilkinkin.buckwheat.agent.ModelTimeouts
import com.danilkinkin.buckwheat.agent.engine.AgentBackend
import com.danilkinkin.buckwheat.agent.engine.EngineState
import com.danilkinkin.buckwheat.agent.engine.LocalLlmEngine
import com.danilkinkin.buckwheat.agent.model.ModelCatalog
import com.danilkinkin.buckwheat.agent.model.ModelStore
import com.danilkinkin.buckwheat.data.entities.MoodSource
import com.danilkinkin.buckwheat.di.DatabaseModule
import com.danilkinkin.buckwheat.di.SettingsRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface MoodAiEntryPoint {
    fun database(): DatabaseModule
    fun engine(): LocalLlmEngine
    fun modelStore(): ModelStore
    fun settingsRepository(): SettingsRepository
}

/**
 * Optional nightly/when-opened refinement of automatic mood estimates with the already
 * installed on-device Local AI model. Deterministic MoodEngine tags are always available
 * immediately; this worker only improves them when the user opted into both mood tracking
 * and Local AI. It never downloads a model, never calls the network, and never touches
 * MANUAL moods (DAO guard).
 */
class MoodAiRefinementWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val context = applicationContext
        if (!isMoodTrackingEnabled(context)) return Result.success()

        val now = System.currentTimeMillis()
        val lastAttempt = MoodAiScheduler.lastAttempt(context)
        if (lastAttempt > 0L && now - lastAttempt < MoodAiScheduler.MIN_ATTEMPT_INTERVAL_MS) {
            return Result.success()
        }

        val entryPoint = runCatching {
            EntryPointAccessors.fromApplication(context, MoodAiEntryPoint::class.java)
        }.getOrNull() ?: return Result.success()

        var shouldMarkAttempt = false
        return try {
            val settings = entryPoint.settingsRepository()
            if (!settings.isLocalAiEnabled().first()) {
                shouldMarkAttempt = true
                return Result.success()
            }

            val selected = ModelCatalog.byId(settings.getLocalAiModelId().first())
            // Never trigger a download: only refine with a model already installed on disk.
            val model = entryPoint.modelStore().modelToLoad(selected)
            if (model == null) {
                shouldMarkAttempt = true
                return Result.success()
            }

            val dao = entryPoint.database().transactionDao()
            val spends = dao.getSpendsForMoodNow()
            val prompt = MoodAiRefinement.buildPrompt(spends)
            if (prompt.allowedUids.isEmpty()) {
                shouldMarkAttempt = true
                return Result.success()
            }

            val backendName = settings.getLocalAiBackend().first()
            val backend = AgentBackend.entries.firstOrNull { it.name == backendName } ?: AgentBackend.AUTO
            val bigContext = settings.isLocalAiBigContext().first()
            val timeoutMs = minOf(
                ModelTimeouts.mainTimeoutMs(model.sizeBytes, background = true),
                MAX_RUN_TIMEOUT_MS,
            )

            val reply = withTimeoutOrNull(timeoutMs) {
                val loaded = entryPoint.engine().load(model, backend, bigContext)
                if (loaded !is EngineState.Ready || loaded.modelId != model.id ||
                    !settings.isLocalAiEnabled().first() ||
                    !isMoodTrackingEnabled(context)
                ) {
                    return@withTimeoutOrNull null
                }
                var full = ""
                entryPoint.engine().generate(
                    expectedModelId = model.id,
                    question = prompt.question,
                    systemInstruction = MoodAiRefinement.SYSTEM_PROMPT,
                    maxOutputTokens = 768,
                    temperature = 0.1,
                ).collect { chunk -> full = chunk.full }
                full
            }

            shouldMarkAttempt = true
            if (reply == null || !isMoodTrackingEnabled(context) || !settings.isLocalAiEnabled().first()) {
                return Result.success()
            }

            val updates = MoodAiRefinement.parseReply(reply, prompt.allowedUids)
            for ((uid, score) in updates) {
                if (!isMoodTrackingEnabled(context)) break
                dao.updateMoodIfUnlocked(uid, score, MoodSource.AUTO.name)
            }
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            shouldMarkAttempt = true
            Log.w(TAG, "Local AI mood refinement failed", e)
            Result.success()
        } finally {
            if (shouldMarkAttempt) MoodAiScheduler.markAttempt(context)
        }
    }

    companion object {
        private const val TAG = "MoodAiRefinement"
        private const val MAX_RUN_TIMEOUT_MS = 15L * 60L * 1000L
    }
}
