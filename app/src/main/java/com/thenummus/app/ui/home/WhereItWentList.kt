package com.thenummus.app.ui.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thenummus.app.domain.model.Money
import com.thenummus.app.ui.format.formatMoney
import com.thenummus.app.ui.theme.Nummus
import com.thenummus.app.ui.theme.NummusType
import com.thenummus.app.ui.theme.categoryColor

/**
 * "Where it went" (IDEA 4.16): a Total line when there is a salary or limit, then one line per
 * category with its own bar against 100%. [overWhat] finishes "₹X over …" ("salary", "the limit").
 */
@Composable
fun WhereItWentList(w: WhereItWent, overWhat: String, modifier: Modifier = Modifier, cardsIncluded: Money = Money.ZERO) {
    val c = Nummus.colors
    Column(modifier, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (w.showTotal && w.base != null) {
            val over = w.totalOver
            // Total stands apart: a tinted panel, a bigger amount and a thicker bar.
            BarLine(
                modifier = Modifier.clip(RoundedCornerShape(14.dp)).background(c.primary.copy(alpha = 0.14f)).padding(12.dp),
                dot = null,
                label = "Total spent",
                amount = w.total.formatMoney(),
                percent = w.percentText(w.total),
                // Past 100%, the bar stretches to the total and 100% becomes a mark inside it.
                normal = if (over.isPositive) w.base.paise.toDouble() / w.total.paise else w.fraction(w.total),
                red = if (over.isPositive) over.paise.toDouble() / w.total.paise else 0.0,
                fill = c.primary,
                quarterOf = if (over.isPositive) w.base.paise.toDouble() / w.total.paise else 1.0,
                note = if (over.isPositive) "${over.formatMoney()} over $overWhat" else null,
                bold = true,
                barHeight = 14.dp,
                trend = w.totalTrend,
                subNote = if (cardsIncluded.isPositive) "Includes ${cardsIncluded.formatMoney()} on cards" else null,
            )
            Text("BY CATEGORY", style = NummusType.tiny.copy(letterSpacing = 1.sp), color = c.muted, modifier = Modifier.padding(top = 4.dp))
        }
        w.bars.forEach { bar ->
            val color = categoryColor(bar.colorIndex)
            val all = w.fraction(bar.amount)
            val red = w.fraction(bar.over)
            BarLine(
                dot = color,
                label = bar.label,
                amount = bar.amount.formatMoney(),
                percent = w.percentText(bar.amount),
                normal = (all - red).coerceAtLeast(0.0),
                red = red,
                fill = color,
                quarterOf = 1.0,
                note = if (bar.over.isPositive) "${bar.over.formatMoney()} over" else null,
                bold = false,
                trend = bar.trend,
            )
        }
    }
}

@Composable
private fun BarLine(
    dot: Color?,
    label: String,
    amount: String,
    percent: String,
    /** Width of the normal part, as a share of the bar (1 = full). */
    normal: Double,
    /** Width of the red part after it. */
    red: Double,
    fill: Color,
    /** Where 100% sits in the bar (1 = the end); quarter marks are placed against it. */
    quarterOf: Double,
    note: String?,
    bold: Boolean,
    modifier: Modifier = Modifier,
    barHeight: Dp = 10.dp,
    subNote: String? = null,
    trend: Trend? = null,
) {
    val c = Nummus.colors
    Column(
        modifier.fillMaxWidth().semantics { contentDescription = listOfNotNull(label, amount, percent, trend?.let(::trendWords), note, subNote).joinToString(", ") },
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        // Name, then the percentage pill right after it.
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (dot != null) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(dot))
                Spacer(Modifier.width(8.dp))
            }
            Text(
                label,
                style = if (bold) NummusType.bodyStrong else NummusType.body,
                color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false),
            )
            Spacer(Modifier.width(10.dp))
            val isOver = red > 0.0
            Box(
                Modifier.widthIn(min = 52.dp).clip(RoundedCornerShape(8.dp))
                    .background(if (isOver) c.debtBg else fill.copy(alpha = 0.18f))
                    .padding(horizontal = 8.dp, vertical = 3.dp),
                contentAlignment = Alignment.Center,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (trend != null) {
                        TrendMark(trend, Modifier.size(9.dp))
                        Text(" · ", style = NummusType.chip.copy(fontWeight = FontWeight.ExtraBold), color = c.muted, maxLines = 1)
                    }
                    Text(percent, style = NummusType.chip.copy(fontWeight = FontWeight.ExtraBold), color = if (isOver) c.debtText else c.ink, maxLines = 1)
                }
            }
        }
        // The bar, then the amount at its end.
        val track = c.divider
        val gap = c.surface
        val debt = c.debtText
        Row(verticalAlignment = Alignment.CenterVertically) {
            Canvas(Modifier.weight(1f).height(barHeight).clip(RoundedCornerShape(barHeight / 2))) {
                val w = size.width
                val h = size.height
                drawRect(track, size = Size(w, h))
                val n = (normal.coerceIn(0.0, 1.0) * w).toFloat()
                val r = (red.coerceIn(0.0, 1.0 - normal.coerceIn(0.0, 1.0)) * w).toFloat()
                if (n > 0f) drawRect(fill, size = Size(n, h))
                if (r > 0f) drawRect(debt, topLeft = Offset(n, 0f), size = Size(r, h))
                // Four parts: thin gaps at 25%, 50% and 75% of 100%, and at 100% when the bar runs past it.
                val marks = listOf(0.25, 0.5, 0.75).map { it * quarterOf } + if (quarterOf < 1.0) listOf(quarterOf) else emptyList()
                val stroke = 2.dp.toPx()
                for (m in marks) {
                    val x = (m * w).toFloat()
                    drawRect(gap, topLeft = Offset(x - stroke / 2, 0f), size = Size(stroke, h))
                }
            }
            Spacer(Modifier.width(12.dp))
            Text(
                amount,
                style = if (bold) NummusType.amount else NummusType.bodyStrong.copy(fontWeight = FontWeight.ExtraBold),
                color = c.ink, maxLines = 1, textAlign = TextAlign.End,
                modifier = Modifier.widthIn(min = 76.dp),
            )
        }
        if (subNote != null) Text(subNote, style = NummusType.label, color = c.muted)
        if (note != null) {
            Text(
                note,
                style = NummusType.chip.copy(fontWeight = FontWeight.Bold),
                color = c.debtText,
                modifier = Modifier.align(Alignment.End),
            )
        }
    }
}

/** A small triangle up (red, spent more), down (green, spent less), or a short bar (about the same). */
@Composable
private fun TrendMark(trend: Trend, modifier: Modifier) {
    val c = Nummus.colors
    val color = when (trend) {
        Trend.UP -> c.debtText
        Trend.DOWN -> c.savingsText
        Trend.SAME -> c.muted
    }
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        when (trend) {
            Trend.UP -> drawPath(Path().apply { moveTo(w / 2, 0f); lineTo(w, h); lineTo(0f, h); close() }, color)
            Trend.DOWN -> drawPath(Path().apply { moveTo(0f, 0f); lineTo(w, 0f); lineTo(w / 2, h); close() }, color)
            Trend.SAME -> drawRect(color, topLeft = Offset(0f, h * 0.36f), size = Size(w, h * 0.28f))
        }
    }
}

private fun trendWords(trend: Trend) = when (trend) {
    Trend.UP -> "up on last cycle"
    Trend.DOWN -> "down on last cycle"
    Trend.SAME -> "about the same as last cycle"
}
