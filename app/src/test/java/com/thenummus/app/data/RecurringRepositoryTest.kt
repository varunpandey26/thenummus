package com.thenummus.app.data

import com.thenummus.app.data.json.JsonFileStore
import com.thenummus.app.domain.model.EntryType
import com.thenummus.app.domain.model.FixedDeduction
import com.thenummus.app.domain.model.Money
import com.thenummus.app.domain.model.RecurringItem
import com.thenummus.app.domain.model.RecurringKind
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneOffset

@OptIn(ExperimentalCoroutinesApi::class)
class RecurringRepositoryTest {

    @get:Rule val tmp = TemporaryFolder()

    private val dir by lazy { File(tmp.root, "data") }
    private val today = LocalDate.of(2026, 12, 10)
    private val clock = Clock.fixed(today.atStartOfDay(ZoneOffset.UTC).toInstant(), ZoneOffset.UTC)
    private var ids = 0

    private fun TestScope.repo() = FinanceRepository(JsonFileStore(dir), clock, UnconfinedTestDispatcher(testScheduler)) { "id-${++ids}" }
    private val FinanceRepository.data get() = (state.value as FinanceState.Ready).data
    private val FinanceRepository.upi get() = data.profile.paymentMethods.first { it.name == "UPI" }.id

    private fun d(month: Int, day: Int, year: Int = 2026) = LocalDate.of(year, month, day)

    private fun bike(method: String) = RecurringItem(
        id = "bike", kind = RecurringKind.INSURANCE, name = "Bike insurance", group = "Bike",
        amount = Money.rupees(1_800), everyMonths = 12, nextDate = d(12, 22), paymentMethodId = method,
        insurer = "Acko", coverStart = d(12, 23, 2025),
    )

    @Test
    fun `an item due this cycle counts as still due, and is saved and read back`() = runTest {
        val r = repo().also { it.load(); it.setUp(1, Money.rupees(50_000)) }
        r.saveRecurring(bike(r.upi))
        assertEquals(Money.rupees(1_800), r.data.summary().committed)

        val again = repo().also { it.load() }
        assertEquals(listOf(bike(r.upi)), again.data.profile.recurring)
    }

    @Test
    fun `marking done logs the expense and moves the item on`() = runTest {
        val r = repo().also { it.load(); it.setUp(1, Money.rupees(50_000)) }
        r.saveRecurring(bike(r.upi))
        r.markRecurringDone("bike", today, Money.rupees(2_100), d(12, 22, 2027), coverStart = d(12, 23))

        val entry = r.data.entries.single()
        assertEquals(EntryType.EXPENSE, entry.type)
        assertEquals(Money.rupees(2_100), entry.amount)
        assertEquals("Bike insurance", entry.note)
        val item = r.data.profile.recurring.single()
        assertEquals(d(12, 22, 2027), item.nextDate)
        assertEquals(entry.id, item.history.single().entryId)
        // Paid now, so nothing is still due for it this cycle.
        assertEquals(Money.ZERO, r.data.summary().committed)
    }

    @Test
    fun `done without an amount logs nothing`() = runTest {
        val r = repo().also { it.load(); it.setUpTracking() }
        val puc = RecurringItem("puc", RecurringKind.RENEWAL, "PUC", everyMonths = 6, nextDate = d(12, 15))
        r.saveRecurring(puc)
        r.markRecurringDone("puc", today, null, d(6, 10, 2027), note = "Done at the pump")
        assertTrue(r.data.entries.isEmpty())
        assertEquals("Done at the pump", r.data.profile.recurring.single().history.single().note)
    }

    @Test
    fun `switching a monthly payment between automatic and reminded keeps one copy`() = runTest {
        val r = repo().also { it.load(); it.setUp(1, Money.rupees(50_000)) }
        r.saveFixedDeduction(FixedDeduction("rent", "Rent", Money.rupees(8_000), 25, null, r.upi))
        r.saveRecurring(RecurringItem("rent", RecurringKind.PAYMENT, "Rent", amount = Money.rupees(8_000), everyMonths = 1, nextDate = d(12, 25)))
        assertTrue(r.data.profile.fixedDeductions.isEmpty())
        assertEquals(1, r.data.profile.recurring.size)

        r.saveFixedDeduction(FixedDeduction("rent", "Rent", Money.rupees(8_000), 25, null, r.upi))
        assertTrue(r.data.profile.recurring.isEmpty())
        assertEquals(1, r.data.profile.fixedDeductions.size)
    }
}
