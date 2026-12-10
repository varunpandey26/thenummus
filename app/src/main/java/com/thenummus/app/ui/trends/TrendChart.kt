package com.thenummus.app.ui.trends

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.thenummus.app.domain.model.Money
import com.thenummus.app.ui.format.formatCompact
import com.thenummus.app.ui.format.formatMoney
import com.thenummus.app.ui.theme.Nummus
import com.thenummus.app.ui.theme.NummusType
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * The Trends chart, drawn as bars, a wave or a pace line. Press and slide to read it, pinch to zoom
 * a level in or out, and flick sideways to move to older or newer periods.
 */
@Composable
fun TrendChart(
    t: TrendsUi,
    onSelect: (Int) -> Unit,
    onZoomIn: () -> Unit,
    onZoomOut: () -> Unit,
    onShift: (older: Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Nummus.colors
    val measurer = rememberTextMeasurer()
    val haptics = LocalHapticFeedback.current
    val points = t.points
    val n = points.size
    val style = t.view.style

    // Grows in whenever what's shown changes (not when only the chosen point moves).
    val grow = remember(t.view.zoom, t.view.back, style, t.view.hideFixed) { Animatable(0f) }
    LaunchedEffect(grow) { grow.animateTo(1f, tween(650, easing = FastOutSlowInEasing)) }

    val select by rememberUpdatedState { i: Int ->
        if (i != t.selected) {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onSelect(i)
        }
    }
    val zoomIn by rememberUpdatedState(onZoomIn)
    val zoomOut by rememberUpdatedState(onZoomOut)
    val shift by rememberUpdatedState(onShift)

    val chosen = t.selectedPoint
    val chosenValue = if (style == ChartStyle.PACE) t.pace[t.selected] else chosen.spent.takeIf { !chosen.isFuture }
    val description = "Spending by ${t.pointUnit}, ${t.windowLabel}. ${chosen.title}: " +
        (chosenValue?.formatMoney() ?: "still to come")

    Canvas(
        modifier
            .fillMaxWidth()
            .height(230.dp)
            .semantics { contentDescription = description }
            .pointerInput(n) {
                val slop = viewConfiguration.touchSlop
                val flickSpeed = 1.2f * density * 1000f // px per second
                val flickDistance = 40.dp.toPx()
                fun indexAt(x: Float) = ((x - SIDE.toPx()) / ((size.width - 2 * SIDE.toPx()) / n)).toInt().coerceIn(0, n - 1)
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    select(indexAt(down.position.x))
                    val tracker = VelocityTracker().apply { addPosition(down.uptimeMillis, down.position) }
                    var dx = 0f
                    var dy = 0f
                    var claimed = false
                    var pinching = false
                    var zoom = 1f
                    while (true) {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.filter { it.pressed }
                        if (pressed.isEmpty()) break
                        if (pressed.size >= 2 || pinching) {
                            // Two fingers: each pinch past a step zooms one level.
                            pinching = true
                            if (pressed.size >= 2) {
                                zoom *= event.calculateZoom()
                                if (zoom > 1.35f) { zoomIn(); zoom = 1f } else if (zoom < 0.74f) { zoomOut(); zoom = 1f }
                            }
                            event.changes.forEach { it.consume() }
                            continue
                        }
                        val change = pressed.first()
                        val move = change.positionChange()
                        dx += move.x
                        dy += move.y
                        tracker.addPosition(change.uptimeMillis, change.position)
                        if (!claimed) {
                            // Up and down belongs to the page's scroll; sideways is ours.
                            if (abs(dy) > slop && abs(dy) > abs(dx)) return@awaitEachGesture
                            if (abs(dx) > slop) claimed = true
                        }
                        if (claimed) {
                            change.consume()
                            select(indexAt(change.position.x))
                        }
                    }
                    if (claimed && !pinching) {
                        val speed = tracker.calculateVelocity().x
                        if (abs(speed) > flickSpeed && abs(dx) > flickDistance) shift(speed > 0)
                    }
                }
            },
    ) {
        val side = SIDE.toPx()
        val top = BUBBLE.toPx()
        val bottom = size.height - LABELS.toPx()
        val plot = Plot(side, top, size.width - side, bottom, n)
        val progress = grow.value

        val max = when (style) {
            ChartStyle.PACE -> listOfNotNull(
                t.pace.lastOrNull { it != null }, t.paceBefore?.maxOrNull(), t.budget, t.projected,
            ).maxOfOrNull { it.paise } ?: 0L
            else -> max(points.maxOfOrNull { it.spent.paise } ?: 0L, t.average?.paise ?: 0L)
        }
        val scale = niceScale(max)
        fun y(paise: Long) = plot.bottom - (plot.bottom - plot.top) * (paise.toFloat() / scale.top) * progress

        drawGrid(plot, scale, measurer, c.divider, c.muted)
        when (style) {
            ChartStyle.BARS -> drawBars(t, plot, ::y, c.primary, c.outline)
            ChartStyle.WAVE -> drawWave(t, plot, ::y, c.primary, c.surface)
            ChartStyle.PACE -> drawPace(t, plot, ::y, c.primary, c.muted, c.goldText, c.surface, measurer)
        }
        if (style != ChartStyle.PACE) {
            t.average?.let { avg ->
                val ay = y(avg.paise)
                drawLine(c.goldText, Offset(plot.left, ay), Offset(plot.right, ay), 2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)))
            }
        }
        drawXLabels(t, plot, measurer, c.ink, c.muted)
        drawScrub(t, plot, chosenValue, ::y, measurer, c.ink, c.background)
    }
}

private val SIDE = 6.dp
private val BUBBLE = 34.dp
private val LABELS = 24.dp

/** Where the chart draws, and where each point's slot sits. */
private class Plot(val left: Float, val top: Float, val right: Float, val bottom: Float, val n: Int) {
    val slot: Float get() = (right - left) / n
    fun x(i: Int) = left + slot * (i + 0.5f)
}

/** A rounded top for the scale, and the step between its lines. */
internal class Scale(val top: Long, val step: Long)

/** Rounds [max] up to a tidy top (1, 2 or 5 times a power of ten) split into about three steps. */
internal fun niceScale(max: Long): Scale {
    if (max <= 0) return Scale(100_00, 50_00) // ₹100, so an empty chart still has a scale
    val rough = max / 3.0
    val power = 10.0.pow(floor(log10(rough)))
    val step = listOf(1.0, 2.0, 2.5, 5.0, 10.0).map { it * power }.first { it >= rough }.toLong().coerceAtLeast(1)
    val top = (ceil(max.toDouble() / step).toLong() * step).coerceAtLeast(step)
    return Scale(top, step)
}

private fun DrawScope.drawGrid(plot: Plot, scale: Scale, measurer: TextMeasurer, line: Color, text: Color) {
    var v = scale.step
    val style = TextStyle(fontSize = NummusType.tiny.fontSize, fontWeight = FontWeight.SemiBold, color = text)
    while (v <= scale.top) {
        val y = plot.bottom - (plot.bottom - plot.top) * (v.toFloat() / scale.top)
        drawLine(line, Offset(plot.left, y), Offset(plot.right, y), 1.dp.toPx())
        val label = measurer.measure(Money(v).formatCompact(), style)
        drawText(label, topLeft = Offset(plot.left, y - label.size.height - 1.dp.toPx()))
        v += scale.step
    }
    drawLine(line, Offset(plot.left, plot.bottom), Offset(plot.right, plot.bottom), 1.5.dp.toPx())
}

private fun DrawScope.drawBars(t: TrendsUi, plot: Plot, y: (Long) -> Float, primary: Color, outline: Color) {
    val width = min(plot.slot * 0.62f, 30.dp.toPx())
    val corner = min(width / 2, 7.dp.toPx())
    t.points.forEachIndexed { i, p ->
        val cx = plot.x(i)
        if (p.isFuture) {
            drawCircle(outline.copy(alpha = 0.6f), radius = min(width / 2, 2.dp.toPx()), center = Offset(cx, plot.bottom - 3.dp.toPx()))
            return@forEachIndexed
        }
        val color = when {
            i == t.selected -> primary
            p.isCurrent -> primary.copy(alpha = 0.6f)
            else -> primary.copy(alpha = 0.32f)
        }
        val top = min(y(p.spent.paise), plot.bottom - 2.dp.toPx())
        val path = Path().apply {
            addRoundRect(
                RoundRect(
                    cx - width / 2, top, cx + width / 2, plot.bottom,
                    topLeftCornerRadius = CornerRadius(corner), topRightCornerRadius = CornerRadius(corner),
                ),
            )
        }
        drawPath(path, color)
    }
}

/** A smooth curve through [pts] that never swings past its neighbours (so it stays above zero). */
private fun smoothPath(pts: List<Offset>): Path = Path().apply {
    if (pts.isEmpty()) return@apply
    moveTo(pts[0].x, pts[0].y)
    for (i in 1 until pts.size) {
        val p0 = pts[i - 1]
        val p1 = pts[i]
        val mid = (p1.x - p0.x) / 2
        cubicTo(p0.x + mid, p0.y, p1.x - mid, p1.y, p1.x, p1.y)
    }
}

private fun DrawScope.drawWave(t: TrendsUi, plot: Plot, y: (Long) -> Float, primary: Color, surface: Color) {
    val pts = t.points.mapIndexedNotNull { i, p -> if (p.isFuture) null else Offset(plot.x(i), y(p.spent.paise)) }
    if (pts.isEmpty()) return
    val line = smoothPath(pts)
    val fill = Path().apply {
        addPath(line)
        lineTo(pts.last().x, plot.bottom)
        lineTo(pts.first().x, plot.bottom)
        close()
    }
    drawPath(fill, Brush.verticalGradient(listOf(primary.copy(alpha = 0.38f), primary.copy(alpha = 0.02f)), plot.top, plot.bottom))
    drawPath(line, primary, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
    if (pts.size == 1) drawCircle(primary, 4.dp.toPx(), pts[0])
    t.points.getOrNull(t.selected)?.takeIf { !it.isFuture }?.let {
        val at = Offset(plot.x(t.selected), y(it.spent.paise))
        drawCircle(primary, 7.dp.toPx(), at)
        drawCircle(surface, 3.dp.toPx(), at)
    }
}

private fun DrawScope.drawPace(
    t: TrendsUi, plot: Plot, y: (Long) -> Float,
    primary: Color, muted: Color, gold: Color, surface: Color, measurer: TextMeasurer,
) {
    // The budget the running total is heading for.
    t.budget?.let { b ->
        val by = y(b.paise)
        drawLine(gold, Offset(plot.left, by), Offset(plot.right, by), 2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 8f)), cap = StrokeCap.Round)
        val label = measurer.measure(b.formatCompact(), TextStyle(fontSize = NummusType.tiny.fontSize, fontWeight = FontWeight.Bold, color = gold))
        drawText(label, topLeft = Offset(plot.right - label.size.width, by - label.size.height - 2.dp.toPx()))
    }
    // The window before, lined up by position.
    t.paceBefore?.let { before ->
        val pts = before.take(t.points.size).mapIndexed { i, v -> Offset(plot.x(i), y(v.paise)) }
        drawPath(smoothPath(pts), muted.copy(alpha = 0.55f), style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
    }
    val pts = t.pace.mapIndexedNotNull { i, v -> v?.let { Offset(plot.x(i), y(it.paise)) } }
    if (pts.isEmpty()) return
    val line = smoothPath(pts)
    val fill = Path().apply {
        addPath(line)
        lineTo(pts.last().x, plot.bottom)
        lineTo(pts.first().x, plot.bottom)
        close()
    }
    drawPath(fill, Brush.verticalGradient(listOf(primary.copy(alpha = 0.30f), primary.copy(alpha = 0.02f)), plot.top, plot.bottom))
    // Where the period ends at the rate so far.
    t.projected?.let { p ->
        val end = Offset(plot.x(t.points.lastIndex), y(p.paise))
        drawLine(primary.copy(alpha = 0.6f), pts.last(), end, 2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(3f, 9f)), cap = StrokeCap.Round)
        drawCircle(primary.copy(alpha = 0.6f), 3.5.dp.toPx(), end)
    }
    drawPath(line, primary, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
    t.pace.getOrNull(t.selected)?.let { v ->
        val at = Offset(plot.x(t.selected), y(v.paise))
        drawCircle(primary, 7.dp.toPx(), at)
        drawCircle(surface, 3.dp.toPx(), at)
    }
}

private fun DrawScope.drawXLabels(t: TrendsUi, plot: Plot, measurer: TextMeasurer, ink: Color, muted: Color) {
    val n = t.points.size
    // About six labels at most; days step by a week so they land on 1, 8, 15, 22, 29.
    val stride = if (t.view.zoom == Zoom.DAYS) 7 else max(1, ceil(n / 6.0).toInt())
    t.points.forEachIndexed { i, p ->
        val on = i == t.selected
        if (i % stride != 0 && !on) return@forEachIndexed
        // Keep a chosen label from colliding with a regular one next to it.
        if (!on && abs(i - t.selected) in 1 until max(2, stride / 2 + 1) && stride > 1) return@forEachIndexed
        val style = TextStyle(
            fontSize = NummusType.tiny.fontSize,
            fontWeight = if (on) FontWeight.ExtraBold else FontWeight.SemiBold,
            color = if (on) ink else muted,
        )
        val label = measurer.measure(p.label, style)
        val x = (plot.x(i) - label.size.width / 2f).coerceIn(0f, size.width - label.size.width)
        drawText(label, topLeft = Offset(x, plot.bottom + 5.dp.toPx()))
    }
}

/** The thin line at the chosen point, and the bubble with its date and amount. */
private fun DrawScope.drawScrub(
    t: TrendsUi, plot: Plot, value: Money?, y: (Long) -> Float,
    measurer: TextMeasurer, ink: Color, paper: Color,
) {
    val p = t.selectedPoint
    val x = plot.x(t.selected)
    drawLine(ink.copy(alpha = 0.22f), Offset(x, plot.top - 4.dp.toPx()), Offset(x, plot.bottom), 1.5.dp.toPx())
    val text = when {
        value == null -> "${p.title} · still to come"
        t.view.style == ChartStyle.PACE -> "By ${p.title} · ${value.formatMoney()}"
        else -> "${p.title} · ${value.formatMoney()}"
    }
    val label = measurer.measure(text, TextStyle(fontSize = NummusType.chip.fontSize, fontWeight = FontWeight.Bold, color = paper))
    val padX = 10.dp.toPx()
    val padY = 5.dp.toPx()
    val w = label.size.width + 2 * padX
    val h = label.size.height + 2 * padY
    val left = (x - w / 2).coerceIn(0f, size.width - w)
    val top = (plot.top - h - 8.dp.toPx()).coerceAtLeast(0f)
    clipRect {
        drawRoundRect(ink, Offset(left, top), Size(w, h), CornerRadius(h / 2))
        drawText(label, topLeft = Offset(left + padX, top + padY))
    }
}
