package com.thenummus.app.work

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.thenummus.app.R
import com.thenummus.app.data.FinanceData
import com.thenummus.app.data.json.DeviceFile
import com.thenummus.app.domain.RecurringSchedule
import com.thenummus.app.domain.SalaryCalendar
import com.thenummus.app.domain.model.EntryType
import com.thenummus.app.domain.model.RecurringItem
import com.thenummus.app.domain.model.RecurringKind
import com.thenummus.app.domain.model.sum
import com.thenummus.app.ui.format.dayMonth
import com.thenummus.app.ui.format.formatRupees
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.util.concurrent.TimeUnit

/** One notification to show. [publicText] is what the lock screen shows: no amounts. */
data class ReminderNote(
    val id: Int,
    val channel: String,
    val title: String,
    val text: String,
    val publicText: String,
)

/** The evening notifications: the reminder to log spends, fixed deductions due tomorrow, and recurring items coming up. */
object Reminders {
    const val CHANNEL_DAILY = "daily-reminder"
    const val CHANNEL_DEDUCTIONS = "deduction-alerts"
    private const val ID_DAILY = 1
    private const val ID_DEDUCTIONS = 2
    private const val ID_RECURRING = 3
    private const val WORK_NAME = "evening-reminders"

    fun notes(data: FinanceData, settings: DeviceFile, today: LocalDate): List<ReminderNote> = buildList {
        if (settings.dailyReminder) add(daily(data, today))
        if (settings.deductionAlerts) {
            deductions(data, today)?.let(::add)
            recurring(data, today)?.let(::add)
        }
    }

    /** Recurring items reaching their heads-up day, or due today. */
    internal fun recurring(data: FinanceData, today: LocalDate): ReminderNote? {
        val due = data.profile.recurring
            .map { it to RecurringSchedule.daysUntil(it, today) }
            .filter { (item, days) -> days == 0L || (days > 0 && days == item.remindDaysBefore.toLong()) }
            .sortedBy { it.second }
        if (due.isEmpty()) return null
        val publicText = "Something you keep track of is coming up."
        fun line(item: RecurringItem, days: Long): String {
            val what = listOfNotNull(item.group, item.amount?.formatRupees()).joinToString(" · ")
            val whenText = when (days) {
                0L -> "today"
                1L -> "tomorrow"
                else -> "in $days days, on ${item.nextDate.dayMonth()}"
            }
            return listOf(whenText, what).filter { it.isNotEmpty() }.joinToString(" · ")
        }
        if (due.size == 1) {
            val (item, days) = due.single()
            val title = "${item.name} ${dueWord(item)} ${if (days == 0L) "today" else if (days == 1L) "tomorrow" else "in $days days"}"
            val text = listOfNotNull(if (days == 0L) "Today" else "On ${item.nextDate.dayMonth()}", item.group, item.amount?.formatRupees())
                .joinToString(" · ") + ". Mark it done in the app once it's sorted."
            return ReminderNote(ID_RECURRING, CHANNEL_DEDUCTIONS, title, text, publicText)
        }
        return ReminderNote(
            ID_RECURRING, CHANNEL_DEDUCTIONS, "${due.size} things coming up",
            due.joinToString("\n") { (item, days) -> "${item.name}: ${line(item, days)}" }, publicText,
        )
    }

    private fun dueWord(item: RecurringItem) = when (item.kind) {
        RecurringKind.INSURANCE -> "runs out"
        RecurringKind.RENEWAL -> "expires"
        RecurringKind.PAYMENT, RecurringKind.SERVICE -> "is due"
    }

    private fun daily(data: FinanceData, today: LocalDate): ReminderNote {
        // Entries the user typed in; deductions the app added on its own don't count.
        val logged = data.entries.filter { it.date == today && it.fixedDeductionId == null }
        val spent = logged.filter { it.type == EntryType.EXPENSE }.map { it.amount }.sum()
        val publicText = "Time to log today's spends."
        return when {
            logged.isEmpty() -> ReminderNote(ID_DAILY, CHANNEL_DAILY, "Log today's spends", "Nothing logged today yet. It takes a few seconds.", publicText)
            else -> {
                val count = "${logged.size} ${if (logged.size == 1) "entry" else "entries"} logged today"
                val text = if (spent.isPositive) "$count, ${spent.formatRupees()} spent." else "$count."
                ReminderNote(ID_DAILY, CHANNEL_DAILY, "Anything else today?", text, publicText)
            }
        }
    }

    private fun deductions(data: FinanceData, today: LocalDate): ReminderNote? {
        val tomorrow = today.plusDays(1)
        val cycle = data.currentCycle
        val methods = data.profile.paymentMethodsById
        val due = data.profile.fixedDeductions.filter { d ->
            d.active &&
                SalaryCalendar.salaryDateIn(YearMonth.from(tomorrow), d.dayOfMonth) == tomorrow &&
                // Already taken this cycle, or set to start next cycle.
                !(tomorrow in cycle && d.id in cycle.appliedDeductionIds)
        }
        if (due.isEmpty()) return null
        val publicText = "A fixed deduction is due tomorrow."
        if (due.size == 1) {
            val d = due.single()
            val method = d.paymentMethodId?.let { methods[it] }
            val text = if (method?.isCreditCard == true) {
                "${d.amount.formatRupees()} goes on ${method.name} tomorrow."
            } else if (data.isTracking) {
                "${d.amount.formatRupees()} is due tomorrow."
            } else {
                "${d.amount.formatRupees()} comes out of your salary tomorrow."
            }
            return ReminderNote(ID_DEDUCTIONS, CHANNEL_DEDUCTIONS, "${d.name} tomorrow", text, publicText)
        }
        val list = due.joinToString(" · ") { "${it.name} ${it.amount.formatRupees()}" }
        return ReminderNote(
            ID_DEDUCTIONS, CHANNEL_DEDUCTIONS, "${due.size} fixed deductions tomorrow",
            "$list (${due.map { it.amount }.sum().formatRupees()} in all)", publicText,
        )
    }

    /** Starts, moves or stops the evening job to match [settings]. [changed]: the user just edited them. */
    fun schedule(context: Context, settings: DeviceFile, changed: Boolean, now: LocalDateTime = LocalDateTime.now()) {
        val work = WorkManager.getInstance(context)
        if (!settings.dailyReminder && !settings.deductionAlerts) {
            work.cancelUniqueWork(WORK_NAME)
            return
        }
        val request = PeriodicWorkRequestBuilder<ReminderWorker>(1, TimeUnit.DAYS)
            .setInitialDelay(delayUntil(settings.reminderMinutes, now).toMinutes(), TimeUnit.MINUTES)
            .build()
        val policy = if (changed) ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE else ExistingPeriodicWorkPolicy.KEEP
        work.enqueueUniquePeriodicWork(WORK_NAME, policy, request)
    }

    internal fun delayUntil(minutesOfDay: Int, now: LocalDateTime): Duration {
        var next = now.toLocalDate().atTime(LocalTime.of(minutesOfDay / 60, minutesOfDay % 60))
        if (!next.isAfter(now)) next = next.plusDays(1)
        return Duration.between(now, next)
    }

    fun createChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannels(listOf(
            NotificationChannel(CHANNEL_DAILY, "Daily reminder", NotificationManager.IMPORTANCE_DEFAULT)
                .apply { description = "An evening nudge to log the day's spends" },
            NotificationChannel(CHANNEL_DEDUCTIONS, "Recurring & renewal alerts", NotificationManager.IMPORTANCE_DEFAULT)
                .apply { description = "Before fixed deductions, payments, insurance, renewals and services are due" },
        ))
    }

    /** True if notifications can be shown at all (permission given and not blocked in system settings). */
    fun canNotify(context: Context): Boolean {
        val permitted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        return permitted && NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    fun post(context: Context, notes: List<ReminderNote>) {
        if (notes.isEmpty() || !canNotify(context)) return
        createChannels(context)
        val open = context.packageManager.getLaunchIntentForPackage(context.packageName)?.let {
            PendingIntent.getActivity(context, 0, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }
        val manager = NotificationManagerCompat.from(context)
        for (note in notes) {
            val public = NotificationCompat.Builder(context, note.channel)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle("thenummus")
                .setContentText(note.publicText)
                .build()
            val notification = NotificationCompat.Builder(context, note.channel)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(note.title)
                .setContentText(note.text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(note.text))
                .setContentIntent(open)
                .setAutoCancel(true)
                // Amounts stay off the lock screen.
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setPublicVersion(public)
                .build()
            try {
                manager.notify(note.id, notification)
            } catch (e: SecurityException) {
                return // permission withdrawn in the meantime
            }
        }
    }
}
