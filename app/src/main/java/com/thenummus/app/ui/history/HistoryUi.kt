package com.thenummus.app.ui.history

import com.thenummus.app.data.FinanceData
import com.thenummus.app.domain.CycleCalculator
import com.thenummus.app.domain.model.Entry
import com.thenummus.app.domain.model.EntryType
import com.thenummus.app.domain.model.Money
import com.thenummus.app.domain.model.sum
import com.thenummus.app.domain.SalaryCalendar
import com.thenummus.app.ui.format.dayMonth
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val shortMonth = DateTimeFormatter.ofPattern("MMM", Locale.ENGLISH)

private val monthYear = DateTimeFormatter.ofPattern("MMM ''yy", Locale.ENGLISH)

/**
 * One cycle the user can pick in History: the current one first, then closed ones, then months
 * from a spreadsheet import (before the app was used), each newest first.
 */
data class CycleTab(val start: LocalDate, val end: LocalDate, val isCurrent: Boolean, val imported: Boolean = false) {
    val label: String
        get() = when {
            isCurrent -> start.format(shortMonth) + " · now"
            imported -> start.format(monthYear)
            else -> start.format(shortMonth)
        }

    companion object {
        /**
         * Cycles for imported entries dated before the app's first cycle, using today's salary day.
         * The last one stops the day before the app's first cycle.
         */
        fun imported(data: FinanceData): List<CycleTab> {
            val appStart = (data.cycleResults.map { it.start } + data.currentCycle.start).min()
            val day = data.profile.salaryDay
            return data.entries.asSequence()
                .filter { it.date.isBefore(appStart) }
                .map { SalaryCalendar.latestSalaryDateOnOrBefore(it.date, day) }
                .distinct()
                .sortedDescending()
                .map { start ->
                    val end = SalaryCalendar.nextSalaryDateAfter(start, day).minusDays(1)
                    CycleTab(start, if (end.isBefore(appStart)) end else appStart.minusDays(1), isCurrent = false, imported = true)
                }
                .toList()
        }
    }
}

/** What colours the bar at the start of a row. */
sealed interface RowMark {
    data class Category(val colorIndex: Int) : RowMark
    data object Income : RowMark
    data object Deduction : RowMark
    data object CardBill : RowMark
}

data class HistoryRow(
    val id: String,
    val title: String,
    val subtitle: String,
    /** Positive when money came in (income, refund), negative when it went out. */
    val signedAmount: Money,
    val mark: RowMark,
    val editable: Boolean,
)

data class DayGroup(val date: LocalDate, val label: String, val rows: List<HistoryRow>)

/** The figure on the right of the summary strip. */
sealed interface CycleOutcome {
    /** Current cycle: remaining ÷ pool, negative when overspent. */
    data class Left(val fraction: Double) : CycleOutcome
    data class Saved(val amount: Money) : CycleOutcome
    data class Debt(val amount: Money) : CycleOutcome
    /** A month from a spreadsheet import: what was spent. It never touched Savings or Debt. */
    data class Imported(val spent: Money) : CycleOutcome
}

data class HistoryUi(
    val tabs: List<CycleTab>,
    val selected: Int,
    val rangeLabel: String,
    val entryCount: Int,
    val outcome: CycleOutcome,
    val days: List<DayGroup>,
) {
    val isLocked: Boolean get() = !tabs[selected].isCurrent
    val isImported: Boolean get() = tabs[selected].imported

    companion object {
        fun from(data: FinanceData, today: LocalDate, selected: Int): HistoryUi {
            val current = data.currentCycle
            val closed = data.cycleResults.sortedByDescending { it.start }
            val tabs = listOf(CycleTab(current.start, current.end, isCurrent = true)) +
                closed.map { CycleTab(it.start, it.end, isCurrent = false) } +
                CycleTab.imported(data)
            val index = selected.coerceIn(tabs.indices)
            val tab = tabs[index]

            val entries = data.entries.filter { !it.date.isBefore(tab.start) && !it.date.isAfter(tab.end) }
            val outcome = when {
                tab.isCurrent -> CycleOutcome.Left(
                    CycleCalculator.summarize(
                        current, data.entries, data.profile.paymentMethodsById, data.profile.fixedDeductions,
                    ).remainingFraction,
                )
                tab.imported -> CycleOutcome.Imported(entries.filter { it.type == EntryType.EXPENSE }.map { it.amount }.sum())
                else -> {
                    val balance = closed[index - 1].balance
                    if (balance.isNegative) CycleOutcome.Debt(-balance) else CycleOutcome.Saved(balance)
                }
            }

            val describe = RowDescriber(data)
            // Newest day first; within a day, the most recently added entry first.
            val days = entries
                .withIndex()
                .groupBy { it.value.date }
                .toSortedMap(reverseOrder())
                .map { (date, items) ->
                    DayGroup(
                        date = date,
                        label = dayLabel(date, today),
                        rows = items.sortedByDescending { it.index }.map { describe(it.value, editable = tab.isCurrent) },
                    )
                }

            return HistoryUi(
                tabs = tabs,
                selected = index,
                rangeLabel = rangeLabel(tab.start, tab.end),
                entryCount = entries.size,
                outcome = outcome,
                days = days,
            )
        }

        fun dayLabel(date: LocalDate, today: LocalDate): String = when (date) {
            today -> "Today · ${date.dayMonth()}"
            today.minusDays(1) -> "Yesterday · ${date.dayMonth()}"
            else -> date.dayMonth()
        }.uppercase(Locale.ENGLISH)

        /** "1–31 Dec", or "25 Nov – 24 Dec" across months. */
        fun rangeLabel(start: LocalDate, end: LocalDate): String =
            if (start.month == end.month && start.year == end.year) "${start.dayOfMonth}–${end.dayMonth()}"
            else "${start.dayMonth()} – ${end.dayMonth()}"
    }
}

/** Turns an entry into the words on its row, using the user's own names for things. */
internal class RowDescriber(data: FinanceData) {
    private val categories = data.profile.categories
    private val methods = data.profile.paymentMethodsById
    private val deductions = data.profile.fixedDeductions.associateBy { it.id }

    operator fun invoke(e: Entry, editable: Boolean): HistoryRow {
        val categoryIndex = categories.indexOfFirst { it.id == e.categoryId }
        val category = categories.getOrNull(categoryIndex)?.name
        val method = e.paymentMethodId?.let { methods[it]?.name }
        val note = e.note.takeIf { it.isNotBlank() }
        val deduction = e.fixedDeductionId?.let { deductions[it] }

        val (title, subtitle, mark) = when {
            e.fixedDeductionId != null -> Triple(
                note ?: deduction?.name ?: "Fixed deduction",
                "Fixed deduction · auto",
                RowMark.Deduction,
            )
            e.type == EntryType.INCOME -> Triple(note ?: "Extra income", join("Extra income", method), RowMark.Income)
            e.type == EntryType.CARD_BILL_PAYMENT -> Triple(
                note ?: "Card bill paid",
                method?.let { "From $it" } ?: "Card bill",
                RowMark.CardBill,
            )
            e.type == EntryType.REFUND -> Triple(
                note ?: category?.let { "Refund · $it" } ?: "Refund",
                join("Refund", method),
                RowMark.Category(categoryIndex),
            )
            else -> Triple(
                note ?: category ?: "Uncategorised",
                if (note != null) join(category ?: "Uncategorised", method) else method.orEmpty(),
                RowMark.Category(categoryIndex),
            )
        }
        val incoming = e.type == EntryType.INCOME || e.type == EntryType.REFUND
        return HistoryRow(
            id = e.id,
            title = title,
            subtitle = subtitle,
            signedAmount = if (incoming) e.amount else -e.amount,
            mark = mark,
            editable = editable,
        )
    }

    private fun join(a: String, b: String?) = if (b == null) a else "$a · $b"
}
