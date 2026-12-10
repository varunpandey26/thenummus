package com.thenummus.app.work

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.thenummus.app.MainActivity
import com.thenummus.app.R
import com.thenummus.app.data.update.Release
import com.thenummus.app.data.update.UpdateRepository
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.util.concurrent.TimeUnit

/** Once a day, with a connection: asks GitHub for a newer version and says so once (IDEA 4.15). */
@HiltWorker
class UpdateCheckWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val updates: UpdateRepository,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val release = updates.check() ?: return Result.success()
        if (updates.shouldNotify()) notify(applicationContext, release)
        return Result.success()
    }

    companion object {
        private const val NAME = "update-check"
        private const val CHANNEL = "updates"
        private const val ID = 7_100
        const val EXTRA_OPEN_UPDATES = "open-updates"

        /** Keeps an existing schedule, so calling this on every launch is fine. */
        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<UpdateCheckWorker>(1, TimeUnit.DAYS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setInitialDelay(1, TimeUnit.HOURS)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }

        private fun notify(context: Context, release: Release) {
            if (!Reminders.canNotify(context)) return
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL, "App updates", NotificationManager.IMPORTANCE_DEFAULT)
                    .apply { description = "When a new version of The Nummus is ready to install" },
            )
            val open = PendingIntent.getActivity(
                context, ID,
                Intent(context, MainActivity::class.java)
                    .putExtra(EXTRA_OPEN_UPDATES, true)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val notification = NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle("The Nummus ${release.version} is ready to install")
                .setContentText("Tap to see what's new and update.")
                .setContentIntent(open)
                .setAutoCancel(true)
                .build()
            try {
                NotificationManagerCompat.from(context).notify(ID, notification)
            } catch (e: SecurityException) {
                // Notifications turned off in the meantime; Home still shows the update card.
            }
        }
    }
}
