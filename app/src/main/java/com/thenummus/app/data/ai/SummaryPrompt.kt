package com.thenummus.app.data.ai

import com.thenummus.app.data.FinanceData
import com.thenummus.app.domain.CycleCalculator
import com.thenummus.app.domain.TrackingCalculator
import com.thenummus.app.domain.model.EntryType
import com.thenummus.app.ui.format.dayMonth
import com.thenummus.app.ui.format.formatMoney
import java.time.LocalDate
import kotlin.math.roundToInt

/**
 * Builds the one prompt the app sends each day: the AI coach's note on yesterday (IDEA 7.3).
 * That day's entries go in, plus per-category totals for the cycle so far against the usual cycle.
 */
object SummaryPrompt {

    /** Null when nothing was logged on [day]: the app says so itself, without calling Gemini. */
    fun build(data: FinanceData, day: LocalDate): String? {
        val entries = data.entries.filter { it.date == day }
        if (entries.isEmpty()) return null

        val categories = data.profile.categories.associateBy { it.id }
        val methods = data.profile.paymentMethodsById
        val lines = entries.joinToString("\n") { e ->
            val method = e.paymentMethodId?.let { methods[it] }
            val kind = when {
                e.fixedDeductionId != null -> "fixed monthly deduction" +
                    (data.profile.fixedDeductions.firstOrNull { it.id == e.fixedDeductionId }?.name?.let { " (\"$it\")" } ?: "")
                e.type == EntryType.EXPENSE && method?.isCreditCard == true -> "spend on credit card"
                e.type == EntryType.EXPENSE -> "spend"
                e.type == EntryType.INCOME -> "extra income"
                e.type == EntryType.REFUND -> "refund"
                else -> "credit card bill payment"
            }
            listOfNotNull(
                "- ${e.amount.formatMoney()} $kind",
                e.categoryId?.let { categories[it]?.name }?.let { "category: $it" },
                method?.name?.let { "paid with: $it" },
                e.note.takeIf { it.isNotBlank() }?.let { "note: \"$it\"" },
            ).joinToString(", ")
        }

        val habits = CoachContext.soFar(data, day).orEmpty()
        if (data.isTracking) return tracking(data, day, lines, habits)

        // Where the cycle stood at the end of that day.
        val cycle = data.currentCycle
        val upToDay = data.entries.filter { !it.date.isAfter(day) }
        val s = CycleCalculator.summarize(cycle, upToDay, data.profile.paymentMethodsById, data.profile.fixedDeductions)
        val pct = (s.remainingFraction * 100).roundToInt()
        val standing = if (day in cycle) {
            "After that day: ${if (pct >= 0) "$pct% of the cycle's money left" else "${-pct}% over budget"}, " +
                "${s.remaining.formatMoney()} remaining of ${s.pool.formatMoney()}, " +
                "${cycle.daysLeft(day) - 1} days to go until the salary resets on ${cycle.end.plusDays(1).dayMonth()}. " +
                "Card spends so far this cycle: ${s.cardSpent.formatMoney()} (tracked apart from the salary money)."
        } else {
            "That day was the last of the previous salary cycle."
        }

        return """
            You write the daily coach note in The Nummus, a personal budgeting app. ${CoachContext.currencyNote()}
            Their budget runs from one salary day to the next. Card spends are tracked apart from the
            salary money; paying the card bill is what counts against it.

            What they logged on ${day.dayMonth()}:
            $lines

            $standing

            $habits

            They read this the next morning under the heading "Yesterday", so call that day "yesterday",
            never "today".
            Write 2 or 3 short sentences about yesterday. If yesterday had nothing worth flagging (only
            needs, or an investment), write just one line of specific praise instead.

            ${CoachContext.RULES}
        """.trimIndent()
    }

    /** Tracking mode: calendar months, an optional limit, no salary. */
    private fun tracking(data: FinanceData, day: LocalDate, lines: String, habits: String): String {
        val limit = data.profile.monthlyLimit
        val month = data.currentCycle
        val standing = if (day in month) {
            val upToDay = data.entries.filter { !it.date.isAfter(day) }
            val s = TrackingCalculator.summarize(month, upToDay, data.profile.paymentMethodsById, data.profile.fixedDeductions, limit)
            val days = month.daysLeft(day) - 1
            buildString {
                append("Spent so far this month, up to that day: ${s.spent.formatMoney()}")
                if (s.totals.cardSpent.isPositive) append(" (${s.totals.cardSpent.formatMoney()} of it on cards)")
                append(". ")
                when {
                    s.limit == null -> {}
                    s.isOverLimit -> append("That's ${s.overBy.formatMoney()} over their ${s.limit.formatMoney()} monthly limit. ")
                    else -> append("${s.left!!.formatMoney()} of their ${s.limit.formatMoney()} monthly limit is left (${((s.leftFraction ?: 0.0) * 100).roundToInt()}%). ")
                }
                append("$days days to go in ${month.start.month.name.lowercase().replaceFirstChar { it.uppercase() }}.")
            }
        } else {
            "That day was the last of the previous month."
        }

        return """
            You write the daily coach note in The Nummus, a personal spending tracker. ${CoachContext.currencyNote()}
            They track what they spend each calendar month${if (limit != null) ", against a monthly limit they set" else ""}.
            Card spends count when the card is swiped; paying the card bill doesn't count again.

            What they logged on ${day.dayMonth()}:
            $lines

            $standing

            $habits

            They read this the next morning under the heading "Yesterday", so call that day "yesterday",
            never "today".
            Write 2 or 3 short sentences about yesterday. If yesterday had nothing worth flagging (only
            needs, or an investment), write just one line of specific praise instead.

            ${CoachContext.RULES}
        """.trimIndent()
    }

    /** Shown when nothing was logged, so a quiet day doesn't use the free tier. */
    fun quietDay(day: LocalDate) = "Nothing logged on ${day.dayMonth()}. If you spent anything, tap the gold + to add it."
}
