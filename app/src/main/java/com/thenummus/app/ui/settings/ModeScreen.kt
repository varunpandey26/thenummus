package com.thenummus.app.ui.settings

import com.thenummus.app.domain.HomeCurrency
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.thenummus.app.data.FinanceData
import com.thenummus.app.data.FinanceRepository
import com.thenummus.app.data.FinanceState
import com.thenummus.app.domain.Cycle
import com.thenummus.app.domain.model.Money
import com.thenummus.app.ui.components.NummusButton
import com.thenummus.app.ui.components.SurfaceCard
import com.thenummus.app.ui.components.TitleHeader
import com.thenummus.app.ui.format.dayMonth
import com.thenummus.app.ui.format.formatMoney
import com.thenummus.app.ui.format.parseAmount
import com.thenummus.app.ui.format.toPlainAmount
import com.thenummus.app.ui.onboarding.DayGrid
import com.thenummus.app.ui.onboarding.ModeCard
import com.thenummus.app.ui.theme.Nummus
import com.thenummus.app.ui.theme.NummusType
import com.thenummus.app.ui.theme.StatusBarIcons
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

data class ModeForm(
    val tracking: Boolean? = null,
    val salaryText: String? = null,
    val salaryDay: Int? = null,
)

data class ModeUi(
    val isTracking: Boolean,
    val chooseTracking: Boolean,
    val salaryText: String,
    val salaryDay: Int,
    /** Salary mode's first cycle if the switch happened now; null without a valid salary. */
    val firstCycle: Cycle?,
    val savings: Money,
    val debt: Money,
    val saving: Boolean,
    val error: String?,
) {
    val changing: Boolean get() = chooseTracking != isTracking
    val canSwitch: Boolean get() = changing && !saving && (chooseTracking || firstCycle != null)

    /** What the switch does, in a sentence or two. */
    val note: String?
        get() = when {
            !changing -> null
            chooseTracking -> "Your current cycle won't be closed. " +
                (if (savings.isPositive || debt.isPositive) "Savings (${savings.formatMoney()}) and Debt (${debt.formatMoney()}) are kept but hidden, and come back if you switch back. "
                else "") +
                "From now on you'll see each calendar month."
            firstCycle != null -> "Your first cycle runs ${firstCycle.start.dayMonth()} – ${firstCycle.end.dayMonth()}, with ${firstCycle.salary.formatMoney()} as its 100%. " +
                "Spends already logged in it count. Earlier months stay in History for looking back. " +
                "Savings ${savings.formatMoney()} · Debt ${debt.formatMoney()}."
            else -> "Enter your salary and pick your salary day."
        }

    companion object {
        fun from(data: FinanceData, form: ModeForm, today: LocalDate, saving: Boolean, error: String?): ModeUi {
            val p = data.profile
            val salaryText = form.salaryText ?: p.salary.takeIf { it.isPositive }?.toPlainAmount().orEmpty()
            val day = form.salaryDay ?: p.salaryDay
            val first = parseAmount(salaryText)?.let { salary ->
                Cycle.containingAfter(today, day, salary, data.cycleResults.maxOfOrNull { it.end })
            }
            return ModeUi(
                isTracking = data.isTracking,
                chooseTracking = form.tracking ?: data.isTracking,
                salaryText = salaryText,
                salaryDay = day,
                firstCycle = first,
                savings = data.balances.savings,
                debt = data.balances.debt,
                saving = saving,
                error = error,
            )
        }
    }
}

@HiltViewModel
class ModeViewModel @Inject constructor(
    private val repository: FinanceRepository,
    private val clock: Clock,
) : ViewModel() {
    private val form = MutableStateFlow(ModeForm())
    private val status = MutableStateFlow<Pair<Boolean, String?>>(false to null)
    private val done = Channel<Unit>(Channel.CONFLATED)
    val finished = done.receiveAsFlow()

    val ui: StateFlow<ModeUi?> = combine(repository.state, form, status) { state, f, (saving, error) ->
        (state as? FinanceState.Ready)?.data?.let { ModeUi.from(it, f, LocalDate.now(clock), saving, error) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun choose(tracking: Boolean) = form.update { it.copy(tracking = tracking) }
    fun setSalary(text: String) = form.update { it.copy(salaryText = text.filter { c -> c.isDigit() || c == '.' || c == ',' }) }
    fun setDay(day: Int) = form.update { it.copy(salaryDay = day) }

    fun switch() {
        val ui = ui.value ?: return
        if (!ui.canSwitch) return
        status.value = true to null
        viewModelScope.launch {
            runCatching {
                if (ui.chooseTracking) repository.switchToTracking()
                else repository.switchToSalary(ui.salaryDay, parseAmount(ui.salaryText) ?: error("Enter your monthly salary"))
            }
                .onSuccess { status.value = false to null; done.trySend(Unit) }
                .onFailure { status.value = false to (it.message ?: "Couldn't switch. Try again.") }
        }
    }
}

@Composable
fun ModeScreen(onBack: () -> Unit, viewModel: ModeViewModel = hiltViewModel()) {
    StatusBarIcons(lightIcons = true)
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.finished.collect { onBack() } }
    val m = ui ?: return
    val c = Nummus.colors

    Column(Modifier.fillMaxSize().imePadding()) {
        TitleHeader("How you use it", onBack = onBack)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            ModeCard(
                title = "Budget by salary" + if (!m.isTracking) " · now" else "",
                body = "Your salary is 100% and it goes down as you spend. What's left goes to Savings, any overspend to Debt.",
                selected = !m.chooseTracking, onClick = { viewModel.choose(false) },
            )
            ModeCard(
                title = "Just track spending" + if (m.isTracking) " · now" else "",
                body = "No salary. See what you spend each month, with a monthly limit if you like.",
                selected = m.chooseTracking, onClick = { viewModel.choose(true) },
            )

            if (m.changing && !m.chooseTracking) {
                SurfaceCard(Modifier.fillMaxWidth(), padding = 18) {
                    Text("Monthly salary", style = NummusType.label, color = c.muted)
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(HomeCurrency.current.symbol, style = NummusType.amountLarge.copy(fontSize = 24.sp), color = c.muted)
                        Spacer(Modifier.width(6.dp))
                        BasicTextField(
                            value = m.salaryText,
                            onValueChange = viewModel::setSalary,
                            textStyle = NummusType.display.copy(fontSize = 30.sp, color = c.ink),
                            cursorBrush = SolidColor(c.primary),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Monthly salary in " + HomeCurrency.current.name },
                        )
                    }
                    Box(Modifier.fillMaxWidth().height(2.dp).background(c.primary))
                }
                SurfaceCard(Modifier.fillMaxWidth(), padding = 18) {
                    Text("Salary day of the month", style = NummusType.label, color = c.muted)
                    DayGrid(selected = m.salaryDay, onSelect = viewModel::setDay)
                }
            }

            m.note?.let {
                Text(
                    it, style = NummusType.body, color = c.onPrimarySoft,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(c.primarySoft).padding(14.dp),
                )
            }
            m.error?.let { Text(it, style = NummusType.body, color = c.debtText) }
        }
        NummusButton(
            when {
                !m.changing -> "You're using this one"
                m.chooseTracking -> "Switch to tracking"
                else -> "Switch to salary budgeting"
            },
            onClick = viewModel::switch,
            enabled = m.canSwitch,
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(20.dp),
        )
    }
}
