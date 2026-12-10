package com.thenummus.app.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thenummus.app.ui.theme.Nummus
import com.thenummus.app.ui.theme.NummusType
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** The logo mark: an indigo coin with a gold rim and a gold wave. */
@Composable
fun CoinMark(size: Dp, modifier: Modifier = Modifier, inside: Color = Color(0xFF2A1EA8)) {
    val gold = Nummus.colors.gold
    Canvas(modifier.size(size)) {
        val s = this.size.minDimension / 64f
        val c = Offset(32f * s, 32f * s)
        // A gold disc, with the indigo face drawn only above the wave. (Painting a gold wave over an
        // indigo face left a faint dark seam where the wave meets the rim.)
        drawCircle(gold, radius = 30f * s, center = c)
        val aboveWave = Path().apply {
            moveTo(4f * s, 36f * s)
            quadraticTo(18f * s, 30f * s, 32f * s, 36f * s)
            quadraticTo(46f * s, 42f * s, 60f * s, 36f * s)
            lineTo(60f * s, 0f)
            lineTo(4f * s, 0f)
            close()
        }
        clipPath(aboveWave) { drawCircle(inside, radius = 25f * s, center = c) }
    }
}

/**
 * The Home meter: a coin filled to the share of the pool that is left. When the cycle is
 * overspent the rim turns coral and the figure goes negative; with [liquid] the coin then holds
 * red, as much as the share overspent. With [liquid] the fill also moves like liquid: it stays
 * level as the phone turns, sways and settles, and ripples after a shake (still, if the phone's
 * animations are turned off).
 */
@Composable
fun CoinMeter(
    fraction: Double,
    size: Dp,
    modifier: Modifier = Modifier,
    rim: Dp = 6.dp,
    showLabel: Boolean = true,
    liquid: Boolean = false,
) {
    val colors = Nummus.colors
    val overspent = fraction < 0
    val percent = (fraction * 100).roundToInt()
    val label = if (overspent) "−${-percent}%" else "$percent%"
    val description = if (overspent) "Overspent by ${-percent} percent" else "$percent percent left"
    val motion = if (liquid) rememberSlosh() else null

    val share = when {
        !overspent -> fraction.coerceIn(0.0, 1.0).toFloat()
        // As deep as the overspend, with a thin layer at least so it reads as red.
        liquid -> (-fraction).coerceIn(MIN_RED, 1.0).toFloat()
        else -> 0f
    }
    // The level eases to a new value instead of jumping when an entry is added or removed.
    val level by animateFloatAsState(targetValue = share, animationSpec = tween(600), label = "coin level")
    val fill = if (overspent) OVERSPENT_LIQUID else colors.gold

    // The label is drawn on the canvas twice: white over the empty face, dark over the gold, cut
    // along the liquid's surface, so every part of each letter stays clear as the liquid moves.
    val measurer = rememberTextMeasurer()
    val labelStyle = NummusType.display.copy(fontSize = (size.value * 0.27f).sp)
    val labelLayout = remember(label, labelStyle) { measurer.measure(label, labelStyle) }

    Box(modifier.size(size).semantics { contentDescription = description }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            val r = this.size.minDimension / 2f
            val rimPx = rim.toPx()
            val inner = r - rimPx
            drawCircle(colors.primaryDeep, radius = inner)
            var liquidShape: Path? = null
            if (level > 0f) {
                val depth = if (liquid) liquidDepth(level) else level
                val top = center.y + inner - 2 * inner * depth
                val left = center.x - inner
                val bottom = center.y + inner + 1f
                val slosh = motion?.read()
                val surface = Path().apply {
                    if (slosh == null) {
                        moveTo(left, top)
                        lineTo(center.x + inner, top)
                    } else {
                        // Waves shrink near empty and full, so they never leave gaps at the rim.
                        val wave = inner * slosh.waveHeight() * (min(depth, 1f - depth) * 6f).coerceAtMost(1f)
                        moveTo(left, top + wave * sin(slosh.phase))
                        for (i in 1..WAVE_STEPS) {
                            val x = left + 2 * inner * i / WAVE_STEPS
                            lineTo(x, top + wave * sin(slosh.phase + 3f * PI.toFloat() * i / WAVE_STEPS))
                        }
                    }
                    lineTo(center.x + inner, bottom)
                    lineTo(left, bottom)
                    close()
                }
                if (slosh != null) {
                    // Lean the liquid to stay level with the ground, turning about the coin's centre.
                    surface.transform(
                        Matrix().apply {
                            translate(center.x, center.y)
                            rotateZ(slosh.angle * 180f / PI.toFloat())
                            translate(-center.x, -center.y)
                        },
                    )
                }
                val circle = Path().apply { addOval(Rect(center, inner)) }
                liquidShape = Path().apply { op(surface, circle, PathOperation.Intersect) }
                drawPath(liquidShape, fill)
            }
            drawCircle(
                if (overspent) colors.overspentRim else colors.gold,
                radius = r - rimPx / 2f,
                style = Stroke(width = rimPx),
            )
            if (showLabel) {
                val at = Offset(center.x - labelLayout.size.width / 2f, center.y - labelLayout.size.height / 2f)
                drawText(labelLayout, Color.White, at)
                // Over red the white already reads well; over gold the letters turn dark.
                if (liquidShape != null && !overspent) clipPath(liquidShape) { drawText(labelLayout, colors.onGold, at) }
            }
        }
    }
}

private const val WAVE_STEPS = 24

/** The smallest red layer shown when overspent, as a share of the coin. */
private const val MIN_RED = 0.06

/** The overspent liquid: a clear red that still reads against the indigo face. */
private val OVERSPENT_LIQUID = Color(0xFFE5534B)
