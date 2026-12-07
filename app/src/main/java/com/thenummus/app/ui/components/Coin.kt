package com.thenummus.app.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thenummus.app.ui.theme.Nummus
import com.thenummus.app.ui.theme.NummusType
import kotlin.math.roundToInt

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
 * overspent the coin is empty with a coral rim and shows a negative figure.
 */
@Composable
fun CoinMeter(
    fraction: Double,
    size: Dp,
    modifier: Modifier = Modifier,
    rim: Dp = 6.dp,
    showLabel: Boolean = true,
) {
    val colors = Nummus.colors
    val overspent = fraction < 0
    val percent = (fraction * 100).roundToInt()
    val label = if (overspent) "−${-percent}%" else "$percent%"
    val description = if (overspent) "Overspent by ${-percent} percent" else "$percent percent left"

    // The gold level eases to a new value instead of jumping when an entry is added or removed.
    val level by animateFloatAsState(
        targetValue = if (overspent) 0f else fraction.coerceIn(0.0, 1.0).toFloat(),
        animationSpec = tween(600),
        label = "coin level",
    )

    Box(modifier.size(size).semantics { contentDescription = description }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            val r = this.size.minDimension / 2f
            val rimPx = rim.toPx()
            val inner = r - rimPx
            drawCircle(colors.primaryDeep, radius = inner)
            if (level > 0f) {
                val clip = Path().apply { addOval(androidx.compose.ui.geometry.Rect(center, inner)) }
                clipPath(clip) {
                    val top = center.y + inner - 2 * inner * level
                    drawRect(colors.gold, topLeft = Offset(0f, top), size = androidx.compose.ui.geometry.Size(this.size.width, this.size.height - top))
                }
            }
            drawCircle(
                if (overspent) colors.overspentRim else colors.gold,
                radius = r - rimPx / 2f,
                style = Stroke(width = rimPx),
            )
        }
        if (showLabel) {
            val textColor = if (overspent || fraction < 0.5) Color.White else colors.onGold
            Text(
                label,
                style = NummusType.display.copy(fontSize = (size.value * 0.27f).sp),
                color = textColor,
            )
        }
    }
}
