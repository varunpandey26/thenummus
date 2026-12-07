package com.thenummus.app.ui.trends

import com.thenummus.app.data.FinanceData
import com.thenummus.app.domain.Balances
import com.thenummus.app.domain.CARD
import com.thenummus.app.domain.Cycle
import com.thenummus.app.domain.CycleResult
import com.thenummus.app.domain.UPI
import com.thenummus.app.domain.cardBill
import com.thenummus.app.domain.d
import com.thenummus.app.domain.expense
import com.thenummus.app.domain.model.AppMode
import com.thenummus.app.domain.model.Category
import com.thenummus.app.domain.model.Entry
import com.thenummus.app.domain.model.Money
import com.thenummus.app.domain.model.Profile
import com.thenummus.app.domain.rs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TrendsUiTest {

    private val categories = listOf(Category("food", "Food"), Category("home", "Home"))

    private fun data(entries: List<Entry>, mode: AppMode, results: List<CycleResult> = emptyList(), current: Cycle) = FinanceData(
        profile = Profile(1, rs(50_000), categories, listOf(UPI, CARD), emptyList(), mode = mode),
        entries = entries,
        currentCycle = current,
        balances = Balances(),
        cycleResults = results,
        transfers = emptyList(),
    )

    @Test
    fun `tracking shows up to six months, with an average of months that had spending`() {
        val entries = listOf(
            expense(1_000, d(2026, 10, 5)),
            expense(3_000, d(2026, 11, 5), CARD),
            cardBill(3_000, d(2026, 11, 20)),
            expense(500, d(2026, 12, 2), category = "home"),
        )
        val ui = TrendsUi.from(data(entries, AppMode.TRACKING, current = Cycle(d(2026, 12, 1), d(2026, 12, 31), Money.ZERO)), null)
        // Months before the first entry are left off.
        assertEquals(listOf("Oct", "Nov", "Dec"), ui.bars.map { it.label })
        assertEquals(2, ui.selected)
        assertEquals(rs(500), ui.spent)
        assertEquals(rs(2_000), ui.average) // Oct and Nov; the card bill isn't counted
        assertEquals("Nov", ui.previousLabel)
        assertEquals(CategoryChange("Home", rs(500), Money.ZERO, 1), ui.categories.single())
    }

    @Test
    fun `salary mode uses cycles, and a closed one shows what it saved`() {
        val nov = CycleResult(d(2026, 11, 1), d(2026, 11, 30), rs(50_000), rs(46_000), rs(4_000))
        val entries = listOf(expense(6_000, d(2026, 11, 3)), expense(1_000, d(2026, 12, 3)))
        val current = Cycle(d(2026, 12, 1), d(2026, 12, 31), rs(50_000))
        val ui = TrendsUi.from(data(entries, AppMode.SALARY, listOf(nov), current), selected = 0)
        assertEquals("cycle", ui.unit)
        assertEquals(listOf("Nov", "Dec"), ui.bars.map { it.label })
        assertEquals(rs(6_000), ui.spent)
        assertEquals(PeriodOutcome.Saved(rs(4_000)), ui.outcome)
        assertNull(ui.previousLabel)
    }

    @Test
    fun `short amounts fit under a bar`() {
        assertEquals("₹800", shortAmount(rs(800)))
        assertEquals("₹1.5k", shortAmount(rs(1_500)))
        assertEquals("₹12k", shortAmount(rs(12_400)))
        assertEquals("₹1.2L", shortAmount(rs(1_20_000)))
    }
}
