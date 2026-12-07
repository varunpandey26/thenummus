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
        assertTrue(ui.categories.isEmpty())
        assertEquals(rs(1_200), ui.savings)
        assertFalse(ui.isOverspent)
    }

    @Test
    fun `slices are sorted, keep their palette index, and include card spends`() {
        val ui = HomeUi.from(
            data(listOf(
                expense(300, today, category = "home"),
                expense(900, today, category = "food"),
                expense(500, today, method = CARD, category = "travel"),
            )),
            today,
        )
        assertEquals(listOf("Food", "Travel", "Home"), ui.categories.map { it.label })
        assertEquals(listOf(0, 2, 1), ui.categories.map { it.colorIndex })
        assertEquals(rs(1_700), ui.categoryTotal)
        assertEquals(rs(500), ui.cardSpent)
        assertEquals(rs(1_200), ui.spent)
    }

    @Test
    fun `more than five categories fold the smallest into one slice`() {
        val entries = categories.mapIndexed { i, c -> expense(100L * (i + 1), today, category = c.id) }
        val ui = HomeUi.from(data(entries), today)
        assertEquals(HomeUi.MAX_SLICES, ui.categories.size)
        val rest = ui.categories.last()
        assertEquals("3 more", rest.label)
        assertEquals(-1, rest.colorIndex)
        assertEquals(rs(300 + 200 + 100), rest.amount)
        assertEquals(rs(2_800), ui.categoryTotal)
    }

    @Test
    fun `overspending shows how much over`() {
        val ui = HomeUi.from(data(listOf(expense(52_000, today))), today)
        assertTrue(ui.isOverspent)
        assertEquals(rs(2_000), ui.overspent)
        assertEquals(Money.ZERO, ui.remaining.coerceAtLeastZero())
    }

    private fun Money.coerceAtLeastZero() = if (isNegative) Money.ZERO else this
}
