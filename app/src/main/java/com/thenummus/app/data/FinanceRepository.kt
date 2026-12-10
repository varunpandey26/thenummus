package com.thenummus.app.data

import com.thenummus.app.data.json.BalancesFile
import com.thenummus.app.data.json.FileNames
import com.thenummus.app.data.json.JsonFileStore
import com.thenummus.app.data.json.LedgerFile
import com.thenummus.app.data.json.ProfileFile
import com.thenummus.app.data.json.balances
import com.thenummus.app.data.json.toDomain
import com.thenummus.app.data.json.toJson
import com.thenummus.app.domain.Balances
import com.thenummus.app.domain.Cycle
import com.thenummus.app.domain.CycleCalculator
import com.thenummus.app.domain.CycleResult
import com.thenummus.app.domain.CycleRollover
import com.thenummus.app.domain.FixedDeductionSchedule
import com.thenummus.app.domain.Period
import com.thenummus.app.domain.Periods
import com.thenummus.app.domain.RangeDeletion
import com.thenummus.app.domain.ProfileDefaults
import com.thenummus.app.domain.HomeCurrency
import com.thenummus.app.domain.RecurringSchedule
import com.thenummus.app.domain.model.RecurringItem
import com.thenummus.app.domain.TrackingCalculator
import com.thenummus.app.domain.TrackingSummary
import com.thenummus.app.domain.model.AppMode
import com.thenummus.app.domain.CycleSummary
import com.thenummus.app.domain.model.BalanceTransfer
import com.thenummus.app.domain.model.Category
import com.thenummus.app.domain.model.Entry
import com.thenummus.app.domain.model.ForeignAmount
import com.thenummus.app.domain.model.FixedDeduction
import com.thenummus.app.domain.model.ImportRecord
import com.thenummus.app.domain.model.EntryType
import com.thenummus.app.domain.model.Money
import com.thenummus.app.domain.model.PaymentMethod
import com.thenummus.app.domain.model.Profile
import com.thenummus.app.domain.model.TransferKind
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.Clock
import java.time.LocalDate

/** Everything the app knows, held in memory. */
data class FinanceData(
    val profile: Profile,
    val entries: List<Entry>,
    val currentCycle: Cycle,
    val balances: Balances,
    val cycleResults: List<CycleResult>,
    val transfers: List<BalanceTransfer>,
) {
    val isTracking: Boolean get() = profile.isTracking

    /** The current cycle. Still due counts fixed deductions and recurring items due in it. */
    fun summary(): CycleSummary {
        val s = CycleCalculator.summarize(currentCycle, entries, profile.paymentMethodsById, profile.fixedDeductions)
        val recurring = RecurringSchedule.committed(profile.recurring, currentCycle.end, profile.paymentMethodsById, includeCards = false)
        return s.copy(committed = s.committed + recurring)
    }

    /** Tracking mode's view of the current month. */
    fun trackingSummary(): TrackingSummary {
        val s = TrackingCalculator.summarize(currentCycle, entries, profile.paymentMethodsById, profile.fixedDeductions, profile.monthlyLimit)
        val recurring = RecurringSchedule.committed(profile.recurring, currentCycle.end, profile.paymentMethodsById, includeCards = true)
        return s.copy(committed = s.committed + recurring)
    }

    /** Cycles (salary mode) or months (tracking mode) to show in History, newest first. */
    fun periods(): List<Period> =
        if (isTracking) Periods.months(currentCycle, entries)
        else Periods.salary(currentCycle, cycleResults, entries, profile.salaryDay)
}

sealed interface FinanceState {
    data object Loading : FinanceState
    /** No profile yet: show onboarding. */
    data object NeedsSetup : FinanceState
    data class Ready(val data: FinanceData) : FinanceState
    data class Failed(val error: Throwable) : FinanceState
}

/** Entries can only be added, changed or removed within the current cycle, up to today. */
class EntryNotEditableException(message: String) : IllegalArgumentException(message)

/**
 * The single source of truth for the user's data. Loads the JSON files into memory, applies
 * every change to memory and disk together, and reports which files were written so they can be
 * synced to Drive.
 */
class FinanceRepository(
    private val store: JsonFileStore,
    private val clock: Clock,
    private val io: CoroutineDispatcher,
    private val idGenerator: () -> String,
) {
    private val mutex = Mutex()

    private val _state = MutableStateFlow<FinanceState>(FinanceState.Loading)
    val state: StateFlow<FinanceState> = _state.asStateFlow()

    private val _written = MutableSharedFlow<Set<String>>(extraBufferCapacity = 64)
    /** Names of files written by each change, for the sync layer. */
    val written: SharedFlow<Set<String>> = _written.asSharedFlow()

    fun newId(): String = idGenerator()

    private fun today(): LocalDate = LocalDate.now(clock)

    // Loading and setup

    /** Reads all files, then brings cycles and fixed deductions up to today. */
    suspend fun load() = mutex.withLock {
        withContext(io) {
            _state.value = try {
                val data = readAll()
                if (data == null) {
                    FinanceState.NeedsSetup
                } else {
                    val rolled = rolledOver(data)
                    persist(data, rolled)
                    if (FileNames.BALANCES !in store.list()) {
                        writeBalances(rolled)
                        _written.tryEmit(setOf(FileNames.BALANCES))
                    }
                    ready(rolled)
                }
            } catch (e: Exception) {
                FinanceState.Failed(e)
            }
        }
    }

    /** Loads unless already loaded (or set up). Safe to call from the UI and from background work. */
    suspend fun loadIfNeeded() {
        val s = _state.value
        if (s is FinanceState.Loading || s is FinanceState.Failed) load()
    }

    /** First run in salary mode: saves the salary details with the default categories and payment methods. */
    suspend fun setUp(salaryDay: Int, salary: Money, currency: String = "INR") = setUp(AppMode.SALARY, salaryDay, salary, currency)

    /** First run in tracking mode: no salary, months instead of cycles. */
    suspend fun setUpTracking(currency: String = "INR") = setUp(AppMode.TRACKING, 1, Money.ZERO, currency)

    private suspend fun setUp(mode: AppMode, salaryDay: Int, salary: Money, currency: String) = mutex.withLock {
        withContext(io) {
            check(_state.value == FinanceState.NeedsSetup) { "Already set up" }
            val profile = Profile(salaryDay, salary, defaultCategories(), defaultPaymentMethods(), emptyList(),
                mode = mode, defaultsVersion = ProfileDefaults.VERSION, currency = currency)
            val data = FinanceData(
                profile = profile,
                entries = emptyList(),
                currentCycle = if (mode == AppMode.TRACKING) TrackingCalculator.monthOf(today())
                else Cycle.containing(today(), salaryDay, salary),
                balances = Balances(),
                cycleResults = emptyList(),
                transfers = emptyList(),
            )
            writeProfile(data)
            writeBalances(data)
            _written.tryEmit(setOf(FileNames.PROFILE, FileNames.BALANCES))
            _state.value = ready(data)
        }
    }

    /** Every Ready state goes through here, so amounts everywhere are written in the home currency. */
    private fun ready(data: FinanceData): FinanceState.Ready {
        HomeCurrency.set(data.profile.currency)
        return FinanceState.Ready(data)
    }

    /** Closes ended cycles and applies due fixed deductions. Call on app open and from daily work. */
    suspend fun refresh() = mutate { rolledOver(it) to Unit }

    // Entries

    suspend fun addEntry(
        type: EntryType,
        amount: Money,
        date: LocalDate,
        categoryId: String?,
        paymentMethodId: String?,
        note: String = "",
        foreign: ForeignAmount? = null,
    ): Entry = mutate { data ->
        requireEditableDate(data, date)
        val entry = Entry(newId(), type, amount, date, categoryId, paymentMethodId, note.trim(), foreign = foreign)
        data.copy(entries = data.entries + entry) to entry
    }

    suspend fun updateEntry(entry: Entry) = mutate { data ->
        val old = data.entries.firstOrNull { it.id == entry.id }
            ?: throw NoSuchElementException("No entry ${entry.id}")
        requireEditableDate(data, old.date)
        requireEditableDate(data, entry.date)
        data.copy(entries = data.entries.map { if (it.id == entry.id) entry else it }) to Unit
    }

    suspend fun deleteEntry(id: String) = mutate { data ->
        val old = data.entries.firstOrNull { it.id == id } ?: throw NoSuchElementException("No entry $id")
        requireEditableDate(data, old.date)
        data.copy(entries = data.entries.filterNot { it.id == id }) to Unit
    }

    private fun requireEditableDate(data: FinanceData, date: LocalDate) {
        // Tracking mode closes nothing, so any past month can be changed.
        if (!data.isTracking && date.isBefore(data.currentCycle.start)) {
            throw EntryNotEditableException("Entries before ${data.currentCycle.start} belong to a closed cycle")
        }
        if (date.isAfter(today())) throw EntryNotEditableException("Entries cannot be dated in the future")
    }

    // Profile

    /**
     * Changes salary, categories, payment methods or fixed deductions. Salary changes take effect
     * from the next cycle. Remove categories and payment methods by archiving them.
     */
    /** Moves every amount to a new home currency at [rate] (new units per 1 old), IDEA 4.11. */
    suspend fun changeCurrency(code: String, rate: Double) = mutate { data -> data.convertedTo(code, rate) to Unit }

    suspend fun updateProfile(transform: (Profile) -> Profile) = mutate { data ->
        data.copy(profile = transform(data.profile)) to Unit
    }

    // Mode

    /**
     * Switches to just tracking spending. The salary cycle in progress isn't closed: it's replaced
     * by the calendar month. Savings, Debt and past cycles are kept as they are, only hidden.
     */
    suspend fun switchToTracking() = mutate { data ->
        if (data.isTracking) return@mutate data to Unit
        val month = TrackingCalculator.monthOf(today())
        val next = data.copy(
            profile = data.profile.copy(mode = AppMode.TRACKING),
            currentCycle = month.copy(appliedDeductionIds = carriedDeductions(data, month)),
        )
        rolledOver(next) to Unit
    }

    /**
     * Switches to salary budgeting. The first cycle starts on the latest salary day, but never
     * inside a cycle the app already closed. Entries before it stay for looking back in History.
     */
    suspend fun switchToSalary(salaryDay: Int, salary: Money) = mutate { data ->
        if (!data.isTracking) return@mutate data to Unit
        val cycle = Cycle.containingAfter(today(), salaryDay, salary, data.cycleResults.maxOfOrNull { it.end })
        val next = data.copy(
            profile = data.profile.copy(mode = AppMode.SALARY, salaryDay = salaryDay, salary = salary),
            currentCycle = cycle.copy(appliedDeductionIds = carriedDeductions(data, cycle)),
        )
        rolledOver(next) to Unit
    }

    /** Tracking mode's monthly limit; null removes it. Applies to the current month straight away. */
    suspend fun setMonthlyLimit(limit: Money?) = mutate { data ->
        data.copy(profile = data.profile.copy(monthlyLimit = limit?.takeIf { it.isPositive })) to Unit
    }

    /**
     * Deductions the old cycle already dealt with on a date inside [next], so the switch doesn't take
     * them again. Ones with an entry are caught anyway; this also keeps the ones skipped on purpose.
     */
    private fun carriedDeductions(data: FinanceData, next: Cycle): Set<String> {
        val old = data.currentCycle
        return data.profile.fixedDeductions
            .filter { it.id in old.appliedDeductionIds && FixedDeductionSchedule.dueDate(it, old) in next }
            .mapTo(HashSet()) { it.id }
    }

    // Fixed deductions

    /**
     * Adds or replaces a fixed deduction. If it would now be due on a day this cycle has already
     * passed, and it wasn't running before (new, resumed, or moved to another day), it starts from
     * the next cycle: the user has likely paid it by hand already. Returns true when that happened.
     */
    suspend fun saveFixedDeduction(deduction: FixedDeduction): Boolean = mutate { data ->
        val list = data.profile.fixedDeductions
        val old = list.firstOrNull { it.id == deduction.id }
        val cycle = data.currentCycle
        val wasRunning = old != null && old.active && old.dayOfMonth == deduction.dayOfMonth
        val skip = deduction.active && !wasRunning && deduction.id !in cycle.appliedDeductionIds &&
            !FixedDeductionSchedule.dueDate(deduction, cycle).isAfter(today())
        val next = data.copy(
            profile = data.profile.copy(
                fixedDeductions = if (old == null) list + deduction else list.map { if (it.id == deduction.id) deduction else it },
                // A recurring payment switched to "take it automatically" becomes this deduction.
                recurring = data.profile.recurring.filterNot { it.id == deduction.id },
            ),
            currentCycle = if (skip) cycle.copy(appliedDeductionIds = cycle.appliedDeductionIds + deduction.id) else cycle,
        )
        next to skip
    }

    /** Removes a fixed deduction. Entries it already made stay, labelled with its name. */
    suspend fun deleteFixedDeduction(id: String) = mutate { data ->
        data.copy(profile = data.profile.copy(fixedDeductions = data.profile.fixedDeductions.filterNot { it.id == id })) to Unit
    }

    // Recurring items

    /** Adds or replaces a recurring item. A fixed deduction with the same id (switched off "automatic") is removed. */
    suspend fun saveRecurring(item: RecurringItem) = mutate { data ->
        val list = data.profile.recurring
        data.copy(
            profile = data.profile.copy(
                recurring = if (list.any { it.id == item.id }) list.map { if (it.id == item.id) item else it } else list + item,
                fixedDeductions = data.profile.fixedDeductions.filterNot { it.id == item.id },
            ),
        ) to Unit
    }

    /** Removes a recurring item. Expenses it logged stay. */
    suspend fun deleteRecurring(id: String) = mutate { data ->
        data.copy(profile = data.profile.copy(recurring = data.profile.recurring.filterNot { it.id == id })) to Unit
    }

    /**
     * Marks a recurring item done on [doneOn]: logs [amount] (when given) as an expense with the item's
     * category and payment method, moves it on to [next], and adds it to the item's history.
     */
    suspend fun markRecurringDone(
        id: String,
        doneOn: LocalDate,
        amount: Money?,
        next: LocalDate,
        note: String = "",
        coverStart: LocalDate? = null,
    ) = mutate { data ->
        val item = data.profile.recurring.firstOrNull { it.id == id } ?: throw NoSuchElementException("No recurring item $id")
        val entry = amount?.takeIf { it.isPositive }?.let {
            requireEditableDate(data, doneOn)
            Entry(newId(), EntryType.EXPENSE, it, doneOn, item.categoryId, item.paymentMethodId, item.name)
        }
        if (entry == null && doneOn.isAfter(today())) throw EntryNotEditableException("It can't be done in the future")
        val updated = RecurringSchedule.markDone(item, doneOn, amount, next, note, coverStart, entry?.id)
        data.copy(
            profile = data.profile.copy(recurring = data.profile.recurring.map { if (it.id == id) updated else it }),
            entries = if (entry != null) data.entries + entry else data.entries,
        ) to Unit
    }

    /** Skips a recurring item this time: it moves on one step and nothing is logged. */
    suspend fun skipRecurring(id: String) = mutate { data ->
        data.copy(
            profile = data.profile.copy(
                recurring = data.profile.recurring.map { if (it.id == id) RecurringSchedule.skip(it, today()) else it },
            ),
        ) to Unit
    }

    // Spreadsheet import

    /**
     * Saves a reviewed import in one go: its new categories and payment methods, its entries, and
     * a record so it can be undone. Entries may be dated before the current cycle (earlier months
     * shown in History only), but not in a cycle the app closed itself, and not in the future.
     */
    suspend fun applyImport(record: ImportRecord, categories: List<Category>, methods: List<PaymentMethod>, entries: List<Entry>) =
        mutate { data ->
            val appStart = (data.cycleResults.map { it.start } + data.currentCycle.start).min()
            entries.forEach { e ->
                require(e.importId == record.id) { "Entry ${e.id} isn't part of import ${record.id}" }
                if (e.date.isAfter(today())) throw EntryNotEditableException("Entries cannot be dated in the future")
                if (!data.isTracking && !e.date.isBefore(appStart) && e.date.isBefore(data.currentCycle.start)) {
                    throw EntryNotEditableException("Entries on ${e.date} belong to a closed cycle")
                }
            }
            data.copy(
                profile = data.profile.copy(
                    categories = data.profile.categories + categories,
                    paymentMethods = data.profile.paymentMethods + methods,
                    imports = data.profile.imports + record.copy(
                        entryCount = entries.size,
                        categoryIds = categories.map { it.id },
                        paymentMethodIds = methods.map { it.id },
                    ),
                ),
                entries = data.entries + entries,
            ) to Unit
        }

    /**
     * Removes everything an import added: its entries (even ones edited since), and the categories
     * and payment methods it created unless something else now uses them.
     */
    suspend fun undoImport(id: String) = mutate { data ->
        val record = data.profile.imports.firstOrNull { it.id == id } ?: throw NoSuchElementException("No import $id")
        val entries = data.entries.filterNot { it.importId == id }
        val deductions = data.profile.fixedDeductions
        val recurring = data.profile.recurring
        val usedCategories = entries.mapNotNull { it.categoryId }.toSet() + deductions.mapNotNull { it.categoryId } +
            recurring.mapNotNull { it.categoryId }
        val usedMethods = entries.mapNotNull { it.paymentMethodId }.toSet() + deductions.mapNotNull { it.paymentMethodId } +
            recurring.mapNotNull { it.paymentMethodId }
        data.copy(
            entries = entries,
            profile = data.profile.copy(
                categories = data.profile.categories.filterNot { it.id in record.categoryIds && it.id !in usedCategories },
                paymentMethods = data.profile.paymentMethods.filterNot { it.id in record.paymentMethodIds && it.id !in usedMethods },
                imports = data.profile.imports.filterNot { it.id == id },
            ),
        ) to Unit
    }

    // Deleting data

    /**
     * Removes every entry from [start] to [end] (both included). Closed cycles in the range and
     * Savings and Debt are worked out again as if those entries never existed. Returns how many went.
     */
    suspend fun deleteRange(start: LocalDate, end: LocalDate): Int = mutate { data ->
        require(!end.isBefore(start)) { "The end date is before the start date" }
        val r = RangeDeletion.apply(
            entries = data.entries,
            cycleResults = data.cycleResults,
            transfers = data.transfers,
            balances = data.balances,
            start = start,
            end = end,
            paymentMethods = data.profile.paymentMethodsById,
            fixedDeductions = data.profile.fixedDeductions,
        )
        data.copy(entries = r.entries, cycleResults = r.cycleResults, balances = r.balances, transfers = r.transfers) to r.removed
    }

    /**
     * Deletes the user's data from this phone: profile, entries, balances. The Gemini key
     * (secrets.json) and this phone's own settings stay. The app goes back to onboarding.
     */
    suspend fun deleteEverything() = mutex.withLock {
        withContext(io) {
            for (name in store.list()) {
                if (name == FileNames.PROFILE || name == FileNames.BALANCES || FileNames.ledgerYear(name) != null) store.delete(name)
            }
            _state.value = FinanceState.NeedsSetup
        }
    }

    // Savings & Debt

    suspend fun useSavingsForDebt(amount: Money) = transfer(TransferKind.SAVINGS_TO_DEBT, amount) {
        it.useSavingsForDebt(amount)
    }

    suspend fun repayDebt(amount: Money) = transfer(TransferKind.DEBT_REPAID, amount) { it.repayDebt(amount) }

    private suspend fun transfer(kind: TransferKind, amount: Money, op: (Balances) -> Balances) = mutate { data ->
        data.copy(
            balances = op(data.balances),
            transfers = data.transfers + BalanceTransfer(newId(), today(), kind, amount),
        ) to Unit
    }

    // Internals

    private suspend fun <T> mutate(block: (FinanceData) -> Pair<FinanceData, T>): T = mutex.withLock {
        withContext(io) {
            val current = (_state.value as? FinanceState.Ready)?.data ?: error("Data is not loaded")
            val (next, result) = block(current)
            persist(current, next)
            _state.value = ready(next)
            result
        }
    }

    private fun rolledOver(data: FinanceData): FinanceData {
        val r = CycleRollover.advance(
            current = data.currentCycle,
            today = today(),
            salaryDay = data.profile.salaryDay,
            salary = data.profile.salary,
            entries = data.entries,
            paymentMethods = data.profile.paymentMethodsById,
            fixedDeductions = data.profile.fixedDeductions,
            balances = data.balances,
            newId = ::newId,
            tracking = data.isTracking,
        )
        return data.copy(
            profile = ProfileDefaults.upgrade(data.profile, ::newId),
            entries = data.entries + r.newEntries,
            currentCycle = r.current,
            balances = r.balances,
            cycleResults = data.cycleResults + r.closed,
        )
    }

    /**
     * Writes only the files whose content changed. Ledger files go first, so if the app dies
     * halfway, fixed deductions already written are recognised and not added twice.
     */
    private fun persist(old: FinanceData, new: FinanceData) {
        val written = linkedSetOf<String>()

        val oldByYear = old.entries.groupBy { it.date.year }
        val newByYear = new.entries.groupBy { it.date.year }
        for (year in (oldByYear.keys + newByYear.keys).sorted()) {
            val entries = newByYear[year].orEmpty()
            if (oldByYear[year].orEmpty() != entries) {
                store.write(
                    FileNames.ledger(year),
                    LedgerFile.serializer(),
                    LedgerFile(updatedAt = clock.millis(), year = year, entries = entries.map { it.toJson() }),
                )
                written += FileNames.ledger(year)
            }
        }
        if (old.currentCycle != new.currentCycle || old.balances != new.balances ||
            old.cycleResults != new.cycleResults || old.transfers != new.transfers
        ) {
            writeBalances(new)
            written += FileNames.BALANCES
        }
        if (old.profile != new.profile) {
            writeProfile(new)
            written += FileNames.PROFILE
        }
        if (written.isNotEmpty()) _written.tryEmit(written)
    }

    private fun writeProfile(data: FinanceData) =
        store.write(FileNames.PROFILE, ProfileFile.serializer(), data.profile.toJson(clock.millis()))

    private fun writeBalances(data: FinanceData) = store.write(
        FileNames.BALANCES,
        BalancesFile.serializer(),
        BalancesFile(
            updatedAt = clock.millis(),
            savingsPaise = data.balances.savings.paise,
            debtPaise = data.balances.debt.paise,
            currentCycle = data.currentCycle.toJson(),
            cycleResults = data.cycleResults.map { it.toJson() },
            transfers = data.transfers.map { it.toJson() },
        ),
    )

    private fun readAll(): FinanceData? {
        val profile = store.read(FileNames.PROFILE, ProfileFile.serializer())?.toDomain() ?: return null
        val entries = store.list()
            .filter { FileNames.ledgerYear(it) != null }
            .flatMap { name -> store.read(name, LedgerFile.serializer())?.entries.orEmpty() }
            .map { it.toDomain() }
        val balancesFile = store.read(FileNames.BALANCES, BalancesFile.serializer())
        return FinanceData(
            profile = profile,
            entries = entries,
            currentCycle = balancesFile?.currentCycle?.toDomain()
                ?: if (profile.isTracking) TrackingCalculator.monthOf(today())
                else Cycle.containing(today(), profile.salaryDay, profile.salary),
            balances = balancesFile?.balances() ?: Balances(),
            cycleResults = balancesFile?.cycleResults?.map { it.toDomain() }.orEmpty(),
            transfers = balancesFile?.transfers?.map { it.toDomain() }.orEmpty(),
        )
    }

    private fun defaultCategories() = ProfileDefaults.categoryNames().map { Category(newId(), it) }

    private fun defaultPaymentMethods() = listOf(
        PaymentMethod(newId(), "UPI", isCreditCard = false),
        PaymentMethod(newId(), "Cash", isCreditCard = false),
        PaymentMethod(newId(), "Debit card", isCreditCard = false),
        PaymentMethod(newId(), "Bank transfer", isCreditCard = false),
        PaymentMethod(newId(), "Credit card", isCreditCard = true),
    )
}
