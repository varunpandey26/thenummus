package com.thenummus.app.ui.entry

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.thenummus.app.data.FinanceData
import com.thenummus.app.data.FinanceRepository
import com.thenummus.app.data.FinanceState
import com.thenummus.app.domain.CycleCalculator
import com.thenummus.app.domain.model.Category
import com.thenummus.app.domain.model.Entry
import com.thenummus.app.domain.model.EntryType
import com.thenummus.app.domain.model.PaymentMethod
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
    val saving: Boolean,
    val error: String?,
)

@HiltViewModel
class AddEntryViewModel @Inject constructor(
    private val repository: FinanceRepository,
    private val clock: Clock,
) : ViewModel() {

    private val today get() = LocalDate.now(clock)
    private val form = MutableStateFlow(EntryForm(date = today))
    private val status = MutableStateFlow<Pair<Boolean, String?>>(false to null)
    private val done = Channel<Unit>(Channel.CONFLATED)
    val finished = done.receiveAsFlow()

    init {
        // Pick the first salary payment method so the most common case is one tap shorter.
        (repository.state.value as? FinanceState.Ready)?.data?.let { data ->
            form.update { it.copy(paymentMethodId = activeMethods(data).firstOrNull { m -> !m.isCreditCard }?.id) }
        }
    }

    val ui: StateFlow<AddEntryUi?> = combine(repository.state, form, status) { state, f, (saving, error) ->
        val data = (state as? FinanceState.Ready)?.data ?: return@combine null
        val methods = activeMethods(data)
        AddEntryUi(
            form = f,
            methods = f.allowedMethods(methods),
            categories = data.profile.categories.mapIndexedNotNull { i, cat ->
                if (cat.archived) null else CategoryOption(cat, i)
            },
            earliestDate = data.currentCycle.start,
            today = today,
            fractionNow = data.summary().remainingFraction,
            fractionAfter = preview(data, f),
            canSave = f.isValid(methods) && !saving,
            saving = saving,
            error = error,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private fun activeMethods(data: FinanceData) = data.profile.paymentMethods.filterNot { it.archived }

    /** The remaining % if this entry were saved now. */
    private fun preview(data: FinanceData, f: EntryForm): Double? {
        val amount = f.amount ?: return null
        val draft = Entry("draft", f.type, amount, f.date, f.categoryId, f.paymentMethodId)
        return CycleCalculator.summarize(
            data.currentCycle, data.entries + draft, data.profile.paymentMethodsById, data.profile.fixedDeductions,
        ).remainingFraction
    }

    private fun methods(): List<PaymentMethod> =
        (repository.state.value as? FinanceState.Ready)?.data?.let(::activeMethods).orEmpty()

    fun setType(type: EntryType) = form.update { it.withType(type, methods()) }
    fun setAmount(text: String) = form.update { it.copy(amountText = text.filter { c -> c.isDigit() || c == '.' || c == ',' }) }
    fun setMethod(id: String) = form.update { it.copy(paymentMethodId = id) }
    fun setCategory(id: String) = form.update { it.copy(categoryId = id) }
    fun setDate(date: LocalDate) = form.update { it.copy(date = date) }
    fun setNote(note: String) = form.update { it.copy(note = note.take(120)) }

    fun save() {
        val f = form.value
        val amount = f.amount ?: return
        status.value = true to null
        viewModelScope.launch {
            runCatching {
                repository.addEntry(
                    type = f.type,
                    amount = amount,
                    date = f.date,
                    categoryId = if (f.needsCategory) f.categoryId else null,
                    paymentMethodId = if (f.needsPaymentMethod) f.paymentMethodId else null,
                    note = f.note,
                )
            }.onSuccess {
                done.trySend(Unit)
            }.onFailure { e ->
                status.value = false to (e.message ?: "Couldn't save. Try again.")
            }
        }
    }
}
