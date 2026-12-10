package com.thenummus.app.ui.balances

import com.thenummus.app.domain.HomeCurrency
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.thenummus.app.domain.model.Money
import com.thenummus.app.ui.components.ButtonStyle
import com.thenummus.app.ui.components.TitleHeader
import com.thenummus.app.ui.components.NummusButton
import com.thenummus.app.ui.components.SurfaceCard
import com.thenummus.app.ui.format.formatMoney
import com.thenummus.app.ui.format.parseAmount
import com.thenummus.app.ui.format.toPlainAmount
import com.thenummus.app.ui.theme.Nummus
import com.thenummus.app.ui.theme.NummusIcons
import com.thenummus.app.ui.theme.NummusType
import com.thenummus.app.ui.theme.StatusBarIcons

@Composable
fun BalancesScreen(onBack: () -> Unit, viewModel: BalancesViewModel = hiltViewModel()) {
    StatusBarIcons(lightIcons = true)
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val b = ui ?: return
    val c = Nummus.colors
    var moving by rememberSaveable { mutableStateOf<BalanceMove?>(null) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        TitleHeader("Savings & Debt", onBack = onBack) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Total("Savings", b.savings, b.savingsNote, c.savingsBg, c.savingsText, Modifier.weight(1f))
                Total("Debt", b.debt, b.debtNote, c.debtBg, c.debtText, Modifier.weight(1f))
            }
        }

        Column(
            Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (b.debt.isPositive) {
                NummusButton(
                    "Use savings to clear debt",
                    onClick = { viewModel.clearError(); moving = BalanceMove.FromSavings },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = b.maxFromSavings.isPositive,
                    icon = NummusIcons.ArrowUp,
                )
                NummusButton(
                    "Record debt paid another way",
                    onClick = { viewModel.clearError(); moving = BalanceMove.RepaidElsewhere },
                    modifier = Modifier.fillMaxWidth(),
                    style = ButtonStyle.Soft,
                )
                if (!b.savings.isPositive) {
                    Text("No savings yet to move across.", style = NummusType.label, color = c.muted)
                }
            } else {
                Text(
                    "No debt to clear. Money left at the end of each cycle is added to Savings.",
                    style = NummusType.body, color = c.muted,
                )
            }

            Text("How they built up", style = NummusType.title, color = c.ink, modifier = Modifier.padding(top = 6.dp))
            if (b.events.isEmpty()) {
                Text(
                    "Each cycle that ends adds its leftover to Savings, or its overspend to Debt. Nothing has closed yet.",
                    style = NummusType.body, color = c.muted,
                )
            } else {
                SurfaceCard(Modifier.fillMaxWidth(), padding = 0) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                        b.events.forEachIndexed { i, e ->
                            if (i > 0) HorizontalDivider(color = c.divider)
                            EventRow(e)
                        }
                    }
                }
            }
        }
    }

    moving?.let { kind ->
        AmountDialog(
            title = if (kind == BalanceMove.FromSavings) "Move savings to debt" else "Debt paid another way",
            hint = if (kind == BalanceMove.FromSavings) "Up to ${b.maxFromSavings.formatMoney()}" else "Debt is ${b.debt.formatMoney()}",
            initial = (if (kind == BalanceMove.FromSavings) b.maxFromSavings else b.debt).toPlainAmount(),
            error = error,
            onConfirm = { amount -> viewModel.move(kind, amount) { moving = null } },
            onDismiss = { moving = null },
        )
    }
}

@Composable
private fun Total(label: String, amount: Money, note: String, bg: Color, fg: Color, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(20.dp)).background(bg).padding(14.dp)) {
        Text(label, style = NummusType.label.copy(fontWeight = FontWeight.Bold), color = fg)
        Text(amount.formatMoney(), style = NummusType.heading.copy(fontSize = 26.sp), color = fg, modifier = Modifier.padding(top = 4.dp))
        Text(note, style = NummusType.label.copy(fontWeight = FontWeight.SemiBold), color = fg)
    }
}

@Composable
private fun EventRow(e: BalanceEvent) {
    val c = Nummus.colors
    val (bg, fg) = when (e.kind) {
        BalanceEvent.Kind.Savings -> c.savingsBg to c.savingsText
        BalanceEvent.Kind.Debt -> c.debtBg to c.debtText
        BalanceEvent.Kind.Transfer -> c.primarySoft to c.onPrimarySoft
    }
    Row(Modifier.fillMaxWidth().padding(vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(e.title, style = NummusType.bodyStrong, color = c.ink)
            Text(e.subtitle, style = NummusType.label, color = c.muted)
        }
        Text(
            e.badge,
            style = NummusType.body.copy(fontWeight = FontWeight.ExtraBold), color = fg,
            modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(bg).padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun AmountDialog(
    title: String,
    hint: String,
    initial: String,
    error: String?,
    onConfirm: (Money?) -> Unit,
    onDismiss: () -> Unit,
) {
    val c = Nummus.colors
    var text by rememberSaveable { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(hint, style = NummusType.body, color = c.muted)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .border(1.5.dp, c.outline, RoundedCornerShape(14.dp))
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(HomeCurrency.current.symbol + " ", style = NummusType.amount, color = c.muted)
                    BasicTextField(
                        value = text,
                        onValueChange = { v -> text = v.filter { it.isDigit() || it == '.' || it == ',' } },
                        textStyle = NummusType.amount.copy(color = c.ink),
                        cursorBrush = SolidColor(c.primary),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                    )
                }
                error?.let { Text(it, style = NummusType.label, color = c.debtText) }
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(parseAmount(text)) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
