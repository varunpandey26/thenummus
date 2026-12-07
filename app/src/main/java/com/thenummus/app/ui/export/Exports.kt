package com.thenummus.app.ui.export

import com.thenummus.app.data.FinanceData
import com.thenummus.app.domain.Cycle
import com.thenummus.app.domain.CycleCalculator
import com.thenummus.app.domain.model.EntryType
import com.thenummus.app.domain.model.Money
import com.thenummus.app.ui.format.formatRupees
import com.thenummus.app.domain.Spending
import com.thenummus.app.ui.history.CycleTab
import com.thenummus.app.ui.history.DayGroup
import com.thenummus.app.ui.history.HistoryUi
import com.thenummus.app.ui.home.categorySlices
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Every entry ever logged, oldest first, as a spreadsheet-friendly CSV. */
object EntriesCsv {
    private val HEADER = listOf("Date", "Type", "Amount", "Category", "Payment method", "On credit card", "Note", "Fixed deduction")

    fun build(data: FinanceData): String {
        val categories = data.profile.categories.associateBy { it.id }
        val methods = data.profile.paymentMethodsById
        val deductions = data.profile.fixedDeductions.associateBy { it.id }
        val rows = data.entries.withIndex()
            .sortedWith(compareBy({ it.value.date }, { it.index }))
            .map { (_, e) ->
                val method = e.paymentMethodId?.let { methods[it] }
                listOf(
                    e.date.toString(),
                    typeName(e.type),
                    plainAmount(e.amount),
                    e.categoryId?.let { categories[it]?.name }.orEmpty(),
                    method?.name.orEmpty(),
                    if (method?.isCreditCard == true) "yes" else "no",
                    e.note,
                    e.fixedDeductionId?.let { deductions[it]?.name ?: "yes" }.orEmpty(),
                )
            }
        // The byte-order mark makes Excel read ₹ and non-English notes as UTF-8.
        return "﻿" + (listOf(HEADER) + rows).joinToString("\r\n", postfix = "\r\n") { row -> row.joinToString(",", transform = ::cell) }
    }

    fun fileName(today: LocalDate) = "thenummus-entries-$today.csv"

    private fun typeName(type: EntryType) = when (type) {
        EntryType.EXPENSE -> "Expense"
        EntryType.INCOME -> "Income"
        EntryType.REFUND -> "Refund"
        EntryType.CARD_BILL_PAYMENT -> "Card bill payment"
    }

    /** 640.00: no symbol or separators, so spreadsheets read it as a number. */
    internal fun plainAmount(m: Money) = "%d.%02d".format(Locale.ROOT, m.paise / 100, m.paise % 100)

    /** Quotes a cell when needed (RFC 4180). A leading = + - @ is defused so it can't run as a formula. */
    internal fun cell(value: String): String {
        val safe = if (value.firstOrNull() in setOf('=', '+', '-', '@')) "'$value" else value
        return if (safe.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"" + safe.replace("\"", "\"\"") + "\"" else safe
    }
}

/** What goes in the PDF summary of one cycle. */
data class CycleReport(
    val title: String,
    val range: String,
    /** Headline figures: label to amount text. */
    val figures: List<Pair<String, String>>,
    /** Spend per category, biggest first. */
    val categories: List<Pair<String, String>>,
    val days: List<DayGroup>,
    val footer: String,
) {
    companion object {
        private val longDate = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)
        private val dayLabel = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)

        /** [tab] indexes the cycles as History lists them: 0 is the current one. */
        fun build(data: FinanceData, today: LocalDate, tab: Int): CycleReport {
            val history = HistoryUi.from(data, today, tab)
            val t = history.tabs[history.selected]
            if (data.isTracking) return month(data, history, t, today)
            val figures = mutableListOf<Pair<String, String>>()
            val summary = if (t.isCurrent) {
                data.summary()
            } else {
                // A closed cycle's salary isn't kept, but its pool and outcome are; the rest comes from its entries.
                CycleCalculator.summarize(Cycle(t.start, t.end, Money.ZERO), data.entries, data.profile.paymentMethodsById, emptyList())
            }
            if (t.isCurrent) {
                figures += "Salary" to data.currentCycle.salary.formatRupees()
                if (summary.extraIncome.isPositive) figures += "Extra income" to summary.extraIncome.formatRupees()
                figures += "Spent from salary" to summary.salarySpent.formatRupees()
                figures += if (summary.isOverspent) "Overspent" to summary.overspent.formatRupees()
                else "Left" to "${summary.remaining.formatRupees()} (${Math.round(summary.remainingFraction * 100)}%)"
                if (summary.committed.isPositive) figures += "Fixed deductions still to come" to summary.committed.formatRupees()
            } else if (t.imported) {
                // Imported months have no salary or outcome in the app: just what the entries show.
                if (summary.extraIncome.isPositive) figures += "Extra income" to summary.extraIncome.formatRupees()
                figures += "Spent from salary" to summary.salarySpent.formatRupees()
            } else {
                val result = t.period.result ?: error("Closed cycle ${t.start} has no result")
                figures += "Salary + extra income" to result.pool.formatRupees()
                figures += "Spent from salary" to result.salarySpent.formatRupees()
                figures += if (result.balance.isNegative) "Went to Debt" to (-result.balance).formatRupees()
                else "Went to Savings" to result.balance.formatRupees()
            }
            if (summary.cardSpent.isPositive) figures += "Card spends" to summary.cardSpent.formatRupees()

            return CycleReport(
                title = "Cycle summary",
                range = "${history.rangeLabel} ${t.end.year}" + when {
                    t.isCurrent -> " (in progress)"
                    t.imported -> " (imported)"
                    else -> ""
                },
                figures = figures,
                categories = categorySlices(summary.byCategory, data.profile.categories).map { it.label to it.amount.formatRupees() },
                // "Today" means nothing once the file is opened later: plain dates instead.
                days = history.days.map { it.copy(label = it.date.format(dayLabel).uppercase(Locale.ENGLISH)) },
                footer = "thenummus · made ${today.format(longDate)}",
            )
        }

        /** Tracking mode: a calendar month, with no salary, Savings or Debt. */
        private fun month(data: FinanceData, history: HistoryUi, t: CycleTab, today: LocalDate): CycleReport {
            val totals = Spending.totals(data.entries, t.start, t.end, data.profile.paymentMethodsById)
            val figures = mutableListOf("Spent" to totals.spent.formatRupees())
            if (totals.moneyIn.isPositive) figures += "Money in" to totals.moneyIn.formatRupees()
            if (t.isCurrent) {
                val s = data.trackingSummary()
                s.limit?.let { limit ->
                    figures += "Monthly limit" to limit.formatRupees()
                    figures += if (s.isOverLimit) "Over the limit" to s.overBy.formatRupees() else "Left" to s.left!!.formatRupees()
                }
                if (s.committed.isPositive) figures += "Fixed deductions still to come" to s.committed.formatRupees()
            }
            if (totals.cardSpent.isPositive) figures += "Card spends" to totals.cardSpent.formatRupees()
            return CycleReport(
                title = "Month summary",
                range = "${history.rangeLabel} ${t.end.year}" + if (t.isCurrent) " (in progress)" else "",
                figures = figures,
                categories = categorySlices(totals.byCategory, data.profile.categories).map { it.label to it.amount.formatRupees() },
                days = history.days.map { it.copy(label = it.date.format(dayLabel).uppercase(Locale.ENGLISH)) },
                footer = "thenummus · made ${today.format(longDate)}",
            )
        }

        fun fileName(cycleStart: LocalDate) = "thenummus-cycle-$cycleStart.pdf"
    }
}
