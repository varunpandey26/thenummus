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

    // What the user picked on the chart. Selected -1: today's point (or the newest).
    private val view = combine(
        savedState.getStateFlow(KEY_ZOOM, Zoom.HALF.name),
        savedState.getStateFlow(KEY_BACK, 0),
        savedState.getStateFlow(KEY_STYLE, ChartStyle.BARS.name),
        savedState.getStateFlow(KEY_HIDE_FIXED, false),
        savedState.getStateFlow(KEY_SELECTED, -1),
    ) { zoom, back, style, hideFixed, selected ->
        TrendsView(Zoom.valueOf(zoom), back, ChartStyle.valueOf(style), hideFixed, selected.takeIf { it >= 0 })
    }

    val ui: StateFlow<TrendsUi?> = combine(repository.state, view) { state, v ->
        (state as? FinanceState.Ready)?.data?.let { TrendsUi.from(it, v) }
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
                    // The average is per cycle only when the chart shows whole cycles.
                    input = PeriodSummaryInput(t.period, t.previousPeriod, t.average.takeIf { t.isPeriodLevel }, if (t.isPeriodLevel) t.averageOf else 0)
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

    /** Zooming keeps the same end of the window and goes back to today's point. */
    fun setZoom(zoom: Zoom) {
        if (zoom.name == savedState[KEY_ZOOM]) return
        savedState[KEY_ZOOM] = zoom.name
        savedState[KEY_SELECTED] = -1
    }

    fun zoomIn() = ui.value?.let { setZoom(it.view.zoom.zoomIn()) }
    fun zoomOut() = ui.value?.let { setZoom(it.view.zoom.zoomOut()) }

    /** Moves the window a page older ([older]) or newer. */
    fun shift(older: Boolean) {
        val t = ui.value ?: return
        if (if (older) !t.canGoOlder else !t.canGoNewer) return
        val step = t.view.zoom.periods
        savedState[KEY_BACK] = (t.view.back + if (older) step else -step).coerceAtLeast(0)
        savedState[KEY_SELECTED] = -1
    }

    fun setStyle(style: ChartStyle) {
        savedState[KEY_STYLE] = style.name
    }

    fun setHideFixed(hide: Boolean) {
        savedState[KEY_HIDE_FIXED] = hide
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
        const val KEY_SELECTED = "selectedPoint"
        const val KEY_ZOOM = "zoom"
        const val KEY_BACK = "back"
        const val KEY_STYLE = "chartStyle"
        const val KEY_HIDE_FIXED = "hideFixed"
    }
}
