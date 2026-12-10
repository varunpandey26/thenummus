package com.thenummus.app.ui.trends

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.Switch
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.clickable
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import com.thenummus.app.domain.model.Money
import com.thenummus.app.ui.components.ButtonStyle
import com.thenummus.app.ui.components.IndigoHeader
import com.thenummus.app.ui.components.NummusButton
import com.thenummus.app.ui.format.dayMonth
import com.thenummus.app.ui.theme.NummusIcons
import com.thenummus.app.ui.components.StatTile
import com.thenummus.app.ui.components.SurfaceCard
import com.thenummus.app.ui.components.TileKind
import com.thenummus.app.ui.format.formatCompact
import com.thenummus.app.ui.format.formatMoney
import com.thenummus.app.ui.theme.Nummus
import com.thenummus.app.ui.theme.NummusType
import com.thenummus.app.ui.theme.StatusBarIcons
import com.thenummus.app.ui.theme.categoryColor

@Composable
fun TrendsScreen(onOpenSettings: () -> Unit, viewModel: TrendsViewModel = hiltViewModel()) {
    StatusBarIcons(lightIcons = true)
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val t = ui ?: return
    val c = Nummus.colors
    val point = t.selectedPoint

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        IndigoHeader {
            com.thenummus.app.ui.components.TabTitle("Trends", onOpenSettings)
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    when {
                        !point.isCurrent -> "Spent"
                        t.view.zoom == Zoom.DAYS -> "Today"
                        else -> "This ${t.pointUnit} so far"
                    } + " · ${t.rangeLabel}",
                    style = NummusType.label, color = c.onPrimaryMuted,
                )
                Text(if (point.isFuture) "—" else t.spent.formatMoney(), style = NummusType.amountLarge, color = Color.White)
                Text(averageLine(t), style = NummusType.body, color = c.onPrimaryMuted)
            }
        }

        Column(
            Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SurfaceCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    com.thenummus.app.ui.components.CardTitle("Spending", com.thenummus.app.ui.theme.NummusIcons.Trends, Modifier.weight(1f))
                    Segmented(ChartStyle.entries, t.view.style, { it.label }, viewModel::setStyle, small = true)
                }
                Spacer(Modifier.height(12.dp))
                Segmented(Zoom.entries, t.view.zoom, { it.label }, viewModel::setZoom, Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                TrendChart(
                    t, onSelect = viewModel::select, onZoomIn = { viewModel.zoomIn() }, onZoomOut = { viewModel.zoomOut() },
                    onShift = viewModel::shift,
                )
                WindowRow(t, onShift = viewModel::shift)
                Legend(t)
                if (t.view.zoom == Zoom.DAYS) {
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                            .toggleable(t.view.hideFixed, role = Role.Switch, onValueChange = viewModel::setHideFixed)
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Hide fixed payments", style = NummusType.body, color = c.ink, modifier = Modifier.weight(1f))
                        Switch(t.view.hideFixed, onCheckedChange = null)
                    }
                }
                Text("Press and slide to read it · pinch to zoom · flick for older", style = NummusType.label, color = c.muted)
            }

            val card by viewModel.aiCard.collectAsStateWithLifecycle()
            AiSummaryCard(card, t, onSummarize = viewModel::summarize, onRefresh = viewModel::refresh)

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile("Money in", t.moneyIn, TileKind.Neutral, Modifier.weight(1f), icon = com.thenummus.app.ui.theme.NummusIcons.Export)
                StatTile("On cards", t.cardSpent, TileKind.Neutral, Modifier.weight(1f), icon = com.thenummus.app.ui.theme.NummusIcons.Card)
                when (val o = t.outcome) {
                    is PeriodOutcome.Saved -> StatTile("Saved", o.amount, TileKind.Savings, Modifier.weight(1f), icon = com.thenummus.app.ui.theme.NummusIcons.Coins)
                    is PeriodOutcome.Debt -> StatTile("To debt", o.amount, TileKind.Debt, Modifier.weight(1f), icon = com.thenummus.app.ui.theme.NummusIcons.TrendDown)
                    null -> {}
                }
            }

            SurfaceCard(Modifier.fillMaxWidth()) {
                com.thenummus.app.ui.components.CardTitle("Top categories", com.thenummus.app.ui.theme.NummusIcons.Pie)
                if (t.categories.isEmpty()) {
                    Text("Nothing spent in this ${t.unit}.", style = NummusType.body, color = c.muted)
                } else {
                    t.previousLabel?.let {
                        Text("Compared with $it", style = NummusType.label, color = c.muted)
                    }
                    Column {
                        t.categories.forEachIndexed { i, row ->
                            if (i > 0) HorizontalDivider(color = c.divider)
                            CategoryRow(row, showChange = t.previousLabel != null)
                        }
                    }
                }
            }
        }
    }
}

/** Gemini's write-up of the chosen period: on its own for the current one, on request for a past one. */
@Composable
private fun AiSummaryCard(card: AiCard, t: TrendsUi, onSummarize: () -> Unit, onRefresh: () -> Unit) {
    if (card == AiCard.Hidden) return
    val c = Nummus.colors
    if (card == AiCard.Offer) {
        NummusButton(
            "AI summary of this ${t.unit}", onSummarize, Modifier.fillMaxWidth(),
            style = ButtonStyle.Soft, icon = NummusIcons.Sparkle,
        )
        return
    }
    SurfaceCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(NummusIcons.Sparkle, null, tint = c.goldText, modifier = Modifier.size(18.dp))
            Text(
                if (t.isCurrentPeriod) "AI summary · this ${t.unit}" else "AI summary · ${t.period.start.dayMonth()} – ${t.period.end.dayMonth()}",
                style = NummusType.title, color = c.ink, modifier = Modifier.padding(start = 8.dp).weight(1f),
            )
            if (card is AiCard.Ready && card.canRefresh) {
                Box(
                    Modifier.size(36.dp).clip(CircleShape).clickable(role = Role.Button, onClickLabel = "Make the summary again", onClick = onRefresh),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(NummusIcons.Repeat, "Refresh the summary", tint = c.muted, modifier = Modifier.size(18.dp))
                }
            }
        }
        when (card) {
            AiCard.Loading -> {
                Text("Gemini is writing it…", style = NummusType.body, color = c.muted, modifier = Modifier.padding(top = 8.dp, bottom = 10.dp))
                LinearProgressIndicator(Modifier.fillMaxWidth(), color = c.primary, trackColor = c.primarySoft)
            }
            is AiCard.Ready -> {
                Text(card.text, style = NummusType.body, color = c.ink, modifier = Modifier.padding(top = 8.dp))
                if (card.fromAi) {
                    Text(
                        "By Gemini · ${card.madeOn.dayMonth()}" + if (card.canRefresh) " · updates once a day" else "",
                        style = NummusType.label, color = c.muted, modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
            is AiCard.Failed -> {
                Text(card.message, style = NummusType.body, color = c.debtText, modifier = Modifier.padding(top = 8.dp))
                NummusButton("Try again", onSummarize, Modifier.fillMaxWidth().padding(top = 12.dp), style = ButtonStyle.Outline)
            }
            else -> {}
        }
    }
}

private fun averageLine(t: TrendsUi): String {
    val unit = t.pointUnit
    val avg = t.average ?: return "Your average shows once a $unit has passed."
    if (unit == "day" || unit == "week") {
        val diff = t.spent - avg
        return when {
            t.selectedPoint.isCurrent || t.selectedPoint.isFuture -> "Average $unit here: ${avg.formatMoney()}"
            diff.isPositive -> "${diff.formatMoney()} above the average $unit"
            diff.isNegative -> "${(-diff).formatMoney()} below the average $unit"
            else -> "Right on the average $unit"
        }
    }
    val past = if (t.averageOf == 1) "your last $unit" else "${t.averageOf} past ${unit}s"
    val diff = t.spent - avg
    return when {
        t.selectedPoint.isCurrent -> "Average of $past: ${avg.formatMoney()}"
        diff.isPositive -> "${diff.formatMoney()} above the average of $past"
        diff.isNegative -> "${(-diff).formatMoney()} below the average of $past"
        else -> "Right on the average of $past"
    }
}

/** A row of small pill buttons with one chosen. */
@Composable
private fun <T> Segmented(
    options: List<T>, selected: T, label: (T) -> String, onChoose: (T) -> Unit,
    modifier: Modifier = Modifier, small: Boolean = false,
) {
    val c = Nummus.colors
    Row(
        modifier.clip(RoundedCornerShape(12.dp)).background(c.primarySoft).padding(3.dp).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        options.forEach { option ->
            val on = option == selected
            Box(
                (if (small) Modifier else Modifier.weight(1f))
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (on) c.primary else Color.Transparent)
                    .selectable(on, role = Role.Tab) { onChoose(option) }
                    .padding(horizontal = if (small) 10.dp else 4.dp, vertical = if (small) 5.dp else 7.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label(option),
                    style = (if (small) NummusType.tiny else NummusType.chip).copy(fontWeight = FontWeight.Bold),
                    color = if (on) Color.White else c.onPrimarySoft, maxLines = 1,
                )
            }
        }
    }
}

/** ‹ the window's dates › */
@Composable
private fun WindowRow(t: TrendsUi, onShift: (older: Boolean) -> Unit) {
    val c = Nummus.colors
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Arrow(NummusIcons.Back, "Older", t.canGoOlder) { onShift(true) }
        Text(
            t.windowLabel, style = NummusType.chip.copy(fontWeight = FontWeight.Bold), color = c.ink,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.weight(1f),
        )
        Arrow(NummusIcons.Chevron, "Newer", t.canGoNewer) { onShift(false) }
    }
}

@Composable
private fun Arrow(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    val c = Nummus.colors
    Box(
        Modifier.size(36.dp).clip(CircleShape).clickable(enabled = enabled, role = Role.Button, onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, label, tint = if (enabled) c.ink else c.muted.copy(alpha = 0.35f), modifier = Modifier.size(18.dp))
    }
}

/** What the lines and marks mean, for the view on show. */
@Composable
private fun Legend(t: TrendsUi) {
    val c = Nummus.colors
    val items = buildList {
        if (t.view.style == ChartStyle.PACE) {
            add(c.primary to "This ${if (t.view.zoom == Zoom.DAYS) t.unit else "stretch"}")
            if (t.paceBefore != null) add(c.muted to "The one before")
            if (t.budget != null) add(c.goldText to if (t.unit == "month") "Limit" else "Salary")
            t.projected?.let { add(c.primary.copy(alpha = 0.6f) to "On pace for ${it.formatCompact()}") }
        } else if (t.average != null) {
            add(c.goldText to "Average ${t.pointUnit}")
        }
    }
    if (items.isEmpty()) return
    @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        items.forEach { (color, text) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(12.dp).height(3.dp).clip(RoundedCornerShape(2.dp)).background(color))
                Text(" $text", style = NummusType.tiny, color = c.muted, maxLines = 1)
            }
        }
    }
}

/** "₹12k", "₹1.2L", "€800": short enough to sit under a bar. */
internal fun shortAmount(m: Money): String = m.formatCompact()

@Composable
private fun CategoryRow(row: CategoryChange, showChange: Boolean) {
    val c = Nummus.colors
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(categoryColor(row.colorIndex)))
        Spacer(Modifier.width(10.dp))
        Text(row.label, style = NummusType.bodyStrong, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (showChange) {
            val change = row.change
            val (text, fg, bg) = when {
                !row.previous.isPositive -> Triple("new", c.muted, c.divider)
                change.isPositive -> Triple("▲ ${change.formatMoney()}", c.debtText, c.debtBg)
                change.isNegative -> Triple("▼ ${(-change).formatMoney()}", c.savingsText, c.savingsBg)
                else -> Triple("same", c.muted, c.divider)
            }
            Text(
                text, style = NummusType.tiny.copy(fontWeight = FontWeight.Bold), color = fg,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(bg).padding(horizontal = 8.dp, vertical = 3.dp),
            )
            Spacer(Modifier.width(10.dp))
        }
        Text(row.amount.formatMoney(), style = NummusType.bodyStrong.copy(fontWeight = FontWeight.ExtraBold), color = c.ink)
    }
}
