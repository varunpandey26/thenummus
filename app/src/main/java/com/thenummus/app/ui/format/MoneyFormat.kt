package com.thenummus.app.ui.format

import com.thenummus.app.domain.CurrencyInfo
import com.thenummus.app.domain.HomeCurrency
import com.thenummus.app.domain.model.Money
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Currency
import java.util.Locale
import kotlin.math.abs

/**
 * An amount in [currency] (the home currency unless given). Rupees use Indian grouping, 1,00,000;
 * other currencies follow the phone's region (1.234,56 € on a German phone). Decimals are shown
 * only when not zero. `₹23,800`, `₹1,25,000.50`, `−₹640`.
 */
fun Money.formatMoney(showSign: Boolean = false, currency: CurrencyInfo = HomeCurrency.current): String {
    val body = formatAbs(abs(paise), currency, Locale.getDefault())
    return when {
        paise < 0 -> "−$body"
        showSign && paise > 0 -> "+$body"
        else -> body
    }
}

internal fun formatAbs(absPaise: Long, currency: CurrencyInfo, locale: Locale): String {
    val whole = absPaise / 100
    val rest = absPaise % 100
    if (currency.code == "INR") {
        val digits = whole.toString()
        val grouped = if (digits.length <= 3) {
            digits
        } else {
            val last3 = digits.takeLast(3)
            val head = digits.dropLast(3).reversed().chunked(2).joinToString(",").reversed()
            "$head,$last3"
        }
        return if (rest == 0L) "${currency.symbol}$grouped" else "${currency.symbol}$grouped.%02d".format(rest)
    }
    val fraction = if (rest != 0L) currency.shownDecimals else 0
    val nf = (NumberFormat.getCurrencyInstance(locale) as? DecimalFormat) ?: DecimalFormat("¤#,##0.00")
    runCatching { nf.currency = Currency.getInstance(currency.code) }
    nf.decimalFormatSymbols = nf.decimalFormatSymbols.apply { currencySymbol = currency.symbol }
    nf.minimumFractionDigits = fraction
    nf.maximumFractionDigits = fraction
    nf.roundingMode = RoundingMode.HALF_UP
    val text = nf.format(BigDecimal.valueOf(absPaise, 2)).replace('-', ' ').trim()
    // A letter code like "AED" reads better with a space before or after the number.
    val sym = currency.symbol
    return when {
        sym.last().isLetter() && text.startsWith(sym) && text.getOrNull(sym.length)?.isDigit() == true ->
            sym + " " + text.substring(sym.length)
        sym.first().isLetter() && text.endsWith(sym) && text.getOrNull(text.length - sym.length - 1)?.isDigit() == true ->
            text.dropLast(sym.length) + " " + sym
        else -> text
    }
}

/** The amount as the user would type it into a field: `640`, `125.5`, `125.05`. No sign. */
fun Money.toPlainAmount(): String {
    val p = abs(paise)
    val rest = p % 100
    return when {
        rest == 0L -> "${p / 100}"
        rest % 10 == 0L -> "${p / 100}.${rest / 10}"
        else -> "${p / 100}.%02d".format(rest)
    }
}

/**
 * Reads what the user typed into an amount field: digits, optional grouping, up to two decimals.
 * A comma followed by only 1 or 2 digits at the end is a decimal comma ("12,5", as typed on many
 * European phones); otherwise commas, dots before a later comma, and spaces are grouping.
 * Returns null for anything else, or for zero.
 */
fun parseAmount(text: String): Money? {
    var clean = text.trim().replace(" ", "").replace(" ", "").replace(" ", "")
    val lastComma = clean.lastIndexOf(',')
    val lastDot = clean.lastIndexOf('.')
    clean = if (lastComma > lastDot && clean.length - lastComma - 1 in 0..2) {
        // Decimal comma: drop the dots (grouping) and make the comma a point.
        clean.substring(0, lastComma).replace(".", "").replace(",", "") + "." + clean.substring(lastComma + 1)
    } else {
        clean.replace(",", "")
    }
    if (!Regex("""\d{1,9}(\.\d{0,2})?""").matches(clean)) return null
    val parts = clean.split(".")
    val units = parts[0].toLong()
    val hundredths = parts.getOrNull(1)?.padEnd(2, '0')?.toLong() ?: 0L
    val total = units * 100 + hundredths
    return if (total > 0) Money(total) else null
}

/** Short enough to sit under a chart bar: "₹12k", "₹1.2L", "€800", "$1.5M". */
fun Money.formatCompact(currency: CurrencyInfo = HomeCurrency.current): String {
    val units = abs(paise) / 100
    fun trimmed(v: Double) = if (v >= 10) Math.round(v).toString() else "%.1f".format(Locale.ENGLISH, v).removeSuffix(".0")
    val s = currency.symbol
    return when {
        currency.code == "INR" && units >= 1_00_000 -> s + trimmed(units / 1_00_000.0) + "L"
        units >= 1_000_000 -> s + trimmed(units / 1_000_000.0) + "M"
        units >= 1_000 -> s + trimmed(units / 1_000.0) + "k"
        else -> "$s$units"
    }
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
/**
 * One unit of [from] in [to]: "€1 = ₹94.20", "₹1 = €0.01062". Two decimals from 1 up; small
 * rates keep 4 significant digits so they don't read as zero.
 */
fun formatRate(from: CurrencyInfo, to: CurrencyInfo, rate: Double, locale: Locale = Locale.getDefault()): String {
    val nf = NumberFormat.getNumberInstance(if (to.code == "INR") Locale("en", "IN") else locale)
    if (rate >= 1) {
        nf.minimumFractionDigits = 2
        nf.maximumFractionDigits = 2
    } else {
        val bd = BigDecimal(rate).round(java.math.MathContext(4))
        nf.minimumFractionDigits = 0
        nf.maximumFractionDigits = bd.scale().coerceAtLeast(2)
    }
    fun sym(c: CurrencyInfo) = if (c.symbol.last().isLetter()) c.symbol + " " else c.symbol
    return "${sym(from)}1 = ${sym(to)}${nf.format(rate)}"
}

/** A rate as an amount of [currency]: "₹87.75", "€0.01062". */
fun formatRateValue(currency: CurrencyInfo, rate: Double, locale: Locale = Locale.getDefault()): String {
    val nf = NumberFormat.getNumberInstance(if (currency.code == "INR") Locale("en", "IN") else locale)
    if (rate >= 1) {
        nf.minimumFractionDigits = 2
        nf.maximumFractionDigits = 2
    } else {
        nf.minimumFractionDigits = 0
        nf.maximumFractionDigits = BigDecimal(rate).round(java.math.MathContext(4)).scale().coerceAtLeast(2)
    }
    val sym = if (currency.symbol.last().isLetter()) currency.symbol + " " else currency.symbol
    return sym + nf.format(rate)
}
