package com.thenummus.app.domain

import com.thenummus.app.domain.model.Entry
import com.thenummus.app.domain.model.EntryType
import com.thenummus.app.domain.model.FixedDeduction
import com.thenummus.app.domain.model.Money
import com.thenummus.app.domain.model.PaymentMethod

/** Everything the Home dashboard needs for one cycle. */
data class CycleSummary(
    val cycle: Cycle,
    val extraIncome: Money,
    /** Salary plus extra income: the 100%. */
    val pool: Money,
    /** Net salary spends: expenses, card bill payments and applied deductions, minus refunds. */
    val salarySpent: Money,
    /** Net card spends, tracked apart from the pool. */
    val cardSpent: Money,
    /** Fixed deductions still to come this cycle, paid from salary. */
    val committed: Money,
    /** Spend per category (salary and card), card bill payments left out. Key null = uncategorised. */
    val byCategory: Map<String?, Money>,
) {
    val remaining: Money get() = pool - salarySpent
    val remainingAfterCommitted: Money get() = remaining - committed
    val isOverspent: Boolean get() = remaining.isNegative
    val overspent: Money get() = if (isOverspent) -remaining else Money.ZERO

    /** remaining ÷ pool, e.g. 0.8 for 80%. Negative when overspent; 0 when the pool is empty. */
    val remainingFraction: Double
        get() = if (pool.isPositive) remaining.paise.toDouble() / pool.paise else 0.0
}

object CycleCalculator {

    fun summarize(
        cycle: Cycle,
        entries: List<Entry>,
        paymentMethods: Map<String, PaymentMethod>,
        fixedDeductions: List<FixedDeduction>,
    ): CycleSummary {
        var extraIncome = Money.ZERO
        var salarySpent = Money.ZERO
        var cardSpent = Money.ZERO
        val byCategory = linkedMapOf<String?, Money>()

        fun addToCategory(categoryId: String?, amount: Money) {
            byCategory[categoryId] = (byCategory[categoryId] ?: Money.ZERO) + amount
        }

        for (entry in entries) {
            if (entry.date !in cycle) continue
            val onCard = paymentMethods.isCard(entry.paymentMethodId)
            when (entry.type) {
                EntryType.INCOME -> extraIncome += entry.amount
                EntryType.EXPENSE -> {
                    if (onCard) cardSpent += entry.amount else salarySpent += entry.amount
                    addToCategory(entry.categoryId, entry.amount)
                }
                EntryType.REFUND -> {
                    if (onCard) cardSpent -= entry.amount else salarySpent -= entry.amount
                    addToCategory(entry.categoryId, -entry.amount)
                }
                EntryType.CARD_BILL_PAYMENT -> salarySpent += entry.amount
            }
        }

        return CycleSummary(
            cycle = cycle,
            extraIncome = extraIncome,
            pool = cycle.salary + extraIncome,
            salarySpent = salarySpent,
            cardSpent = cardSpent,
            committed = FixedDeductionSchedule.committed(cycle, fixedDeductions, paymentMethods),
            byCategory = byCategory,
        )
    }
}

/** Unknown or missing payment methods count as salary money. */
internal fun Map<String, PaymentMethod>.isCard(id: String?): Boolean =
    id != null && this[id]?.isCreditCard == true
