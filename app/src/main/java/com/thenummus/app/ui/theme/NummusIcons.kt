package com.thenummus.app.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/**
 * The brand icon set: 24px grid, 2px round stroke (docs/BRAND.md). Tint with `Icon(tint = …)`.
 */
object NummusIcons {

    private fun stroke(name: String, vararg paths: String, width: Float = 2f): ImageVector {
        val builder = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
        for (d in paths) {
            builder.addPath(
                pathData = PathParser().parsePathString(d).toNodes(),
                stroke = SolidColor(Color.Black),
                strokeLineWidth = width,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }
        return builder.build()
    }

    private fun filled(name: String, d: String): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
            .addPath(pathData = PathParser().parsePathString(d).toNodes(), fill = SolidColor(Color.Black))
            .build()

    private const val STAR = "M12 3.5l2.6 5.4 5.9.8-4.3 4.1 1 5.8L12 16.8l-5.2 2.8 1-5.8-4.3-4.1 5.9-.8z"
    val Star = stroke("Star", STAR, width = 1.8f)
    val StarFilled = filled("StarFilled", STAR)
    val Globe = stroke("Globe", circle(12f, 12f, 9f), "M3 12h18M12 3c2.5 2.7 3.8 5.7 3.8 9s-1.3 6.3-3.8 9c-2.5-2.7-3.8-5.7-3.8-9s1.3-6.3 3.8-9z")

    private fun circle(cx: Float, cy: Float, r: Float) =
        "M${cx - r},$cy a$r,$r 0 1,0 ${2 * r},0 a$r,$r 0 1,0 ${-2 * r},0"

    val Home = stroke("Home", "M3 11l9-7 9 7v9a1 1 0 0 1-1 1h-5v-6h-6v6H4a1 1 0 0 1-1-1z")
    val Card = stroke("Card", "M5 5h14a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V7a2 2 0 0 1 2-2z", "M3 10h18")
    val Balances = stroke("Balances", "M4 7h16M4 12h10M4 17h6")
    val Trends = stroke("Trends", "M4 20h16", "M7 16v-4M12 16V7M17 16v-7")
    val History = stroke("History", circle(12f, 12f, 9f), "M12 7v5l3 2")
    val Profile = stroke("Profile", circle(12f, 8f, 4f), "M4 21c1.5-4 4.5-6 8-6s6.5 2 8 6")
    val Sparkle = stroke("Sparkle", "M12 3l1.8 5.2L19 10l-5.2 1.8L12 17l-1.8-5.2L5 10l5.2-1.8z")
    val Calendar = stroke("Calendar", "M5 5h14a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V7a2 2 0 0 1 2-2z", "M3 10h18M8 3v4M16 3v4")
    val Repeat = stroke("Repeat", "M17 2l4 4-4 4M3 11V9a3 3 0 0 1 3-3h15M7 22l-4-4 4-4M21 13v2a3 3 0 0 1-3 3H3")
    val Shield = stroke("Shield", "M12 3l8 3v6c0 4.5-3.4 8.2-8 9-4.6-.8-8-4.5-8-9V6z", "M9 12l2 2 4-4")
    val Document = stroke("Document", "M7 3h7l5 5v12a1 1 0 0 1-1 1H7a1 1 0 0 1-1-1V4a1 1 0 0 1 1-1z", "M14 3v5h5M9 13h6M9 17h4")
    val Wrench = stroke("Wrench", "M14.7 6.3a4 4 0 0 0-5.4 5.4L4 17l3 3 5.3-5.3a4 4 0 0 0 5.4-5.4l-2.5 2.5-2.5-.6-.6-2.5z")
    val Transfer = stroke("Transfer", "M7 17L17 7M8 7h9v9")
    val Lock = stroke("Lock", "M7 11h10a2 2 0 0 1 2 2v6a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2v-6a2 2 0 0 1 2-2z", "M8 11V7a4 4 0 0 1 8 0v4")
    val Cloud = stroke("Cloud", "M7 18a5 5 0 0 1-.5-10A6 6 0 0 1 18 9a4.5 4.5 0 0 1-.5 9z")
    val Export = stroke("Export", "M12 4v12M7 11l5 5 5-5M5 20h14")
    val Import = stroke("Import", "M12 16V4M7 9l5-5 5 5M5 20h14")
    val Plus = stroke("Plus", "M12 5v14M5 12h14", width = 2.6f)
    val Close = stroke("Close", "M6 6l12 12M18 6L6 18", width = 2.2f)
    val Back = stroke("Back", "M15 6l-6 6 6 6", width = 2.2f)
    val Chevron = stroke("Chevron", "M9 6l6 6-6 6")
    val Check = stroke("Check", "M5 12l5 5 9-10", width = 2.4f)
    val Alert = stroke("Alert", circle(12f, 12f, 9f), "M12 8v5M12 16.5v.5")
    val ArrowUp = stroke("ArrowUp", "M12 19V5M5 12l7-7 7 7")
    val Pie = stroke("Pie", circle(12f, 12f, 9f), "M12 3v9h9")
    val Coins = stroke(
        "Coins",
        "M4 7c0-1.7 3.6-3 8-3s8 1.3 8 3-3.6 3-8 3-8-1.3-8-3z",
        "M4 7v5c0 1.7 3.6 3 8 3s8-1.3 8-3V7",
        "M4 12v5c0 1.7 3.6 3 8 3s8-1.3 8-3v-5",
    )
    val Eye = stroke("Eye", "M2 12s3.6-7 10-7 10 7 10 7-3.6 7-10 7S2 12 2 12z", circle(12f, 12f, 3f))
    val Bell = stroke("Bell", "M6 16V11a6 6 0 0 1 12 0v5l2 2H4z", "M10 21h4")
    val Theme = stroke("Theme", "M20 14.5A8 8 0 0 1 9.5 4a8 8 0 1 0 10.5 10.5z")
    val Grid = stroke("Grid", "M4 4h7v7H4zM13 4h7v7h-7zM4 13h7v7H4zM13 13h7v7h-7z")
    val Info = stroke("Info", circle(12f, 12f, 9f), "M12 11v5M12 7.5v.5")
    val TrendDown = stroke("TrendDown", "M3 7l6 6 4-4 8 8", "M21 11v6h-6")
}
