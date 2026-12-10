package com.thenummus.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.thenummus.app.domain.Currencies
import com.thenummus.app.domain.CurrencyInfo
import com.thenummus.app.ui.theme.Nummus
import com.thenummus.app.ui.theme.NummusIcons
import com.thenummus.app.ui.theme.NummusType

/** A small "🇮🇳 INR ▾" chip that opens [CurrencyPickerDialog]. */
@Composable
fun CurrencyChip(currency: CurrencyInfo, onPick: (CurrencyInfo) -> Unit, modifier: Modifier = Modifier) {
    val c = Nummus.colors
    var open by rememberSaveable { mutableStateOf(false) }
    Row(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(c.primarySoft)
            .clickable(role = Role.Button) { open = true }
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .semantics { contentDescription = "Currency: ${currency.name}. Tap to change." },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("${currency.flag} ${currency.code}", style = NummusType.bodyStrong, color = c.onPrimarySoft)
        Spacer(Modifier.width(4.dp))
        Icon(NummusIcons.Chevron, null, tint = c.onPrimarySoft, modifier = Modifier.size(14.dp).rotate(90f))
    }
    if (open) {
        CurrencyPickerDialog(
            selected = currency.code,
            onPick = { open = false; onPick(it) },
            onDismiss = { open = false },
        )
    }
}

/** Every currency, main ones first, with a search box. */
@Composable
fun CurrencyPickerDialog(
    selected: String?,
    onPick: (CurrencyInfo) -> Unit,
    onDismiss: () -> Unit,
    title: String = "Your currency",
    /** When set, an "Automatic" button that hands the choice back to the app. */
    onAutomatic: (() -> Unit)? = null,
) {
    val c = Nummus.colors
    var query by rememberSaveable { mutableStateOf("") }
    val all = remember { Currencies.all() }
    val shown = remember(query) {
        val q = query.trim()
        if (q.isEmpty()) all else all.filter {
            it.code.contains(q, true) || it.name.contains(q, true) || it.country.contains(q, true)
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .border(1.5.dp, c.outline, RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box {
                        if (query.isEmpty()) Text("Search country or currency", style = NummusType.body, color = c.muted)
                        BasicTextField(
                            value = query,
                            onValueChange = { query = it },
                            textStyle = NummusType.body.copy(color = c.ink),
                            cursorBrush = SolidColor(c.primary),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                LazyColumn(Modifier.heightIn(max = 380.dp)) {
                    items(shown, key = { it.code }) { cur ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (cur.code == selected) c.primarySoft else c.background.copy(alpha = 0f))
                                .clickable(role = Role.Button) { onPick(cur) }
                                .padding(horizontal = 8.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(cur.flag, style = NummusType.heading)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(cur.name, style = NummusType.bodyStrong, color = c.ink)
                                Text("${cur.code} · ${cur.symbol} · ${cur.country}", style = NummusType.label, color = c.muted)
                            }
                            if (cur.code == selected) Icon(NummusIcons.Check, null, tint = c.primary, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        },
        confirmButton = { onAutomatic?.let { TextButton(onClick = it) { Text("Automatic") } } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
