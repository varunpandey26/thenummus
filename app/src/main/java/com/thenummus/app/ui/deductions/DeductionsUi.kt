package com.thenummus.app.ui.deductions

import com.thenummus.app.data.FinanceData
import com.thenummus.app.domain.FixedDeductionSchedule
import com.thenummus.app.domain.RecurringSchedule
import com.thenummus.app.domain.SalaryCalendar
import com.thenummus.app.domain.model.Money
import com.thenummus.app.domain.model.RecurringKind
import com.thenummus.app.domain.model.sum
import com.thenummus.app.ui.format.dayMonth
import com.thenummus.app.ui.format.ordinal
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

/** Where a deduction stands in the current cycle. */
sealed interface DeductionStatus {
    data class Due(val date: LocalDate) : DeductionStatus
    data class Deducted(val date: LocalDate) : DeductionStatus
    /** Added or resumed after its day had passed, so it starts next cycle. */
    data class StartsNext(val date: LocalDate) : DeductionStatus
    data object Paused : DeductionStatus
}

/** A row in the Recurring & renewals list: a fixed deduction or a recurring item. */
sealed interface RecurringListRow {
    val id: String
    val group: String?
    /** For ordering within a group; null sorts last. */
    val sortDate: LocalDate?
}

data class DeductionRow(
    override val id: String,
    val name: String,
    val amount: Money,
    val subtitle: String,
    val status: DeductionStatus,
    override val group: String? = null,
) : RecurringListRow {
    override val sortDate: LocalDate?
        get() = when (status) {
            is DeductionStatus.Due -> status.date
            is DeductionStatus.StartsNext -> status.date
            is DeductionStatus.Deducted, DeductionStatus.Paused -> null
        }
}

data class ItemRow(
    override val id: String,
    val kind: RecurringKind,
    val name: String,
    val amount: Money?,
    val subtitle: String,
    val date: LocalDate,
    val overdue: Boolean,
    /** Due within its reminder window (or today). */
    val soon: Boolean,
    override val group: String?,
) : RecurringListRow {
    override val sortDate: LocalDate get() = date
}

/** Rows with the same "belongs to" label. [label] null: the ones without a label, listed last. */
data class RowGroup(val label: String?, val rows: List<RecurringListRow>)

data class DeductionsUi(
    /** Active fixed deductions per month. */
    val perMonth: Money,
    /** Salary money still to be paid this cycle (card-paid ones don't count); in tracking mode, all still to come this month. */
    val stillDue: Money,
    /** Fixed deductions only. */
    val rows: List<DeductionRow>,
    val items: List<ItemRow>,
    val groups: List<RowGroup>,
) {
    val isEmpty: Boolean get() = rows.isEmpty() && items.isEmpty()

    companion object {
        fun from(data: FinanceData, today: LocalDate): DeductionsUi {
            val rows = deductionRows(data, today)
            val items = itemRows(data, today)
            return DeductionsUi(
                perMonth = data.profile.fixedDeductions.filter { it.active }.map { it.amount }.sum(),
                stillDue = if (data.isTracking) data.trackingSummary().committed else data.summary().committed,
                rows = rows,
                items = items,
                groups = group(rows + items),
            )
        }

        /** Grouped by label (alphabetically, unlabelled last), soonest first within a group. */
        fun group(rows: List<RecurringListRow>): List<RowGroup> = rows
            .groupBy { it.group?.trim()?.takeIf(String::isNotEmpty) }
            .entries
            .sortedWith(compareBy({ it.key == null }, { it.key?.lowercase() }))
            .map { (label, list) -> RowGroup(label, list.sortedWith(compareBy(nullsLast()) { it.sortDate })) }

        private fun itemRows(data: FinanceData, today: LocalDate): List<ItemRow> {
            val categories = data.profile.categories.associateBy { it.id }
            return data.profile.recurring.map { item ->
                val days = RecurringSchedule.daysUntil(item, today)
                ItemRow(
                    id = item.id,
                    kind = item.kind,
                    name = item.name,
                    amount = item.amount,
                    subtitle = listOfNotNull(
                        everyText(item.everyMonths),
                        item.categoryId?.let { categories[it]?.name },
                        dueText(item, today),
                    ).joinToString(" · "),
                    date = item.nextDate,
                    overdue = days < 0,
                    soon = days in 0..item.remindDaysBefore.toLong(),
                    group = item.group,
                )
            }.sortedBy { it.date }
        }

        private fun deductionRows(data: FinanceData, today: LocalDate): List<DeductionRow> {
            val cycle = data.currentCycle
            val categories = data.profile.categories.associateBy { it.id }
            val methods = data.profile.paymentMethodsById
            val entered = data.entries.filter { it.fixedDeductionId != null && it.date in cycle }.associateBy { it.fixedDeductionId }
            val nextCycleStart = cycle.end.plusDays(1)

            return data.profile.fixedDeductions.map { d ->
                val method = d.paymentMethodId?.let { methods[it] }
                val due = FixedDeductionSchedule.dueDate(d, cycle)
                val status = when {
                    !d.active -> DeductionStatus.Paused
                    entered[d.id] != null -> DeductionStatus.Deducted(entered.getValue(d.id).date)
                    d.id in cycle.appliedDeductionIds -> DeductionStatus.StartsNext(nextDue(d.dayOfMonth, nextCycleStart))
                    else -> DeductionStatus.Due(due)
                }
                val tail = when (status) {
                    DeductionStatus.Paused -> null
                    is DeductionStatus.Deducted -> "deducted ${status.date.dayMonth()}"
                    is DeductionStatus.StartsNext -> "starts ${status.date.dayMonth()}"
                    is DeductionStatus.Due -> when (val days = ChronoUnit.DAYS.between(today, status.date)) {
                        0L -> "due today"
                        1L -> "due tomorrow"
                        else -> "due in $days days"
                    }
                }
                val subtitle = if (status == DeductionStatus.Paused) {
                    "Paused · was on the ${ordinal(d.dayOfMonth)}"
                } else {
                    listOfNotNull(
                        "Auto",
                        d.categoryId?.let { categories[it]?.name },
                        method?.name,
                        if (method?.isCreditCard == true) "card spend" else tail,
                    ).joinToString(" · ")
                }
                DeductionRow(d.id, d.name, d.amount, subtitle, status, d.group)
            }.sortedWith(compareBy({ it.status.order() }, { it.status.dateOrNull() }))
        }

        private fun nextDue(day: Int, from: LocalDate): LocalDate {
            val candidate = SalaryCalendar.salaryDateIn(YearMonth.from(from), day)
            return if (candidate.isBefore(from)) {
                SalaryCalendar.salaryDateIn(YearMonth.from(from).plusMonths(1), day)
            } else {
                candidate
            }
        }

        /** Upcoming first, then done, then next cycle, then paused. */
        private fun DeductionStatus.order() = when (this) {
            is DeductionStatus.Due -> 0
            is DeductionStatus.Deducted -> 1
            is DeductionStatus.StartsNext -> 2
            DeductionStatus.Paused -> 3
        }

        private fun DeductionStatus.dateOrNull(): LocalDate? = when (this) {
            is DeductionStatus.Due -> date
            is DeductionStatus.Deducted -> date
            is DeductionStatus.StartsNext -> date
            DeductionStatus.Paused -> null
        }
    }
}
