package com.thenummus.app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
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
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.thenummus.app.data.FinanceData
import com.thenummus.app.data.FinanceRepository
import com.thenummus.app.data.FinanceState
import com.thenummus.app.domain.model.Money
import com.thenummus.app.domain.model.sum
import com.thenummus.app.ui.components.SurfaceCard
import com.thenummus.app.ui.components.TitleHeader
import com.thenummus.app.ui.format.formatRupees
import com.thenummus.app.ui.format.ordinal
import com.thenummus.app.ui.theme.Nummus
import com.thenummus.app.ui.theme.NummusIcons
import com.thenummus.app.ui.theme.NummusType
import com.thenummus.app.ui.theme.Radius
import com.thenummus.app.ui.theme.StatusBarIcons
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

data class SettingsUi(
    val salaryLine: String,
    val categoryCount: Int,
    val methodCount: Int,
    /** Active fixed deductions per month. */
    val deductionsPerMonth: Money,
) {
    companion object {
        fun from(data: FinanceData): SettingsUi {
            val p = data.profile
            return SettingsUi(
                salaryLine = "${p.salary.formatRupees()} on the ${ordinal(p.salaryDay)}",
                categoryCount = p.categories.count { !it.archived },
                methodCount = p.paymentMethods.count { !it.archived },
                deductionsPerMonth = p.fixedDeductions.filter { it.active }.map { it.amount }.sum(),
            )
        }
    }
}

@HiltViewModel
class SettingsViewModel @Inject constructor(repository: FinanceRepository) : ViewModel() {
    val ui: StateFlow<SettingsUi?> = repository.state
        .map { (it as? FinanceState.Ready)?.data?.let(SettingsUi::from) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

/** Where each Settings row leads. */
class SettingsNav(
    val back: () -> Unit,
    val profile: () -> Unit,
    val categories: () -> Unit,
    val paymentMethods: () -> Unit,
    val deductions: () -> Unit,
)

@Composable
fun SettingsScreen(nav: SettingsNav, viewModel: SettingsViewModel = hiltViewModel()) {
    StatusBarIcons(lightIcons = true)
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val s = ui ?: return
    val c = Nummus.colors

    Column(Modifier.fillMaxSize()) {
        TitleHeader("Settings", onBack = nav.back)
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SurfaceCard(Modifier.fillMaxWidth().clip(Radius.l).clickable(role = Role.Button, onClick = nav.profile), padding = 0) {
                Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(40.dp).clip(CircleShape).background(c.gold), contentAlignment = Alignment.Center) {
                        Icon(NummusIcons.Profile, null, tint = c.onGold, modifier = Modifier.size(20.dp))
                    }
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text("Profile & salary", style = NummusType.bodyStrong, color = c.ink)
                        Text(s.salaryLine, style = NummusType.label, color = c.muted)
                    }
                    Icon(NummusIcons.Chevron, null, tint = c.muted, modifier = Modifier.size(18.dp))
                }
            }

            GroupLabel("Money")
            SettingsGroup(listOf(
                { SettingsRow("Categories", s.categoryCount.toString(), nav.categories) },
                { SettingsRow("Payment methods", s.methodCount.toString(), nav.paymentMethods) },
                {
                    SettingsRow(
                        "Fixed deductions",
                        if (s.deductionsPerMonth.isPositive) "${s.deductionsPerMonth.formatRupees()}/mo" else "None",
                        nav.deductions,
                    )
                },
            ))
        }
    }
}
