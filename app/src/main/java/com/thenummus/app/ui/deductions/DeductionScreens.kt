package com.thenummus.app.ui.deductions

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.thenummus.app.ui.components.ChipGroup
import com.thenummus.app.ui.components.ChoiceChip
import com.thenummus.app.ui.components.NummusButton
import com.thenummus.app.ui.components.SurfaceCard
import com.thenummus.app.ui.components.TitleHeader
import com.thenummus.app.ui.format.formatRupees
import com.thenummus.app.ui.onboarding.DayGrid
import com.thenummus.app.ui.theme.Nummus
import com.thenummus.app.ui.theme.NummusIcons
import com.thenummus.app.ui.theme.NummusType
import com.thenummus.app.ui.theme.Radius
import com.thenummus.app.ui.theme.StatusBarIcons
import com.thenummus.app.ui.theme.categoryColor
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun DeductionsScreen(
    onBack: () -> Unit,
    onEdit: (String?) -> Unit,
    viewModel: DeductionsViewModel = hiltViewModel(),
) {
    StatusBarIcons(lightIcons = true)
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val d = ui ?: return
    val c = Nummus.colors

    Column(Modifier.fillMaxSize()) {
        TitleHeader("Fixed deductions", onBack = onBack) {
            Row(verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f)) {
                    Text("Every month", style = NummusType.chip, color = c.onPrimaryMuted)
                    Text(d.perMonth.formatRupees(), style = NummusType.display.copy(fontSize = 32.sp), color = Color.White)
                }
                if (d.stillDue.isPositive) {
                    Text(
                        "${d.stillDue.formatRupees()} still due",
                        style = NummusType.chip.copy(fontWeight = FontWeight.Bold), color = c.gold,
                        modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = 0.14f)).padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
            }
        }

        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, top = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (d.rows.isEmpty()) {
                Text(
                    "Rent, SIPs, subscriptions: add what leaves your account every month and it's logged for you on its day.",
                    style = NummusType.body, color = c.muted,
                )
            }
            d.rows.forEach { row -> DeductionCard(row) { onEdit(row.id) } }
            Text(
                "Deducted automatically on their day, once a month. Delete an auto entry and it won't come back until next month's.",
                style = NummusType.chip, color = c.muted, modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
            )
        }
        NummusButton(
            "Add a fixed deduction", onClick = { onEdit(null) }, icon = NummusIcons.Plus,
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(20.dp),
        )
    }
}

private val shortMonth = DateTimeFormatter.ofPattern("MMM", Locale.ENGLISH)

@Composable
private fun DeductionCard(row: DeductionRow, onClick: () -> Unit) {
    val c = Nummus.colors
    SurfaceCard(
        Modifier.fillMaxWidth().clip(Radius.l).clickable(role = Role.Button, onClick = onClick)
            .alpha(if (row.status == DeductionStatus.Paused) 0.6f else 1f),
        padding = 0,
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            val (bg, fg) = when (row.status) {
                is DeductionStatus.Due -> c.goldSoft to c.goldText
                is DeductionStatus.Deducted -> c.savingsBg to c.savingsText
                is DeductionStatus.StartsNext -> c.primarySoft to c.onPrimarySoft
                DeductionStatus.Paused -> c.background to c.muted
            }
            Box(Modifier.size(48.dp).clip(RoundedCornerShape(16.dp)).background(bg), contentAlignment = Alignment.Center) {
                when (val s = row.status) {
                    is DeductionStatus.Due -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(s.date.dayOfMonth.toString(), style = NummusType.title.copy(fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 18.sp), color = fg)
                        Text(s.date.format(shortMonth).uppercase(), style = NummusType.tiny.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold, lineHeight = 11.sp), color = fg)
                    }
                    is DeductionStatus.Deducted -> Icon(NummusIcons.Check, null, tint = fg, modifier = Modifier.size(22.dp))
                    is DeductionStatus.StartsNext -> Icon(NummusIcons.Calendar, null, tint = fg, modifier = Modifier.size(22.dp))
                    DeductionStatus.Paused -> Text("II", style = NummusType.title.copy(fontWeight = FontWeight.ExtraBold), color = fg)
                }
            }
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(row.name, style = NummusType.bodyStrong, color = c.ink)
                Text(row.subtitle, style = NummusType.label, color = c.muted)
            }
            Text(row.amount.formatRupees(), style = NummusType.bodyStrong.copy(fontWeight = FontWeight.ExtraBold), color = c.ink)
        }
    }
}

@Composable
fun DeductionEditScreen(onDone: () -> Unit, viewModel: DeductionEditViewModel = hiltViewModel()) {
    StatusBarIcons(lightIcons = true)
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.finished.collect { onDone() } }
    val state = ui ?: return
    val f = state.form
    val c = Nummus.colors
    var confirmingDelete by rememberSaveable { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().imePadding()) {
        TitleHeader(if (state.isNew) "New deduction" else "Edit deduction", onBack = onDone)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Field("Name") {
                Input(f.name, viewModel::setName, "Rent, SIP, Netflix…", capitalize = true)
            }
            Field("Amount every month") {
                Input(f.amountText, viewModel::setAmount, "0", prefix = "₹ ", numeric = true)
            }
            Field("Day of the month") {
                DayGrid(selected = f.day, onSelect = viewModel::setDay)
            }
            Field("Paid with") {
                ChipGroup {
                    state.methods.forEach { m ->
                        ChoiceChip(m.name, f.paymentMethodId == m.id, { viewModel.setMethod(m.id) }, icon = if (m.isCreditCard) NummusIcons.Card else null)
                    }
                }
                if (!state.isTracking && state.methods.firstOrNull { it.id == f.paymentMethodId }?.isCreditCard == true) {
                    Text("Paid by card, so it goes on your Card dashboard instead of lowering your salary %.", style = NummusType.label, color = c.muted)
                }
            }
            Field("Category (optional)") {
                ChipGroup {
                    state.categories.forEach { opt ->
                        ChoiceChip(opt.category.name, f.categoryId == opt.category.id, { viewModel.setCategory(opt.category.id) }, dot = categoryColor(opt.colorIndex))
                    }
                }
            }
            if (!state.isNew) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Active", style = NummusType.bodyStrong, color = c.ink)
                        Text("Pause it to stop it for now without losing it.", style = NummusType.label, color = c.muted)
                    }
                    Switch(
                        checked = f.active, onCheckedChange = viewModel::setActive,
                        colors = SwitchDefaults.colors(checkedTrackColor = c.primary, checkedThumbColor = Color.White),
                    )
                }
                Text(
                    "Delete deduction",
                    style = NummusType.bodyStrong, color = c.debtText,
                    modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button) { confirmingDelete = true }.padding(vertical = 8.dp),
                )
            }
            state.error?.let { Text(it, style = NummusType.body, color = c.debtText) }
        }
        NummusButton(
            if (state.isNew) "Add deduction" else "Save changes",
            onClick = viewModel::save,
            enabled = f.isValid && !state.saving,
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(20.dp),
        )
    }

    if (confirmingDelete) {
        AlertDialog(
            onDismissRequest = { confirmingDelete = false },
            title = { Text("Delete ${f.name.ifBlank { "this deduction" }}?") },
            text = { Text("It won't be deducted again. Entries it already made stay in your history.") },
            confirmButton = { TextButton(onClick = { confirmingDelete = false; viewModel.delete() }) { Text("Delete", color = c.debtText) } },
            dismissButton = { TextButton(onClick = { confirmingDelete = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun Field(label: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, style = NummusType.chip.copy(fontWeight = FontWeight.Bold), color = Nummus.colors.ink)
        content()
    }
}

@Composable
private fun Input(
    value: String,
    onChange: (String) -> Unit,
    placeholder: String,
    prefix: String? = null,
    numeric: Boolean = false,
    capitalize: Boolean = false,
) {
    val c = Nummus.colors
    Row(
        Modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(14.dp)).background(c.surface)
            .border(1.5.dp, c.outline, RoundedCornerShape(14.dp)).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        prefix?.let { Text(it, style = NummusType.amount, color = c.muted) }
        BasicTextField(
            value = value,
            onValueChange = onChange,
            textStyle = (if (numeric) NummusType.amount else NummusType.bodyStrong).copy(color = c.ink),
            cursorBrush = SolidColor(c.primary),
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                keyboardType = if (numeric) KeyboardType.Decimal else KeyboardType.Text,
                capitalization = if (capitalize) KeyboardCapitalization.Words else KeyboardCapitalization.None,
            ),
            modifier = Modifier.weight(1f),
            decorationBox = { inner ->
                if (value.isEmpty()) Text(placeholder, style = if (numeric) NummusType.amount else NummusType.body, color = c.muted)
                inner()
            },
        )
    }
}
