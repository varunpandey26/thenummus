package com.thenummus.app.ui.deductions

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.thenummus.app.data.FinanceRepository
import com.thenummus.app.data.FinanceState
import com.thenummus.app.domain.model.FixedDeduction
import com.thenummus.app.domain.model.PaymentMethod
import com.thenummus.app.ui.entry.CategoryOption
import com.thenummus.app.ui.format.parseRupees
import com.thenummus.app.ui.format.toPlainRupees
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
import javax.inject.Inject

@HiltViewModel
class DeductionsViewModel @Inject constructor(repository: FinanceRepository, clock: Clock) : ViewModel() {
    val ui: StateFlow<DeductionsUi?> = repository.state
        .map { (it as? FinanceState.Ready)?.data?.let { d -> DeductionsUi.from(d, LocalDate.now(clock)) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

data class DeductionForm(
    val name: String = "",
    val amountText: String = "",
    val day: Int? = null,
    val categoryId: String? = null,
    val paymentMethodId: String? = null,
    val active: Boolean = true,
) {
    val isValid: Boolean
        get() = name.isNotBlank() && parseRupees(amountText) != null && day != null && paymentMethodId != null
}

data class DeductionEditUi(
    val form: DeductionForm,
    val isNew: Boolean,
    val methods: List<PaymentMethod>,
    val categories: List<CategoryOption>,
    val saving: Boolean,
    val error: String?,
    val isTracking: Boolean = false,
)

@HiltViewModel
class DeductionEditViewModel @Inject constructor(
    private val repository: FinanceRepository,
    savedState: SavedStateHandle,
) : ViewModel() {

    private val editingId: String? = savedState[DEDUCTION_ID]
    private val form = MutableStateFlow(DeductionForm())
    private val status = MutableStateFlow<Pair<Boolean, String?>>(false to null)
    private val done = Channel<Boolean>(Channel.CONFLATED)

    /** Emits once saved or deleted; true when a new or resumed deduction starts next cycle. */
    val finished = done.receiveAsFlow()

    init {
        (repository.state.value as? FinanceState.Ready)?.data?.let { data ->
            val existing = editingId?.let { id -> data.profile.fixedDeductions.firstOrNull { it.id == id } }
            form.value = existing?.let {
                DeductionForm(it.name, it.amount.toPlainRupees(), it.dayOfMonth, it.categoryId, it.paymentMethodId, it.active)
            } ?: DeductionForm(paymentMethodId = data.profile.paymentMethods.firstOrNull { !it.archived && !it.isCreditCard }?.id)
        }
    }

    val ui: StateFlow<DeductionEditUi?> = combine(repository.state, form, status) { state, f, (saving, error) ->
        val data = (state as? FinanceState.Ready)?.data ?: return@combine null
        DeductionEditUi(
            form = f,
            isNew = editingId == null,
            isTracking = data.isTracking,
            methods = data.profile.paymentMethods.filter { !it.archived || it.id == f.paymentMethodId },
            categories = data.profile.categories.mapIndexedNotNull { i, c ->
                if (c.archived && c.id != f.categoryId) null else CategoryOption(c, i)
            },
            saving = saving,
            error = error,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setName(v: String) = form.update { it.copy(name = v.take(40)) }
    fun setAmount(v: String) = form.update { it.copy(amountText = v.filter { c -> c.isDigit() || c == '.' || c == ',' }) }
    fun setDay(v: Int) = form.update { it.copy(day = v) }
    /** Tapping the selected category again clears it: a category is optional. */
    fun setCategory(id: String) = form.update { it.copy(categoryId = if (it.categoryId == id) null else id) }
    fun setMethod(id: String) = form.update { it.copy(paymentMethodId = id) }
    fun setActive(v: Boolean) = form.update { it.copy(active = v) }

    fun save() {
        val f = form.value
        val amount = parseRupees(f.amountText)
        if (!f.isValid || amount == null) return
        status.value = true to null
        viewModelScope.launch {
            runCatching {
                repository.saveFixedDeduction(
                    FixedDeduction(
                        id = editingId ?: repository.newId(),
                        name = f.name.trim(),
                        amount = amount,
                        dayOfMonth = f.day!!,
                        categoryId = f.categoryId,
                        paymentMethodId = f.paymentMethodId,
                        active = f.active,
                    ),
                )
            }.onSuccess { skipped -> done.trySend(skipped) }
                .onFailure { status.value = false to (it.message ?: "Couldn't save. Try again.") }
        }
    }

    fun delete() {
        val id = editingId ?: return
        status.value = true to null
        viewModelScope.launch {
            runCatching { repository.deleteFixedDeduction(id) }
                .onSuccess { done.trySend(false) }
                .onFailure { status.value = false to (it.message ?: "Couldn't delete. Try again.") }
        }
    }

    companion object {
        /** Navigation argument; matches the field in DeductionEditRoute. */
        const val DEDUCTION_ID = "deductionId"
    }
}
