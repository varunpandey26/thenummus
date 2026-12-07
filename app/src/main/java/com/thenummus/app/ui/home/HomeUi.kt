package com.thenummus.app.ui.home

import com.thenummus.app.data.FinanceData
import com.thenummus.app.domain.model.Money
import com.thenummus.app.ui.format.dayMonth
import com.thenummus.app.ui.format.monthName
import java.time.LocalDate

/** One slice of the category breakdown. [colorIndex] −1 means uncategorised or grouped. */
data class CategorySlice(val label: String, val amount: Money, val colorIndex: Int)

data class HomeUi(
    val cycleLabel: String,
    val fraction: Double,
    val remaining: Money,
    val pool: Money,
    val extraIncome: Money,
    val spent: Money,
    val committed: Money,
    val daysLeft: Long,
    val overspent: Money,
    val nextReset: LocalDate,
    val categories: List<CategorySlice>,
    val categoryTotal: Money,
    val cardSpent: Money,
    val savings: Money,
    val debt: Money,
) {
    val isOverspent: Boolean get() = overspent.isPositive

    companion object {
        const val MAX_SLICES = 5

        fun from(data: FinanceData, today: LocalDate): HomeUi {
            val s = data.summary()
            val cycle = data.currentCycle
            val categories = data.profile.categories
            val slices = s.byCategory
                .filter { it.value.isPositive }
                .map { (id, amount) ->
                    val index = categories.indexOfFirst { it.id == id }
                    CategorySlice(
                        label = categories.getOrNull(index)?.name ?: "Uncategorised",
                        amount = amount,
                        colorIndex = index,
                    )
                }
                .sortedByDescending { it.amount }

            val shown = if (slices.size <= MAX_SLICES) slices else {
                val rest = slices.drop(MAX_SLICES - 1)
                slices.take(MAX_SLICES - 1) +
                    CategorySlice("${rest.size} more", Money(rest.sumOf { it.amount.paise }), -1)
            }

            return HomeUi(
                cycleLabel = "${cycle.start.monthName()} · ${cycle.start.dayMonth()} – ${cycle.end.dayMonth()}",
                fraction = s.remainingFraction,
                remaining = s.remaining,
                pool = s.pool,
                extraIncome = s.extraIncome,
                spent = s.salarySpent,
                committed = s.committed,
                daysLeft = cycle.daysLeft(today),
                overspent = s.overspent,
                nextReset = cycle.end.plusDays(1),
                categories = shown,
                categoryTotal = Money(slices.sumOf { it.amount.paise }),
                cardSpent = s.cardSpent,
                savings = data.balances.savings,
                debt = data.balances.debt,
            )
        }
    }
}
