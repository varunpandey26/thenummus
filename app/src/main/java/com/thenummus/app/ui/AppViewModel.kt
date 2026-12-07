package com.thenummus.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.thenummus.app.data.FinanceRepository
import com.thenummus.app.data.FinanceState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Loads the data once, and brings cycles up to date whenever the app comes back to the screen. */
@HiltViewModel
class AppViewModel @Inject constructor(
    private val repository: FinanceRepository,
) : ViewModel() {

    val state: StateFlow<FinanceState> = repository.state

    init {
        // The daily worker may have loaded the data already in this process.
        viewModelScope.launch { repository.loadIfNeeded() }
    }

    fun onAppVisible() {
        if (state.value !is FinanceState.Ready) return
        viewModelScope.launch { runCatching { repository.refresh() } }
    }

    fun retry() {
        viewModelScope.launch { repository.load() }
    }
}
