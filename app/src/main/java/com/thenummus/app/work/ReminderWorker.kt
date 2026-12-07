package com.thenummus.app.work

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.thenummus.app.data.FinanceRepository
import com.thenummus.app.data.FinanceState
import com.thenummus.app.data.device.DeviceSettings
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.time.Clock
import java.time.LocalDate

/** Runs each evening at the reminder time and posts what [Reminders.notes] asks for. */
@HiltWorker
class ReminderWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val repository: FinanceRepository,
    private val settings: DeviceSettings,
    private val clock: Clock,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        repository.loadIfNeeded()
        val data = (repository.state.value as? FinanceState.Ready)?.data ?: return Result.success()
        // A reminder is only useful on time, so a missed one is dropped rather than retried.
        Reminders.post(applicationContext, Reminders.notes(data, settings.state.value, LocalDate.now(clock)))
        return Result.success()
    }
}
