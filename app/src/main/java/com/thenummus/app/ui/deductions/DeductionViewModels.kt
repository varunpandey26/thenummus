package com.thenummus.app.ui.deductions

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.thenummus.app.data.FinanceData
import com.thenummus.app.data.FinanceRepository
import com.thenummus.app.data.FinanceState
import com.thenummus.app.domain.RecurringSchedule
import com.thenummus.app.domain.SalaryCalendar
import com.thenummus.app.domain.model.FixedDeduction
import com.thenummus.app.domain.model.Money
import com.thenummus.app.domain.model.PaymentMethod
import com.thenummus.app.domain.model.RecurringItem
import com.thenummus.app.domain.model.RecurringKind
import com.thenummus.app.ui.entry.CategoryOption
import com.thenummus.app.ui.format.parseAmount
import com.thenummus.app.ui.format.toPlainAmount
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate
import java.time.YearMonth
import javax.inject.Inject

@HiltViewModel
class DeductionsViewModel @Inject constructor(repository: FinanceRepository, clock: Clock) : ViewModel() {
    val ui: StateFlow<DeductionsUi?> = repository.state
        .map { (it as? FinanceState.Ready)?.data?.let { d -> DeductionsUi.from(d, LocalDate.now(clock)) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

/** The "how often" choices offered as chips, in months. Anything else is custom. */
val EVERY_CHOICES = listOf(1, 3, 6, 12)

/** The "remind me" choices, in days before. */
val REMIND_CHOICES = listOf(1, 3, 7, 15, 30)

data class RecurringForm(
    val kind: RecurringKind = RecurringKind.PAYMENT,
    val name: String = "",
    val group: String = "",
    val amountText: String = "",
    val everyMonths: Int = 1,
    /** Custom "every" being typed: the number and whether it's in years. */
    val custom: Boolean = false,
    val customText: String = "",
    val customYears: Boolean = false,
    /** Monthly payments only: taken on its day each month, as a fixed deduction. */
    val automatic: Boolean = true,
    val day: Int? = null,
    val nextDate: LocalDate? = null,
    val remindDays: Int = RecurringKind.PAYMENT.defaultRemindDays,
    val categoryId: String? = null,
    val paymentMethodId: String? = null,
    val active: Boolean = true,
    val insurer: String = "",
    val policyNumber: String = "",
    val coverStart: LocalDate? = null,
) {
    /** A monthly payment set to be taken automatically: saved as a fixed deduction. */
    val isAutomatic: Boolean get() = kind == RecurringKind.PAYMENT && resolvedEvery == 1 && automatic

    /** The months between two dates, from the chips or the custom field; null if the custom one isn't valid. */
    val resolvedEvery: Int?
        get() = if (!custom) everyMonths else customText.toIntOrNull()
            ?.let { if (customYears) it * 12 else it }
            ?.takeIf { it in 1..RecurringItem.MAX_MONTHS }

    val amountNeeded: Boolean get() = kind == RecurringKind.PAYMENT || kind == RecurringKind.INSURANCE

    val amount: Money? get() = parseAmount(amountText)

    val isValid: Boolean
        get() {
            if (name.isBlank() || resolvedEvery == null) return false
            if (amountNeeded && amount == null) return false
            if (amountText.isNotBlank() && amount == null) return false
            return if (isAutomatic) day != null && paymentMethodId != null else nextDate != null
        }
}

data class RecurringEditUi(
    val form: RecurringForm,
    val isNew: Boolean,
    /** The saved item, for its due card and history; null when new or a fixed deduction. */
    val item: RecurringItem?,
    val methods: List<PaymentMethod>,
    val categories: List<CategoryOption>,
    /** "Belongs to" labels already in use, to pick from. */
    val groups: List<String>,
    val today: LocalDate,
    /** The earliest a done date can be (the cycle start in salary mode, since an expense is logged). */
    val earliestDone: LocalDate,
    val saving: Boolean,
    val error: String?,
    val isTracking: Boolean = false,
)

@HiltViewModel
class DeductionEditViewModel @Inject constructor(
    private val repository: FinanceRepository,
    private val clock: Clock,
    savedState: SavedStateHandle,
) : ViewModel() {

    private val editingId: String? = savedState[DEDUCTION_ID]
    private val form = MutableStateFlow(RecurringForm())
    private val status = MutableStateFlow<Pair<Boolean, String?>>(false to null)
    private val done = Channel<Boolean>(Channel.CONFLATED)

    /** Emits once saved or deleted; true when a new or resumed fixed deduction starts next cycle. */
    val finished = done.receiveAsFlow()

    private fun today() = LocalDate.now(clock)

    init {
        (repository.state.value as? FinanceState.Ready)?.data?.let { data ->
            val deduction = editingId?.let { id -> data.profile.fixedDeductions.firstOrNull { it.id == id } }
            val item = editingId?.let { id -> data.profile.recurring.firstOrNull { it.id == id } }
            form.value = when {
                deduction != null -> RecurringForm(
                    name = deduction.name,
                    group = deduction.group.orEmpty(),
                    amountText = deduction.amount.toPlainAmount(),
                    day = deduction.dayOfMonth,
                    nextDate = nextOnDay(deduction.dayOfMonth, today()),
                    categoryId = deduction.categoryId,
                    paymentMethodId = deduction.paymentMethodId,
                    active = deduction.active,
                )
                item != null -> {
                    val custom = item.everyMonths !in EVERY_CHOICES
                    val years = custom && item.everyMonths % 12 == 0
                    RecurringForm(
                        kind = item.kind,
                        name = item.name,
                        group = item.group.orEmpty(),
                        amountText = item.amount?.toPlainAmount().orEmpty(),
                        everyMonths = item.everyMonths,
                        custom = custom,
                        customText = if (!custom) "" else if (years) "${item.everyMonths / 12}" else "${item.everyMonths}",
                        customYears = years,
                        automatic = false,
                        day = item.nextDate.dayOfMonth,
                        nextDate = item.nextDate,
                        remindDays = item.remindDaysBefore,
                        categoryId = item.categoryId,
                        paymentMethodId = item.paymentMethodId,
                        insurer = item.insurer,
                        policyNumber = item.policyNumber,
                        coverStart = item.coverStart,
                    )
                }
                else -> RecurringForm(paymentMethodId = defaultMethod(data))
            }
        }
    }

    val ui: StateFlow<RecurringEditUi?> = combine(repository.state, form, status) { state, f, (saving, error) ->
        val data = (state as? FinanceState.Ready)?.data ?: return@combine null
        val today = today()
        RecurringEditUi(
            form = f,
            isNew = editingId == null,
            item = editingId?.let { id -> data.profile.recurring.firstOrNull { it.id == id } },
            methods = data.profile.paymentMethods.filter { !it.archived || it.id == f.paymentMethodId },
            categories = data.profile.categories.mapIndexedNotNull { i, c ->
                if (c.archived && c.id != f.categoryId) null else CategoryOption(c, i)
            },
            groups = (data.profile.recurring.mapNotNull { it.group } + data.profile.fixedDeductions.mapNotNull { it.group })
                .map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }.sortedBy { it.lowercase() },
            today = today,
            earliestDone = if (data.isTracking) today.minusYears(1) else data.currentCycle.start,
            saving = saving,
            error = error,
            isTracking = data.isTracking,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setKind(kind: RecurringKind) = form.update {
        if (it.kind == kind) return@update it
        // A new item takes the kind's usual pace; an existing one keeps what the user set.
        if (editingId == null) {
            val every = when (kind) {
                RecurringKind.PAYMENT -> 1
                RecurringKind.INSURANCE, RecurringKind.RENEWAL -> 12
                RecurringKind.SERVICE -> 6
            }
            it.copy(kind = kind, everyMonths = every, custom = false, remindDays = kind.defaultRemindDays)
        } else {
            it.copy(kind = kind)
        }
    }

    fun setName(v: String) = form.update { it.copy(name = v.take(40)) }
    fun setGroup(v: String) = form.update { it.copy(group = v.take(24)) }
    fun setAmount(v: String) = form.update { it.copy(amountText = v.filter { c -> c.isDigit() || c == '.' || c == ',' }) }
    fun setEvery(months: Int) = form.update { it.copy(everyMonths = months, custom = false) }
    fun setCustomEvery() = form.update { it.copy(custom = true) }
    fun setCustomText(v: String) = form.update { it.copy(customText = v.filter(Char::isDigit).take(3)) }
    fun setCustomYears(years: Boolean) = form.update { it.copy(customYears = years) }
    fun setAutomatic(v: Boolean) = form.update {
        it.copy(
            automatic = v,
            day = it.day ?: it.nextDate?.dayOfMonth,
            nextDate = it.nextDate ?: it.day?.let { d -> nextOnDay(d, today()) },
        )
    }
    fun setDay(v: Int) = form.update { it.copy(day = v) }
    fun setNextDate(v: LocalDate) = form.update { it.copy(nextDate = v) }
    fun setRemindDays(v: Int) = form.update { it.copy(remindDays = v) }
    /** Tapping the selected category again clears it: a category is optional. */
    fun setCategory(id: String) = form.update { it.copy(categoryId = if (it.categoryId == id) null else id) }
    fun setMethod(id: String) = form.update { it.copy(paymentMethodId = id) }
    fun setActive(v: Boolean) = form.update { it.copy(active = v) }
    fun setInsurer(v: String) = form.update { it.copy(insurer = v.take(40)) }
    fun setPolicyNumber(v: String) = form.update { it.copy(policyNumber = v.take(40)) }
    fun setCoverStart(v: LocalDate) = form.update { it.copy(coverStart = v) }

    fun save() {
        val f = form.value
        val every = f.resolvedEvery
        if (!f.isValid || every == null) return
        val data = (repository.state.value as? FinanceState.Ready)?.data ?: return
        val id = editingId ?: repository.newId()
        val group = f.group.trim().takeIf { it.isNotEmpty() }
        status.value = true to null
        viewModelScope.launch {
            runCatching {
                if (f.isAutomatic) {
                    repository.saveFixedDeduction(
                        FixedDeduction(id, f.name.trim(), f.amount!!, f.day!!, f.categoryId, f.paymentMethodId, f.active, group),
                    )
                } else {
                    val old = data.profile.recurring.firstOrNull { it.id == id }
                    repository.saveRecurring(
                        RecurringItem(
                            id = id,
                            kind = f.kind,
                            name = f.name.trim(),
                            group = group,
                            amount = f.amount,
                            everyMonths = every,
                            nextDate = f.nextDate!!,
                            remindDaysBefore = f.remindDays,
                            categoryId = f.categoryId,
                            paymentMethodId = f.paymentMethodId,
                            insurer = if (f.kind == RecurringKind.INSURANCE) f.insurer.trim() else "",
                            policyNumber = if (f.kind == RecurringKind.INSURANCE) f.policyNumber.trim() else "",
                            coverStart = if (f.kind == RecurringKind.INSURANCE) f.coverStart else null,
                            history = old?.history.orEmpty(),
                        ),
                    )
                    false
                }
            }.onSuccess { skipped -> done.trySend(skipped) }
                .onFailure { status.value = false to (it.message ?: "Couldn't save. Try again.") }
        }
    }

    /** Marks the saved item done; the screen stays open showing the new date. */
    fun markDone(doneOn: LocalDate, amountText: String, next: LocalDate, note: String, coverStart: LocalDate?, onDone: () -> Unit) {
        val id = editingId ?: return
        val amount = parseAmount(amountText)
        status.value = true to null
        viewModelScope.launch {
            runCatching { repository.markRecurringDone(id, doneOn, amount, next, note, coverStart) }
                .onSuccess {
                    status.value = false to null
                    form.update { it.copy(nextDate = next, amountText = amount?.toPlainAmount() ?: it.amountText, coverStart = coverStart ?: it.coverStart) }
                    onDone()
                }
                .onFailure { status.value = false to (it.message ?: "Couldn't save. Try again.") }
        }
    }

    fun skip() {
        val id = editingId ?: return
        viewModelScope.launch {
            runCatching { repository.skipRecurring(id) }
                .onSuccess {
                    val item = (repository.state.value as? FinanceState.Ready)?.data?.profile?.recurring?.firstOrNull { it.id == id }
                    item?.let { i -> form.update { it.copy(nextDate = i.nextDate) } }
                }
                .onFailure { status.value = false to (it.message ?: "Couldn't skip. Try again.") }
        }
    }

    fun delete() {
        val id = editingId ?: return
        status.value = true to null
        viewModelScope.launch {
            runCatching {
                val data = (repository.state.value as? FinanceState.Ready)?.data
                if (data?.profile?.recurring?.any { it.id == id } == true) repository.deleteRecurring(id)
                else repository.deleteFixedDeduction(id)
            }
                .onSuccess { done.trySend(false) }
                .onFailure { status.value = false to (it.message ?: "Couldn't delete. Try again.") }
        }
    }

    /** Suggested next date and cover start for the Mark done dialog. */
    fun suggestions(item: RecurringItem, doneOn: LocalDate): Pair<LocalDate, LocalDate> =
        RecurringSchedule.suggestedNext(item, doneOn) to RecurringSchedule.suggestedCoverStart(item, doneOn)

    private fun defaultMethod(data: FinanceData) =
        data.profile.paymentMethods.firstOrNull { !it.archived && !it.isCreditCard }?.id

    companion object {
        /** Navigation argument; matches the field in DeductionEditRoute. */
        const val DEDUCTION_ID = "deductionId"

        /** The next date on [day] of the month, from [from] on. */
        fun nextOnDay(day: Int, from: LocalDate): LocalDate {
            val here = SalaryCalendar.salaryDateIn(YearMonth.from(from), day)
            return if (here.isBefore(from)) SalaryCalendar.salaryDateIn(YearMonth.from(from).plusMonths(1), day) else here
        }
    }
}
