package com.thenummus.app.data.ai

import com.thenummus.app.data.FinanceData
import com.thenummus.app.domain.CycleCalculator
import com.thenummus.app.domain.model.EntryType
import com.thenummus.app.ui.format.dayMonth
import com.thenummus.app.ui.format.formatRupees
import java.time.LocalDate
import kotlin.math.roundToInt

/** Builds the one prompt the app sends each day. Only that day's entries and the cycle totals go in. */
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
                e.fixedDeductionId != null -> "fixed monthly deduction"
                e.type == EntryType.EXPENSE && method?.isCreditCard == true -> "spend on credit card"
                e.type == EntryType.EXPENSE -> "spend"
                e.type == EntryType.INCOME -> "extra income"
                e.type == EntryType.REFUND -> "refund"
                else -> "credit card bill payment"
            }
            listOfNotNull(
                "- ${e.amount.formatRupees()} $kind",
                e.categoryId?.let { categories[it]?.name }?.let { "category: $it" },
                method?.name?.let { "paid with: $it" },
                e.note.takeIf { it.isNotBlank() }?.let { "note: \"$it\"" },
            ).joinToString(", ")
        }

        // Where the cycle stood at the end of that day.
        val cycle = data.currentCycle
        val upToDay = data.entries.filter { !it.date.isAfter(day) }
        val s = CycleCalculator.summarize(cycle, upToDay, data.profile.paymentMethodsById, data.profile.fixedDeductions)
        val pct = (s.remainingFraction * 100).roundToInt()
        val standing = if (day in cycle) {
            "After that day: ${if (pct >= 0) "$pct% of the cycle's money left" else "${-pct}% over budget"}, " +
                "${s.remaining.formatRupees()} remaining of ${s.pool.formatRupees()}, " +
                "${cycle.daysLeft(day) - 1} days to go until the salary resets on ${cycle.end.plusDays(1).dayMonth()}. " +
                "Card spends so far this cycle: ${s.cardSpent.formatRupees()} (tracked apart from the salary money)."
        } else {
            "That day was the last of the previous salary cycle."
        }

        return """
            You write the daily summary in thenummus, a personal budgeting app for someone in India.
            Their budget runs from one salary day to the next. Card spends are tracked apart from the
            salary money; paying the card bill is what counts against it.

            What they logged on ${day.dayMonth()}:
            $lines

            $standing

            They read this the next morning under the heading "Yesterday", so call that day "yesterday",
            never "today".
            Write 2 or 3 short sentences about that day for them. Mention the biggest item and how they
            stand for the rest of the cycle. Be warm and plain, never preachy. Use ₹ with Indian digit
            grouping. No lists, headings, emoji or markdown. Don't give investment or financial advice.
        """.trimIndent()
    }

    /** Shown when nothing was logged, so a quiet day doesn't use the free tier. */
    fun quietDay(day: LocalDate) = "Nothing logged on ${day.dayMonth()}. If you spent anything, tap the gold + to add it."
}
