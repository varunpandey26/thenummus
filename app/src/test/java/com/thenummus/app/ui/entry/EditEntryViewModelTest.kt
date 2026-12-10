package com.thenummus.app.ui.entry

import androidx.lifecycle.SavedStateHandle
import com.thenummus.app.data.FinanceRepository
import com.thenummus.app.data.FinanceState
import com.thenummus.app.data.json.JsonFileStore
import com.thenummus.app.domain.model.EntryType
import com.thenummus.app.domain.model.Money
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneOffset

@OptIn(ExperimentalCoroutinesApi::class)
class EditEntryViewModelTest {

    @get:Rule val tmp = TemporaryFolder()

    private val today = LocalDate.of(2026, 12, 7)
    private val clock = Clock.fixed(today.atStartOfDay(ZoneOffset.UTC).toInstant(), ZoneOffset.UTC)
    private val dispatcher = UnconfinedTestDispatcher()
    private var ids = 0

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    private suspend fun TestScope.repoWithOneSpend(): Pair<FinanceRepository, String> {
        val repo = FinanceRepository(JsonFileStore(tmp.root), clock, dispatcher, { "id-${++ids}" })
        repo.load()
        repo.setUp(1, Money.rupees(30_000))
        val data = (repo.state.value as FinanceState.Ready).data
        val upi = data.profile.paymentMethods.first { it.name == "UPI" }.id
        val food = data.profile.categories.first().id
        val e = repo.addEntry(EntryType.EXPENSE, Money(12_550), today, food, upi, "Lunch")
        return repo to e.id
    }

    /** No network: rates never arrive, so the form stays in the home currency. */
    private fun noRates() = com.thenummus.app.data.rates.RatesRepository(
        JsonFileStore(tmp.newFolder()), { throw java.io.IOException("offline") }, clock, dispatcher,
    )

    private fun atHome() = com.thenummus.app.data.location.WhereYouAre(
        object : com.thenummus.app.data.location.CountrySource {
            override fun fromNetwork() = "IN"
            override fun hasLocationPermission() = false
            override fun fromLocation(): String? = null
        },
        com.thenummus.app.data.device.DeviceSettings(JsonFileStore(tmp.newFolder())),
    )

    private val FinanceRepository.entries get() = (state.value as FinanceState.Ready).data.entries

    @Test
    fun `editing fills the form and saves over the same entry`() = runTest(dispatcher) {
        val (repo, id) = repoWithOneSpend()
        val vm = AddEntryViewModel(repo, clock, noRates(), atHome(), SavedStateHandle(mapOf(AddEntryViewModel.ENTRY_ID to id)))
        val ui = vm.ui.first { it != null }!!
        assertTrue(ui.isEditing)
        assertEquals("125.5", ui.form.amountText)
        assertEquals("Lunch", ui.form.note)

        vm.setAmount("200")
        vm.setNote("Team lunch")
        vm.save()
        vm.finished.first()

        val saved = repo.entries.single()
        assertEquals(id, saved.id)
        assertEquals(Money.rupees(200), saved.amount)
        assertEquals("Team lunch", saved.note)
    }

    @Test
    fun `delete removes the entry`() = runTest(dispatcher) {
        val (repo, id) = repoWithOneSpend()
        val vm = AddEntryViewModel(repo, clock, noRates(), atHome(), SavedStateHandle(mapOf(AddEntryViewModel.ENTRY_ID to id)))
        vm.delete()
        vm.finished.first()
        assertTrue(repo.entries.isEmpty())
    }

    @Test
    fun `without an id it adds a new entry`() = runTest(dispatcher) {
        val (repo, _) = repoWithOneSpend()
        val vm = AddEntryViewModel(repo, clock, noRates(), atHome(), SavedStateHandle())
        val ui = vm.ui.first { it != null }!!
        assertEquals(false, ui.isEditing)
        vm.setAmount("50")
        vm.setCategory(ui.categories.first().category.id)
        vm.save()
        vm.finished.first()
        assertEquals(2, repo.entries.size)
    }
}
