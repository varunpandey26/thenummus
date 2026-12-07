package com.thenummus.app.data

import com.thenummus.app.data.json.JsonFileStore
import com.thenummus.app.domain.Period
import com.thenummus.app.domain.model.AppMode
import com.thenummus.app.domain.model.EntryType
import com.thenummus.app.domain.model.FixedDeduction
import com.thenummus.app.domain.model.Money
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

private class MovableClock(var date: LocalDate) : Clock() {
    override fun getZone(): ZoneId = ZoneOffset.UTC
    override fun withZone(zone: ZoneId?) = this
    override fun instant(): Instant = date.atStartOfDay(ZoneOffset.UTC).toInstant()
}

@OptIn(ExperimentalCoroutinesApi::class)
class TrackingModeTest {

    @get:Rule val tmp = TemporaryFolder()

    private val dir by lazy { File(tmp.root, "data") }
    private val clock = MovableClock(LocalDate.of(2026, 12, 10))
    private var ids = 0

    private fun TestScope.repo() = FinanceRepository(JsonFileStore(dir), clock, UnconfinedTestDispatcher(testScheduler)) { "id-${++ids}" }

    private val FinanceRepository.data get() = (state.value as FinanceState.Ready).data
    private val FinanceRepository.upi get() = data.profile.paymentMethods.first { it.name == "UPI" }.id
    private val FinanceRepository.card get() = data.profile.paymentMethods.first { it.isCreditCard }.id

    private suspend fun TestScope.tracking() = repo().also { it.load(); it.setUpTracking() }
    private suspend fun TestScope.salary(day: Int = 25) = repo().also { it.load(); it.setUp(day, Money.rupees(50_000)) }
    private suspend fun TestScope.reloaded() = repo().also { it.load() }

    private fun d(month: Int, day: Int, year: Int = 2026) = LocalDate.of(year, month, day)

    @Test
    fun `tracking setup starts on the calendar month with no salary`() = runTest {
        val r = tracking()
        assertEquals(AppMode.TRACKING, r.data.profile.mode)
        assertEquals(d(12, 1), r.data.currentCycle.start)
        assertEquals(d(12, 31), r.data.currentCycle.end)
        assertNull(r.data.profile.monthlyLimit)
        assertEquals(r.data, reloaded().data)
    }

    @Test
    fun `spending counts card swipes and refunds but not card bills`() = runTest {
        val r = tracking()
        r.addEntry(EntryType.EXPENSE, Money.rupees(1_000), d(12, 2), null, r.upi)
        r.addEntry(EntryType.EXPENSE, Money.rupees(3_000), d(12, 3), null, r.card)
        r.addEntry(EntryType.REFUND, Money.rupees(500), d(12, 4), null, r.card)
        r.addEntry(EntryType.CARD_BILL_PAYMENT, Money.rupees(9_000), d(12, 5), null, r.upi)
        r.addEntry(EntryType.INCOME, Money.rupees(2_000), d(12, 6), null, r.upi)
        val s = r.data.trackingSummary()
        assertEquals(Money.rupees(3_500), s.spent)
        assertEquals(Money.rupees(2_500), s.totals.cardSpent)
        assertEquals(Money.rupees(2_000), s.totals.moneyIn)
        assertNull(s.leftFraction)
    }

    @Test
    fun `limit drives the fraction, and income doesn't raise it`() = runTest {
        val r = tracking()
        r.setMonthlyLimit(Money.rupees(10_000))
        r.addEntry(EntryType.EXPENSE, Money.rupees(2_500), d(12, 2), null, r.upi)
        r.addEntry(EntryType.INCOME, Money.rupees(5_000), d(12, 3), null, r.upi)
        assertEquals(0.75, r.data.trackingSummary().leftFraction!!, 1e-9)
        r.addEntry(EntryType.EXPENSE, Money.rupees(9_000), d(12, 4), null, r.upi)
        val s = r.data.trackingSummary()
        assertTrue(s.isOverLimit)
        assertEquals(Money.rupees(1_500), s.overBy)
        r.setMonthlyLimit(null)
        assertNull(reloaded().data.profile.monthlyLimit)
    }

    @Test
    fun `months roll over without touching savings or debt, and old months stay editable`() = runTest {
        val r = tracking()
        r.setMonthlyLimit(Money.rupees(1_000))
        val e = r.addEntry(EntryType.EXPENSE, Money.rupees(5_000), d(12, 2), null, r.upi)
        clock.date = d(2, 3, 2027)
        val again = reloaded()
        assertEquals(d(2, 1, 2027), again.data.currentCycle.start)
        assertTrue(again.data.cycleResults.isEmpty())
        assertEquals(Money.ZERO, again.data.balances.debt)
        again.updateEntry(e.copy(amount = Money.rupees(4_000)))
        again.deleteEntry(e.id)
        assertTrue(again.data.entries.isEmpty())
    }

    @Test
    fun `fixed deductions are added each month`() = runTest {
        val r = tracking()
        r.updateProfile { it.copy(fixedDeductions = listOf(FixedDeduction("rent", "Rent", Money.rupees(8_000), 5, null, r.upi))) }
        r.refresh()
        assertEquals(1, r.data.entries.size)
        clock.date = d(1, 6, 2027)
        r.refresh()
        assertEquals(listOf(d(12, 5), d(1, 5, 2027)), r.data.entries.map { it.date })
        assertEquals(Money.rupees(8_000), r.data.trackingSummary().spent)
    }

    @Test
    fun `switching to tracking keeps savings, and back again keeps them too`() = runTest {
        val r = salary(day = 1)
        r.addEntry(EntryType.EXPENSE, Money.rupees(10_000), d(12, 2), null, r.upi)
        clock.date = d(1, 10, 2027)
        r.refresh()
        assertEquals(Money.rupees(40_000), r.data.balances.savings)

        r.switchToTracking()
        assertTrue(r.data.isTracking)
        assertEquals(d(1, 1, 2027), r.data.currentCycle.start)
        assertEquals(Money.rupees(40_000), r.data.balances.savings)

        clock.date = d(3, 10, 2027)
        r.refresh()
        assertEquals(1, r.data.cycleResults.size)

        r.switchToSalary(1, Money.rupees(60_000))
        val back = reloaded().data
        assertFalse(back.isTracking)
        assertEquals(d(3, 1, 2027), back.currentCycle.start)
        assertEquals(Money.rupees(60_000), back.currentCycle.salary)
        assertEquals(Money.rupees(40_000), back.balances.savings)
    }

    @Test
    fun `switching to salary never starts inside a closed cycle`() = runTest {
        val r = salary(day = 25)
        clock.date = d(12, 27)
        r.refresh()
        // Closed 25 Nov – 24 Dec; current from 25 Dec.
        r.switchToTracking()
        r.switchToSalary(28, Money.rupees(50_000))
        // The 28th's cycle would start 28 Nov; it's cut to start after the closed one, and ends as usual.
        assertEquals(d(12, 25), r.data.currentCycle.start)
        assertEquals(d(12, 27), r.data.currentCycle.end)
    }

    @Test
    fun `a deduction isn't taken twice when switching`() = runTest {
        val r = salary(day = 25)
        r.updateProfile { it.copy(fixedDeductions = listOf(FixedDeduction("gym", "Gym", Money.rupees(1_000), 3, null, r.upi))) }
        r.refresh()
        assertEquals(1, r.data.entries.size) // 3 Dec, in the 25 Nov – 24 Dec cycle
        r.switchToTracking()
        assertEquals(1, r.data.entries.size)
        r.switchToSalary(25, Money.rupees(50_000))
        assertEquals(1, r.data.entries.size)
    }

    @Test
    fun `import in tracking mode accepts any past month`() = runTest {
        val r = salary(day = 1)
        clock.date = d(2, 10, 2027)
        r.refresh()
        r.switchToTracking()
        // December was a closed salary cycle, but tracking mode closes nothing.
        r.addEntry(EntryType.EXPENSE, Money.rupees(100), d(12, 15), null, r.upi)
        assertEquals(1, r.data.entries.size)
    }

    @Test
    fun `history periods are months in tracking mode`() = runTest {
        val r = tracking()
        clock.date = d(2, 10, 2027)
        r.refresh()
        r.addEntry(EntryType.EXPENSE, Money.rupees(100), d(12, 15), null, r.upi)
        val periods = r.data.periods()
        assertEquals(listOf(d(2, 1, 2027), d(12, 1)), periods.map { it.start })
        assertEquals(listOf(Period.Kind.CURRENT, Period.Kind.MONTH), periods.map { it.kind })
    }

    @Test
    fun `tracked months show as earlier spans after switching to salary`() = runTest {
        val r = tracking()
        r.addEntry(EntryType.EXPENSE, Money.rupees(100), d(12, 3), null, r.upi)
        clock.date = d(1, 20, 2027)
        r.refresh()
        r.switchToSalary(15, Money.rupees(50_000))
        val periods = r.data.periods()
        assertEquals(Period.Kind.CURRENT, periods.first().kind)
        assertEquals(d(1, 15, 2027), periods.first().start)
        val earlier = periods.drop(1).single()
        assertEquals(Period.Kind.EARLIER, earlier.kind)
        assertEquals(d(11, 15), earlier.start)
        assertEquals(d(12, 14), earlier.end)
    }
}
