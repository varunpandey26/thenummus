package com.thenummus.app.ui.trends

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.thenummus.app.data.FinanceRepository
import com.thenummus.app.data.FinanceState
import com.thenummus.app.data.ai.AiRepository
import com.thenummus.app.data.ai.PeriodSummary
import com.thenummus.app.data.ai.PeriodSummaryInput
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

/** The AI summary card on Trends. */
sealed interface AiCard {
    /** No Gemini key: nothing is shown. */
    data object Hidden : AiCard
    /** A past period without a summary yet: the "AI summary of this cycle" button. */
    data object Offer : AiCard
    data object Loading : AiCard
    data class Ready(val text: String, val madeOn: LocalDate, val fromAi: Boolean, val canRefresh: Boolean) : AiCard
    data class Failed(val message: String) : AiCard
}

@HiltViewModel
class TrendsViewModel @Inject constructor(
    repository: FinanceRepository,
    private val ai: AiRepository,
    private val savedState: SavedStateHandle,
) : ViewModel() {

    // -1: the current period, whatever the chart holds.
    private val selected = savedState.getStateFlow(KEY_SELECTED, -1)

    val ui: StateFlow<TrendsUi?> = combine(repository.state, selected) { state, index ->
        (state as? FinanceState.Ready)?.data?.let { TrendsUi.from(it, index.takeIf { i -> i >= 0 }) }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _aiCard = MutableStateFlow<AiCard>(AiCard.Hidden)
    val aiCard: StateFlow<AiCard> = _aiCard.asStateFlow()

    private var job: Job? = null
    private var input: PeriodSummaryInput? = null

    init {
        // A new summary is looked for only when the chosen period (or the key) changes, not on every edit.
        viewModelScope.launch {
            combine(ui.filterNotNull(), ai.settings.map { it.hasKey }.distinctUntilChanged()) { t, hasKey ->
                Triple(t.period.start to t.period.end, hasKey, t)
            }
                .distinctUntilChanged { a, b -> a.first == b.first && a.second == b.second }
                .collect { (_, hasKey, t) ->
                    input = PeriodSummaryInput(t.period, t.previousPeriod, t.average, t.averageOf)
                    if (!hasKey) {
                        job?.cancel()
                        _aiCard.value = AiCard.Hidden
                    } else {
                        // The current period sums itself up; a past one waits for the button.
                        load(call = input!!.isCurrent, force = false)
                    }
                }
        }
    }

    fun select(index: Int) {
        savedState[KEY_SELECTED] = index
    }

    /** The "AI summary of this cycle" button, or Try again. */
    fun summarize() = load(call = true, force = false)

    /** The refresh icon on the current period's summary. */
    fun refresh() = load(call = true, force = true)

    private fun load(call: Boolean, force: Boolean) {
        val i = input ?: return
        job?.cancel()
        job = viewModelScope.launch {
            // A kept summary shows straight away, without a spinner.
            if (!force) {
                val kept = runCatching { ai.periodSummary(i, call = false) }.getOrNull()
                if (kept != null) {
                    _aiCard.value = card(kept, i)
                    return@launch
                }
            }
            if (!call) {
                _aiCard.value = AiCard.Offer
                return@launch
            }
            _aiCard.value = AiCard.Loading
            val result = runCatching { ai.periodSummary(i, call = true, force = force) }
                .getOrElse { PeriodSummary.Failed("Couldn't get the summary.", true) }
            _aiCard.value = result?.let { card(it, i) } ?: AiCard.Hidden
        }
    }

    private fun card(result: PeriodSummary, i: PeriodSummaryInput): AiCard = when (result) {
        is PeriodSummary.Ready -> AiCard.Ready(result.text, result.madeOn, result.fromAi, canRefresh = i.isCurrent && result.fromAi)
        is PeriodSummary.Failed -> AiCard.Failed(result.message)
    }

    private companion object {
        const val KEY_SELECTED = "selectedPeriod"
    }
}
