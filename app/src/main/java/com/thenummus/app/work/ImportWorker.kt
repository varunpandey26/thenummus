package com.thenummus.app.work

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.thenummus.app.MainActivity
import com.thenummus.app.R
import com.thenummus.app.data.FinanceRepository
import com.thenummus.app.data.importer.ImportStatus
import com.thenummus.app.data.importer.SheetImporter
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Has Gemini read a spreadsheet while the user gets on with their phone. Runs as a foreground job
 * with a progress notification, then posts one saying the import is ready to review (no amounts).
 */
@HiltWorker
class ImportWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val importer: SheetImporter,
    private val finance: FinanceRepository,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        finance.loadIfNeeded()
        importer.refresh()
        createChannel(applicationContext)
        // Without it Android stops the job after 10 minutes; a big file with waits can take longer.
        runCatching { setForeground(foregroundInfo(progressText(importer.status.value))) }
        val result = coroutineScope {
            // Keeps the notification in step with the import.
            val updates = launch {
                importer.status.collectLatest { s ->
                    if (s is ImportStatus.Working) runCatching { setForeground(foregroundInfo(progressText(s))) }
                }
            }
            importer.run().also { updates.cancel() }
        }
        post(applicationContext, result)
        return Result.success()
    }

    override suspend fun getForegroundInfo(): ForegroundInfo = foregroundInfo(progressText(importer.status.value))

    private fun foregroundInfo(text: String): ForegroundInfo {
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Importing your spreadsheet")
            .setContentText(text)
            .setProgress(0, 0, true)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(openImport(applicationContext))
            .build()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(ID_PROGRESS, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(ID_PROGRESS, notification)
        }
    }

    companion object {
        private const val NAME = "sheet-import"
        const val CHANNEL = "sheet-import"
        private const val ID_PROGRESS = 20
        private const val ID_RESULT = 21
        /** MainActivity opens the import screen when it is started with this extra. */
        const val EXTRA_OPEN_IMPORT = "open-import"

        fun enqueue(context: Context) {
            val request = OneTimeWorkRequestBuilder<ImportWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .build()
            NotificationManagerCompat.from(context).cancel(ID_RESULT)
            WorkManager.getInstance(context).enqueueUniqueWork(NAME, ExistingWorkPolicy.REPLACE, request)
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(NAME)
            NotificationManagerCompat.from(context).cancel(ID_RESULT)
        }

        internal fun progressText(status: ImportStatus): String = when (status) {
            is ImportStatus.Working -> when {
                status.waitingSeconds != null -> "Waiting for Gemini's limit. Carrying on in ${status.waitingSeconds} seconds."
                status.partsTotal <= 1 -> "Gemini is reading your sheet."
                else -> "Gemini is reading part ${status.partsDone + 1} of ${status.partsTotal}."
            }
            else -> "Gemini is reading your sheet."
        }

        private fun createChannel(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL, "Spreadsheet import", NotificationManager.IMPORTANCE_DEFAULT)
                    .apply { description = "Progress of an import, and when it's ready to review" },
            )
        }

        private fun openImport(context: Context): PendingIntent = PendingIntent.getActivity(
            context, ID_RESULT,
            Intent(context, MainActivity::class.java)
                .putExtra(EXTRA_OPEN_IMPORT, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        /** The end of the job: ready to review, or stopped with a reason. Never any amounts. */
        private fun post(context: Context, status: ImportStatus) {
            val (title, text) = when (status) {
                is ImportStatus.Ready -> "Your import is ready to review" to "Tap to check it. Nothing is saved until you do."
                is ImportStatus.Failed -> "Import paused" to status.message
                else -> return
            }
            if (!Reminders.canNotify(context)) return
            val notification: Notification = NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(openImport(context))
                .setAutoCancel(true)
                .build()
            try {
                NotificationManagerCompat.from(context).notify(ID_RESULT, notification)
            } catch (e: SecurityException) {
                // Permission withdrawn in the meantime; the app shows the result when opened.
            }
        }
    }
}
