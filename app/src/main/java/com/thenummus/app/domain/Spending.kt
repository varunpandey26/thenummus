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
 * What was spent between two dates, counted the tracking way: every expense on any payment
 * method, less refunds. Card bill payments are left out, since those spends were already counted
 * when the card was swiped.
 */
data class SpendingTotals(
    val spent: Money,
    /** Extra income: money in. */
    val moneyIn: Money,
    /** The part of [spent] made on credit cards. */
    val cardSpent: Money,
    /** Spend per category, refunds taken off. Key null = uncategorised. */
    val byCategory: Map<String?, Money>,
)

object Spending {

    fun totals(entries: List<Entry>, start: LocalDate, end: LocalDate, paymentMethods: Map<String, PaymentMethod>): SpendingTotals {
        var spent = Money.ZERO
        var moneyIn = Money.ZERO
        var card = Money.ZERO
        val byCategory = linkedMapOf<String?, Money>()
        for (e in entries) {
            if (e.date.isBefore(start) || e.date.isAfter(end)) continue
            val sign = when (e.type) {
                EntryType.EXPENSE -> 1
                EntryType.REFUND -> -1
                EntryType.INCOME -> { moneyIn += e.amount; continue }
                EntryType.CARD_BILL_PAYMENT -> continue
            }
            val amount = if (sign > 0) e.amount else -e.amount
            spent += amount
            if (paymentMethods.isCard(e.paymentMethodId)) card += amount
            byCategory[e.categoryId] = (byCategory[e.categoryId] ?: Money.ZERO) + amount
        }
        return SpendingTotals(spent, moneyIn, card, byCategory)
    }
}

/** Everything tracking mode's Home needs for one calendar month. */
data class TrackingSummary(
    val month: Cycle,
    val totals: SpendingTotals,
    /** Fixed deductions still to come this month, on any payment method. */
    val committed: Money,
    val limit: Money?,
) {
    val spent: Money get() = totals.spent
    val left: Money? get() = limit?.let { it - spent }
    val isOverLimit: Boolean get() = left?.isNegative == true
    val overBy: Money get() = if (isOverLimit) -left!! else Money.ZERO

    /** (limit − spent) ÷ limit; negative once over. Null without a limit. */
    val leftFraction: Double?
        get() = limit?.let { (it - spent).paise.toDouble() / it.paise }
}

object TrackingCalculator {

    fun summarize(
        month: Cycle,
        entries: List<Entry>,
        paymentMethods: Map<String, PaymentMethod>,
        fixedDeductions: List<FixedDeduction>,
        limit: Money?,
    ) = TrackingSummary(
        month = month,
        totals = Spending.totals(entries, month.start, month.end, paymentMethods),
        committed = fixedDeductions
            .filter { it.active && it.id !in month.appliedDeductionIds }
            .map { it.amount }
            .sum(),
        limit = limit,
    )

    /** The calendar month [today] falls in, as a cycle with no salary. */
    fun monthOf(today: LocalDate): Cycle {
        val m = YearMonth.from(today)
        return Cycle(m.atDay(1), m.atEndOfMonth(), Money.ZERO)
    }
}

/** A span of time the app shows as one unit, in History and Trends. */
data class Period(val start: LocalDate, val end: LocalDate, val kind: Kind, val result: CycleResult? = null) {
    enum class Kind {
        /** The cycle or month in progress. */
        CURRENT,

        /** A salary cycle the app closed, with its [result]. */
        CLOSED,

        /** Salary mode: a span with entries that no salary cycle covered (imported, or kept while just tracking). */
        EARLIER,

        /** Tracking mode: a past calendar month. */
        MONTH,
    }

    operator fun contains(date: LocalDate) = !date.isBefore(start) && !date.isAfter(end)
}

object Periods {

    /**
     * Salary mode, newest first: the current cycle, then closed cycles and spans of entries outside
     * any cycle, interleaved by date. Those spans use today's salary day, cut short where they meet
     * a cycle the app ran.
     */
    fun salary(current: Cycle, results: List<CycleResult>, entries: List<Entry>, salaryDay: Int): List<Period> {
        val covered = (results.map { it.start to it.end } + (current.start to current.end)).sortedBy { it.first }
        fun isCovered(d: LocalDate) = covered.any { (s, e) -> !d.isBefore(s) && !d.isAfter(e) }

        val earlier = entries.asSequence()
            .map { it.date }
            .filter { !isCovered(it) && !it.isAfter(current.end) }
            .map { date ->
                val gapStart = covered.filter { it.second.isBefore(date) }.maxOfOrNull { it.second }?.plusDays(1)
                val gapEnd = covered.filter { it.first.isAfter(date) }.minOfOrNull { it.first }?.minusDays(1)
                val start = SalaryCalendar.latestSalaryDateOnOrBefore(date, salaryDay)
                val end = SalaryCalendar.nextSalaryDateAfter(start, salaryDay).minusDays(1)
                Period(
                    if (gapStart != null && gapStart.isAfter(start)) gapStart else start,
                    if (gapEnd != null && gapEnd.isBefore(end)) gapEnd else end,
                    Period.Kind.EARLIER,
                )
            }
            .distinct()

        return (
            listOf(Period(current.start, current.end, Period.Kind.CURRENT)) +
                results.map { Period(it.start, it.end, Period.Kind.CLOSED, it) } +
                earlier
            ).sortedByDescending { it.start }
    }

    /** Tracking mode, newest first: the current month, then every earlier month that has entries. */
    fun months(current: Cycle, entries: List<Entry>): List<Period> {
        val now = YearMonth.from(current.start)
        val past = entries.asSequence()
            .map { YearMonth.from(it.date) }
            .filter { it.isBefore(now) }
            .distinct()
            .map { Period(it.atDay(1), it.atEndOfMonth(), Period.Kind.MONTH) }
        return (listOf(Period(current.start, current.end, Period.Kind.CURRENT)) + past).sortedByDescending { it.start }
    }

    /**
     * The last [count] calendar months up to the current one, oldest first, including empty ones.
     * Trends uses this in tracking mode so the chart has no gaps.
     */
    fun lastMonths(current: Cycle, count: Int): List<Period> {
        val now = YearMonth.from(current.start)
        return (count - 1 downTo 0).map { back ->
            val m = now.minusMonths(back.toLong())
            Period(m.atDay(1), m.atEndOfMonth(), if (back == 0) Period.Kind.CURRENT else Period.Kind.MONTH)
        }
    }
}
