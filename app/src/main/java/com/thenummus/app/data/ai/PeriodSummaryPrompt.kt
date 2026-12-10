package com.thenummus.app.data.ai

import com.thenummus.app.data.FinanceData
import com.thenummus.app.domain.Period
import com.thenummus.app.domain.Spending
import com.thenummus.app.domain.model.EntryType
import com.thenummus.app.domain.model.Money
import com.thenummus.app.ui.format.dayMonth
import com.thenummus.app.ui.format.formatRupees
import java.time.LocalDate
import kotlin.math.roundToInt

/** What the Trends summary is about: the chosen cycle or month, the one before it, and the average of past ones. */
data class PeriodSummaryInput(
    val period: Period,
    val previous: Period?,
    val average: Money?,
    val averageOf: Int,
) {
    val isCurrent: Boolean get() = period.kind == Period.Kind.CURRENT
}

/**
 * The prompt for the AI summary of one cycle (salary mode) or month (tracking mode) on Trends.
 * Only totals per category, the average and the largest spends go in, not every entry.
 */
object PeriodSummaryPrompt {
    private const val LARGEST = 5

    /** Null when nothing was spent: the app says so itself, without calling Gemini. */
    fun build(data: FinanceData, input: PeriodSummaryInput, today: LocalDate): String? {
        val p = input.period
        val methods = data.profile.paymentMethodsById
        val inPeriod = data.entries.filter { it.date in p }
        val spends = inPeriod.filter { it.type == EntryType.EXPENSE }
        if (spends.isEmpty()) return null

        val unit = if (data.isTracking) "month" else "cycle"
        val categories = data.profile.categories.associateBy { it.id }
        val now = Spending.totals(data.entries, p.start, p.end, methods)

        val earlier = CoachContext.earlierPeriods(data, p)
        val usual = CoachContext.usualByCategory(data, earlier)
        val byCategory = CoachContext.categoryLines(data, p.start, p.end, usual, earlier.size, unit)

        val largest = spends.sortedByDescending { it.amount }.take(LARGEST).joinToString("\n") { e ->
            listOfNotNull(
                "- ${e.amount.formatRupees()} on ${e.date.dayMonth()}",
                e.categoryId?.let { categories[it]?.name },
                e.paymentMethodId?.let { methods[it]?.name },
                e.note.takeIf { it.isNotBlank() }?.let { "\"${it.take(60)}\"" },
                e.fixedDeductionId?.let { id -> "fixed monthly deduction" + (data.profile.fixedDeductions.firstOrNull { it.id == id }?.name?.let { " \"$it\"" } ?: "") },
            ).joinToString(", ")
        }

        val standing = buildString {
            append("Spent: ${now.spent.formatRupees()}")
            if (now.cardSpent.isPositive) append(" (${now.cardSpent.formatRupees()} of it on credit cards)")
            append(". Money in, apart from salary: ${now.moneyIn.formatRupees()}.")
            if (input.isCurrent) {
                if (data.isTracking) {
                    val t = data.trackingSummary()
                    when {
                        t.limit == null -> {}
                        t.isOverLimit -> append(" That's ${t.overBy.formatRupees()} over their ${t.limit.formatRupees()} monthly limit.")
                        else -> append(" ${t.left!!.formatRupees()} of their ${t.limit.formatRupees()} monthly limit is left.")
                    }
                } else {
                    val s = data.summary()
                    val pct = (s.remainingFraction * 100).roundToInt()
                    append(" ${if (pct >= 0) "$pct% of the cycle's money is left" else "${-pct}% over budget"} (${s.remaining.formatRupees()} of ${s.pool.formatRupees()}).")
                }
            } else {
                p.result?.let { r ->
                    append(
                        if (r.balance.isNegative) " It ended ${(-r.balance).formatRupees()} over budget, which went to Debt."
                        else " It ended with ${r.balance.formatRupees()} left, which went to Savings.",
                    )
                }
            }
        }

        val timing = if (input.isCurrent) {
            val left = java.time.temporal.ChronoUnit.DAYS.between(today, p.end)
            "This $unit is still going: $left days left until ${p.end.plusDays(1).dayMonth()}. Talk about it as in progress; its category amounts are so far, so weigh them against the usual whole-$unit amounts with that in mind."
        } else {
            "This $unit is over."
        }
        val average = input.average?.let {
            "Average spend over the previous ${input.averageOf} ${unit}${if (input.averageOf == 1) "" else "s"}: ${it.formatRupees()}."
        } ?: "There's no earlier $unit to compare with yet."

        val about = if (data.isTracking) {
            "They track what they spend each calendar month. Card spends count when the card is swiped; paying the card bill doesn't count again."
        } else {
            "Their budget runs from one salary day to the next; the salary plus any extra income is the 100%. " +
                "Card spends are tracked apart from the salary money; paying the card bill is what counts against it."
        }

        return """
            You write the coach note on one $unit of spending in thenummus, a personal budgeting app for someone in India.
            $about

            The $unit: ${p.start.dayMonth()} – ${p.end.dayMonth()}. $timing
            $standing
            $average

            Spending by category:
            $byCategory
            ${CoachContext.usualNote(earlier.size, unit)}

            Largest spends:
            $largest

            Write 3 to 5 short sentences, each on its own line: what helped this $unit (investments,
            categories kept down), what hurt (the one or two avoidable categories that grew most against
            their usual level, with amounts), and one specific change for the next $unit with about how
            much it would keep.

            ${CoachContext.RULES}
        """.trimIndent()
    }

    /** Changes whenever an entry in the period is added, edited or removed. */
    fun fingerprint(data: FinanceData, period: Period): String =
        data.entries.filter { it.date in period }
            .map { "${it.id}|${it.type}|${it.amount.paise}|${it.date}|${it.categoryId}|${it.paymentMethodId}|${it.note}" }
            .sorted()
            .joinToString("\n")
            .let { "${data.isTracking}:" + it.hashCode().toUInt().toString(16) + ":" + it.length }

    fun nothingSpent(tracking: Boolean) = "Nothing was spent in this ${if (tracking) "month" else "cycle"}, so there's nothing to sum up yet."
}
