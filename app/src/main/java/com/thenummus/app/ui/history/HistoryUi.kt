package com.thenummus.app.ui.history

import com.thenummus.app.ui.format.formatMoney
import com.thenummus.app.data.FinanceData
import com.thenummus.app.domain.CycleCalculator
import com.thenummus.app.domain.model.Entry
import com.thenummus.app.domain.model.EntryType
import com.thenummus.app.domain.model.Money
import com.thenummus.app.domain.model.sum
import com.thenummus.app.domain.Period
import com.thenummus.app.domain.Spending
import com.thenummus.app.ui.format.dayMonth
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val shortMonth = DateTimeFormatter.ofPattern("MMM", Locale.ENGLISH)

private val monthYear = DateTimeFormatter.ofPattern("MMM ''yy", Locale.ENGLISH)

/**
 * One cycle (or month, in tracking mode) the user can pick in History, newest first: the current
 * one, closed cycles, and spans of entries no salary cycle covered (imported, or kept from when
 * the user was just tracking spending).
 */
data class CycleTab(val period: Period) {
    val start: LocalDate get() = period.start
    val end: LocalDate get() = period.end
    val isCurrent: Boolean get() = period.kind == Period.Kind.CURRENT
    /** A salary-mode span outside any cycle: for looking back, never part of Savings or Debt. */
    val imported: Boolean get() = period.kind == Period.Kind.EARLIER
    /** A past month in tracking mode: nothing is closed, so its entries can still be changed. */
    val isPastMonth: Boolean get() = period.kind == Period.Kind.MONTH

    val label: String
        get() = when {
            isCurrent -> start.format(shortMonth) + " · now"
            imported || isPastMonth -> start.format(monthYear)
            else -> start.format(shortMonth)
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
    /** "$40 @ ₹87.75" when it was paid in another currency. */
    val foreignText: String? = null,
)

data class DayGroup(val date: LocalDate, val label: String, val rows: List<HistoryRow>)

/** The figure on the right of the summary strip. */
sealed interface CycleOutcome {
    /** Current cycle: remaining ÷ pool, negative when overspent. */
    data class Left(val fraction: Double) : CycleOutcome
    data class Saved(val amount: Money) : CycleOutcome
    data class Debt(val amount: Money) : CycleOutcome
    /** What was spent: a month in tracking mode, or a span outside any salary cycle. */
    data class Imported(val spent: Money) : CycleOutcome
}

data class HistoryUi(
    val tabs: List<CycleTab>,
    val selected: Int,
    val rangeLabel: String,
    val entryCount: Int,
    val outcome: CycleOutcome,
    val days: List<DayGroup>,
    /** Tracking mode: every month stays editable. */
    val isTracking: Boolean,
    /** Every entry in the chosen span came from a spreadsheet import. */
    val allImported: Boolean,
) {
    val isLocked: Boolean get() = !isTracking && !tabs[selected].isCurrent
    val isImported: Boolean get() = tabs[selected].imported

    companion object {
        fun from(data: FinanceData, today: LocalDate, selected: Int): HistoryUi {
            val tabs = data.periods().map(::CycleTab)
            val index = selected.coerceIn(tabs.indices)
            val tab = tabs[index]

            val entries = data.entries.filter { it.date in tab.period }
            val spent = Spending.totals(entries, tab.start, tab.end, data.profile.paymentMethodsById).spent
            val result = tab.period.result
            val outcome = when {
                data.isTracking -> {
                    val limit = data.profile.monthlyLimit
                    if (tab.isCurrent && limit != null) CycleOutcome.Left(data.trackingSummary().leftFraction ?: 0.0)
                    else CycleOutcome.Imported(spent)
                }
                tab.isCurrent -> CycleOutcome.Left(data.summary().remainingFraction)
                result != null -> if (result.balance.isNegative) CycleOutcome.Debt(-result.balance) else CycleOutcome.Saved(result.balance)
                else -> CycleOutcome.Imported(spent)
            }
            val editable = data.isTracking || tab.isCurrent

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
                        rows = items.sortedByDescending { it.index }.map { describe(it.value, editable = editable) },
                    )
                }

            return HistoryUi(
                tabs = tabs,
                selected = index,
                rangeLabel = rangeLabel(tab.start, tab.end),
                entryCount = entries.size,
                outcome = outcome,
                days = days,
                isTracking = data.isTracking,
                allImported = entries.isNotEmpty() && entries.all { it.importId != null },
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
            foreignText = e.foreign?.let { f ->
                val cur = com.thenummus.app.domain.Currencies.of(f.currency) ?: return@let null
                "${f.amount.formatMoney(currency = cur)} @ ${com.thenummus.app.ui.format.formatRateValue(com.thenummus.app.domain.HomeCurrency.current, f.rate)}"
            },
        )
    }

    private fun join(a: String, b: String?) = if (b == null) a else "$a · $b"
}
