package com.thenummus.app.ui.export

import com.thenummus.app.data.FinanceData
import com.thenummus.app.domain.Cycle
import com.thenummus.app.domain.CycleCalculator
import com.thenummus.app.domain.model.EntryType
import com.thenummus.app.domain.model.Money
import com.thenummus.app.ui.format.formatMoney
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
    /** Rupees keep the plain "Amount" heading; another home currency is named, e.g. "Amount (EUR)". */
    private fun header(currency: String) = listOf("Date", "Type", if (currency == "INR") "Amount" else "Amount ($currency)", "Category", "Payment method", "On credit card", "Note", "Fixed deduction")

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
        return "﻿" + (listOf(header(data.profile.currency)) + rows).joinToString("\r\n", postfix = "\r\n") { row -> row.joinToString(",", transform = ::cell) }
    }

    fun fileName(today: LocalDate) = "TheNummus-entries-$today.csv"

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
                figures += "Salary" to data.currentCycle.salary.formatMoney()
                if (summary.extraIncome.isPositive) figures += "Extra income" to summary.extraIncome.formatMoney()
                figures += "Spent from salary" to summary.salarySpent.formatMoney()
                figures += if (summary.isOverspent) "Overspent" to summary.overspent.formatMoney()
                else "Left" to "${summary.remaining.formatMoney()} (${Math.round(summary.remainingFraction * 100)}%)"
                if (summary.committed.isPositive) figures += "Fixed deductions still to come" to summary.committed.formatMoney()
            } else if (t.imported) {
                // Imported months have no salary or outcome in the app: just what the entries show.
                if (summary.extraIncome.isPositive) figures += "Extra income" to summary.extraIncome.formatMoney()
                figures += "Spent from salary" to summary.salarySpent.formatMoney()
            } else {
                val result = t.period.result ?: error("Closed cycle ${t.start} has no result")
                figures += "Salary + extra income" to result.pool.formatMoney()
                figures += "Spent from salary" to result.salarySpent.formatMoney()
                figures += if (result.balance.isNegative) "Went to Debt" to (-result.balance).formatMoney()
                else "Went to Savings" to result.balance.formatMoney()
            }
            if (summary.cardSpent.isPositive) figures += "Card spends" to summary.cardSpent.formatMoney()

            return CycleReport(
                title = "Cycle summary",
                range = "${history.rangeLabel} ${t.end.year}" + when {
                    t.isCurrent -> " (in progress)"
                    t.imported -> " (imported)"
                    else -> ""
                },
                figures = figures,
                categories = categorySlices(summary.byCategory, data.profile.categories).map { it.label to it.amount.formatMoney() },
                // "Today" means nothing once the file is opened later: plain dates instead.
                days = history.days.map { it.copy(label = it.date.format(dayLabel).uppercase(Locale.ENGLISH)) },
                footer = "The Nummus · made ${today.format(longDate)}",
            )
        }

        /** Tracking mode: a calendar month, with no salary, Savings or Debt. */
        private fun month(data: FinanceData, history: HistoryUi, t: CycleTab, today: LocalDate): CycleReport {
            val totals = Spending.totals(data.entries, t.start, t.end, data.profile.paymentMethodsById)
            val figures = mutableListOf("Spent" to totals.spent.formatMoney())
            if (totals.moneyIn.isPositive) figures += "Money in" to totals.moneyIn.formatMoney()
            if (t.isCurrent) {
                val s = data.trackingSummary()
                s.limit?.let { limit ->
                    figures += "Monthly limit" to limit.formatMoney()
                    figures += if (s.isOverLimit) "Over the limit" to s.overBy.formatMoney() else "Left" to s.left!!.formatMoney()
                }
                if (s.committed.isPositive) figures += "Fixed deductions still to come" to s.committed.formatMoney()
            }
            if (totals.cardSpent.isPositive) figures += "Card spends" to totals.cardSpent.formatMoney()
            return CycleReport(
                title = "Month summary",
                range = "${history.rangeLabel} ${t.end.year}" + if (t.isCurrent) " (in progress)" else "",
                figures = figures,
                categories = categorySlices(totals.byCategory, data.profile.categories).map { it.label to it.amount.formatMoney() },
                days = history.days.map { it.copy(label = it.date.format(dayLabel).uppercase(Locale.ENGLISH)) },
                footer = "The Nummus · made ${today.format(longDate)}",
            )
        }

        fun fileName(cycleStart: LocalDate) = "TheNummus-cycle-$cycleStart.pdf"
    }
}
