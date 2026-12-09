package com.thenummus.app.ui.trends

import com.thenummus.app.data.FinanceData
import com.thenummus.app.domain.Period
import com.thenummus.app.domain.Periods
import com.thenummus.app.domain.Spending
import com.thenummus.app.domain.SpendingTotals
import com.thenummus.app.domain.model.Money
import com.thenummus.app.ui.format.dayMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

private val shortMonth = DateTimeFormatter.ofPattern("MMM", Locale.ENGLISH)

/** One bar of the chart. */
data class TrendBar(val label: String, val spent: Money, val isCurrent: Boolean)

/** A category in the chosen period, and what it was in the period before. */
data class CategoryChange(val label: String, val amount: Money, val previous: Money, val colorIndex: Int) {
    val change: Money get() = amount - previous
}

/** How a closed salary cycle ended. */
sealed interface PeriodOutcome {
    data class Saved(val amount: Money) : PeriodOutcome
    data class Debt(val amount: Money) : PeriodOutcome
}

data class TrendsUi(
    /** "month" or "cycle". */
    val unit: String,
    /** Oldest first, the current period last. */
    val bars: List<TrendBar>,
    val selected: Int,
    /** Average spend of past periods that had any spending; null when there are none yet. */
    val average: Money?,
    val averageOf: Int,
    val rangeLabel: String,
    val spent: Money,
    val moneyIn: Money,
    val cardSpent: Money,
    val outcome: PeriodOutcome?,
    /** Biggest categories in the chosen period, with the change from the one before. */
    val categories: List<CategoryChange>,
    /** The bar before the chosen one, to compare against; null for the first bar. */
    val previousLabel: String?,
    /** The chosen period and the one before it, for the AI summary. */
    val period: Period,
    val previousPeriod: Period?,
) {
    val selectedBar: TrendBar get() = bars[selected]

    companion object {
        const val PERIODS = 6
        const val TOP_CATEGORIES = 5

        /** [selected] null picks the current period. */
        fun from(data: FinanceData, selected: Int?): TrendsUi {
            // Tracking: months before the first entry would only be empty bars, so they're left off.
            val firstEntry = data.entries.minOfOrNull { it.date }
            val periods = if (data.isTracking) {
                Periods.lastMonths(data.currentCycle, PERIODS)
                    .dropWhile { it.kind != Period.Kind.CURRENT && (firstEntry == null || firstEntry.isAfter(it.end)) }
            } else {
                data.periods().take(PERIODS).reversed()
            }
            val methods = data.profile.paymentMethodsById
            val totals = periods.map { Spending.totals(data.entries, it.start, it.end, methods) }
            val bars = periods.mapIndexed { i, p ->
                TrendBar(p.start.format(shortMonth), totals[i].spent.atLeastZero(), p.kind == Period.Kind.CURRENT)
            }
            val index = (selected ?: bars.lastIndex).coerceIn(bars.indices)

            val past = totals.filterIndexed { i, t -> periods[i].kind != Period.Kind.CURRENT && t.spent.isPositive }
            val average = past.takeIf { it.isNotEmpty() }?.let { list -> Money(list.sumOf { it.spent.paise } / list.size) }

            val period = periods[index]
            val now = totals[index]
            val before = totals.getOrNull(index - 1)
            val result = period.result
            return TrendsUi(
                unit = if (data.isTracking) "month" else "cycle",
                bars = bars,
                selected = index,
                average = average,
                averageOf = past.size,
                rangeLabel = "${period.start.dayMonth()} – ${period.end.dayMonth()}",
                spent = now.spent,
                moneyIn = now.moneyIn,
                cardSpent = now.cardSpent,
                outcome = result?.let { if (it.balance.isNegative) PeriodOutcome.Debt(-it.balance) else PeriodOutcome.Saved(it.balance) },
                categories = changes(now, before, data),
                previousLabel = bars.getOrNull(index - 1)?.label,
                period = period,
                previousPeriod = periods.getOrNull(index - 1),
            )
        }

        private fun changes(now: SpendingTotals, before: SpendingTotals?, data: FinanceData): List<CategoryChange> {
            val categories = data.profile.categories
            return now.byCategory
                .filter { it.value.isPositive }
                .entries
                .sortedByDescending { it.value }
                .take(TOP_CATEGORIES)
                .map { (id, amount) ->
                    val i = categories.indexOfFirst { it.id == id }
                    CategoryChange(
                        label = categories.getOrNull(i)?.name ?: "Uncategorised",
                        amount = amount,
                        previous = (before?.byCategory?.get(id) ?: Money.ZERO).atLeastZero(),
                        colorIndex = i,
                    )
                }
        }

        private fun Money.atLeastZero() = if (isNegative) Money.ZERO else this
    }
}
