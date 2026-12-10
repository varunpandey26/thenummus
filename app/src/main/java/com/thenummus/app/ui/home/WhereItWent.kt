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
)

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
        fun from(entries: List<Entry>, categories: List<Category>, base: Money?, trackOver: Boolean): WhereItWent {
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
                )
            }.sortedWith(compareByDescending<CategoryBar> { it.count }.thenByDescending { it.amount })
            val total = Money(bars.sumOf { it.amount.paise })
            return WhereItWent(bars, total, base?.takeIf { it.isPositive }, showTotal = trackOver && base != null && base.isPositive)
        }
    }
}
