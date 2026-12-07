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
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class ThenummusApp : Application(), Configuration.Provider {

    @Inject lateinit var workerFactory: HiltWorkerFactory
    @Inject lateinit var sync: SyncManager
    @Inject lateinit var deviceSettings: DeviceSettings

    /** Lives as long as the process; for work that outlasts any screen. */
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()

    override fun onCreate() {
        super.onCreate()
        DailyRefreshWorker.schedule(this)
        Reminders.createChannels(this)
        Reminders.schedule(this, deviceSettings.state.value, changed = false)
        sync.start(appScope)
    }
}
