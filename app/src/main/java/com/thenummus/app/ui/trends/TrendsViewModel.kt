package com.thenummus.app.ui.trends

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
import javax.inject.Inject

@HiltViewModel
class TrendsViewModel @Inject constructor(
    repository: FinanceRepository,
    private val savedState: SavedStateHandle,
) : ViewModel() {

    // -1: the current period, whatever the chart holds.
    private val selected = savedState.getStateFlow(KEY_SELECTED, -1)

    val ui: StateFlow<TrendsUi?> = combine(repository.state, selected) { state, index ->
        (state as? FinanceState.Ready)?.data?.let { TrendsUi.from(it, index.takeIf { i -> i >= 0 }) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun select(index: Int) {
        savedState[KEY_SELECTED] = index
    }

    private companion object {
        const val KEY_SELECTED = "selectedPeriod"
    }
}
