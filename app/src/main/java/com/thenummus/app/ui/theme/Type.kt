package com.thenummus.app.ui.theme

import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.thenummus.app.R

@OptIn(ExperimentalTextApi::class)
private fun jakarta(weight: Int) = Font(
    resId = R.font.plus_jakarta_sans,
    weight = FontWeight(weight),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight)),
)

val PlusJakartaSans = FontFamily(
    jakarta(400), jakarta(500), jakarta(600), jakarta(700), jakarta(800),
)

/** Type scale from docs/BRAND.md. Amounts use tabular figures ("tnum"). */
object NummusType {
    private val base = TextStyle(fontFamily = PlusJakartaSans, fontFeatureSettings = "tnum")

    val display = base.copy(fontSize = 38.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-1).sp)
    val amountLarge = base.copy(fontSize = 30.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-1).sp)
    val heading = base.copy(fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.5).sp)
    val screenTitle = base.copy(fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
    val amount = base.copy(fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
    val title = base.copy(fontSize = 16.sp, fontWeight = FontWeight.Bold)
    val bodyStrong = base.copy(fontSize = 15.sp, fontWeight = FontWeight.Bold)
    val body = base.copy(fontSize = 14.sp, fontWeight = FontWeight.Medium, lineHeight = 20.sp)
    val chip = base.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    val label = base.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    val tiny = base.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
}
