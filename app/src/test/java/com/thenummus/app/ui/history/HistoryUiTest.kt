package com.thenummus.app.ui.history

import com.thenummus.app.data.FinanceData
import com.thenummus.app.domain.Balances
import com.thenummus.app.domain.CARD
import com.thenummus.app.domain.CASH
import com.thenummus.app.domain.Cycle
import com.thenummus.app.domain.CycleResult
import com.thenummus.app.domain.UPI
import com.thenummus.app.domain.cardBill
import com.thenummus.app.domain.d
import com.thenummus.app.domain.expense
import com.thenummus.app.domain.income
import com.thenummus.app.domain.model.Category
import com.thenummus.app.domain.model.Entry
import com.thenummus.app.domain.model.EntryType
import com.thenummus.app.domain.model.FixedDeduction
import com.thenummus.app.domain.model.Profile
import com.thenummus.app.domain.refund
import com.thenummus.app.domain.rs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HistoryUiTest {

    private val categories = listOf(Category("food", "Food delivery"), Category("home", "Home needs"))
    private val sip = FixedDeduction("sip", "Mutual fund SIP", rs(3_000), 5, "home", UPI.id)
    private val today = d(2026, 12, 7)
    private val current = Cycle(d(2026, 12, 1), d(2026, 12, 31), rs(50_000))
    private val nov = CycleResult(d(2026, 11, 1), d(2026, 11, 30), rs(50_000), rs(46_000), rs(4_000))
    private val oct = CycleResult(d(2026, 10, 1), d(2026, 10, 31), rs(50_000), rs(52_500), rs(-2_500))

    private fun data(entries: List<Entry>) = FinanceData(
        profile = Profile(1, rs(50_000), categories, listOf(UPI, CASH, CARD), listOf(sip)),
        entries = entries,
        currentCycle = current,
        balances = Balances(),
        cycleResults = listOf(oct, nov),
        transfers = emptyList(),
    )

    @Test
    fun `tabs list the current cycle then closed ones newest first`() {
        val ui = HistoryUi.from(data(emptyList()), today, selected = 0)
        assertEquals(listOf("Dec · now", "Nov", "Oct"), ui.tabs.map { it.label })
        assertFalse(ui.isLocked)
        assertEquals("1–31 Dec", ui.rangeLabel)
        assertEquals(CycleOutcome.Left(1.0), ui.outcome)
    }

    @Test
    fun `days are newest first and rows within a day newest first`() {
        val entries = listOf(
            expense(200, d(2026, 12, 6)),
            expense(640, today).copy(note = "Swiggy dinner"),
            income(5_000, d(2026, 12, 6)),
        )
        val ui = HistoryUi.from(data(entries), today, selected = 0)
        assertEquals(listOf("TODAY · 7 DEC", "YESTERDAY · 6 DEC"), ui.days.map { it.label })
        assertEquals(listOf("Extra income", "Food delivery"), ui.days[1].rows.map { it.title })
        assertEquals(3, ui.entryCount)
    }

    @Test
    fun `rows describe each kind of entry`() {
        val entries = listOf(
            expense(640, today).copy(note = "Swiggy dinner"),
            expense(300, today, method = CASH, category = "home"),
            refund(450, today, method = CARD, category = "food").copy(note = "T-shirt return"),
            cardBill(2_000, today),
            Entry("auto", EntryType.EXPENSE, rs(3_000), today, "home", UPI.id, fixedDeductionId = "sip"),
            income(5_000, today),
        )
        val rows = HistoryUi.from(data(entries), today, 0).days.single().rows.reversed()

        assertEquals("Swiggy dinner", rows[0].title)
        assertEquals("Food delivery · UPI", rows[0].subtitle)
        assertEquals(rs(-640), rows[0].signedAmount)
        assertEquals(RowMark.Category(0), rows[0].mark)

        assertEquals("Home needs", rows[1].title)
        assertEquals("Cash", rows[1].subtitle)

        assertEquals("T-shirt return", rows[2].title)
        assertEquals("Refund · Credit card", rows[2].subtitle)
        assertEquals(rs(450), rows[2].signedAmount)

        assertEquals("Card bill paid", rows[3].title)
        assertEquals("From UPI", rows[3].subtitle)
        assertEquals(RowMark.CardBill, rows[3].mark)

        assertEquals("Mutual fund SIP", rows[4].title)
        assertEquals("Fixed deduction · auto", rows[4].subtitle)
        assertEquals(RowMark.Deduction, rows[4].mark)

        assertEquals("Extra income", rows[5].title)
        assertEquals(rs(5_000), rows[5].signedAmount)
        assertEquals(RowMark.Income, rows[5].mark)

        assertTrue(rows.all { it.editable })
    }

    @Test
    fun `past cycles show only their own entries, locked, with the result`() {
        val entries = listOf(expense(100, d(2026, 11, 20)), expense(200, d(2026, 10, 3)), expense(300, today))

        val novUi = HistoryUi.from(data(entries), today, selected = 1)
        assertTrue(novUi.isLocked)
        assertEquals(1, novUi.entryCount)
        assertEquals(CycleOutcome.Saved(rs(4_000)), novUi.outcome)
        assertFalse(novUi.days.single().rows.single().editable)

        val octUi = HistoryUi.from(data(entries), today, selected = 2)
        assertEquals(CycleOutcome.Debt(rs(2_500)), octUi.outcome)
        assertEquals("3 OCT", octUi.days.single().label)
    }

    @Test
    fun `a selection past the end falls back to the last cycle`() {
        assertEquals(2, HistoryUi.from(data(emptyList()), today, selected = 9).selected)
    }

    @Test
    fun `range label spans months when the salary day is mid-month`() {
        assertEquals("25 Nov – 24 Dec", HistoryUi.rangeLabel(d(2026, 11, 25), d(2026, 12, 24)))
    }
}
