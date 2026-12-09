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
import com.thenummus.app.ui.format.formatRupees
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
    val bar = t.selectedBar

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        IndigoHeader {
            com.thenummus.app.ui.components.TabTitle("Trends", onOpenSettings)
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    (if (bar.isCurrent) "This ${t.unit} so far" else "Spent") + " · ${t.rangeLabel}",
                    style = NummusType.label, color = c.onPrimaryMuted,
                )
                Text(t.spent.formatRupees(), style = NummusType.amountLarge, color = Color.White)
                Text(averageLine(t), style = NummusType.body, color = c.onPrimaryMuted)
            }
        }

        Column(
            Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SurfaceCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text("Spending by ${t.unit}", style = NummusType.title, color = c.ink, modifier = Modifier.weight(1f))
                    if (t.average != null) {
                        Box(Modifier.width(14.dp).height(2.dp).background(c.goldText))
                        Text(" average", style = NummusType.chip, color = c.muted)
                    }
                }
                BarChart(t, onSelect = viewModel::select)
                if (t.bars.size > 1) Text("Tap a bar to see that ${t.unit}.", style = NummusType.label, color = c.muted)
            }

            val card by viewModel.aiCard.collectAsStateWithLifecycle()
            AiSummaryCard(card, t, onSummarize = viewModel::summarize, onRefresh = viewModel::refresh)

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile("Money in", t.moneyIn, TileKind.Neutral, Modifier.weight(1f))
                StatTile("On cards", t.cardSpent, TileKind.Neutral, Modifier.weight(1f))
                when (val o = t.outcome) {
                    is PeriodOutcome.Saved -> StatTile("Saved", o.amount, TileKind.Savings, Modifier.weight(1f))
                    is PeriodOutcome.Debt -> StatTile("To debt", o.amount, TileKind.Debt, Modifier.weight(1f))
                    null -> {}
                }
            }

            SurfaceCard(Modifier.fillMaxWidth()) {
                Text("Top categories", style = NummusType.title, color = c.ink)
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
                if (t.selectedBar.isCurrent) "AI summary · this ${t.unit}" else "AI summary · ${t.rangeLabel}",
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
    val avg = t.average ?: return "Your average shows once a ${t.unit} has passed."
    val past = if (t.averageOf == 1) "your last ${t.unit}" else "${t.averageOf} past ${t.unit}s"
    val diff = t.spent - avg
    return when {
        t.selectedBar.isCurrent -> "Average of $past: ${avg.formatRupees()}"
        diff.isPositive -> "${diff.formatRupees()} above the average of $past"
        diff.isNegative -> "${(-diff).formatRupees()} below the average of $past"
        else -> "Right on the average of $past"
    }
}

@Composable
private fun BarChart(t: TrendsUi, onSelect: (Int) -> Unit) {
    val c = Nummus.colors
    val top = maxOf(t.bars.maxOf { it.spent.paise }, t.average?.paise ?: 0L).coerceAtLeast(1L).toFloat()
    val avgFraction = t.average?.let { it.paise / top }
    val chartHeight = 140.dp
    val empty = (TrendsUi.PERIODS - t.bars.size).coerceAtLeast(0)

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(chartHeight)
                .drawBehind {
                    // Baseline, and the average as a dashed gold line.
                    drawLine(c.outline, Offset(0f, size.height), Offset(size.width, size.height), strokeWidth = 2f)
                    avgFraction?.let { f ->
                        val y = size.height * (1 - f)
                        drawLine(
                            c.goldText, Offset(0f, y), Offset(size.width, y), strokeWidth = 3f,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f)),
                        )
                    }
                }
                .selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            // Always six slots, filled from the right, so one or two bars don't stretch across the card.
            repeat(empty) { Spacer(Modifier.weight(1f)) }
            t.bars.forEachIndexed { i, bar ->
                val on = i == t.selected
                val fraction by animateFloatAsState(bar.spent.paise / top, tween(500), label = "bar")
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(10.dp))
                        .selectable(on, role = Role.Tab) { onSelect(i) }
                        .semantics { contentDescription = "${bar.label}: ${bar.spent.formatRupees()}" },
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .fillMaxHeight(fraction.coerceIn(0.02f, 1f))
                            .clip(RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp))
                            .background(if (on) c.primary else c.primarySoft),
                    )
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            repeat(empty) { Spacer(Modifier.weight(1f)) }
            t.bars.forEachIndexed { i, bar ->
                val on = i == t.selected
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        bar.label,
                        style = NummusType.chip.copy(fontWeight = if (on) FontWeight.ExtraBold else FontWeight.SemiBold),
                        color = if (on) c.ink else c.muted, maxLines = 1,
                    )
                    Text(
                        if (bar.isCurrent) "now" else shortAmount(bar.spent),
                        style = NummusType.tiny, color = c.muted, maxLines = 1,
                    )
                }
            }
        }
    }
}

/** "₹12k", "₹1.2L", "₹800": short enough to sit under a bar. */
internal fun shortAmount(m: Money): String {
    val r = m.paise / 100
    return when {
        r >= 1_00_000 -> "₹" + trimmed(r / 1_00_000.0) + "L"
        r >= 1_000 -> "₹" + trimmed(r / 1_000.0) + "k"
        else -> "₹$r"
    }
}

private fun trimmed(x: Double): String =
    if (x >= 10) Math.round(x).toString() else String.format(java.util.Locale.ENGLISH, "%.1f", x).removeSuffix(".0")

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
                change.isPositive -> Triple("▲ ${change.formatRupees()}", c.debtText, c.debtBg)
                change.isNegative -> Triple("▼ ${(-change).formatRupees()}", c.savingsText, c.savingsBg)
                else -> Triple("same", c.muted, c.divider)
            }
            Text(
                text, style = NummusType.tiny.copy(fontWeight = FontWeight.Bold), color = fg,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(bg).padding(horizontal = 8.dp, vertical = 3.dp),
            )
            Spacer(Modifier.width(10.dp))
        }
        Text(row.amount.formatRupees(), style = NummusType.bodyStrong.copy(fontWeight = FontWeight.ExtraBold), color = c.ink)
    }
}
