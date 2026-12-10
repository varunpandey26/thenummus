package com.thenummus.app.ui.cards

import com.thenummus.app.data.FinanceData
import com.thenummus.app.domain.Balances
import com.thenummus.app.domain.CARD
import com.thenummus.app.domain.CASH
import com.thenummus.app.domain.Cycle
import com.thenummus.app.domain.UPI
import com.thenummus.app.domain.cardBill
import com.thenummus.app.domain.d
import com.thenummus.app.domain.expense
import com.thenummus.app.domain.model.Category
import com.thenummus.app.domain.model.Entry
import com.thenummus.app.domain.model.Profile
import com.thenummus.app.domain.refund
import com.thenummus.app.domain.rs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CardsUiTest {

    private val categories = listOf(Category("personal", "Personal"), Category("other", "Other"))

    private fun data(entries: List<Entry>) = FinanceData(
        profile = Profile(1, rs(50_000), categories, listOf(UPI, CASH, CARD), emptyList()),
        entries = entries,
        currentCycle = Cycle(d(2026, 12, 1), d(2026, 12, 31), rs(50_000)),
        balances = Balances(),
        cycleResults = emptyList(),
        transfers = emptyList(),
    )

    @Test
    fun `totals cover only card spends, refunds to cards and bills this cycle`() {
        val ui = CardsUi.from(data(listOf(
            expense(2_800, d(2026, 12, 4), method = CARD, category = "personal").copy(note = "Headphones"),
            expense(1_900, d(2026, 12, 2), method = CARD, category = "other").copy(note = "Fuel"),
            refund(450, d(2026, 12, 6), method = CARD, category = "personal").copy(note = "T-shirt return"),
            cardBill(2_000, d(2026, 12, 5)),
            expense(700, d(2026, 12, 6), method = UPI, category = "other"),
            refund(100, d(2026, 12, 6), method = CASH, category = "other"),
            expense(5_000, d(2026, 11, 28), method = CARD, category = "other"),
        )))

        assertEquals(rs(4_250), ui.cardSpent)
        assertEquals(rs(2_000), ui.billsPaid)
        assertEquals(rs(450), ui.refundsToCard)
        assertEquals("1–31 Dec", ui.rangeLabel)
        assertEquals(listOf("Personal" to rs(2_350), "Other" to rs(1_900)), ui.categories.bars.map { it.label to it.amount })
    }

    @Test
    fun `rows are newest first with the date, and bills say they count against salary`() {
        val ui = CardsUi.from(data(listOf(
            expense(1_900, d(2026, 12, 2), method = CARD, category = "other").copy(note = "Fuel"),
            cardBill(2_000, d(2026, 12, 5)),
            refund(450, d(2026, 12, 6), method = CARD, category = "personal").copy(note = "T-shirt return"),
        )))
        assertEquals(listOf("T-shirt return", "Card bill paid", "Fuel"), ui.rows.map { it.title })
        assertEquals("Refund · Credit card · 6 Dec", ui.rows[0].subtitle)
        assertEquals("From UPI · counts against salary · 5 Dec", ui.rows[1].subtitle)
        assertEquals("Other · Credit card · 2 Dec", ui.rows[2].subtitle)
    }

    @Test
    fun `nothing on cards gives an empty dashboard`() {
        val ui = CardsUi.from(data(listOf(expense(300, d(2026, 12, 3)))))
        assertEquals(rs(0), ui.cardSpent)
        assertTrue(ui.rows.isEmpty())
        assertTrue(ui.categories.isEmpty)
    }
}
