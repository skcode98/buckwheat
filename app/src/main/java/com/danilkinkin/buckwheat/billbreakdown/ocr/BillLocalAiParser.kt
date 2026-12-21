package com.danilkinkin.buckwheat.billbreakdown.ocr

import android.content.Context
import com.danilkinkin.buckwheat.agent.engine.AgentBackend
import com.danilkinkin.buckwheat.agent.engine.EngineState
import com.danilkinkin.buckwheat.agent.engine.LocalLlmEngine
import com.danilkinkin.buckwheat.agent.model.ModelCatalog
import com.danilkinkin.buckwheat.agent.model.ModelStore
import com.danilkinkin.buckwheat.di.SettingsRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface BillLocalAiEntryPoint {
    fun engine(): LocalLlmEngine
    fun modelStore(): ModelStore
    fun settingsRepository(): SettingsRepository
}

// On-device LiteRT extraction for weak OCR. Uses only an already-downloaded
// model and the same settings as chat; returns no extraction (never throws)
// when local AI is off, no model is installed, the engine cannot load, or the
// reply holds no valid records. The receipt text never leaves the device here.
class BillLocalAiParser @Inject constructor(
    @ApplicationContext private val context: Context,
) : BillAiParser {
    override suspend fun parse(ocrText: String): BillAiParseResult = withContext(Dispatchers.Default) {
        val entryPoint = runCatching {
            EntryPointAccessors.fromApplication(
                context.applicationContext,
                BillLocalAiEntryPoint::class.java,
            )
        }.getOrNull() ?: return@withContext BillAiParseResult(null)

        val settings = entryPoint.settingsRepository()
        if (!settings.isLocalAiEnabled().first()) return@withContext BillAiParseResult(null)

        val engine = entryPoint.engine()
        val selected = ModelCatalog.byId(settings.getLocalAiModelId().first())
        // Never trigger a download here: only parse with a model already on disk.
        val model = entryPoint.modelStore().modelToLoad(selected) ?: return@withContext BillAiParseResult(null)

        val backendName = settings.getLocalAiBackend().first()
        val backend = AgentBackend.entries.firstOrNull { it.name == backendName } ?: AgentBackend.AUTO
        val bigContext = settings.isLocalAiBigContext().first()
        // Engine and native failures (LiteRT OOM, UnsatisfiedLinkError, a model swapped
        // under us) must not kill the process: this parser is optional enrichment and
        // the scan UI has its own error stage.
        val reply = try {
            val loaded = withTimeoutOrNull(90_000) { engine.load(model, backend, bigContext) }
            if (loaded !is EngineState.Ready || loaded.modelId != model.id ||
                !settings.isLocalAiEnabled().first()
            ) return@withContext BillAiParseResult(null)

            withTimeoutOrNull(120_000) {
                var full = ""
                engine.generate(
                    expectedModelId = model.id,
                    question = "Receipt text:\n${ocrText.take(4000)}",
                    systemInstruction = BILL_AI_SYSTEM_PROMPT,
                    maxOutputTokens = 1024,
                    temperature = 0.1,
                ).collect { chunk -> full = chunk.full }
                full
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            null
        } ?: return@withContext BillAiParseResult(null)

        BillAiParseResult(parseBillAiJson(reply, ocrText))
    }
}
