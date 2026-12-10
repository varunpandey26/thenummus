package com.thenummus.app.ui.settings

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.thenummus.app.ui.components.SurfaceCard
import com.thenummus.app.ui.theme.Nummus
import com.thenummus.app.ui.theme.NummusIcons
import com.thenummus.app.ui.theme.NummusType
import kotlinx.coroutines.launch

/**
 * A small caps heading above a group of settings, with an optional quiet [icon] before it and an
 * eye at the far end that shows [info] in a tooltip (so the explanation doesn't sit under the group).
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun GroupLabel(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector? = null, info: String? = null) {
    val c = Nummus.colors
    // Clear space above, so a heading reads as the start of a new group, not the end of the last group.
    Row(Modifier.fillMaxWidth().padding(start = 4.dp, top = 14.dp).heightIn(min = 24.dp), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) {
            Icon(icon, null, tint = c.muted, modifier = Modifier.size(14.dp))
            androidx.compose.foundation.layout.Spacer(Modifier.size(6.dp))
        }
        Text(text.uppercase(), style = NummusType.label.copy(fontWeight = FontWeight.Bold), color = c.muted, modifier = Modifier.weight(1f))
        if (info != null) {
            val tip = androidx.compose.material3.rememberTooltipState(isPersistent = true)
            val scope = androidx.compose.runtime.rememberCoroutineScope()
            androidx.compose.material3.TooltipBox(
                positionProvider = androidx.compose.material3.TooltipDefaults.rememberPlainTooltipPositionProvider(),
                tooltip = { PlainTooltip { Text(info, style = NummusType.label) } },
                state = tip,
            ) {
                androidx.compose.foundation.layout.Box(
                    Modifier.size(32.dp).clip(RoundedCornerShape(10.dp))
                        .clickable(role = Role.Button, onClickLabel = "Show what this is") { scope.launch { tip.show() } },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(NummusIcons.Eye, "About ", tint = c.muted, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

/** A white card of rows separated by hairlines. */
@Composable
fun SettingsGroup(rows: List<@Composable () -> Unit>) {
    SurfaceCard(Modifier.fillMaxWidth(), padding = 0) {
        Column(Modifier.padding(horizontal = 14.dp)) {
            rows.forEachIndexed { i, row ->
                if (i > 0) HorizontalDivider(color = Nummus.colors.divider)
                row()
            }
        }
    }
}

/** One tappable row: a title, an optional value on the right, and a chevron. */
@Composable
fun SettingsRow(title: String, value: String? = null, onClick: () -> Unit) {
    val c = Nummus.colors
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(role = Role.Button, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(title, style = NummusType.bodyStrong.copy(fontWeight = FontWeight.SemiBold), color = c.ink, modifier = Modifier.weight(1f))
        value?.let { Text(it, style = NummusType.chip, color = c.muted) }
        Icon(NummusIcons.Chevron, null, tint = c.muted, modifier = Modifier.size(18.dp))
    }
}

/** A dialog with one text field, used for amounts and names. */
@Composable
fun TextFieldDialog(
    title: String,
    initial: String,
    confirmLabel: String = "Save",
    prefix: String? = null,
    hint: String? = null,
    error: String? = null,
    numeric: Boolean = false,
    /** Longest text allowed. Names stay short; API keys need more room. */
    maxLength: Int = 40,
    /** Off for keys and codes, so the keyboard doesn't "fix" them. */
    autoCorrect: Boolean = true,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
    extra: @Composable ColumnScope.() -> Unit = {},
) {
    val c = Nummus.colors
    var text by rememberSaveable { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                hint?.let { Text(it, style = NummusType.body, color = c.muted) }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .border(1.5.dp, c.outline, RoundedCornerShape(14.dp))
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    prefix?.let { Text(it, style = NummusType.amount, color = c.muted) }
                    BasicTextField(
                        value = text,
                        onValueChange = { v -> text = if (numeric) v.filter { it.isDigit() || it == '.' || it == ',' } else v.take(maxLength) },
                        textStyle = (if (numeric) NummusType.amount else NummusType.bodyStrong).copy(color = c.ink),
                        cursorBrush = SolidColor(c.primary),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = if (numeric) KeyboardType.Decimal else if (autoCorrect) KeyboardType.Text else KeyboardType.Ascii,
                            autoCorrectEnabled = autoCorrect,
                        ),
                        modifier = Modifier.weight(1f),
                    )
                }
                extra()
                error?.let { Text(it, style = NummusType.label, color = c.debtText) }
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(text) }) { Text(confirmLabel) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Pick one of a few options; choosing closes the dialog. */
@Composable
fun <T> ChoiceDialog(
    title: String,
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onChoose: (T) -> Unit,
    onDismiss: () -> Unit,
) {
    val c = Nummus.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.selectableGroup()) {
                options.forEach { option ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .selectable(option == selected, role = Role.RadioButton) { onChoose(option) },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = option == selected, onClick = null,
                            colors = RadioButtonDefaults.colors(selectedColor = c.primary, unselectedColor = c.muted),
                        )
                        Text(label(option), style = NummusType.bodyStrong, color = c.ink, modifier = Modifier.padding(start = 12.dp))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** A row with an on/off switch. */
@Composable
fun SettingsSwitchRow(title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val c = Nummus.colors
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(checked, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = NummusType.bodyStrong.copy(fontWeight = FontWeight.SemiBold), color = c.ink, modifier = Modifier.weight(1f))
        Switch(
            checked = checked, onCheckedChange = null,
            colors = SwitchDefaults.colors(checkedTrackColor = c.primary, checkedThumbColor = Color.White),
        )
    }
}