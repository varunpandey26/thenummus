package com.thenummus.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.thenummus.app.ui.theme.Nummus
import com.thenummus.app.ui.theme.NummusIcons
import com.thenummus.app.ui.theme.NummusType
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

private val fullDate = DateTimeFormatter.ofPattern("EEE, d MMM yyyy", Locale.ENGLISH)

/** A field showing a date; tapping it opens a calendar limited to [earliest]..[latest]. */
@Composable
fun DateField(
    date: LocalDate?,
    onPick: (LocalDate) -> Unit,
    earliest: LocalDate,
    latest: LocalDate,
    placeholder: String = "Pick a date",
    modifier: Modifier = Modifier,
) {
    val c = Nummus.colors
    var picking by rememberSaveable { mutableStateOf(false) }
    Row(
        modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(14.dp)).background(c.surface)
            .border(1.5.dp, c.outline, RoundedCornerShape(14.dp))
            .clickable(role = Role.Button) { picking = true }
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            date?.format(fullDate) ?: placeholder,
            style = if (date != null) NummusType.bodyStrong else NummusType.body,
            color = if (date != null) c.ink else c.muted,
            modifier = Modifier.weight(1f),
        )
        Icon(NummusIcons.Calendar, null, tint = c.muted, modifier = Modifier.size(20.dp))
    }
    if (picking) {
        NummusDatePicker(
            selected = (date ?: LocalDate.now()).coerceIn(earliest, latest),
            earliest = earliest,
            latest = latest,
            onPick = { picking = false; onPick(it) },
            onDismiss = { picking = false },
        )
    }
}

/** The calendar dialog, limited to [earliest]..[latest]. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NummusDatePicker(
    selected: LocalDate,
    earliest: LocalDate,
    latest: LocalDate,
    onPick: (LocalDate) -> Unit,
    onDismiss: () -> Unit,
) {
    fun LocalDate.millis() = atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    val range = earliest.millis()..latest.millis()
    val picker = rememberDatePickerState(
        initialSelectedDateMillis = selected.millis(),
        yearRange = earliest.year..latest.year,
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis in range
            override fun isSelectableYear(year: Int) = year in earliest.year..latest.year
        },
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                picker.selectedDateMillis?.let {
                    onPick(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate())
                } ?: onDismiss()
            }) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    ) {
        DatePicker(state = picker, showModeToggle = false)
    }
}
