package com.thenummus.app.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.thenummus.app.data.FinanceRepository
import com.thenummus.app.data.FinanceState
import com.thenummus.app.data.rates.RatesRepository
import com.thenummus.app.domain.Currencies
import com.thenummus.app.domain.CurrencyInfo
import com.thenummus.app.ui.components.CurrencyPickerDialog
import com.thenummus.app.ui.components.SurfaceCard
import com.thenummus.app.ui.format.dayMonth
import com.thenummus.app.ui.format.formatMoney
import com.thenummus.app.ui.format.formatRate
import com.thenummus.app.ui.theme.Nummus
import com.thenummus.app.ui.theme.NummusIcons
import com.thenummus.app.ui.theme.NummusType
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** The confirm step: what changes, at which rate. */
data class CurrencyChangePlan(val to: CurrencyInfo, val rate: Double, val text: String)

sealed interface CurrencyStep {
    data object Idle : CurrencyStep
    data class Confirm(val plan: CurrencyChangePlan) : CurrencyStep
    data object Working : CurrencyStep
    data class Failed(val message: String) : CurrencyStep
}

@HiltViewModel
class CurrencyViewModel @Inject constructor(
    private val finance: FinanceRepository,
    private val rates: RatesRepository,
) : ViewModel() {

    val home: StateFlow<CurrencyInfo?> = finance.state
        .combine(rates.rates) { s, _ -> (s as? FinanceState.Ready)?.data?.profile?.currency?.let(Currencies::of) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _step = MutableStateFlow<CurrencyStep>(CurrencyStep.Idle)
    val step: StateFlow<CurrencyStep> = _step

    fun pick(to: CurrencyInfo) {
        val data = (finance.state.value as? FinanceState.Ready)?.data ?: return
        val from = Currencies.of(data.profile.currency) ?: return
        if (to.code == from.code) return
        viewModelScope.launch {
            rates.refresh()
            val r = rates.rates.value
            val rate = r?.rate(from.code, to.code)
            if (r == null || rate == null) {
                _step.value = CurrencyStep.Failed("Couldn't get today's rate for ${to.name}. Check your connection and try again.")
                return@launch
            }
            val shown = if (rate >= 1) formatRate(from, to, rate) else formatRate(to, from, 1 / rate)
            val example = if (data.isTracking) data.profile.monthlyLimit?.let { "Your ${it.formatMoney(currency = from)} monthly limit becomes ${r.convert(it, from.code, to.code)!!.formatMoney(currency = to)}." }
            else "Your ${data.profile.salary.formatMoney(currency = from)} salary becomes ${r.convert(data.profile.salary, from.code, to.code)!!.formatMoney(currency = to)}."
            val text = listOfNotNull(
                "Every amount is converted at today's market rate, $shown (rates from ${r.asOf.dayMonth()}): salary, limits, recurring items, all entries, Savings and Debt.",
                example,
                "Each entry keeps a note of its old amount. This changes your data on every phone you use.",
            ).joinToString("\n\n")
            _step.value = CurrencyStep.Confirm(CurrencyChangePlan(to, rate, text))
        }
    }

    fun confirm() {
        val plan = (_step.value as? CurrencyStep.Confirm)?.plan ?: return
        _step.value = CurrencyStep.Working
        viewModelScope.launch {
            runCatching { finance.changeCurrency(plan.to.code, plan.rate) }
                .onSuccess { _step.value = CurrencyStep.Idle }
                .onFailure { _step.value = CurrencyStep.Failed(it.message ?: "Couldn't change the currency.") }
        }
    }

    fun dismiss() {
        _step.value = CurrencyStep.Idle
    }
}

/** Profile → Currency: the home currency, and changing it (converts everything). */
@Composable
fun CurrencySection(viewModel: CurrencyViewModel = hiltViewModel()) {
    val c = Nummus.colors
    val home by viewModel.home.collectAsStateWithLifecycle()
    val step by viewModel.step.collectAsStateWithLifecycle()
    var picking by rememberSaveable { mutableStateOf(false) }
    val cur = home ?: return

    Text("Currency", style = NummusType.title, color = c.ink, modifier = Modifier.padding(top = 6.dp))
    SurfaceCard(Modifier.fillMaxWidth(), padding = 0) {
        Row(
            Modifier.fillMaxWidth().clickable(role = Role.Button) { picking = true }.padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("${cur.flag} ${cur.name}", style = NummusType.bodyStrong, color = c.ink)
                Text("Your salary and every amount are in ${cur.code}.", style = NummusType.label, color = c.muted)
            }
            Text("Change", style = NummusType.bodyStrong, color = c.primary)
            Icon(NummusIcons.Chevron, null, tint = c.muted, modifier = Modifier.size(18.dp).padding(start = 2.dp))
        }
    }

    if (picking) {
        CurrencyPickerDialog(
            selected = cur.code,
            onPick = { picking = false; viewModel.pick(it) },
            onDismiss = { picking = false },
        )
    }
    when (val s = step) {
        is CurrencyStep.Confirm -> AlertDialog(
            onDismissRequest = viewModel::dismiss,
            title = { Text("Change to ${s.plan.to.name}?") },
            text = { Text(s.plan.text, style = NummusType.body, color = c.muted) },
            confirmButton = { TextButton(onClick = viewModel::confirm) { Text("Convert everything") } },
            dismissButton = { TextButton(onClick = viewModel::dismiss) { Text("Cancel") } },
        )
        CurrencyStep.Working -> AlertDialog(
            onDismissRequest = {},
            title = { Text("Converting…") },
            text = { Text("This takes a moment.", style = NummusType.body, color = c.muted) },
            confirmButton = {},
        )
        is CurrencyStep.Failed -> AlertDialog(
            onDismissRequest = viewModel::dismiss,
            title = { Text("Currency not changed") },
            text = { Text(s.message, style = NummusType.body, color = c.muted) },
            confirmButton = { TextButton(onClick = viewModel::dismiss) { Text("OK") } },
        )
        CurrencyStep.Idle -> Unit
    }
}
