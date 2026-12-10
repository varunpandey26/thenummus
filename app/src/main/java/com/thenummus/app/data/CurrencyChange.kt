package com.thenummus.app.data

import com.thenummus.app.domain.model.ForeignAmount
import com.thenummus.app.domain.model.Money
import kotlin.math.roundToLong

/**
 * Everything converted to a new home currency at [rate] (units of [code] per 1 of the old one):
 * salary, limits, recurring items and their history, every entry, cycles, Savings, Debt and moves
 * between them. Each entry keeps its old amount as [ForeignAmount] ("was ₹3,500"); one already paid
 * abroad keeps what was paid there, at a rate brought up to the new currency.
 */
fun FinanceData.convertedTo(code: String, rate: Double): FinanceData {
    require(rate > 0) { "Rate must be positive" }
    val old = profile.currency
    if (code == old) return this
    fun c(m: Money) = Money((m.paise * rate).roundToLong())
    /** Amounts that must stay above zero (a tiny one could round to nothing). */
    fun cp(m: Money) = c(m).let { if (it.isPositive) it else Money(1) }

    return copy(
        profile = profile.copy(
            currency = code,
            salary = c(profile.salary),
            monthlyLimit = profile.monthlyLimit?.let(::cp),
            fixedDeductions = profile.fixedDeductions.map { it.copy(amount = cp(it.amount)) },
            recurring = profile.recurring.map { item ->
                item.copy(
                    amount = item.amount?.let(::cp),
                    history = item.history.map { r -> r.copy(amount = r.amount?.let(::cp)) },
                )
            },
        ),
        entries = entries.map { e ->
            e.copy(
                amount = cp(e.amount),
                foreign = e.foreign?.let { it.copy(rate = it.rate * rate) } ?: ForeignAmount(e.amount, old, 1 / rate),
            )
        },
        currentCycle = currentCycle.copy(salary = c(currentCycle.salary)),
        balances = balances.copy(savings = c(balances.savings), debt = c(balances.debt)),
        cycleResults = cycleResults.map { it.copy(pool = c(it.pool), salarySpent = c(it.salarySpent), balance = c(it.balance)) },
        transfers = transfers.map { it.copy(amount = cp(it.amount)) },
    )
}
