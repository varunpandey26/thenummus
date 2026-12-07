package com.thenummus.app.domain

import com.thenummus.app.domain.model.Entry
import com.thenummus.app.domain.model.EntryType
import com.thenummus.app.domain.model.FixedDeduction
import com.thenummus.app.domain.model.Money
import com.thenummus.app.domain.model.PaymentMethod
import com.thenummus.app.domain.model.sum
import java.time.LocalDate
import java.time.YearMonth

/**
 * Each active fixed deduction is applied once per cycle, on its day of the month.
 */
object FixedDeductionSchedule {

    /**
     * The date a deduction falls on within [cycle]: the first date in the cycle with its day of
     * month (moved to the month's last day in shorter months). If no such date exists, which can
     * happen in short cycles around February, it falls on the cycle's last day.
     */
    fun dueDate(deduction: FixedDeduction, cycle: Cycle): LocalDate {
        var month = YearMonth.from(cycle.start)
        val lastMonth = YearMonth.from(cycle.end)
        while (!month.isAfter(lastMonth)) {
            val date = SalaryCalendar.salaryDateIn(month, deduction.dayOfMonth)
            if (date in cycle) return date
            month = month.plusMonths(1)
        }
        return cycle.end
    }

    private fun pending(cycle: Cycle, deductions: List<FixedDeduction>) =
        deductions.filter { it.active && it.id !in cycle.appliedDeductionIds }

    /**
     * Applies every pending deduction due on or before [upTo]. Returns the updated cycle, which
     * remembers what was applied, and the new expense entries.
     *
     * A deduction that already has an entry in this cycle among [existingEntries] is marked as
     * applied without adding a second one. This covers a save that was cut off halfway.
     */
    fun apply(
        cycle: Cycle,
        deductions: List<FixedDeduction>,
        upTo: LocalDate,
        newId: () -> String,
        existingEntries: List<Entry> = emptyList(),
    ): Pair<Cycle, List<Entry>> {
        val due = pending(cycle, deductions)
            .map { it to dueDate(it, cycle) }
            .filter { (_, date) -> !date.isAfter(upTo) }
        if (due.isEmpty()) return cycle to emptyList()

        val alreadyEntered = existingEntries
            .filter { it.fixedDeductionId != null && it.date in cycle }
            .mapTo(HashSet()) { it.fixedDeductionId }

        val entries = due.filterNot { (d, _) -> d.id in alreadyEntered }.map { (d, date) ->
            Entry(
                id = newId(),
                type = EntryType.EXPENSE,
                amount = d.amount,
                date = date,
                categoryId = d.categoryId,
                paymentMethodId = d.paymentMethodId,
                note = d.name,
                fixedDeductionId = d.id,
            )
        }
        val updated = cycle.copy(appliedDeductionIds = cycle.appliedDeductionIds + due.map { it.first.id })
        return updated to entries
    }

    /** Salary money still to be deducted this cycle. Card-paid deductions don't count. */
    fun committed(
        cycle: Cycle,
        deductions: List<FixedDeduction>,
        paymentMethods: Map<String, PaymentMethod>,
    ): Money = pending(cycle, deductions)
        .filterNot { paymentMethods.isCard(it.paymentMethodId) }
        .map { it.amount }
        .sum()
}
