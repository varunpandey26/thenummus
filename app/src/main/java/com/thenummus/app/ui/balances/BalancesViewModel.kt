package com.thenummus.app.ui.balances

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.thenummus.app.data.FinanceRepository
import com.thenummus.app.data.FinanceState
import com.thenummus.app.domain.model.Money
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Which move the amount dialog is for. */
enum class BalanceMove { FromSavings, RepaidElsewhere }

@HiltViewModel
class BalancesViewModel @Inject constructor(
    private val repository: FinanceRepository,
) : ViewModel() {

    val ui: StateFlow<BalancesUi?> = repository.state
        .map { (it as? FinanceState.Ready)?.data?.let(BalancesUi::from) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    /** Saves the move and calls [onDone]; if the amount isn't allowed, sets [error] and leaves the dialog open. */
    fun move(kind: BalanceMove, amount: Money?, onDone: () -> Unit) {
        val current = ui.value ?: return
        val max = if (kind == BalanceMove.FromSavings) current.maxFromSavings else current.maxRepay
        when {
            amount == null -> _error.value = "Enter an amount"
            amount > max -> _error.value = "That's more than ${if (kind == BalanceMove.FromSavings) "you can move" else "the debt"}"
            else -> viewModelScope.launch {
                runCatching {
                    if (kind == BalanceMove.FromSavings) repository.useSavingsForDebt(amount) else repository.repayDebt(amount)
                }.onSuccess {
                    _error.value = null
                    onDone()
                }.onFailure { _error.value = it.message ?: "Couldn't save. Try again." }
            }
        }
    }

    fun clearError() {
        _error.value = null
    }
}
