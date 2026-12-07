package com.thenummus.app.work

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.thenummus.app.data.FinanceRepository
import com.thenummus.app.data.ai.AiRepository
import com.thenummus.app.data.FinanceState
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.concurrent.TimeUnit

/**
 * Runs once a day, shortly after midnight: closes a cycle on salary day (moving its leftover to
 * Savings or overspend to Debt) and applies fixed deductions that fell due. The app does the same
 * whenever it opens; this keeps Home right even if it isn't opened for a while. With a Gemini
 * key set, it also writes the summary of yesterday.
 */
@HiltWorker
class DailyRefreshWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val repository: FinanceRepository,
    private val ai: AiRepository,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        repository.loadIfNeeded()
        return when (repository.state.value) {
            is FinanceState.Ready -> {
                if (runCatching { repository.refresh() }.isFailure) return Result.retry()
                // The AI summary is a nice-to-have: its failures never fail the job.
                runCatching { ai.load(); ai.ensureYesterday() }
                Result.success()
            }
            // Not set up yet: nothing to do.
            FinanceState.NeedsSetup -> Result.success()
            else -> Result.retry()
        }
    }

    companion object {
        private const val NAME = "daily-refresh"

        /** Just after midnight, so the new day's deductions and resets are in before the user wakes. */
        private val RUN_AT: LocalTime = LocalTime.of(0, 15)

        /** Schedules the daily run. Keeps an existing schedule, so calling this on every launch is fine. */
        fun schedule(context: Context, now: LocalDateTime = LocalDateTime.now()) {
            val request = PeriodicWorkRequestBuilder<DailyRefreshWorker>(1, TimeUnit.DAYS)
                .setInitialDelay(delayUntilNextRun(now).toMinutes(), TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }

        internal fun delayUntilNextRun(now: LocalDateTime): Duration {
            var next = now.toLocalDate().atTime(RUN_AT)
            if (!next.isAfter(now)) next = next.plusDays(1)
            return Duration.between(now, next)
        }
    }
}
