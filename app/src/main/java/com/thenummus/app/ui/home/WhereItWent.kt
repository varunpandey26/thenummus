package com.thenummus.app.ui.home

import com.thenummus.app.domain.model.Category
import com.thenummus.app.domain.model.Entry
import com.thenummus.app.domain.model.EntryType
import com.thenummus.app.domain.model.Money

/** One line of "Where it went" (IDEA 4.16). [colorIndex] −1 means uncategorised. */
data class CategoryBar(
    val label: String,
    val amount: Money,
    val colorIndex: Int,
    /** How many spends this period, for the order. */
    val count: Int,
    /** Spent here after the total passed 100%: the red end of the bar. */
    val over: Money = Money.ZERO,
    /** Against last cycle up to the same day; null when there is nothing to compare with. */
    val trend: Trend? = null,
)

/** More or less than last cycle (or month) up to the same day. About the same shows nothing. */
enum class Trend {
    UP, DOWN;

    companion object {
        /** Within this share either way counts as the same: no mark. */
        const val SAME_BAND = 0.05

        fun of(now: Money, before: Money): Trend? = when {
            !before.isPositive -> null
            now.paise > before.paise * (1 + SAME_BAND) -> UP
            now.paise < before.paise * (1 - SAME_BAND) -> DOWN
            else -> null
        }
    }
}

/**
 * "Where it went": a line per category, each measured against [base] (100%). Without a base,
 * each line is its share of [total].
 */
data class WhereItWent(
    val bars: List<CategoryBar>,
    val total: Money,
    /** What 100% is: the cycle's pool, the monthly limit, or the card total. Null: share of the total. */
    val base: Money?,
    /** Show the Total line and the red over part (salary pool or monthly limit). */
    val showTotal: Boolean,
    /** The total against last cycle up to the same day. */
    val totalTrend: Trend? = null,
) {
    val isEmpty: Boolean get() = bars.isEmpty()

    private val scale: Long get() = (base ?: total).paise.coerceAtLeast(1)

    /** Share of 100%, may be above 1. */
    fun fraction(amount: Money): Double = amount.paise.toDouble() / scale

    /** Whole percent for the label; "<1%" for a small but real amount. */
    fun percentText(amount: Money): String {
        val pct = Math.round(fraction(amount) * 100)
        return if (pct == 0L && amount.isPositive) "<1%" else "$pct%"
    }

    /** How far the total is past 100%; zero when not shown or not over. */
    val totalOver: Money
        get() = if (showTotal && base != null && total > base) total - base else Money.ZERO

    companion object {
        /**
         * Builds the lines from the period's [entries] (already limited to the period and, for the
         * Cards page, to card spends). Expenses add, refunds take away; income and card bills are left out.
         * When [trackOver], spends are added in date order and whatever is spent after the running
         * total passes [base] counts as that category's over part.
         */
        fun from(
            entries: List<Entry>,
            categories: List<Category>,
            base: Money?,
            trackOver: Boolean,
            /** Last cycle up to the same day, for the trend; empty when there is none. */
            previous: List<Entry> = emptyList(),
        ): WhereItWent {
            val before = netByCategory(previous)
            val amounts = linkedMapOf<String?, Long>()
            val counts = mutableMapOf<String?, Int>()
            val over = mutableMapOf<String?, Long>()
            val limit = base?.paise
            var running = 0L
            for (e in entries.withIndex().sortedWith(compareBy({ it.value.date }, { it.index })).map { it.value }) {
                val signed = when (e.type) {
                    EntryType.EXPENSE -> e.amount.paise
                    EntryType.REFUND -> -e.amount.paise
                    else -> continue
                }
                amounts[e.categoryId] = (amounts[e.categoryId] ?: 0L) + signed
                if (e.type == EntryType.EXPENSE) counts[e.categoryId] = (counts[e.categoryId] ?: 0) + 1
                val before = running
                running += signed
                if (trackOver && limit != null && signed > 0) {
                    val part = (running - limit).coerceAtLeast(0) - (before - limit).coerceAtLeast(0)
                    if (part > 0) over[e.categoryId] = (over[e.categoryId] ?: 0L) + part
                }
            }
            val bars = amounts.filter { it.value > 0 }.map { (id, paise) ->
                val index = categories.indexOfFirst { it.id == id }
                CategoryBar(
                    label = categories.getOrNull(index)?.name ?: "Uncategorised",
                    amount = Money(paise),
                    colorIndex = index,
                    count = counts[id] ?: 0,
                    over = Money((over[id] ?: 0L).coerceAtMost(paise)),
                    trend = Trend.of(Money(paise), Money(before[id] ?: 0L)),
                )
            }.sortedWith(compareByDescending<CategoryBar> { it.count }.thenByDescending { it.amount })
            val total = Money(bars.sumOf { it.amount.paise })
            return WhereItWent(
                bars, total, base?.takeIf { it.isPositive },
                showTotal = trackOver && base != null && base.isPositive,
                totalTrend = Trend.of(total, Money(before.values.filter { it > 0 }.sum())),
            )
        }

        /** Expenses minus refunds by category; income and card bills left out. */
        private fun netByCategory(entries: List<Entry>): Map<String?, Long> {
            val m = mutableMapOf<String?, Long>()
            for (e in entries) {
                val signed = when (e.type) {
                    EntryType.EXPENSE -> e.amount.paise
                    EntryType.REFUND -> -e.amount.paise
                    else -> continue
                }
                m[e.categoryId] = (m[e.categoryId] ?: 0L) + signed
            }
            return m
        }

        /**
         * Last period up to the same day: for a period starting [start] and seen on [today], the
         * period a month earlier from its start to the same number of days in (never past [start]).
         */
        fun sameDayLastPeriod(entries: List<Entry>, start: java.time.LocalDate, today: java.time.LocalDate): List<Entry> {
            val prevStart = start.minusMonths(1)
            val elapsed = java.time.temporal.ChronoUnit.DAYS.between(start, today).coerceAtLeast(0)
            val prevEnd = minOf(prevStart.plusDays(elapsed), start.minusDays(1))
            return entries.filter { !it.date.isBefore(prevStart) && !it.date.isAfter(prevEnd) }
        }
    }
}
