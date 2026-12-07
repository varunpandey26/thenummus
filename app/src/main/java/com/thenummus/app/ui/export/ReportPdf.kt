package com.thenummus.app.ui.export

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.thenummus.app.domain.model.Money
import com.thenummus.app.ui.format.formatRupees
import java.io.OutputStream
import kotlin.math.abs

/** Draws a [CycleReport] onto A4 pages with Android's built-in PDF support. */
object ReportPdf {
    private const val WIDTH = 595 // A4 in points
    private const val HEIGHT = 842
    private const val MARGIN = 48f
    private const val BOTTOM = HEIGHT - MARGIN

    private val INK = Color.rgb(0x17, 0x14, 0x2E)
    private val MUTED = Color.rgb(0x6B, 0x68, 0x85)
    private val PRIMARY = Color.rgb(0x2A, 0x1E, 0xA8)
    private val GREEN = Color.rgb(0x1E, 0x7A, 0x4C)
    private val RULE = Color.rgb(0xE4, 0xE2, 0xEE)

    fun write(report: CycleReport, out: OutputStream) {
        val doc = PdfDocument()
        try {
            Pages(doc, report.footer).apply {
                text(report.title, 22f, PRIMARY, bold = true); y += 30f
                text(report.range, 13f, MUTED); y += 28f

                for ((label, value) in report.figures) row(label, value, 12f); y += 14f

                if (report.categories.isNotEmpty()) {
                    heading("Spends by category")
                    for ((label, value) in report.categories) row(label, value, 11f)
                    y += 14f
                }

                heading("Entries")
                if (report.days.isEmpty()) {
                    need(18f); text("Nothing logged in this cycle.", 11f, MUTED); y += 18f
                }
                for (day in report.days) {
                    need(34f)
                    y += 6f
                    text(day.label, 9f, MUTED, bold = true); y += 14f
                    for (r in day.rows) {
                        need(30f)
                        val incoming = r.signedAmount.isPositive
                        val amount = (if (incoming) "+" else "−") + Money(abs(r.signedAmount.paise)).formatRupees()
                        text(r.title, 11f, INK)
                        text(amount, 11f, if (incoming) GREEN else INK, bold = true, right = true)
                        y += 13f
                        text(r.subtitle, 9f, MUTED); y += 15f
                    }
                }
                finish()
            }
            doc.writeTo(out)
        } finally {
            doc.close()
        }
    }

    private class Pages(private val doc: PdfDocument, private val footer: String) {
        private var number = 0
        private var page: PdfDocument.Page = start()
        private val canvas: Canvas get() = page.canvas
        var y = MARGIN + 12f
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        private fun start(): PdfDocument.Page {
            number++
            return doc.startPage(PdfDocument.PageInfo.Builder(WIDTH, HEIGHT, number).create())
        }

        private fun close() {
            paint.apply { textSize = 8f; color = MUTED; typeface = Typeface.DEFAULT; textAlign = Paint.Align.LEFT }
            canvas.drawText("$footer · page $number", MARGIN, HEIGHT - 24f, paint)
            doc.finishPage(page)
        }

        /** Starts a new page if [height] more points won't fit. */
        fun need(height: Float) {
            if (y + height <= BOTTOM) return
            close()
            page = start()
            y = MARGIN + 12f
        }

        fun text(s: String, size: Float, color: Int, bold: Boolean = false, right: Boolean = false) {
            paint.textSize = size
            paint.color = color
            paint.typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            paint.textAlign = if (right) Paint.Align.RIGHT else Paint.Align.LEFT
            val maxWidth = WIDTH - 2 * MARGIN - if (right) 0f else 110f
            var fitted = s
            if (paint.measureText(fitted) > maxWidth) {
                while (fitted.isNotEmpty() && paint.measureText("$fitted…") > maxWidth) fitted = fitted.dropLast(1)
                fitted += "…"
            }
            canvas.drawText(fitted, if (right) WIDTH - MARGIN else MARGIN, y, paint)
        }

        fun row(label: String, value: String, size: Float) {
            need(size + 8f)
            text(label, size, INK)
            text(value, size, INK, bold = true, right = true)
            y += size + 8f
        }

        fun heading(s: String) {
            need(40f)
            paint.color = RULE
            canvas.drawLine(MARGIN, y - 4f, WIDTH - MARGIN, y - 4f, paint)
            y += 14f
            text(s, 14f, PRIMARY, bold = true)
            y += 20f
        }

        fun finish() = close()
    }
}
