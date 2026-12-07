package com.thenummus.app.ui.home

import com.thenummus.app.data.FinanceData
import com.thenummus.app.domain.model.Category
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
        const val MAX_SLICES = CATEGORY_SLICES

        fun from(data: FinanceData, today: LocalDate): HomeUi {
            val s = data.summary()
            val cycle = data.currentCycle
            val slices = categorySlices(s.byCategory, data.profile.categories)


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
                categories = slices.foldedTo(MAX_SLICES),
                categoryTotal = Money(slices.sumOf { it.amount.paise }),
                cardSpent = s.cardSpent,
                savings = data.balances.savings,
                debt = data.balances.debt,
            )
        }
    }
}

const val CATEGORY_SLICES = 5

/** Positive category totals as slices, biggest first. Colour follows the category's list position. */
fun categorySlices(byCategory: Map<String?, Money>, categories: List<Category>): List<CategorySlice> =
    byCategory
        .filter { it.value.isPositive }
        .map { (id, amount) ->
            val index = categories.indexOfFirst { it.id == id }
            CategorySlice(categories.getOrNull(index)?.name ?: "Uncategorised", amount, index)
        }
        .sortedByDescending { it.amount }

/** Keeps the biggest [max] − 1 slices and folds the rest into one "N more" slice. */
fun List<CategorySlice>.foldedTo(max: Int): List<CategorySlice> =
    if (size <= max) this else {
        val rest = drop(max - 1)
        take(max - 1) + CategorySlice("${rest.size} more", Money(rest.sumOf { it.amount.paise }), -1)
    }