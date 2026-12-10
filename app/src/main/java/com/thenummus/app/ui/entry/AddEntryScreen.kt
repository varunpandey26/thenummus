package com.thenummus.app.ui.entry

import kotlinx.coroutines.launch
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Animatable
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.thenummus.app.domain.model.EntryType
import com.thenummus.app.ui.components.ChipGroup
import com.thenummus.app.ui.components.ChoiceChip
import com.thenummus.app.ui.components.IconAction
import com.thenummus.app.ui.components.NummusButton
import com.thenummus.app.ui.format.dayMonth
import com.thenummus.app.ui.format.formatMoney
import com.thenummus.app.ui.theme.Nummus
import com.thenummus.app.ui.theme.NummusIcons
import com.thenummus.app.ui.theme.NummusType
import com.thenummus.app.ui.theme.StatusBarIcons
import com.thenummus.app.ui.theme.categoryColor
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.math.roundToInt

private val typeLabels = listOf(
    EntryType.EXPENSE to "Expense",
    EntryType.INCOME to "Income",
    EntryType.REFUND to "Refund",
    EntryType.CARD_BILL_PAYMENT to "Card bill",
)

/**
 * The Add / Edit entry form. Full screen in the app; with [sheet] it sizes to its content for the
 * Quick add sheet that opens over the home screen. [onSaved] gets the amount after a save.
 */
@Composable
fun AddEntryScreen(
    onDone: () -> Unit,
    viewModel: AddEntryViewModel = hiltViewModel(),
    sheet: Boolean = false,
    onSaved: (com.thenummus.app.domain.model.Money) -> Unit = {},
) {
    if (!sheet) StatusBarIcons(lightIcons = Nummus.colors.isDark)
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.finished.collect { saved -> saved?.let(onSaved); onDone() } }
    val state = ui ?: return
    val f = state.form
    val c = Nummus.colors
    var pickingDate by rememberSaveable { mutableStateOf(false) }
    val amountFocus = remember { FocusRequester() }
    var confirmingDelete by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { if (!state.isEditing) amountFocus.requestFocus() }

    // Pull the top of the form down to close it: the form follows the thumb, and closes once
    // pulled far enough; let go before that and it springs back.
    val pull = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val closesAt = with(LocalDensity.current) { 110.dp.toPx() }
    val pullToClose = Modifier.pointerInput(onDone) {
        detectVerticalDragGestures(
            onDragEnd = {
                if (pull.value >= closesAt) onDone()
                else scope.launch { pull.animateTo(0f, spring(dampingRatio = 0.7f)) }
            },
            onDragCancel = { scope.launch { pull.animateTo(0f) } },
        ) { change, dy ->
            change.consume()
            scope.launch { pull.snapTo((pull.value + dy).coerceAtLeast(0f)) }
        }
    }

    Column(
        (if (sheet) Modifier.fillMaxWidth() else Modifier.fillMaxSize().statusBarsPadding())
            .graphicsLayer { translationY = pull.value }
            .background(c.background)
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // A small handle says the top can be pulled down; it and the title row take the pull.
        Column(pullToClose, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Box(Modifier.size(width = 36.dp, height = 4.dp).clip(RoundedCornerShape(2.dp)).background(c.muted.copy(alpha = 0.4f)))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconAction(NummusIcons.Close, "Close", onDone, tint = c.ink, background = c.surface)
            Text(
                if (state.isEditing) "Edit entry" else "Add entry",
                style = NummusType.screenTitle.copy(fontSize = 20.sp), color = c.ink, textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f),
            )
            if (state.isEditing) {
                Text(
                    "Delete",
                    style = NummusType.chip.copy(fontWeight = FontWeight.Bold), color = c.debtText,
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(enabled = !state.saving, role = Role.Button) { confirmingDelete = true }
                        .padding(horizontal = 6.dp, vertical = 12.dp),
                )
            } else {
                Spacer(Modifier.width(44.dp))
            }
        }
        }

        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(c.primarySoft).padding(4.dp).selectableGroup(),
        ) {
            typeLabels.forEach { (type, label) ->
                val on = f.type == type
                Box(
                    Modifier
                        .weight(1f)
                        .height(40.dp)
                        .then(if (on) Modifier.shadow(2.dp, RoundedCornerShape(11.dp)) else Modifier)
                        .clip(RoundedCornerShape(11.dp))
                        .background(if (on) c.surface else Color.Transparent)
                        .selectable(on, role = Role.Tab) { viewModel.setType(type) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(label, style = NummusType.chip.copy(fontWeight = FontWeight.Bold), color = if (on) c.ink else c.onPrimarySoft)
                }
            }
        }

        Column(
            // In the sheet it takes only the room it needs, and scrolls once the sheet is full height.
            Modifier.weight(1f, fill = !sheet).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Amount", style = NummusType.label, color = c.muted)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(state.typingIn.symbol, style = NummusType.display.copy(fontSize = 32.sp), color = c.muted)
                    Spacer(Modifier.width(4.dp))
                    BasicTextField(
                        value = f.amountText,
                        onValueChange = viewModel::setAmount,
                        textStyle = NummusType.display.copy(fontSize = 52.sp, color = c.ink, letterSpacing = (-2).sp),
                        cursorBrush = SolidColor(c.primary),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                        singleLine = true,
                        modifier = Modifier.widthIn(min = 60.dp, max = 260.dp).focusRequester(amountFocus).semantics { contentDescription = "Amount in " + state.typingIn.name },
                        decorationBox = { inner ->
                            if (f.amountText.isEmpty()) Text("0", style = NummusType.display.copy(fontSize = 52.sp), color = c.outline)
                            inner()
                        },
                    )
                }
                state.abroad?.let { local ->
                    // Abroad: type what you paid in the local currency; it's saved in the home one.
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                        ChoiceChip("${state.home.flag} ${state.home.code}", selected = state.typingIn.code == state.home.code, onClick = { viewModel.setInLocal(false) })
                        ChoiceChip("${local.flag} ${local.code}", selected = state.typingIn.code == local.code, onClick = { viewModel.setInLocal(true) })
                    }
                    state.inHome?.let { Text(it, style = NummusType.body, color = c.muted, modifier = Modifier.padding(top = 6.dp)) }
                }
                // The widget sheet opens without the app lock, so it shows nothing about the budget.
                if (!sheet) PreviewLine(state)
            }

            if (f.needsPaymentMethod) {
                Section(if (f.type == EntryType.CARD_BILL_PAYMENT) "Paid the bill from" else "How did you pay?") {
                    ChipGroup {
                        state.methods.forEach { m ->
                            ChoiceChip(
                                m.name, selected = f.paymentMethodId == m.id, onClick = { viewModel.setMethod(m.id) },
                                icon = if (m.isCreditCard) NummusIcons.Card else null,
                            )
                        }
                    }
                }
            }

            if (f.needsCategory) {
                Section(if (f.type == EntryType.REFUND) "Refund for" else "What was it for?") {
                    ChipGroup {
                        state.categories.forEach { opt ->
                            ChoiceChip(
                                opt.category.name, selected = f.categoryId == opt.category.id,
                                onClick = { viewModel.setCategory(opt.category.id) }, dot = categoryColor(opt.colorIndex),
                            )
                        }
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    Modifier
                        .weight(1f)
                        .height(52.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(c.surface)
                        .border(1.5.dp, c.outline, RoundedCornerShape(14.dp))
                        .clickable(onClickLabel = "Change date", role = Role.Button) { pickingDate = true },
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(NummusIcons.Calendar, null, tint = c.ink, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (f.date == state.today) "Today" else f.date.dayMonth(), style = NummusType.chip.copy(fontSize = 14.sp), color = c.ink)
                }
                Box(
                    Modifier
                        .weight(1.4f)
                        .height(52.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(c.surface)
                        .border(1.5.dp, c.outline, RoundedCornerShape(14.dp))
                        .padding(horizontal = 14.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    BasicTextField(
                        value = f.note,
                        onValueChange = viewModel::setNote,
                        textStyle = NummusType.body.copy(color = c.ink),
                        cursorBrush = SolidColor(c.primary),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Note" },
                        decorationBox = { inner ->
                            if (f.note.isEmpty()) Text("Add a note", style = NummusType.body, color = c.muted)
                            inner()
                        },
                    )
                }
            }

            state.error?.let { Text(it, style = NummusType.body, color = c.debtText) }
        }

        NummusButton(
            text = if (state.isEditing) "Save changes" else f.amount?.let { "Save ${it.formatMoney()}" } ?: "Save",
            onClick = viewModel::save,
            modifier = Modifier.fillMaxWidth(),
            enabled = state.canSave,
        )
    }

    if (confirmingDelete) {
        AlertDialog(
            onDismissRequest = { confirmingDelete = false },
            title = { Text("Delete this entry?") },
            text = { Text("${f.amount?.formatMoney() ?: "It"} will be removed. This can't be undone.") },
            confirmButton = {
                TextButton(onClick = { confirmingDelete = false; viewModel.delete() }) { Text("Delete", color = c.debtText) }
            },
            dismissButton = { TextButton(onClick = { confirmingDelete = false }) { Text("Cancel") } },
        )
    }

    if (pickingDate) {
        EntryDatePicker(
            selected = f.date,
            earliest = state.earliestDate,
            latest = state.today,
            onPick = { viewModel.setDate(it); pickingDate = false },
            onDismiss = { pickingDate = false },
        )
    }
}

@Composable
private fun PreviewLine(state: AddEntryUi) {
    state.trackingPreview?.let {
        Text(it, style = NummusType.label, color = Nummus.colors.muted, textAlign = TextAlign.Center)
        return
    }
    if (state.isTracking) return
    val after = state.fractionAfter ?: return
    val now = (state.fractionNow * 100).roundToInt()
    val next = (after * 100).roundToInt()
    val text = when {
        state.form.type == EntryType.EXPENSE &&
            state.methods.firstOrNull { it.id == state.form.paymentMethodId }?.isCreditCard == true ->
            "Card spend: goes to your Card dashboard, salary stays at $now%"
        next < 0 -> "$now% → over by ${-next}% after this"
        else -> "$now% → $next% left after this"
    }
    Text(text, style = NummusType.label, color = Nummus.colors.muted, textAlign = TextAlign.Center)
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = NummusType.chip.copy(fontWeight = FontWeight.Bold), color = Nummus.colors.ink)
        content()
    }
}

@Composable
private fun EntryDatePicker(
    selected: LocalDate,
    earliest: LocalDate,
    latest: LocalDate,
    onPick: (LocalDate) -> Unit,
    onDismiss: () -> Unit,
) = com.thenummus.app.ui.components.NummusDatePicker(selected, earliest, latest, onPick, onDismiss)
