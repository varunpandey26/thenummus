package com.thenummus.app.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.thenummus.app.data.FinanceRepository
import com.thenummus.app.data.FinanceState
import com.thenummus.app.data.ai.AiRepository
import com.thenummus.app.data.ai.DailySummary
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate
import javax.inject.Inject

@HiltViewModel
class HomeViewModel @Inject constructor(
    repository: FinanceRepository,
    private val ai: AiRepository,
    private val clock: Clock,
) : ViewModel() {

    /** Salary mode's Home; null in tracking mode. */
    val ui: StateFlow<HomeUi?> = repository.state
        .map { (it as? FinanceState.Ready)?.data?.takeIf { d -> !d.isTracking }?.let { data -> HomeUi.from(data, LocalDate.now(clock)) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Tracking mode's Home; null in salary mode. */
    val tracking: StateFlow<TrackingHomeUi?> = repository.state
        .map { (it as? FinanceState.Ready)?.data?.takeIf { d -> d.isTracking }?.let { data -> TrackingHomeUi.from(data, LocalDate.now(clock)) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Recurring items overdue or due in the next 30 days, both modes. */
    val comingUp: StateFlow<List<ComingUpItem>> = repository.state
        .map { (it as? FinanceState.Ready)?.data?.let { data -> ComingUpItem.from(data, LocalDate.now(clock)) }.orEmpty() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Yesterday's summary, only while a key is set and the summary is switched on. */
    val summary: StateFlow<DailySummary?> = combine(ai.settings, ai.summary, repository.state) { settings, summary, state ->
        val tracking = (state as? FinanceState.Ready)?.data?.isTracking
        // One written for the other mode waits to be replaced rather than talk about the wrong thing.
        val stale = summary is DailySummary.Ready && tracking != null && summary.tracking != tracking
        summary.takeIf { settings.hasKey && settings.summaryEnabled && !stale }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    init {
        // On open, and again after switching modes.
        viewModelScope.launch {
            repository.state.map { (it as? FinanceState.Ready)?.data?.isTracking }.distinctUntilChanged().collect { refreshSummary() }
        }
    }

    fun refreshSummary() {
        viewModelScope.launch { runCatching { ai.load(); ai.ensureYesterday() } }
    }
}