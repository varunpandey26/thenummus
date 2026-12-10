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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Test

class TrendsUiTest {

    private val today = d(2026, 12, 11)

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
        val ui = TrendsUi.from(data(entries, AppMode.TRACKING, current = Cycle(d(2026, 12, 1), d(2026, 12, 31), Money.ZERO)), today = today)
        // Months before the first entry are left off.
        assertEquals(listOf("Oct", "Nov", "Dec"), ui.points.map { it.label })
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
        val ui = TrendsUi.from(data(entries, AppMode.SALARY, listOf(nov), current), TrendsView(selected = 0), today)
        assertEquals("cycle", ui.unit)
        assertEquals(listOf("Nov", "Dec"), ui.points.map { it.label })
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

    private val december = Cycle(d(2026, 12, 1), d(2026, 12, 31), rs(50_000))

    @Test
    fun `1M shows each day of the cycle, today chosen, days to come empty, and a pace against the salary`() {
        val entries = listOf(
            expense(1_000, d(2026, 12, 1)),
            expense(500, d(2026, 12, 3)),
            expense(300, d(2026, 12, 11), category = "home"),
            expense(9_000, d(2026, 11, 2)),
        )
        val ui = TrendsUi.from(data(entries, AppMode.SALARY, current = december), TrendsView(zoom = Zoom.DAYS), today)
        assertEquals(31, ui.points.size)
        assertEquals("day", ui.pointUnit)
        assertEquals(10, ui.selected) // the 11th
        assertEquals(rs(300), ui.spent)
        assertEquals("Thu, 10 Dec", ui.previousLabel)
        assertTrue(ui.points[11].isFuture)
        assertEquals(rs(1_800), ui.pace[10])
        assertNull(ui.pace[11])
        assertEquals(rs(150), ui.average) // ₹1,500 over the ten days before today
        assertEquals(rs(50_000), ui.budget)
        assertEquals(Money(rs(1_800).paise * 31 / 11), ui.projected)
        assertEquals(rs(9_000), ui.paceBefore!!.last()) // November, by day
        assertTrue(ui.canGoOlder)
        assertFalse(ui.canGoNewer)
    }

    @Test
    fun `hide fixed payments leaves out entries made from recurring payments, on 1M only`() {
        val rent = expense(20_000, d(2026, 12, 1)).copy(fixedDeductionId = "rent")
        val entries = listOf(rent, expense(400, d(2026, 12, 2)))
        val shown = TrendsUi.from(data(entries, AppMode.SALARY, current = december), TrendsView(zoom = Zoom.DAYS, hideFixed = true), today)
        assertEquals(Money.ZERO, shown.points[0].spent)
        assertEquals(rs(400), shown.points[1].spent)
        val cycles = TrendsUi.from(data(entries, AppMode.SALARY, current = december), TrendsView(zoom = Zoom.HALF, hideFixed = true), today)
        assertEquals(rs(20_400), cycles.points.last().spent)
    }

    @Test
    fun `3M shows weeks across three months, and going back moves the window`() {
        val entries = listOf(expense(700, d(2026, 10, 1)), expense(100, d(2026, 12, 11)))
        val data = data(entries, AppMode.TRACKING, current = december)
        val ui = TrendsUi.from(data, TrendsView(zoom = Zoom.WEEKS), today)
        assertEquals("week", ui.pointUnit)
        assertEquals("1 Oct", ui.points.first().label)
        assertEquals(rs(700), ui.points.first().spent)
        assertEquals(d(2026, 12, 31), ui.points.last().end)
        assertFalse(ui.canGoOlder) // nothing before October
        val day = TrendsUi.from(data, TrendsView(zoom = Zoom.DAYS, back = 2), today)
        assertEquals("1 Oct – 31 Oct", day.windowLabel)
        assertEquals(rs(700), day.points.first().spent)
    }

    @Test
    fun `zoom steps in and out a level at a time`() {
        assertEquals(Zoom.DAYS, Zoom.WEEKS.zoomIn())
        assertEquals(Zoom.DAYS, Zoom.DAYS.zoomIn())
        assertEquals(Zoom.ALL, Zoom.YEAR.zoomOut())
        assertEquals(Zoom.ALL, Zoom.ALL.zoomOut())
    }

    @Test
    fun `the scale rounds up to tidy steps`() {
        val s = niceScale(rs(11_177).paise)
        assertEquals(rs(5_000).paise, s.step)
        assertEquals(rs(15_000).paise, s.top)
        assertTrue(niceScale(0).top > 0)
    }
}
