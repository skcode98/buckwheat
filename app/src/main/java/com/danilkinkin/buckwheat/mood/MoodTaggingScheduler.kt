package com.danilkinkin.buckwheat.mood

import android.content.Context
import android.util.Log
import com.danilkinkin.buckwheat.data.dao.TransactionDao
import com.danilkinkin.buckwheat.data.entities.MoodSource
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Runs the local deterministic mood estimator in the background, coalescing bursts of
 * saves into a couple of passes. Manual moods are never touched: the DAO update guards
 * on source != MANUAL. Disabled preference means no work is scheduled at all.
 */
@Singleton
class MoodTaggingScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val transactionDao: TransactionDao,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val scheduled = AtomicBoolean(false)
    private val dirty = AtomicBoolean(false)

    fun schedule() {
        if (!isMoodTrackingEnabled(context)) return
        dirty.set(true)
        if (!scheduled.compareAndSet(false, true)) return
        scope.launch {
            try {
                do {
                    dirty.set(false)
                    if (!isMoodTrackingEnabled(context)) break
                    tagPending()
                } while (dirty.get() && isMoodTrackingEnabled(context))
            } catch (t: Throwable) {
                Log.w(TAG, "Background mood tagging failed", t)
            } finally {
                scheduled.set(false)
                if (dirty.get() && isMoodTrackingEnabled(context)) schedule()
            }
        }
    }

    suspend fun tagPending() {
        val spends = transactionDao.getSpendsForMoodNow()
        val scores = MoodEngine.assignScores(spends)
        for (spend in spends) {
            if (!isMoodTrackingEnabled(context)) break
            val score = scores[spend.uid] ?: continue
            if (spend.moodSource == MoodSource.AUTO && spend.moodScore == score) continue
            transactionDao.updateMoodIfUnlocked(spend.uid, score, MoodSource.AUTO.name)
        }
    }

    companion object {
        private const val TAG = "MoodTagging"
    }
}
