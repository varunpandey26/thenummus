package com.thenummus.app.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.thenummus.app.data.FinanceRepository
import com.thenummus.app.data.FinanceState
import com.thenummus.app.data.device.DeviceSettings
import com.thenummus.app.data.location.WhereYouAre
import com.thenummus.app.data.location.moneyLeft
import com.thenummus.app.data.rates.RatesRepository
import com.thenummus.app.domain.Currencies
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

/** "You're in Germany · about €850 left · €1 = ₹94.20 · rates from 10 Dec". */
data class AbroadUi(val title: String, val amount: String, val detail: String)

@HiltViewModel
class AbroadViewModel @Inject constructor(
    finance: FinanceRepository,
    private val rates: RatesRepository,
    private val where: WhereYouAre,
    device: DeviceSettings,
) : ViewModel() {

    /** Bumped when the app comes back, since the network country may have changed. */
    private val tick = MutableStateFlow(0)

    val ui: StateFlow<AbroadUi?> = combine(finance.state, rates.rates, device.state, tick) { s, r, d, _ ->
        val data = (s as? FinanceState.Ready)?.data ?: return@combine null
        if (!d.showAbroadCard || r == null) return@combine null
        val home = Currencies.of(data.profile.currency) ?: return@combine null
        val here = where.here(home)
        if (here.currency.code == home.code) return@combine null
        val left = data.moneyLeft()
        val converted = r.convert(left.amount, home.code, here.currency.code) ?: return@combine null
        val rate = r.rate(here.currency.code, home.code) ?: return@combine null
        val rateText = if (rate >= 1) formatRate(here.currency, home, rate) else formatRate(home, here.currency, 1 / rate)
        AbroadUi(
            title = "You're in ${here.currency.flag} ${here.currency.country}",
            amount = "about ${converted.formatMoney(currency = here.currency)} ${left.label}",
            detail = "$rateText · rates from ${r.asOf.dayMonth()}",
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun onShown() {
        tick.value++
        viewModelScope.launch { rates.refresh() }
        viewModelScope.launch { where.refreshLocation(); tick.value++ }
    }
}

/** Home's card while abroad (IDEA 4.11). Shows nothing at home. Tapping opens Currency exchange. */
@Composable
fun AbroadCard(onOpen: () -> Unit, viewModel: AbroadViewModel = hiltViewModel()) {
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onShown() }
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val s = ui ?: return
    val c = Nummus.colors
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(c.primarySoft)
            .clickable(role = Role.Button, onClickLabel = "Open Currency exchange", onClick = onOpen)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(NummusIcons.Globe, null, tint = c.onPrimarySoft, modifier = Modifier.size(22.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(s.title, style = NummusType.label, color = c.onPrimarySoft)
            Text(s.amount, style = NummusType.bodyStrong, color = c.ink)
            Text(s.detail, style = NummusType.label, color = c.muted)
        }
        Icon(NummusIcons.Chevron, null, tint = c.muted, modifier = Modifier.size(18.dp))
    }
}
