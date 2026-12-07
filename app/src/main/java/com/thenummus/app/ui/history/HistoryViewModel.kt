package com.thenummus.app.ui.history

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.thenummus.app.data.FinanceRepository
import com.thenummus.app.data.FinanceState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import java.time.Clock
import java.time.LocalDate
import javax.inject.Inject

@HiltViewModel
class HistoryViewModel @Inject constructor(
    repository: FinanceRepository,
    clock: Clock,
    private val savedState: SavedStateHandle,
) : ViewModel() {

    private val selected = savedState.getStateFlow(KEY_SELECTED, 0)

    val ui: StateFlow<HistoryUi?> = combine(repository.state, selected) { state, index ->
        (state as? FinanceState.Ready)?.data?.let { HistoryUi.from(it, LocalDate.now(clock), index) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun select(index: Int) {
        savedState[KEY_SELECTED] = index
    }

    private companion object {
        const val KEY_SELECTED = "selectedCycle"
    }
}
