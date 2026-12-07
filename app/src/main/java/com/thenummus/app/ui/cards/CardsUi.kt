package com.thenummus.app.ui.cards

import com.thenummus.app.data.FinanceData
import com.thenummus.app.domain.model.EntryType
import com.thenummus.app.domain.model.Entry
import com.thenummus.app.domain.model.Money
import com.thenummus.app.domain.model.sum
import com.thenummus.app.ui.format.dayMonth
import com.thenummus.app.ui.history.HistoryRow
import com.thenummus.app.ui.history.HistoryUi
import com.thenummus.app.ui.history.RowDescriber
import com.thenummus.app.ui.home.CATEGORY_SLICES
import com.thenummus.app.ui.home.CategorySlice
import com.thenummus.app.ui.home.categorySlices
import com.thenummus.app.ui.home.foldedTo

/**
 * The Card dashboard: what went on credit cards this cycle. Card spends sit apart from the
 * salary %; paying the card bill is what counts against salary.
 */
data class CardsUi(
    val rangeLabel: String,
    /** Card spends minus refunds to cards. */
    val cardSpent: Money,
    val billsPaid: Money,
    val refundsToCard: Money,
    val categories: List<CategorySlice>,
    /** Card spends, refunds to cards and bill payments, newest first. */
    val rows: List<HistoryRow>,
    /** Tracking mode: card spends count as spending, and bills don't. */
    val isTracking: Boolean = false,
) {
    /** "cycle", or "month" in tracking mode. */
    val unit: String get() = if (isTracking) "month" else "cycle"

    companion object {
        fun from(data: FinanceData): CardsUi {
            val cycle = data.currentCycle
            val methods = data.profile.paymentMethodsById
            val inCycle = data.entries.withIndex().filter { it.value.date in cycle }
            fun onCard(id: String?) = id != null && methods[id]?.isCreditCard == true

            val cardEntries = inCycle.filter { (_, e) ->
                (e.type == EntryType.EXPENSE || e.type == EntryType.REFUND) && onCard(e.paymentMethodId)
            }
            val bills = inCycle.filter { it.value.type == EntryType.CARD_BILL_PAYMENT }

            val spends = cardEntries.filter { it.value.type == EntryType.EXPENSE }.map { it.value.amount }.sum()
            val refunds = cardEntries.filter { it.value.type == EntryType.REFUND }.map { it.value.amount }.sum()

            val byCategory = linkedMapOf<String?, Money>()
            for ((_, e) in cardEntries) {
                val signed = if (e.type == EntryType.REFUND) -e.amount else e.amount
                byCategory[e.categoryId] = (byCategory[e.categoryId] ?: Money.ZERO) + signed
            }

            val describe = RowDescriber(data)
            val rows = (cardEntries + bills)
                .sortedWith(compareByDescending<IndexedValue<Entry>> { it.value.date }.thenByDescending { it.index })
                .map { (_, e) ->
                    val row = describe(e, editable = true)
                    val extra = if (e.type == EntryType.CARD_BILL_PAYMENT && !data.isTracking) " · counts against salary" else ""
                    row.copy(subtitle = listOf(row.subtitle + extra, e.date.dayMonth()).filter { it.isNotEmpty() }.joinToString(" · "))
                }

            return CardsUi(
                rangeLabel = HistoryUi.rangeLabel(cycle.start, cycle.end),
                cardSpent = spends - refunds,
                billsPaid = bills.map { it.value.amount }.sum(),
                refundsToCard = refunds,
                categories = categorySlices(byCategory, data.profile.categories).foldedTo(CATEGORY_SLICES),
                rows = rows,
                isTracking = data.isTracking,
            )
        }
    }
}
