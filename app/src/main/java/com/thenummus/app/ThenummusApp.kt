package com.thenummus.app

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.thenummus.app.data.sync.SyncManager
import com.thenummus.app.data.device.DeviceSettings
import com.thenummus.app.work.DailyRefreshWorker
import com.thenummus.app.work.Reminders
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import com.thenummus.app.data.FinanceRepository
import com.thenummus.app.widget.FormWidget
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class ThenummusApp : Application(), Configuration.Provider {

    @Inject lateinit var workerFactory: HiltWorkerFactory
    @Inject lateinit var sync: SyncManager
    @Inject lateinit var deviceSettings: DeviceSettings
    @Inject lateinit var finance: FinanceRepository

    /** Lives as long as the process; for work that outlasts any screen. */
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()

    override fun onCreate() {
        super.onCreate()
        DailyRefreshWorker.schedule(this)
        com.thenummus.app.work.UpdateCheckWorker.schedule(this)
        Reminders.createChannels(this)
        Reminders.schedule(this, deviceSettings.state.value, changed = false)
        sync.start(appScope)
        // The form widget's chips follow the profile and recent entries, so redraw it after changes.
        appScope.launch {
            finance.written.debounce(2_000).collect { runCatching { FormWidget.refreshAll(this@ThenummusApp) } }
        }
    }
}
