package com.thenummus.app.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.thenummus.app.data.FinanceRepository
import com.thenummus.app.data.FinanceState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.time.Clock
import java.time.LocalDate
import javax.inject.Inject

@HiltViewModel
class HomeViewModel @Inject constructor(
    repository: FinanceRepository,
    clock: Clock,
) : ViewModel() {

    val ui: StateFlow<HomeUi?> = repository.state
        .map { (it as? FinanceState.Ready)?.data?.let { data -> HomeUi.from(data, LocalDate.now(clock)) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}
