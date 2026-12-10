package com.thenummus.app.ui.history

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.thenummus.app.ui.components.IndigoHeader
import com.thenummus.app.ui.components.SurfaceCard
import com.thenummus.app.ui.format.formatMoney
import com.thenummus.app.ui.theme.CategoryPalette
import com.thenummus.app.ui.theme.Nummus
import com.thenummus.app.ui.theme.NummusIcons
import com.thenummus.app.ui.theme.NummusType
import com.thenummus.app.ui.theme.StatusBarIcons
import com.thenummus.app.ui.theme.categoryColor
import kotlin.math.roundToInt

@Composable
fun HistoryScreen(onEditEntry: (String) -> Unit, onOpenSettings: () -> Unit, viewModel: HistoryViewModel = hiltViewModel()) {
    StatusBarIcons(lightIcons = true)
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val history = ui ?: return
    val c = Nummus.colors

    Column(Modifier.fillMaxSize()) {
        IndigoHeader {
            com.thenummus.app.ui.components.TabTitle("History", onOpenSettings)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(history.tabs) { i, tab ->
                    val on = i == history.selected
                    Box(
                        Modifier
                            .height(38.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (on) c.gold else Color.White.copy(alpha = 0.14f))
                            .selectable(on, role = Role.Tab) { viewModel.select(i) }
                            .padding(horizontal = 14.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            tab.label,
                            style = NummusType.chip.copy(fontWeight = if (on) FontWeight.Bold else FontWeight.SemiBold),
                            color = if (on) c.onGold else Color.White,
                        )
                    }
                }
            }
        }

        LazyColumn(
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(key = "summary") { SummaryStrip(history) }

            if (history.days.isEmpty()) {
                item(key = "empty") {
                    Text(
                        if (history.isLocked) "No entries in this cycle." else "Nothing logged yet. Tap the gold + to add one.",
                        style = NummusType.body, color = c.muted, textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(top = 24.dp),
                    )
                }
            }

            history.days.forEach { day ->
                item(key = "day-${day.date}") {
                    Text(
                        day.label, style = NummusType.label.copy(fontWeight = FontWeight.Bold), color = c.muted,
                        modifier = Modifier.padding(start = 4.dp, top = 8.dp),
                    )
                }
                item(key = "rows-${day.date}") {
                    SurfaceCard(Modifier.fillMaxWidth(), padding = 0) {
                        Column(Modifier.padding(vertical = 2.dp)) {
                            day.rows.forEachIndexed { i, row ->
                                if (i > 0) HorizontalDivider(color = c.divider, modifier = Modifier.padding(horizontal = 14.dp))
                                EntryRow(row, onClick = { onEditEntry(row.id) })
                            }
                        }
                    }
                }
            }

            if (history.days.isNotEmpty()) {
                item(key = "hint") {
                    Row(
                        Modifier.fillMaxWidth().padding(top = 4.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (history.isTracking) {
                            Text("Tap an entry to edit it.", style = NummusType.label, color = c.muted)
                        } else if (history.isImported) {
                            Text(
                                if (history.allImported) "Imported from a spreadsheet, for looking back. It didn't change Savings or Debt."
                                else "Outside any salary cycle, for looking back. It didn't change Savings or Debt.",
                                style = NummusType.label, color = c.muted, textAlign = TextAlign.Center,
                            )
                        } else if (history.isLocked) {
                            Icon(NummusIcons.Lock, null, tint = c.muted, modifier = Modifier.size(14.dp))
                            Text(" This cycle is closed, so its entries can't be changed.", style = NummusType.label, color = c.muted)
                        } else {
                            Text("Tap an entry to edit it. Past cycles are locked.", style = NummusType.label, color = c.muted)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SummaryStrip(history: HistoryUi) {
    val c = Nummus.colors
    SurfaceCard(Modifier.fillMaxWidth(), padding = 0) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            val count = history.entryCount
            Text(
                "${history.rangeLabel} · $count ${if (count == 1) "entry" else "entries"}",
                style = NummusType.chip.copy(fontWeight = FontWeight.SemiBold), color = c.muted,
                modifier = Modifier.weight(1f),
            )
            val (text, color) = when (val o = history.outcome) {
                is CycleOutcome.Left -> {
                    val pct = (o.fraction * 100).roundToInt()
                    if (pct < 0) "${-pct}% over" to c.debtText else "$pct% left" to c.ink
                }
                is CycleOutcome.Saved -> "Saved ${o.amount.formatMoney()}" to c.savingsText
                is CycleOutcome.Debt -> "${o.amount.formatMoney()} to debt" to c.debtText
                is CycleOutcome.Imported -> "${o.spent.formatMoney()} spent" to c.ink
            }
            Text(text, style = NummusType.chip.copy(fontWeight = FontWeight.ExtraBold), color = color)
        }
    }
}

@Composable
internal fun EntryRow(row: HistoryRow, onClick: () -> Unit) {
    val c = Nummus.colors
    val barColor = when (val m = row.mark) {
        is RowMark.Category -> categoryColor(m.colorIndex)
        RowMark.Income -> CategoryPalette[1]
        RowMark.Deduction -> c.gold
        RowMark.CardBill -> categoryColor(-1)
    }
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (row.editable) Modifier.clickable(onClickLabel = "Edit", onClick = onClick) else Modifier)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.width(10.dp).height(36.dp).clip(RoundedCornerShape(5.dp)).background(barColor))
        Column(Modifier.weight(1f)) {
            Text(row.title, style = NummusType.bodyStrong, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (row.subtitle.isNotEmpty()) {
                Text(row.subtitle, style = NummusType.label, color = c.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(
                row.signedAmount.formatMoney(showSign = true),
                style = NummusType.bodyStrong.copy(fontWeight = FontWeight.ExtraBold),
                color = if (row.signedAmount.isPositive) c.savingsText else c.ink,
            )
            row.foreignText?.let { Text(it, style = NummusType.label, color = c.muted) }
        }
    }
}
