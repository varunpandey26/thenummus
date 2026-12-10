package com.thenummus.app.ui.home

import com.thenummus.app.data.FinanceData
import com.thenummus.app.domain.Balances
import com.thenummus.app.domain.CARD
import com.thenummus.app.domain.CASH
import com.thenummus.app.domain.Cycle
import com.thenummus.app.domain.UPI
import com.thenummus.app.domain.d
import com.thenummus.app.domain.expense
import com.thenummus.app.domain.model.Category
import com.thenummus.app.domain.model.Entry
import com.thenummus.app.domain.model.Money
import com.thenummus.app.domain.model.Profile
import com.thenummus.app.domain.rs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeUiTest {

    private val categories = listOf("food", "home", "travel", "fun", "health", "gifts", "misc")
        .map { Category(it, it.replaceFirstChar(Char::uppercase)) }
    private val cycle = Cycle(d(2026, 12, 1), d(2026, 12, 31), rs(50_000))
    private val today = d(2026, 12, 7)

    private fun data(entries: List<Entry>, balances: Balances = Balances()) = FinanceData(
        profile = Profile(1, rs(50_000), categories, listOf(UPI, CASH, CARD), emptyList()),
        entries = entries,
        currentCycle = cycle,
        balances = balances,
        cycleResults = emptyList(),
        transfers = emptyList(),
    )

    @Test
    fun `a fresh cycle is full with no slices`() {
        val ui = HomeUi.from(data(emptyList(), Balances(savings = rs(1_200))), today)
        assertEquals(1.0, ui.fraction, 1e-9)
        assertEquals(rs(50_000), ui.remaining)
        assertEquals(25L, ui.daysLeft)
        assertEquals(d(2027, 1, 1), ui.nextReset)
        assertTrue(ui.whereItWent.isEmpty)
        assertEquals(rs(1_200), ui.savings)
        assertFalse(ui.isOverspent)
    }

    @Test
    fun `categories keep their palette index and include card spends`() {
        val ui = HomeUi.from(
            data(listOf(
                expense(300, today, category = "home"),
                expense(900, today, category = "food"),
                expense(500, today, method = CARD, category = "travel"),
            )),
            today,
        )
        assertEquals(listOf("Food", "Travel", "Home"), ui.whereItWent.bars.map { it.label })
        assertEquals(listOf(0, 2, 1), ui.whereItWent.bars.map { it.colorIndex })
        assertEquals(rs(1_700), ui.whereItWent.total)
        assertEquals(rs(50_000), ui.whereItWent.base)
        assertEquals(rs(500), ui.cardSpent)
        assertEquals(rs(1_200), ui.spent)
    }

    @Test
    fun `overspending shows how much over`() {
        val ui = HomeUi.from(data(listOf(expense(52_000, today))), today)
        assertTrue(ui.isOverspent)
        assertEquals(rs(2_000), ui.overspent)
        assertEquals(Money.ZERO, ui.remaining.coerceAtLeastZero())
    }

    @Test
    fun `every category gets a line, most frequent first, with its share of the salary`() {
        val entries = categories.mapIndexed { i, c -> expense(100L * (i + 1), today, category = c.id) } +
            List(3) { expense(50, today, category = "misc") } +
            expense(10_000, today, category = "home")
        val w = HomeUi.from(data(entries), today).whereItWent
        assertEquals(categories.size, w.bars.size)
        assertEquals("Misc", w.bars.first().label)
        assertEquals("Home", w.bars[1].label)
        assertEquals(rs(10_200), w.bars[1].amount)
        assertEquals("20%", w.percentText(w.bars[1].amount))
        assertEquals("<1%", w.percentText(rs(100)))
    }

    @Test
    fun `what is spent after the salary runs out is marked over, by category`() {
        val ui = HomeUi.from(
            data(listOf(
                expense(45_000, d(2026, 12, 2), category = "home"),
                expense(3_000, d(2026, 12, 3), category = "food"),
                expense(4_000, d(2026, 12, 5), method = CARD, category = "travel"),
                expense(1_000, d(2026, 12, 6), category = "food"),
            )),
            today,
        )
        val w = ui.whereItWent
        assertTrue(w.showTotal)
        assertEquals(rs(53_000), w.total)
        assertEquals(rs(3_000), w.totalOver)
        assertEquals("106%", w.percentText(w.total))
        val over = w.bars.associate { it.label to it.over }
        assertEquals(rs(0), over["Home"])
        assertEquals(rs(2_000), over["Travel"])
        assertEquals(rs(1_000), over["Food"])
    }

    @Test
    fun `each line and the total compare with last cycle up to the same day`() {
        val w = HomeUi.from(
            data(listOf(
                expense(1_000, d(2026, 11, 3), category = "food"),
                expense(1_000, d(2026, 11, 5), category = "home"),
                expense(3_000, d(2026, 11, 6), category = "travel"),
                expense(9_000, d(2026, 11, 20), category = "food"),
                expense(2_000, d(2026, 12, 2), category = "food"),
                expense(980, d(2026, 12, 3), category = "home"),
                expense(1_000, d(2026, 12, 4), method = CARD, category = "travel"),
                expense(500, d(2026, 12, 5), category = "fun"),
            )),
            today,
        ).whereItWent
        val trend = w.bars.associate { it.label to it.trend }
        assertEquals(Trend.UP, trend["Food"])
        assertEquals(Trend.SAME, trend["Home"])
        assertEquals(Trend.DOWN, trend["Travel"])
        assertEquals(null, trend["Fun"])
        assertEquals(Trend.DOWN, w.totalTrend)
    }

    @Test
    fun `nothing last cycle means no trend`() {
        val w = HomeUi.from(data(listOf(expense(500, today, category = "food"))), today).whereItWent
        assertEquals(null, w.bars.single().trend)
        assertEquals(null, w.totalTrend)
    }

    private fun Money.coerceAtLeastZero() = if (isNegative) Money.ZERO else this
}
