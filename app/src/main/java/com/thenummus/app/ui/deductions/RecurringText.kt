package com.thenummus.app.ui.deductions

import com.thenummus.app.domain.model.RecurringItem
import com.thenummus.app.domain.model.RecurringKind
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

private val withYear = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)
private val noYear = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)

/** "4 Jan", or "4 Jan 2028" when it isn't this year. */
fun LocalDate.shortDate(today: LocalDate): String = format(if (year == today.year) noYear else withYear)

/** "Every month", "Every 3 months", "Every year", "Every 2 years", "Every 18 months". */
fun everyText(months: Int): String = when {
    months == 1 -> "Every month"
    months == 12 -> "Every year"
    months % 12 == 0 -> "Every ${months / 12} years"
    else -> "Every $months months"
}

/** The verb for when an item's date comes: insurance runs out, a document expires, the rest are due. */
fun RecurringKind.dueVerb(): String = when (this) {
    RecurringKind.INSURANCE -> "runs out"
    RecurringKind.RENEWAL -> "expires"
    RecurringKind.PAYMENT, RecurringKind.SERVICE -> "due"
}

/** "due today", "runs out in 12 days", "expires 4 Jan 2028", "overdue by 3 days". */
fun dueText(item: RecurringItem, today: LocalDate): String {
    val days = ChronoUnit.DAYS.between(today, item.nextDate)
    val verb = item.kind.dueVerb()
    return when {
        days < 0 -> "overdue by ${-days} ${if (days == -1L) "day" else "days"}"
        days == 0L -> "$verb today"
        days == 1L -> "$verb tomorrow"
        days <= 60 -> "$verb in $days days"
        else -> "$verb ${item.nextDate.shortDate(today)}"
    }
}

/** What the amount is called for each kind. */
fun RecurringKind.amountLabel(): String = when (this) {
    RecurringKind.PAYMENT -> "Amount"
    RecurringKind.INSURANCE -> "Premium"
    RecurringKind.RENEWAL -> "Fee (optional)"
    RecurringKind.SERVICE -> "Usual cost (optional)"
}

/** What "done" means for each kind. */
fun RecurringKind.doneVerb(): String = when (this) {
    RecurringKind.PAYMENT -> "Paid"
    RecurringKind.INSURANCE, RecurringKind.RENEWAL -> "Renewed"
    RecurringKind.SERVICE -> "Serviced"
}
