package com.thenummus.app.ui.entry

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.thenummus.app.data.FinanceData
import com.thenummus.app.data.FinanceRepository
import com.thenummus.app.data.FinanceState
import com.thenummus.app.data.location.WhereYouAre
import com.thenummus.app.data.rates.Rates
import com.thenummus.app.data.rates.RatesRepository
import com.thenummus.app.domain.Currencies
import com.thenummus.app.domain.CurrencyInfo
import com.thenummus.app.domain.CycleCalculator
import com.thenummus.app.domain.TrackingCalculator
import com.thenummus.app.ui.format.formatMoney
import com.thenummus.app.ui.format.monthName
import kotlin.math.roundToInt
import com.thenummus.app.domain.model.Category
import com.thenummus.app.domain.model.Entry
import com.thenummus.app.domain.model.EntryType
import com.thenummus.app.domain.model.Money
import com.thenummus.app.domain.model.PaymentMethod
import com.thenummus.app.ui.format.toPlainAmount
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate
import javax.inject.Inject

data class CategoryOption(val category: Category, val colorIndex: Int)

data class AddEntryUi(
    val form: EntryForm,
    val methods: List<PaymentMethod>,
    val categories: List<CategoryOption>,
    val earliestDate: LocalDate,
    val today: LocalDate,
    val fractionNow: Double,
    val fractionAfter: Double?,
    val canSave: Boolean,
    val isEditing: Boolean,
    val saving: Boolean,
    val error: String?,
    /** Tracking mode's line under the amount; null in salary mode or with no amount yet. */
    val trackingPreview: String? = null,
    val isTracking: Boolean = false,
    val home: CurrencyInfo = Currencies.INR,
    /** The local currency offered next to the home one while abroad (or the entry's own); null otherwise. */
    val abroad: CurrencyInfo? = null,
    /** The currency the amount is being typed in. */
    val typingIn: CurrencyInfo = home,
    /** "≈ ₹3,510 at ₹87.75" while typing in another currency. */
    val inHome: String? = null,
)

@HiltViewModel
class AddEntryViewModel @Inject constructor(
    private val repository: FinanceRepository,
    private val clock: Clock,
    private val rates: RatesRepository,
    private val where: WhereYouAre,
    savedState: SavedStateHandle,
) : ViewModel() {

    /** Set when editing an entry from History; null when adding a new one. */
    private val editingId: String? = savedState[ENTRY_ID]

    /** What the full-page widget had filled in when its More was tapped; all null otherwise. */
    private val prefill = Prefill(
        type = savedState.get<String>(PREFILL_TYPE)?.let { name -> EntryType.entries.firstOrNull { it.name == name } },
        amountText = savedState[PREFILL_AMOUNT],
        paymentMethodId = savedState[PREFILL_METHOD],
        categoryId = savedState[PREFILL_CATEGORY],
    )

    private val today get() = LocalDate.now(clock)
    private var choseCurrency = false
    private val form = MutableStateFlow(EntryForm(date = today))
    private val status = MutableStateFlow<Pair<Boolean, String?>>(false to null)
    private val done = Channel<Money?>(Channel.CONFLATED)
    /** Sends the amount saved, or null after a delete. */
    val finished = done.receiveAsFlow()

    init {
        viewModelScope.launch {
            rates.refresh()
            // Rates can arrive after the form started: a new, untouched spend then switches to the local currency.
            val untouched = form.value.amountText.isEmpty() && form.value.foreignCurrency == null
            if (editingId == null && prefill.amountText == null && untouched && !choseCurrency) {
                readyData()?.let(::localOffer)?.let { (cur, rate) -> form.update { it.copy(foreignCurrency = cur.code, foreignRate = rate) } }
            }
        }
        val ready = readyData()
        if (ready != null) {
            start(ready)
        } else {
            // Opened from a widget with the app closed: the data may not be loaded yet.
            viewModelScope.launch {
                repository.loadIfNeeded()
                readyData()?.let(::start)
            }
        }
    }

    private fun start(data: FinanceData) {
        val original = editingId?.let { id -> data.entries.firstOrNull { it.id == id } }
        if (original != null) {
            form.value = EntryForm(
                type = original.type,
                amountText = (original.foreign?.amount ?: original.amount).toPlainAmount(),
                foreignCurrency = original.foreign?.currency,
                foreignRate = original.foreign?.rate,
                paymentMethodId = original.paymentMethodId,
                categoryId = original.categoryId,
                date = original.date,
                note = original.note,
            )
            return
        }
        val methods = activeMethods(data)
        val base = EntryForm(date = today).withType(prefill.type ?: EntryType.EXPENSE, methods)
        val allowed = base.allowedMethods(methods)
        // The method used last, so the most common case is one tap shorter; else the first non-card one.
        val method = prefill.paymentMethodId?.takeIf { id -> allowed.any { it.id == id } }
            ?: EntryChoices.lastUsedMethodId(data.entries, allowed)
            ?: allowed.firstOrNull { !it.isCreditCard }?.id
            ?: allowed.firstOrNull()?.id
        // Abroad, a new spend starts in the local currency (unless the widget already typed an amount at home).
        val local = if (prefill.amountText == null) localOffer(data) else null
        form.value = base.copy(
            amountText = prefill.amountText.orEmpty(),
            foreignCurrency = local?.first?.code,
            foreignRate = local?.second,
            paymentMethodId = if (base.needsPaymentMethod) method else null,
            categoryId = prefill.categoryId?.takeIf { base.needsCategory && data.profile.categories.any { c -> c.id == it && !c.archived } },
        )
    }

    private data class Prefill(val type: EntryType?, val amountText: String?, val paymentMethodId: String?, val categoryId: String?)

    /** The local currency and its rate (home units per 1) while abroad with rates; null at home. */
    private fun localOffer(data: FinanceData, r: Rates? = rates.rates.value): Pair<CurrencyInfo, Double>? {
        val home = Currencies.of(data.profile.currency) ?: return null
        val here = where.here(home).currency
        if (here.code == home.code) return null
        val rate = r?.rate(here.code, home.code) ?: return null
        return here to rate
    }

    val ui: StateFlow<AddEntryUi?> = combine(repository.state, form, status, rates.rates) { state, f, (saving, error), r ->
        val data = (state as? FinanceState.Ready)?.data ?: return@combine null
        val methods = activeMethods(data)
        val home = Currencies.of(data.profile.currency) ?: Currencies.INR
        val typingIn = f.foreignCurrency?.let(Currencies::of) ?: home
        val abroad = f.foreignCurrency?.let(Currencies::of) ?: localOffer(data, r)?.first
        AddEntryUi(
            form = f,
            methods = f.allowedMethods(methods),
            categories = data.profile.categories.mapIndexedNotNull { i, cat ->
                // A removed category still shows on the entry that uses it, so editing doesn't look uncategorised.
                if (cat.archived && cat.id != original(data)?.categoryId) null else CategoryOption(cat, i)
            },
            // Tracking mode locks no month, so older spends can be added too.
            earliestDate = if (data.isTracking) trackingEarliest(data) else data.currentCycle.start,
            today = today,
            fractionNow = data.summary().remainingFraction,
            fractionAfter = preview(data, f),
            canSave = f.isValid(methods) && !saving,
            isEditing = editingId != null,
            saving = saving,
            error = error,
            trackingPreview = if (data.isTracking) trackingPreview(data, f) else null,
            isTracking = data.isTracking,
            home = home,
            abroad = abroad,
            typingIn = typingIn,
            inHome = f.foreignRate?.let { rate ->
                f.amount?.let { "≈ ${it.formatMoney(currency = home)} at ${com.thenummus.app.ui.format.formatRateValue(home, rate)}" }
            },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** The entry being edited, as saved. */
    private fun original(data: FinanceData) = editingId?.let { id -> data.entries.firstOrNull { it.id == id } }

    /** Active methods, plus a removed one the edited entry was paid with, so it can still be saved as it was. */
    private fun activeMethods(data: FinanceData): List<PaymentMethod> {
        val own = original(data)?.paymentMethodId
        return data.profile.paymentMethods.filter { !it.archived || it.id == own }
    }

    /** The remaining % if this entry were saved now. */
    private fun preview(data: FinanceData, f: EntryForm): Double? {
        val amount = f.amount ?: return null
        val draft = Entry("draft", f.type, amount, f.date, f.categoryId, f.paymentMethodId)
        return CycleCalculator.summarize(
            data.currentCycle, data.entries.filterNot { it.id == editingId } + draft, data.profile.paymentMethodsById, data.profile.fixedDeductions,
        ).remainingFraction
    }

    private fun trackingEarliest(data: FinanceData): LocalDate {
        val floor = today.minusYears(2).withDayOfMonth(1)
        return data.entries.minOfOrNull { it.date }?.takeIf { it.isBefore(floor) } ?: floor
    }

    /** What this entry does to the month it falls in, the tracking way. */
    private fun trackingPreview(data: FinanceData, f: EntryForm): String? {
        val amount = f.amount ?: return null
        if (f.type == EntryType.CARD_BILL_PAYMENT) return "Card bills don't count as spending: the card spends already did."
        if (f.date !in data.currentCycle) return "Counts in ${f.date.monthName()} ${f.date.year}"
        val others = data.entries.filterNot { it.id == editingId }
        val draft = Entry("draft", f.type, amount, f.date, f.categoryId, f.paymentMethodId)
        fun summary(entries: List<Entry>) = TrackingCalculator.summarize(
            data.currentCycle, entries, data.profile.paymentMethodsById, data.profile.fixedDeductions, data.profile.monthlyLimit,
        )
        val before = summary(others)
        val after = summary(others + draft)
        if (f.type == EntryType.INCOME) {
            return "Money in this month: ${before.totals.moneyIn.formatMoney()} → ${after.totals.moneyIn.formatMoney()}"
        }
        val now = before.leftFraction
        val next = after.leftFraction
        return if (now != null && next != null) {
            val a = (now * 100).roundToInt()
            val b = (next * 100).roundToInt()
            if (b < 0) "$a% → over the limit by ${after.overBy.formatMoney()}" else "$a% → $b% of your limit left"
        } else {
            "Spent this month: ${before.spent.formatMoney()} → ${after.spent.formatMoney()}"
        }
    }

    private fun methods(): List<PaymentMethod> =
        (repository.state.value as? FinanceState.Ready)?.data?.let(::activeMethods).orEmpty()

    fun setType(type: EntryType) = form.update { it.withType(type, methods()) }
    fun setAmount(text: String) = form.update { it.copy(amountText = text.filter { c -> c.isDigit() || c == '.' || c == ',' }) }
    fun setMethod(id: String) = form.update { it.copy(paymentMethodId = id) }
    fun setCategory(id: String) = form.update { it.copy(categoryId = id) }
    fun setDate(date: LocalDate) = form.update { it.copy(date = date) }
    fun setNote(note: String) = form.update { it.copy(note = note.take(120)) }

    /** Type the amount in the local currency (true) or the home one. Editing keeps the entry's own rate. */
    fun setInLocal(local: Boolean) {
        choseCurrency = true
        if (!local) {
            form.update { it.copy(foreignCurrency = null, foreignRate = null) }
            return
        }
        val data = readyData() ?: return
        val original = editingId?.let { id -> data.entries.firstOrNull { it.id == id } }?.foreign
        val (code, rate) = original?.let { it.currency to it.rate } ?: localOffer(data)?.let { it.first.code to it.second } ?: return
        form.update { it.copy(foreignCurrency = code, foreignRate = rate) }
    }

    fun save() {
        val f = form.value
        val amount = f.amount ?: return
        status.value = true to null
        viewModelScope.launch {
            runCatching {
                val categoryId = if (f.needsCategory) f.categoryId else null
                val methodId = if (f.needsPaymentMethod) f.paymentMethodId else null
                val original = editingId?.let { id -> readyData()?.entries?.firstOrNull { it.id == id } }
                if (editingId != null) {
                    original ?: error("This entry no longer exists")
                    repository.updateEntry(
                        original.copy(
                            type = f.type, amount = amount, date = f.date,
                            categoryId = categoryId, paymentMethodId = methodId, note = f.note.trim(), foreign = f.foreign,
                        ),
                    )
                } else {
                    repository.addEntry(f.type, amount, f.date, categoryId, methodId, f.note, f.foreign)
                }
            }.onSuccess {
                done.trySend(amount)
            }.onFailure { e ->
                status.value = false to (e.message ?: "Couldn't save. Try again.")
            }
        }
    }

    fun delete() {
        val id = editingId ?: return
        status.value = true to null
        viewModelScope.launch {
            runCatching { repository.deleteEntry(id) }
                .onSuccess { done.trySend(null) }
                .onFailure { e -> status.value = false to (e.message ?: "Couldn't delete. Try again.") }
        }
    }

    private fun readyData() = (repository.state.value as? FinanceState.Ready)?.data

    companion object {
        /** Navigation argument name; matches the field in AddEntryRoute. */
        const val ENTRY_ID = "entryId"

        // Intent extras the widget's More passes to the Quick add sheet.
        const val PREFILL_TYPE = "prefillType"
        const val PREFILL_AMOUNT = "prefillAmount"
        const val PREFILL_METHOD = "prefillMethod"
        const val PREFILL_CATEGORY = "prefillCategory"
    }
}
