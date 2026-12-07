package com.thenummus.app.domain

import com.thenummus.app.domain.model.Entry
import com.thenummus.app.domain.model.FixedDeduction
import com.thenummus.app.domain.model.Money
import com.thenummus.app.domain.model.PaymentMethod
import java.time.LocalDate

data class RolloverResult(
    val current: Cycle,
    val balances: Balances,
    /** Cycles that ended, oldest first. */
    val closed: List<CycleResult>,
    /** Entries created from fixed deductions. */
    val newEntries: List<Entry>,
)

/**
 * Brings the app up to [today]: applies due fixed deductions, and closes every cycle that has
 * ended (moving its balance to savings or debt) before starting the next one. Handles several
 * missed cycles in one go, e.g. when the app wasn't opened for months.
 */
object CycleRollover {

    fun advance(
        current: Cycle,
        today: LocalDate,
        salaryDay: Int,
        salary: Money,
        entries: List<Entry>,
        paymentMethods: Map<String, PaymentMethod>,
        fixedDeductions: List<FixedDeduction>,
        balances: Balances,
        newId: () -> String,
        /** Tracking mode: cycles are calendar months, and ending one moves nothing to Savings or Debt. */
        tracking: Boolean = false,
    ): RolloverResult {
        var cycle = current
        var bal = balances
        val allEntries = entries.toMutableList()
        val newEntries = mutableListOf<Entry>()
        val closed = mutableListOf<CycleResult>()

        while (true) {
            val upTo = if (today.isAfter(cycle.end)) cycle.end else today
            val (applied, added) = FixedDeductionSchedule.apply(cycle, fixedDeductions, upTo, newId, allEntries)
            cycle = applied
            allEntries += added
            newEntries += added

            if (!today.isAfter(cycle.end)) break

            if (tracking) {
                cycle = Cycle.after(cycle, 1, Money.ZERO)
                continue
            }

            val summary = CycleCalculator.summarize(cycle, allEntries, paymentMethods, fixedDeductions)
            val result = CycleResult(
                start = cycle.start,
                end = cycle.end,
                pool = summary.pool,
                salarySpent = summary.salarySpent,
                balance = summary.remaining,
            )
            bal = bal.withCycleResult(result)
            closed += result
            cycle = Cycle.after(cycle, salaryDay, salary)
        }

        return RolloverResult(cycle, bal, closed, newEntries)
    }
}
