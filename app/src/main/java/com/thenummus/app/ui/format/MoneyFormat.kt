package com.thenummus.app.ui.format

import com.thenummus.app.domain.model.Money
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

/**
 * Indian-style grouping: 1,00,000. Paise are shown only when not zero.
 * `₹23,800`, `₹1,25,000.50`, `−₹640`.
 */
fun Money.formatRupees(showSign: Boolean = false): String {
    val absPaise = abs(paise)
    val rupees = absPaise / 100
    val rest = absPaise % 100
    val digits = rupees.toString()
    val grouped = if (digits.length <= 3) {
        digits
    } else {
        val last3 = digits.takeLast(3)
        val head = digits.dropLast(3).reversed().chunked(2).joinToString(",").reversed()
        "$head,$last3"
    }
    val body = if (rest == 0L) "₹$grouped" else "₹$grouped.%02d".format(rest)
    return when {
        paise < 0 -> "−$body"
        showSign && paise > 0 -> "+$body"
        else -> body
    }
}

/** The amount as the user would type it into a field: `640`, `125.5`, `125.05`. No sign. */
fun Money.toPlainRupees(): String {
    val p = abs(paise)
    val rest = p % 100
    return when {
        rest == 0L -> "${p / 100}"
        rest % 10 == 0L -> "${p / 100}.${rest / 10}"
        else -> "${p / 100}.%02d".format(rest)
    }
}

/**
 * Reads what the user typed into an amount field: digits, optional commas, up to two decimals.
 * Returns null for anything else, or for zero.
 */
fun parseRupees(text: String): Money? {
    val clean = text.replace(",", "").trim()
    if (!Regex("""\d{1,9}(\.\d{0,2})?""").matches(clean)) return null
    val parts = clean.split(".")
    val rupees = parts[0].toLong()
    val paise = parts.getOrNull(1)?.padEnd(2, '0')?.toLong() ?: 0L
    val total = rupees * 100 + paise
    return if (total > 0) Money(total) else null
}

private val dayMonth = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)
private val monthName = DateTimeFormatter.ofPattern("MMMM", Locale.ENGLISH)

fun LocalDate.dayMonth(): String = format(dayMonth)
fun LocalDate.monthName(): String = format(monthName)

fun ordinal(day: Int): String = day.toString() + when {
    day in 11..13 -> "th"
    day % 10 == 1 -> "st"
    day % 10 == 2 -> "nd"
    day % 10 == 3 -> "rd"
    else -> "th"
}

/** "just now", "5 min ago", "3 h ago", "2 days ago". */
fun agoText(thenMillis: Long, nowMillis: Long): String {
    val minutes = (nowMillis - thenMillis).coerceAtLeast(0) / 60_000
    return when {
        minutes < 1 -> "just now"
        minutes < 60 -> "$minutes min ago"
        minutes < 24 * 60 -> "${minutes / 60} h ago"
        minutes < 48 * 60 -> "yesterday"
        else -> "${minutes / (24 * 60)} days ago"
    }
}