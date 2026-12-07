package com.thenummus.app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.thenummus.app.data.FinanceData
import com.thenummus.app.data.FinanceRepository
import com.thenummus.app.data.FinanceState
import com.thenummus.app.data.sync.GoogleAuth
import com.thenummus.app.data.sync.SyncManager
import com.thenummus.app.data.sync.SyncStatus
import com.thenummus.app.ui.account.backupLine
import com.thenummus.app.domain.model.Money
import com.thenummus.app.domain.model.Profile
import com.thenummus.app.ui.components.SurfaceCard
import com.thenummus.app.ui.components.TitleHeader
import com.thenummus.app.ui.format.dayMonth
import com.thenummus.app.ui.format.formatRupees
import com.thenummus.app.ui.format.ordinal
import com.thenummus.app.ui.format.parseRupees
import com.thenummus.app.ui.format.toPlainRupees
import com.thenummus.app.ui.onboarding.DayGrid
import com.thenummus.app.ui.theme.Nummus
import com.thenummus.app.ui.theme.NummusIcons
import com.thenummus.app.ui.theme.NummusType
import com.thenummus.app.ui.theme.StatusBarIcons
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ProfileUi(
    val salary: Money,
    val salaryDay: Int,
    /** "Changes start from your next cycle on 1 Jan. This cycle keeps ₹30,000 as its 100%." */
    val changeNote: String,
    val extraIncome: Money,
    val pool: Money,
    val isTracking: Boolean = false,
    val monthlyLimit: Money? = null,
    /** Tracking mode: spent this month. */
    val monthSpent: Money = Money.ZERO,
) {
    companion object {
        fun from(data: FinanceData): ProfileUi {
            val s = data.summary()
            val cycle = data.currentCycle
            if (data.isTracking) {
                val t = data.trackingSummary()
                return ProfileUi(
                    salary = data.profile.salary,
                    salaryDay = data.profile.salaryDay,
                    changeNote = "A limit is a target for each month's spending. Changes apply to this month straight away. Leave it unset to just track.",
                    extraIncome = t.totals.moneyIn,
                    pool = Money.ZERO,
                    isTracking = true,
                    monthlyLimit = data.profile.monthlyLimit,
                    monthSpent = t.spent,
                )
            }
            return ProfileUi(
                salary = data.profile.salary,
                salaryDay = data.profile.salaryDay,
                changeNote = "Changes start from your next cycle on ${cycle.end.plusDays(1).dayMonth()}. " +
                    "This cycle keeps ${cycle.salary.formatRupees()} as its 100%.",
                extraIncome = s.extraIncome,
                pool = s.pool,
            )
        }
    }
}

@HiltViewModel
class ProfileViewModel @Inject constructor(
    private val repository: FinanceRepository,
    sync: SyncManager,
    auth: GoogleAuth,
) : ViewModel() {

    val syncStatus: StateFlow<SyncStatus> = sync.status
    val backupConfigured: Boolean = auth.isConfigured


    val ui: StateFlow<ProfileUi?> = repository.state
        .map { (it as? FinanceState.Ready)?.data?.let(ProfileUi::from) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    fun setSalary(text: String, onDone: () -> Unit) {
        val amount = parseRupees(text) ?: run { _error.value = "Enter your monthly salary"; return }
        save(onDone) { it.copy(salary = amount) }
    }

    fun setSalaryDay(day: Int, onDone: () -> Unit) = save(onDone) { it.copy(salaryDay = day) }

    /** Blank or zero removes the limit. */
    fun setLimit(text: String, onDone: () -> Unit) {
        val amount = if (text.isBlank()) null else parseRupees(text) ?: run { _error.value = "Enter an amount, or leave it empty for no limit"; return }
        viewModelScope.launch {
            runCatching { repository.setMonthlyLimit(amount) }
                .onSuccess { _error.value = null; onDone() }
                .onFailure { _error.value = it.message ?: "Couldn't save. Try again." }
        }
    }

    fun clearError() {
        _error.value = null
    }

    private fun save(onDone: () -> Unit, change: (Profile) -> Profile) {
        viewModelScope.launch {
            runCatching { repository.updateProfile(change) }
                .onSuccess { _error.value = null; onDone() }
                .onFailure { _error.value = it.message ?: "Couldn't save. Try again." }
        }
    }
}

@Composable
fun ProfileScreen(onBack: () -> Unit, viewModel: ProfileViewModel = hiltViewModel()) {
    StatusBarIcons(lightIcons = true)
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val sync by viewModel.syncStatus.collectAsStateWithLifecycle()
    val p = ui ?: return
    val c = Nummus.colors
    var editingSalary by rememberSaveable { mutableStateOf(false) }
    var editingDay by rememberSaveable { mutableStateOf(false) }
    var editingLimit by rememberSaveable { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        TitleHeader("Profile", onBack = onBack) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(c.onPrimary.copy(alpha = 0.12f)).padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(NummusIcons.Cloud, null, tint = c.gold, modifier = Modifier.size(18.dp))
                Text(backupLine(sync, viewModel.backupConfigured, System.currentTimeMillis()), style = NummusType.chip, color = c.onPrimaryMuted)
            }
        }

        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (p.isTracking) {
                Text("Monthly limit", style = NummusType.title, color = c.ink)
                SurfaceCard(Modifier.fillMaxWidth(), padding = 0) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                        BigRow("Spending limit each month", p.monthlyLimit?.formatRupees() ?: "Not set") { viewModel.clearError(); editingLimit = true }
                    }
                }
                Text(
                    p.changeNote,
                    style = NummusType.chip.copy(fontWeight = FontWeight.SemiBold), color = c.onPrimarySoft,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(c.primarySoft).padding(horizontal = 14.dp, vertical = 12.dp),
                )
                Text("This month so far", style = NummusType.title, color = c.ink, modifier = Modifier.padding(top = 6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SurfaceCard(Modifier.weight(1f), padding = 14) {
                        Column {
                            Text("Spent", style = NummusType.label.copy(fontWeight = FontWeight.SemiBold), color = c.muted)
                            Text(p.monthSpent.formatRupees(), style = NummusType.amount, color = c.ink)
                        }
                    }
                    SurfaceCard(Modifier.weight(1f), padding = 14) {
                        Column {
                            Text("Money in", style = NummusType.label.copy(fontWeight = FontWeight.SemiBold), color = c.muted)
                            Text(p.extraIncome.formatRupees(showSign = true), style = NummusType.amount, color = c.savingsText)
                        }
                    }
                }
            } else {
                Text("Salary", style = NummusType.title, color = c.ink)
                SurfaceCard(Modifier.fillMaxWidth(), padding = 0) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                        BigRow("Monthly salary", p.salary.formatRupees()) { viewModel.clearError(); editingSalary = true }
                        HorizontalDivider(color = c.divider)
                        BigRow("Salary day", "${ordinal(p.salaryDay)} of every month") { viewModel.clearError(); editingDay = true }
                    }
                }
                Text(
                    p.changeNote,
                    style = NummusType.chip.copy(fontWeight = FontWeight.SemiBold), color = c.onPrimarySoft,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(c.primarySoft).padding(horizontal = 14.dp, vertical = 12.dp),
                )

                Text("This cycle so far", style = NummusType.title, color = c.ink, modifier = Modifier.padding(top = 6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SurfaceCard(Modifier.weight(1f), padding = 14) {
                        Column {
                            Text("Extra income", style = NummusType.label.copy(fontWeight = FontWeight.SemiBold), color = c.muted)
                            Text(p.extraIncome.formatRupees(showSign = true), style = NummusType.amount, color = c.savingsText)
                        }
                    }
                    SurfaceCard(Modifier.weight(1f), padding = 14) {
                        Column {
                            Text("Pool", style = NummusType.label.copy(fontWeight = FontWeight.SemiBold), color = c.muted)
                            Text(p.pool.formatRupees(), style = NummusType.amount, color = c.ink)
                        }
                    }
                }
            }
        }
    }

    if (editingLimit) {
        TextFieldDialog(
            title = "Monthly limit",
            initial = p.monthlyLimit?.toPlainRupees().orEmpty(),
            prefix = "₹ ",
            hint = "How much you'd like to spend at most each month. Leave it empty for no limit.",
            error = error,
            numeric = true,
            onConfirm = { viewModel.setLimit(it) { editingLimit = false } },
            onDismiss = { editingLimit = false },
        )
    }

    if (editingSalary) {
        TextFieldDialog(
            title = "Monthly salary",
            initial = p.salary.toPlainRupees(),
            prefix = "₹ ",
            hint = "What lands in your account each month, after tax.",
            error = error,
            numeric = true,
            onConfirm = { viewModel.setSalary(it) { editingSalary = false } },
            onDismiss = { editingSalary = false },
        )
    }
    if (editingDay) {
        var day by rememberSaveable { mutableIntStateOf(p.salaryDay) }
        AlertDialog(
            onDismissRequest = { editingDay = false },
            title = { Text("Salary day") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("If a month is shorter, the cycle resets on its last day.", style = NummusType.body, color = c.muted)
                    DayGrid(selected = day, onSelect = { day = it })
                    error?.let { Text(it, style = NummusType.label, color = c.debtText) }
                }
            },
            confirmButton = { TextButton(onClick = { viewModel.setSalaryDay(day) { editingDay = false } }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { editingDay = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun BigRow(label: String, value: String, onClick: () -> Unit) {
    val c = Nummus.colors
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = NummusType.label.copy(fontWeight = FontWeight.SemiBold), color = c.muted)
            Text(value, style = NummusType.amount.copy(fontSize = NummusType.amount.fontSize * 1.1f), color = c.ink)
        }
        Icon(NummusIcons.Chevron, null, tint = c.muted, modifier = Modifier.size(20.dp))
    }
}
