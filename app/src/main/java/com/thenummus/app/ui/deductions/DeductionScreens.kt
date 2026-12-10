package com.thenummus.app.ui.deductions

import com.thenummus.app.domain.HomeCurrency
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.thenummus.app.domain.RecurringSchedule
import com.thenummus.app.domain.model.RecurringItem
import com.thenummus.app.domain.model.RecurringKind
import com.thenummus.app.ui.components.ChipGroup
import com.thenummus.app.ui.components.ChoiceChip
import com.thenummus.app.ui.components.DateField
import com.thenummus.app.ui.components.NummusButton
import com.thenummus.app.ui.components.SurfaceCard
import com.thenummus.app.ui.components.TitleHeader
import com.thenummus.app.ui.format.formatMoney
import com.thenummus.app.ui.format.toPlainAmount
import com.thenummus.app.ui.onboarding.DayGrid
import com.thenummus.app.ui.theme.Nummus
import com.thenummus.app.ui.theme.NummusIcons
import com.thenummus.app.ui.theme.NummusType
import com.thenummus.app.ui.theme.Radius
import com.thenummus.app.ui.theme.StatusBarIcons
import com.thenummus.app.ui.theme.categoryColor
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The icon for each kind of recurring item. */
fun RecurringKind.icon(): ImageVector = when (this) {
    RecurringKind.PAYMENT -> NummusIcons.Repeat
    RecurringKind.INSURANCE -> NummusIcons.Shield
    RecurringKind.RENEWAL -> NummusIcons.Document
    RecurringKind.SERVICE -> NummusIcons.Wrench
}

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
        TitleHeader("Recurring & renewals", onBack = onBack) {
            Row(verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f)) {
                    if (d.rows.isNotEmpty()) {
                        Text("Taken every month", style = NummusType.chip, color = c.onPrimaryMuted)
                        Text(d.perMonth.formatMoney(), style = NummusType.display.copy(fontSize = 32.sp), color = Color.White)
                    } else {
                        Text("Keeping track of", style = NummusType.chip, color = c.onPrimaryMuted)
                        Text(
                            "${d.items.size} ${if (d.items.size == 1) "thing" else "things"}",
                            style = NummusType.display.copy(fontSize = 32.sp), color = Color.White,
                        )
                    }
                }
                if (d.stillDue.isPositive) {
                    Text(
                        "${d.stillDue.formatMoney()} still due",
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
            if (d.isEmpty) {
                Text(
                    "Rent and SIPs, a gym membership, your bike's insurance and PUC, the next service: add what comes back on a date and you'll get a heads-up before it's due.",
                    style = NummusType.body, color = c.muted,
                )
            }
            val showHeadings = d.groups.size > 1 || d.groups.any { it.label != null }
            d.groups.forEach { group ->
                if (showHeadings) {
                    Text(
                        (group.label ?: "Other").uppercase(),
                        style = NummusType.tiny.copy(fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp),
                        color = c.muted,
                        modifier = Modifier.padding(start = 4.dp, top = 6.dp),
                    )
                }
                group.rows.forEach { row ->
                    when (row) {
                        is DeductionRow -> DeductionCard(row) { onEdit(row.id) }
                        is ItemRow -> ItemCard(row) { onEdit(row.id) }
                    }
                }
            }
            Text(
                "Monthly payments set to automatic are logged for you on their day. Everything else is only reminded: mark it done when it's paid, renewed or serviced.",
                style = NummusType.chip, color = c.muted, modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
            )
        }
        NummusButton(
            "Add", onClick = { onEdit(null) }, icon = NummusIcons.Plus,
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(20.dp),
        )
    }
}

private val shortMonth = DateTimeFormatter.ofPattern("MMM", Locale.ENGLISH)

@Composable
private fun DateTile(date: LocalDate, bg: Color, fg: Color) {
    Box(Modifier.size(48.dp).clip(RoundedCornerShape(16.dp)).background(bg), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(date.dayOfMonth.toString(), style = NummusType.title.copy(fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 18.sp), color = fg)
            Text(date.format(shortMonth).uppercase(), style = NummusType.tiny.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold, lineHeight = 11.sp), color = fg)
        }
    }
}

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
            when (val s = row.status) {
                is DeductionStatus.Due -> DateTile(s.date, bg, fg)
                else -> Box(Modifier.size(48.dp).clip(RoundedCornerShape(16.dp)).background(bg), contentAlignment = Alignment.Center) {
                    when (s) {
                        is DeductionStatus.Deducted -> Icon(NummusIcons.Check, null, tint = fg, modifier = Modifier.size(22.dp))
                        is DeductionStatus.StartsNext -> Icon(NummusIcons.Calendar, null, tint = fg, modifier = Modifier.size(22.dp))
                        else -> Text("II", style = NummusType.title.copy(fontWeight = FontWeight.ExtraBold), color = fg)
                    }
                }
            }
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(row.name, style = NummusType.bodyStrong, color = c.ink)
                Text(row.subtitle, style = NummusType.label, color = c.muted)
            }
            Text(row.amount.formatMoney(), style = NummusType.bodyStrong.copy(fontWeight = FontWeight.ExtraBold), color = c.ink)
        }
    }
}

@Composable
private fun ItemCard(row: ItemRow, onClick: () -> Unit) {
    val c = Nummus.colors
    SurfaceCard(Modifier.fillMaxWidth().clip(Radius.l).clickable(role = Role.Button, onClick = onClick), padding = 0) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            val (bg, fg) = when {
                row.overdue -> c.debtBg to c.debtText
                row.soon -> c.goldSoft to c.goldText
                else -> c.primarySoft to c.onPrimarySoft
            }
            DateTile(row.date, bg, fg)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(row.kind.icon(), row.kind.label, tint = c.muted, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(row.name, style = NummusType.bodyStrong, color = c.ink)
                }
                Text(row.subtitle, style = NummusType.label, color = if (row.overdue) c.debtText else c.muted)
            }
            row.amount?.let { Text(it.formatMoney(), style = NummusType.bodyStrong.copy(fontWeight = FontWeight.ExtraBold), color = c.ink) }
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
    var markingDone by rememberSaveable { mutableStateOf(false) }
    val farPast = state.today.minusYears(20)
    val farFuture = state.today.plusYears(30)

    Column(Modifier.fillMaxSize().imePadding()) {
        TitleHeader(if (state.isNew) "Add something" else f.name.ifBlank { "Edit" }, onBack = onDone)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            state.item?.let { item ->
                DueCard(item, state.today, onMarkDone = { markingDone = true }, onSkip = viewModel::skip)
            }

            Field("What is it") {
                ChipGroup {
                    RecurringKind.entries.forEach { k ->
                        ChoiceChip(k.label, f.kind == k, { viewModel.setKind(k) }, icon = k.icon())
                    }
                }
            }
            Field("Name") {
                Input(f.name, viewModel::setName, namePlaceholder(f.kind), capitalize = true)
            }
            Field("Belongs to (optional)") {
                Input(f.group, viewModel::setGroup, "Bike, Car, Home, Me…", capitalize = true)
                val others = state.groups.filterNot { it.equals(f.group.trim(), ignoreCase = true) }
                if (others.isNotEmpty()) {
                    ChipGroup { others.forEach { g -> ChoiceChip(g, false, { viewModel.setGroup(g) }) } }
                }
            }
            Field(if (f.isAutomatic) "Amount every month" else f.kind.amountLabel()) {
                Input(f.amountText, viewModel::setAmount, "0", prefix = HomeCurrency.current.symbol + " ", numeric = true)
            }
            Field("How often") {
                ChipGroup {
                    EVERY_CHOICES.forEach { m -> ChoiceChip(everyChip(m), !f.custom && f.everyMonths == m, { viewModel.setEvery(m) }) }
                    ChoiceChip("Other", f.custom, viewModel::setCustomEvery)
                }
                if (f.custom) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Every", style = NummusType.bodyStrong, color = c.ink)
                        Box(Modifier.width(90.dp)) { Input(f.customText, viewModel::setCustomText, "2", numeric = true) }
                        ChoiceChip("months", !f.customYears, { viewModel.setCustomYears(false) })
                        ChoiceChip("years", f.customYears, { viewModel.setCustomYears(true) })
                    }
                }
            }
            if (f.kind == RecurringKind.PAYMENT && f.resolvedEvery == 1) {
                SwitchRow(
                    "Take it automatically",
                    if (f.automatic) "Logged for you on its day each month, like rent or a SIP." else "Only reminded; you mark it paid yourself.",
                    f.automatic, viewModel::setAutomatic,
                )
            }
            if (f.isAutomatic) {
                Field("Day of the month") { DayGrid(selected = f.day, onSelect = viewModel::setDay) }
            } else {
                if (f.kind == RecurringKind.INSURANCE) {
                    Field("Insurer (optional)") { Input(f.insurer, viewModel::setInsurer, "Acko, HDFC Ergo…", capitalize = true) }
                    Field("Policy number (optional)") { Input(f.policyNumber, viewModel::setPolicyNumber, "") }
                    Field("Cover started (optional)") {
                        DateField(f.coverStart, viewModel::setCoverStart, farPast, state.today.plusYears(1))
                    }
                }
                Field(dateLabel(f.kind)) {
                    DateField(f.nextDate, viewModel::setNextDate, farPast, farFuture)
                }
                Field("Remind me") {
                    ChipGroup {
                        REMIND_CHOICES.forEach { d -> ChoiceChip(remindChip(d), f.remindDays == d, { viewModel.setRemindDays(d) }) }
                    }
                    Text("And again on the day, at your reminder time.", style = NummusType.label, color = c.muted)
                }
            }
            Field(if (f.isAutomatic) "Paid with" else "Paid with (when you mark it done)") {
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
            if (f.isAutomatic && !state.isNew) {
                SwitchRow("Active", "Pause it to stop it for now without losing it.", f.active, viewModel::setActive)
            }
            state.item?.takeIf { it.history.isNotEmpty() }?.let { History(it, state.today) }
            if (!state.isNew) {
                Text(
                    "Delete",
                    style = NummusType.bodyStrong, color = c.debtText,
                    modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button) { confirmingDelete = true }.padding(vertical = 8.dp),
                )
            }
            state.error?.let { Text(it, style = NummusType.body, color = c.debtText) }
        }
        NummusButton(
            if (state.isNew) "Add" else "Save changes",
            onClick = viewModel::save,
            enabled = f.isValid && !state.saving,
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(20.dp),
        )
    }

    if (confirmingDelete) {
        AlertDialog(
            onDismissRequest = { confirmingDelete = false },
            title = { Text("Delete ${f.name.ifBlank { "this" }}?") },
            text = { Text("You won't be reminded about it again. Expenses it already logged stay in your history.") },
            confirmButton = { TextButton(onClick = { confirmingDelete = false; viewModel.delete() }) { Text("Delete", color = c.debtText) } },
            dismissButton = { TextButton(onClick = { confirmingDelete = false }) { Text("Cancel") } },
        )
    }

    val item = state.item
    if (markingDone && item != null) {
        MarkDoneDialog(
            item = item,
            today = state.today,
            earliest = state.earliestDone,
            suggest = viewModel::suggestions,
            saving = state.saving,
            onConfirm = { doneOn, amount, next, note, coverStart ->
                viewModel.markDone(doneOn, amount, next, note, coverStart) { markingDone = false }
            },
            onDismiss = { markingDone = false },
        )
    }
}

/** At the top of a saved item: when it's due, with Mark done and Skip. */
@Composable
private fun DueCard(item: RecurringItem, today: LocalDate, onMarkDone: () -> Unit, onSkip: () -> Unit) {
    val c = Nummus.colors
    val overdue = RecurringSchedule.isOverdue(item, today)
    Column(
        Modifier.fillMaxWidth().clip(Radius.l).background(if (overdue) c.debtBg else c.goldSoft).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(item.kind.icon(), null, tint = if (overdue) c.debtText else c.goldText, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    dueText(item, today).replaceFirstChar { it.uppercase() },
                    style = NummusType.bodyStrong, color = if (overdue) c.debtText else c.goldText,
                )
                Text(item.nextDate.format(DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", Locale.ENGLISH)), style = NummusType.label, color = c.muted)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            NummusButton("Mark ${item.kind.doneVerb().lowercase()}", onClick = onMarkDone, icon = NummusIcons.Check, modifier = Modifier.weight(1f))
            TextButton(onClick = onSkip) { Text("Skip this time", color = c.ink) }
        }
    }
}

@Composable
private fun History(item: RecurringItem, today: LocalDate) {
    val c = Nummus.colors
    Field("History") {
        SurfaceCard(Modifier.fillMaxWidth()) {
            item.history.asReversed().forEachIndexed { i, r ->
                if (i > 0) Spacer(Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.Top) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (r.skipped) "Skipped · ${r.date.shortDate(today)}" else "${item.kind.doneVerb()} · ${r.date.shortDate(today)}",
                            style = NummusType.bodyStrong, color = if (r.skipped) c.muted else c.ink,
                        )
                        val detail = listOfNotNull(
                            if (r.coverStart != null && r.coverEnd != null) "Covers ${r.coverStart.shortDate(today)} – ${r.coverEnd.shortDate(today)}" else null,
                            r.note.takeIf { it.isNotBlank() },
                        )
                        if (detail.isNotEmpty()) Text(detail.joinToString(" · "), style = NummusType.label, color = c.muted)
                    }
                    r.amount?.let { Text(it.formatMoney(), style = NummusType.bodyStrong, color = c.ink) }
                }
            }
        }
    }
}

/** Confirms the date, amount and next date (cover dates for insurance) before marking an item done. */
@Composable
private fun MarkDoneDialog(
    item: RecurringItem,
    today: LocalDate,
    earliest: LocalDate,
    suggest: (RecurringItem, LocalDate) -> Pair<LocalDate, LocalDate>,
    saving: Boolean,
    onConfirm: (LocalDate, String, LocalDate, String, LocalDate?) -> Unit,
    onDismiss: () -> Unit,
) {
    val c = Nummus.colors
    val insurance = item.kind == RecurringKind.INSURANCE
    var doneOn by rememberSaveable { mutableStateOf(today) }
    var amount by rememberSaveable { mutableStateOf(item.amount?.toPlainAmount().orEmpty()) }
    var next by rememberSaveable { mutableStateOf(suggest(item, today).first) }
    var coverStart by rememberSaveable { mutableStateOf(suggest(item, today).second) }
    var nextTouched by rememberSaveable { mutableStateOf(false) }
    var note by rememberSaveable { mutableStateOf("") }
    val valid = next.isAfter(doneOn) && (amount.isBlank() || com.thenummus.app.ui.format.parseAmount(amount) != null) &&
        (!insurance || next.isAfter(coverStart))

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${item.kind.doneVerb()}: ${item.name}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Field("On") {
                    DateField(doneOn, { d ->
                        doneOn = d
                        if (!nextTouched) suggest(item, d).let { (n, s) -> next = n; coverStart = s }
                    }, earliest, today)
                }
                Field(if (insurance) "Premium paid" else "Amount (leave empty if nothing was paid)") {
                    Input(amount, { v -> amount = v.filter { ch -> ch.isDigit() || ch == '.' || ch == ',' } }, "0", prefix = HomeCurrency.current.symbol + " ", numeric = true)
                }
                if (insurance) {
                    Field("New cover from") { DateField(coverStart, { coverStart = it; nextTouched = true }, today.minusYears(2), today.plusYears(2)) }
                    Field("Until") { DateField(next, { next = it; nextTouched = true }, today, today.plusYears(30)) }
                } else {
                    Field(if (item.kind == RecurringKind.RENEWAL) "Now expires on" else "Next due") {
                        DateField(next, { next = it; nextTouched = true }, today, today.plusYears(30))
                    }
                }
                if (item.kind == RecurringKind.SERVICE || item.kind == RecurringKind.RENEWAL) {
                    Field("Note (optional)") {
                        Input(note, { note = it.take(80) }, if (item.kind == RecurringKind.SERVICE) "Oil change, brake pads…" else "")
                    }
                }
                Text("An amount is logged as an expense on that day.", style = NummusType.label, color = c.muted)
            }
        },
        confirmButton = {
            TextButton(enabled = valid && !saving, onClick = { onConfirm(doneOn, amount, next, note, if (insurance) coverStart else null) }) {
                Text("Mark ${item.kind.doneVerb().lowercase()}")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

private fun namePlaceholder(kind: RecurringKind) = when (kind) {
    RecurringKind.PAYMENT -> "Rent, gym, Prime, school fees…"
    RecurringKind.INSURANCE -> "Bike insurance, health cover…"
    RecurringKind.RENEWAL -> "PUC, passport, driving licence…"
    RecurringKind.SERVICE -> "Bike service, AC service…"
}

private fun dateLabel(kind: RecurringKind) = when (kind) {
    RecurringKind.PAYMENT -> "Next due"
    RecurringKind.INSURANCE -> "Cover ends"
    RecurringKind.RENEWAL -> "Expires on"
    RecurringKind.SERVICE -> "Next service"
}

private fun everyChip(months: Int) = when (months) {
    1 -> "Monthly"
    12 -> "Yearly"
    else -> "$months months"
}

private fun remindChip(days: Int) = when (days) {
    1 -> "1 day before"
    7 -> "1 week before"
    else -> "$days days before"
}

@Composable
private fun SwitchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val c = Nummus.colors
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = NummusType.bodyStrong, color = c.ink)
            Text(subtitle, style = NummusType.label, color = c.muted)
        }
        Switch(
            checked = checked, onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedTrackColor = c.primary, checkedThumbColor = Color.White),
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
