package com.thenummus.app.data

import com.thenummus.app.data.json.FileNames
import com.thenummus.app.data.json.JsonFileStore
import com.thenummus.app.domain.model.Category
import com.thenummus.app.domain.model.Entry
import com.thenummus.app.domain.model.EntryType
import com.thenummus.app.domain.model.FixedDeduction
import com.thenummus.app.domain.model.ImportRecord
import com.thenummus.app.domain.model.PaymentMethod
import com.thenummus.app.domain.model.Money
import com.thenummus.app.domain.model.TransferKind
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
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
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

private class TestClock(var date: LocalDate) : Clock() {
    override fun getZone(): ZoneId = ZoneOffset.UTC
    override fun withZone(zone: ZoneId?) = this
    override fun instant(): Instant = date.atStartOfDay(ZoneOffset.UTC).toInstant()
}

@OptIn(ExperimentalCoroutinesApi::class)
class FinanceRepositoryTest {

    @get:Rule val tmp = TemporaryFolder()

    private val dir by lazy { File(tmp.root, "data") }
    private val clock = TestClock(LocalDate.of(2026, 12, 10))
    private var ids = 0

    private fun TestScope.repo() = FinanceRepository(
        store = JsonFileStore(dir),
        clock = clock,
        io = UnconfinedTestDispatcher(testScheduler),
        idGenerator = { "id-${++ids}" },
    )

    private val FinanceRepository.data get() = (state.value as FinanceState.Ready).data
    private val FinanceRepository.upi get() = data.profile.paymentMethods.first { it.name == "UPI" }.id
    private val FinanceRepository.card get() = data.profile.paymentMethods.first { it.isCreditCard }.id

    private suspend fun TestScope.readyRepo(salaryDay: Int = 1, salary: Long = 30_000): FinanceRepository {
        val r = repo()
        r.load()
        r.setUp(salaryDay, Money.rupees(salary))
        return r
    }

    private suspend fun TestScope.reloaded(): FinanceRepository = repo().also { it.load() }

    @Test
    fun `empty folder needs setup`() = runTest {
        val r = repo()
        r.load()
        assertEquals(FinanceState.NeedsSetup, r.state.value)
    }

    @Test
    fun `setup saves profile and starts the cycle at 100 percent`() = runTest {
        val r = readyRepo()
        assertEquals(listOf(FileNames.BALANCES, FileNames.PROFILE), JsonFileStore(dir).list())
        assertEquals(LocalDate.of(2026, 12, 1), r.data.currentCycle.start)
        assertEquals(1.0, r.data.summary().remainingFraction, 0.0)
        assertTrue(r.data.profile.categories.any { it.name == "Online food orders" })
        assertTrue(r.data.profile.paymentMethods.single { it.isCreditCard }.name == "Credit card")
    }

    @Test
    fun `data survives a restart`() = runTest {
        val r = readyRepo()
        r.addEntry(EntryType.EXPENSE, Money.rupees(500), LocalDate.of(2026, 12, 5), null, r.upi, "lunch")
        r.addEntry(EntryType.EXPENSE, Money.rupees(2_000), LocalDate.of(2026, 12, 6), null, r.card)

        val again = reloaded()
        assertEquals(r.data, again.data)
        assertEquals("lunch", again.data.entries.first().note)
    }

    @Test
    fun `entries are split into one file per year`() = runTest {
        clock.date = LocalDate.of(2027, 1, 5)
        val r = readyRepo(salaryDay = 25)
        r.addEntry(EntryType.EXPENSE, Money.rupees(100), LocalDate.of(2026, 12, 28), null, r.upi)
        r.addEntry(EntryType.EXPENSE, Money.rupees(200), LocalDate.of(2027, 1, 3), null, r.upi)
        assertTrue(JsonFileStore(dir).list().containsAll(listOf("ledger-2026.json", "ledger-2027.json")))
        assertEquals(2, reloaded().data.entries.size)
    }

    @Test
    fun `changing an entry's year moves it between files`() = runTest {
        clock.date = LocalDate.of(2027, 1, 5)
        val r = readyRepo(salaryDay = 25)
        val e = r.addEntry(EntryType.EXPENSE, Money.rupees(100), LocalDate.of(2026, 12, 28), null, r.upi)
        r.updateEntry(e.copy(date = LocalDate.of(2027, 1, 2)))
        val again = reloaded().data.entries
        assertEquals(1, again.size)
        assertEquals(LocalDate.of(2027, 1, 2), again.single().date)
    }

    @Test
    fun `entry can be deleted`() = runTest {
        val r = readyRepo()
        val e = r.addEntry(EntryType.EXPENSE, Money.rupees(100), LocalDate.of(2026, 12, 2), null, r.upi)
        r.deleteEntry(e.id)
        assertTrue(reloaded().data.entries.isEmpty())
    }

    @Test(expected = EntryNotEditableException::class)
    fun `future dates are refused`() = runTest {
        val r = readyRepo()
        r.addEntry(EntryType.EXPENSE, Money.rupees(100), LocalDate.of(2026, 12, 11), null, r.upi)
    }

    @Test(expected = EntryNotEditableException::class)
    fun `dates before the current cycle are refused`() = runTest {
        val r = readyRepo()
        r.addEntry(EntryType.EXPENSE, Money.rupees(100), LocalDate.of(2026, 11, 30), null, r.upi)
    }

    @Test
    fun `salary day closes the cycle into savings on next load`() = runTest {
        val r = readyRepo()
        r.addEntry(EntryType.EXPENSE, Money.rupees(10_000), LocalDate.of(2026, 12, 5), null, r.upi)
        r.addEntry(EntryType.EXPENSE, Money.rupees(5_000), LocalDate.of(2026, 12, 6), null, r.card)

        clock.date = LocalDate.of(2027, 1, 1)
        val again = reloaded().data
        assertEquals(LocalDate.of(2027, 1, 1), again.currentCycle.start)
        assertEquals(Money.rupees(20_000), again.balances.savings)
        assertEquals(1, again.cycleResults.size)
        assertEquals(again, reloaded().data)
    }

    @Test(expected = EntryNotEditableException::class)
    fun `entries in a closed cycle cannot be deleted`() = runTest {
        val r = readyRepo()
        val e = r.addEntry(EntryType.EXPENSE, Money.rupees(100), LocalDate.of(2026, 12, 2), null, r.upi)
        clock.date = LocalDate.of(2027, 1, 1)
        r.refresh()
        r.deleteEntry(e.id)
    }

    @Test
    fun `fixed deductions are applied and saved, once`() = runTest {
        val r = readyRepo()
        r.updateProfile {
            it.copy(fixedDeductions = listOf(FixedDeduction("rent", "Rent", Money.rupees(12_000), 15, null, r.upi)))
        }
        assertEquals(Money.rupees(12_000), r.data.summary().committed)

        clock.date = LocalDate.of(2026, 12, 15)
        r.refresh()
        r.refresh()
        val again = reloaded().data
        assertEquals(1, again.entries.count { it.fixedDeductionId == "rent" })
        assertEquals(Money.rupees(0), again.summary().committed)
        assertEquals(Money.rupees(18_000), again.summary().remaining)
    }

    @Test
    fun `salary change applies from the next cycle`() = runTest {
        val r = readyRepo(salary = 30_000)
        r.updateProfile { it.copy(salary = Money.rupees(40_000)) }
        assertEquals(Money.rupees(30_000), r.data.summary().pool)

        clock.date = LocalDate.of(2027, 1, 1)
        r.refresh()
        assertEquals(Money.rupees(40_000), r.data.summary().pool)
    }

    @Test
    fun `savings used for debt is recorded`() = runTest {
        val r = readyRepo(salary = 30_000)
        r.addEntry(EntryType.EXPENSE, Money.rupees(40_000), LocalDate.of(2026, 12, 2), null, r.upi)
        clock.date = LocalDate.of(2027, 1, 1)
        r.refresh() // Dec: 10k debt
        clock.date = LocalDate.of(2027, 2, 1)
        r.refresh() // Jan: 30k savings

        r.useSavingsForDebt(Money.rupees(10_000))
        val again = reloaded().data
        assertEquals(Money.rupees(20_000), again.balances.savings)
        assertEquals(Money.rupees(0), again.balances.debt)
        assertEquals(TransferKind.SAVINGS_TO_DEBT, again.transfers.single().kind)
    }

    @Test
    fun `each change reports only the files it wrote`() = runTest {
        val r = readyRepo()
        val seen = mutableListOf<Set<String>>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { r.written.collect { seen += it } }

        r.addEntry(EntryType.EXPENSE, Money.rupees(100), LocalDate.of(2026, 12, 2), null, r.upi)
        r.updateProfile { it.copy(salaryDay = 5) }
        r.refresh() // nothing changed

        assertEquals(listOf(setOf("ledger-2026.json"), setOf(FileNames.PROFILE)), seen)
    }

    @Test
    fun `a corrupt file reports failure instead of crashing`() = runTest {
        readyRepo()
        File(dir, FileNames.PROFILE).writeText("{not json")
        val r = repo()
        r.load()
        assertTrue(r.state.value is FinanceState.Failed)
    }

    @Test
    fun `a new deduction due later this cycle is applied on its day`() = runTest {
        val r = readyRepo()
        val skipped = r.saveFixedDeduction(FixedDeduction("rent", "Rent", Money.rupees(12_000), 15, null, r.upi))
        assertEquals(false, skipped)
        clock.date = LocalDate.of(2026, 12, 15)
        r.refresh()
        assertEquals(listOf("Rent"), r.data.entries.map { it.note })
    }

    @Test
    fun `a new deduction whose day has passed starts next cycle`() = runTest {
        val r = readyRepo()
        val skipped = r.saveFixedDeduction(FixedDeduction("sip", "SIP", Money.rupees(3_000), 5, null, r.upi))
        assertEquals(true, skipped)
        r.refresh()
        assertTrue(r.data.entries.isEmpty())
        assertEquals(Money.ZERO, r.data.summary().committed)

        clock.date = LocalDate.of(2027, 1, 5)
        r.refresh()
        assertEquals(listOf("SIP"), r.data.entries.map { it.note })
    }

    @Test
    fun `changing only the amount of a running deduction does not skip it`() = runTest {
        val r = readyRepo()
        val rent = FixedDeduction("rent", "Rent", Money.rupees(12_000), 15, null, r.upi)
        r.saveFixedDeduction(rent)
        clock.date = LocalDate.of(2026, 12, 20)
        val skipped = r.saveFixedDeduction(rent.copy(amount = Money.rupees(13_000)))
        assertEquals(false, skipped)
        r.refresh()
        assertEquals(listOf(Money.rupees(13_000)), r.data.entries.map { it.amount })
    }

    @Test
    fun `deleting a deduction keeps the entries it made`() = runTest {
        val r = readyRepo()
        r.saveFixedDeduction(FixedDeduction("rent", "Rent", Money.rupees(12_000), 15, null, r.upi))
        clock.date = LocalDate.of(2026, 12, 15)
        r.refresh()
        r.deleteFixedDeduction("rent")
        assertTrue(r.data.profile.fixedDeductions.isEmpty())
        assertEquals(1, r.data.entries.size)
        assertEquals(1, reloaded().data.entries.size)
    }

    @Test
    fun `an import saves its entries and new names, and undo takes them all back`() = runTest {
        val r = readyRepo()
        val gym = Category("gym", "Gym")
        val amex = PaymentMethod("amex", "Amex", isCreditCard = true)
        val entries = listOf(
            // An earlier month, before the app was used, and one in the current cycle.
            Entry("e1", EntryType.EXPENSE, Money.rupees(2_000), LocalDate.of(2026, 3, 4), "gym", "amex", importId = "imp"),
            Entry("e2", EntryType.EXPENSE, Money.rupees(300), LocalDate.of(2026, 12, 3), "gym", r.upi, importId = "imp"),
        )
        r.applyImport(ImportRecord("imp", clock.date, "money.xlsx", 0), listOf(gym), listOf(amex), entries)
        val saved = reloaded().data
        assertEquals(2, saved.entries.size)
        assertEquals(listOf("imp"), saved.profile.imports.map { it.id })
        assertEquals(2, saved.profile.imports.single().entryCount)
        assertEquals(listOf("gym"), saved.profile.imports.single().categoryIds)
        assertTrue(saved.profile.categories.any { it.id == "gym" })

        // An entry edited since still goes; a category something else now uses stays.
        r.updateEntry(r.data.entries.first { it.id == "e2" }.copy(note = "Protein"))
        r.addEntry(EntryType.EXPENSE, Money.rupees(50), LocalDate.of(2026, 12, 4), "gym", r.upi)
        r.undoImport("imp")
        val after = reloaded().data
        assertEquals(listOf(Money.rupees(50)), after.entries.map { it.amount })
        assertTrue(after.profile.categories.any { it.id == "gym" })
        assertTrue(after.profile.paymentMethods.none { it.id == "amex" })
        assertTrue(after.profile.imports.isEmpty())
    }

    @Test
    fun `an import can't put entries into a cycle the app closed, or in the future`() = runTest {
        val r = readyRepo()
        clock.date = LocalDate.of(2027, 1, 5)
        r.refresh()
        fun entry(date: LocalDate) = listOf(Entry("e", EntryType.EXPENSE, Money.rupees(1), date, importId = "imp"))
        val record = ImportRecord("imp", clock.date, "money.xlsx", 1)
        assertTrue(runCatching { r.applyImport(record, emptyList(), emptyList(), entry(LocalDate.of(2026, 12, 20))) }.exceptionOrNull() is EntryNotEditableException)
        assertTrue(runCatching { r.applyImport(record, emptyList(), emptyList(), entry(LocalDate.of(2027, 1, 6))) }.exceptionOrNull() is EntryNotEditableException)
        r.applyImport(record, emptyList(), emptyList(), entry(LocalDate.of(2026, 11, 20)))
        assertEquals(1, r.data.entries.count { it.importId == "imp" })
    }

    @Test
    fun `deleting a range removes those entries and saves the ledger`() = runTest {
        val r = readyRepo()
        r.addEntry(EntryType.EXPENSE, Money.rupees(500), LocalDate.of(2026, 12, 3), null, r.upi)
        r.addEntry(EntryType.EXPENSE, Money.rupees(700), LocalDate.of(2026, 12, 5), null, r.upi)
        r.addEntry(EntryType.EXPENSE, Money.rupees(900), LocalDate.of(2026, 12, 9), null, r.upi)

        assertEquals(2, r.deleteRange(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 5)))
        assertEquals(listOf(Money.rupees(900)), r.data.entries.map { it.amount })

        // Read back from disk.
        val again = repo()
        again.load()
        assertEquals(1, again.data.entries.size)
    }

    @Test
    fun `deleting everything goes back to setup and keeps other files`() = runTest {
        val r = readyRepo()
        r.addEntry(EntryType.EXPENSE, Money.rupees(500), LocalDate.of(2026, 12, 3), null, r.upi)
        File(dir, FileNames.SECRETS).writeText("{}")
        r.deleteEverything()
        assertEquals(FinanceState.NeedsSetup, r.state.value)
        assertEquals(listOf(FileNames.SECRETS), dir.list()!!.filter { it.endsWith(".json") })
        val again = repo()
        again.load()
        assertEquals(FinanceState.NeedsSetup, again.state.value)
    }
}
