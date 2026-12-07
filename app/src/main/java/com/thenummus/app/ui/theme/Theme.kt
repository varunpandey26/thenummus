package com.thenummus.app.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

private val LocalNummusColors = staticCompositionLocalOf { LightNummusColors }

/** Access to brand tokens: `Nummus.colors.primary`. */
object Nummus {
    val colors: NummusColors
        @Composable get() = LocalNummusColors.current
}

object Radius {
    val xs = RoundedCornerShape(10.dp)
    val s = RoundedCornerShape(14.dp)
    val m = RoundedCornerShape(18.dp)
    val l = RoundedCornerShape(22.dp)
    val header = RoundedCornerShape(bottomStart = 32.dp, bottomEnd = 32.dp)
}

@Composable
fun ThenummusTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colors = if (darkTheme) DarkNummusColors else LightNummusColors
    // Material components (dialogs, date picker, text fields) pick up the brand too.
    val material = if (darkTheme) {
        darkColorScheme(
            primary = colors.primary, onPrimary = colors.onPrimary,
            background = colors.background, onBackground = colors.ink,
            surface = colors.surface, onSurface = colors.ink, onSurfaceVariant = colors.muted,
            surfaceContainerHigh = colors.surface, outline = colors.outline,
            secondaryContainer = colors.primarySoft, onSecondaryContainer = colors.onPrimarySoft,
        )
    } else {
        lightColorScheme(
            primary = colors.primary, onPrimary = colors.onPrimary,
            background = colors.background, onBackground = colors.ink,
            surface = colors.surface, onSurface = colors.ink, onSurfaceVariant = colors.muted,
            surfaceContainerHigh = colors.surface, outline = colors.outline,
            secondaryContainer = colors.primarySoft, onSecondaryContainer = colors.onPrimarySoft,
        )
    }
    CompositionLocalProvider(LocalNummusColors provides colors) {
        MaterialTheme(colorScheme = material, content = content)
    }
}

/** Sets status bar icon colour: light icons over the indigo header, dark over light screens. */
@Composable
fun StatusBarIcons(lightIcons: Boolean) {
    val view = LocalView.current
    if (view.isInEditMode) return
    SideEffect {
        val window = (view.context as? Activity)?.window ?: return@SideEffect
        WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !lightIcons
    }
}
