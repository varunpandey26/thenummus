package com.thenummus.app.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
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
    // Material components (dialogs, time picker, text fields) pick up the brand too.
    val base = if (darkTheme) darkColorScheme() else lightColorScheme()
    val material = base.copy(
        primary = colors.primary, onPrimary = colors.onPrimary,
        primaryContainer = colors.primarySoft, onPrimaryContainer = colors.onPrimarySoft,
        secondaryContainer = colors.primarySoft, onSecondaryContainer = colors.onPrimarySoft,
        // The time picker's am/pm selector.
        tertiaryContainer = colors.goldSoft, onTertiaryContainer = colors.goldText,
        background = colors.background, onBackground = colors.ink,
        surface = colors.surface, onSurface = colors.ink, onSurfaceVariant = colors.muted,
        // Dialogs sit on surfaceContainerHigh; the picker's dial and fields on Highest.
        surfaceContainerHigh = colors.surface, surfaceContainerHighest = colors.background,
        outline = colors.outline, outlineVariant = colors.divider,
    )
    CompositionLocalProvider(LocalNummusColors provides colors) {
        MaterialTheme(colorScheme = material, typography = BrandTypography, content = content)
    }
}

/** Material's type scale in the brand font, so dialogs and pickers match the screens. */
private val BrandTypography: Typography = Typography().run {
    fun TextStyle.brand() = copy(fontFamily = PlusJakartaSans)
    Typography(
        displayLarge = displayLarge.brand(), displayMedium = displayMedium.brand(), displaySmall = displaySmall.brand(),
        headlineLarge = headlineLarge.brand(), headlineMedium = headlineMedium.brand(),
        headlineSmall = headlineSmall.brand().copy(fontWeight = FontWeight.ExtraBold),
        titleLarge = titleLarge.brand(), titleMedium = titleMedium.brand(), titleSmall = titleSmall.brand(),
        bodyLarge = bodyLarge.brand(), bodyMedium = bodyMedium.brand(), bodySmall = bodySmall.brand(),
        labelLarge = labelLarge.brand().copy(fontWeight = FontWeight.Bold), labelMedium = labelMedium.brand(), labelSmall = labelSmall.brand(),
    )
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
