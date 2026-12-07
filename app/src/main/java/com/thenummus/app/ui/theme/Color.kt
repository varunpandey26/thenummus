package com.thenummus.app.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/** Brand colour tokens (docs/BRAND.md). Screens use these, not raw hex values. */
@Immutable
data class NummusColors(
    val header: Color,
    val primary: Color,
    val primaryDeep: Color,
    val onPrimary: Color,
    val onPrimaryMuted: Color,
    val primarySoft: Color,
    val onPrimarySoft: Color,
    val gold: Color,
    val onGold: Color,
    val goldSoft: Color,
    val goldText: Color,
    val ink: Color,
    val muted: Color,
    val background: Color,
    val surface: Color,
    val outline: Color,
    val divider: Color,
    val savingsBg: Color,
    val savingsText: Color,
    val debtBg: Color,
    val debtText: Color,
    val overspentRim: Color,
    val isDark: Boolean,
)

val LightNummusColors = NummusColors(
    header = Color(0xFF3B2BD9),
    primary = Color(0xFF3B2BD9),
    primaryDeep = Color(0xFF2A1EA8),
    onPrimary = Color(0xFFFFFFFF),
    onPrimaryMuted = Color(0xFFD6D1FF),
    primarySoft = Color(0xFFE8E5FF),
    onPrimarySoft = Color(0xFF2A1EA8),
    gold = Color(0xFFFFC93C),
    onGold = Color(0xFF17142E),
    goldSoft = Color(0xFFFFF1C7),
    goldText = Color(0xFF8A6100),
    ink = Color(0xFF17142E),
    muted = Color(0xFF5D5880),
    background = Color(0xFFF5F4FA),
    surface = Color(0xFFFFFFFF),
    outline = Color(0xFFE6E3F2),
    divider = Color(0xFFF0EEF7),
    savingsBg = Color(0xFFDDF7F2),
    savingsText = Color(0xFF0B4F47),
    debtBg = Color(0xFFFFE3D6),
    debtText = Color(0xFF7A2C0B),
    overspentRim = Color(0xFFFF9F7A),
    isDark = false,
)

val DarkNummusColors = NummusColors(
    header = Color(0xFF241C7A),
    primary = Color(0xFF8B7FFF),
    primaryDeep = Color(0xFF2A1EA8),
    onPrimary = Color(0xFF100E1F),
    onPrimaryMuted = Color(0xFFC9C3F5),
    primarySoft = Color(0xFF2B2560),
    onPrimarySoft = Color(0xFFD6D1FF),
    gold = Color(0xFFFFC93C),
    onGold = Color(0xFF17142E),
    goldSoft = Color(0xFF3A3018),
    goldText = Color(0xFFFFD56A),
    ink = Color(0xFFF1EFFF),
    muted = Color(0xFFA6A1C8),
    background = Color(0xFF100E1F),
    surface = Color(0xFF1B1830),
    outline = Color(0xFF2B2747),
    divider = Color(0xFF26223F),
    savingsBg = Color(0xFF143B37),
    savingsText = Color(0xFF5EDBC6),
    debtBg = Color(0xFF45241A),
    debtText = Color(0xFFFF9F7A),
    overspentRim = Color(0xFFFF9F7A),
    isDark = true,
)

/** Category colours, assigned in list order (docs/BRAND.md). */
val CategoryPalette = listOf(
    Color(0xFFFF7A45), Color(0xFF14B8A6), Color(0xFFE5489A), Color(0xFFFFC93C), Color(0xFF3B2BD9),
    Color(0xFF3B9EFF), Color(0xFF7BC043), Color(0xFF9B5DE5), Color(0xFF8A8FA3),
)

fun categoryColor(index: Int): Color =
    if (index < 0) CategoryPalette.last() else CategoryPalette[index % CategoryPalette.size]
