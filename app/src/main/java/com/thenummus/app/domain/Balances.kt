package com.thenummus.app.domain

import com.thenummus.app.domain.model.Money
import java.time.LocalDate

/** How a cycle ended. A positive [balance] went to savings, a negative one to debt. */
data class CycleResult(
    val start: LocalDate,
    val end: LocalDate,
    val pool: Money,
    val salarySpent: Money,
    val balance: Money,
)

/** Running Savings and Debt totals, built up across cycles. Both are never negative. */
data class Balances(
    val savings: Money = Money.ZERO,
    val debt: Money = Money.ZERO,
) {
    init {
        require(!savings.isNegative && !debt.isNegative) { "Savings and debt cannot be negative" }
    }

    fun withCycleResult(result: CycleResult): Balances =
        if (result.balance.isNegative) copy(debt = debt - result.balance)
        else copy(savings = savings + result.balance)

    /** Use savings to pay off debt. */
    fun useSavingsForDebt(amount: Money): Balances {
        require(amount.isPositive) { "Amount must be positive" }
        require(amount <= savings) { "Not enough savings: $savings" }
        require(amount <= debt) { "Amount is more than the debt: $debt" }
        return copy(savings = savings - amount, debt = debt - amount)
    }

    /** Record debt paid off by other means. */
    fun repayDebt(amount: Money): Balances {
        require(amount.isPositive) { "Amount must be positive" }
        require(amount <= debt) { "Amount is more than the debt: $debt" }
        return copy(debt = debt - amount)
    }
}
