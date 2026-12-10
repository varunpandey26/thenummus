package com.thenummus.app.domain

import java.util.Currency
import java.util.Locale

/** A currency as the app shows it. [decimals] is how many the currency uses (0 for yen, 3 for dinars). */
data class CurrencyInfo(
    val code: String,
    val symbol: String,
    val name: String,
    /** The country it's shown with in lists; for the euro, the EU. */
    val country: String,
    /** ISO country code for the flag, e.g. "US". "EU" for the euro. */
    val countryCode: String,
    val decimals: Int,
) {
    val flag: String
        get() = countryCode.uppercase().map { Character.toChars(0x1F1E6 + (it - 'A')).concatToString() }.joinToString("")

    /** Amounts are kept in hundredths, so at most 2 decimals are shown or typed. */
    val shownDecimals: Int get() = decimals.coerceAtMost(2)
}

/**
 * The currencies the app knows well, and lookups for any other ISO currency. Amounts are always
 * stored in hundredths of the currency (Money.paise), whatever the currency.
 */
object Currencies {

    val INR = CurrencyInfo("INR", "₹", "Indian rupee", "India", "IN", 2)

    /** The 20 main currencies the Currency exchange list shows, in this order. */
    val MAIN: List<CurrencyInfo> = listOf(
        CurrencyInfo("USD", "$", "US dollar", "United States", "US", 2),
        CurrencyInfo("AED", "AED", "UAE dirham", "United Arab Emirates", "AE", 2),
        CurrencyInfo("EUR", "€", "Euro", "Euro area", "EU", 2),
        CurrencyInfo("GBP", "£", "British pound", "United Kingdom", "GB", 2),
        CurrencyInfo("SAR", "SAR", "Saudi riyal", "Saudi Arabia", "SA", 2),
        CurrencyInfo("SGD", "S$", "Singapore dollar", "Singapore", "SG", 2),
        CurrencyInfo("JPY", "¥", "Japanese yen", "Japan", "JP", 0),
        CurrencyInfo("AUD", "A$", "Australian dollar", "Australia", "AU", 2),
        CurrencyInfo("CAD", "C$", "Canadian dollar", "Canada", "CA", 2),
        CurrencyInfo("CHF", "CHF", "Swiss franc", "Switzerland", "CH", 2),
        CurrencyInfo("QAR", "QAR", "Qatari riyal", "Qatar", "QA", 2),
        CurrencyInfo("KWD", "KWD", "Kuwaiti dinar", "Kuwait", "KW", 3),
        CurrencyInfo("OMR", "OMR", "Omani rial", "Oman", "OM", 3),
        CurrencyInfo("BHD", "BHD", "Bahraini dinar", "Bahrain", "BH", 3),
        CurrencyInfo("MYR", "RM", "Malaysian ringgit", "Malaysia", "MY", 2),
        CurrencyInfo("THB", "฿", "Thai baht", "Thailand", "TH", 2),
        CurrencyInfo("CNY", "CN¥", "Chinese yuan", "China", "CN", 2),
        CurrencyInfo("HKD", "HK$", "Hong Kong dollar", "Hong Kong", "HK", 2),
        CurrencyInfo("NZD", "NZ$", "New Zealand dollar", "New Zealand", "NZ", 2),
        INR,
    )

    private val byCode = MAIN.associateBy { it.code }
    private val allCached by lazy { computeAll() }

    /** Any ISO 4217 code; unknown ones are described from Java's currency data. Null if not a currency. */
    fun of(code: String): CurrencyInfo? {
        byCode[code]?.let { return it }
        val c = runCatching { Currency.getInstance(code) }.getOrNull() ?: return null
        val country = Locale.getAvailableLocales()
            .firstOrNull { it.country.length == 2 && runCatching { Currency.getInstance(it)?.currencyCode == code }.getOrDefault(false) }
        return CurrencyInfo(
            code = c.currencyCode,
            symbol = c.getSymbol(Locale.ENGLISH).takeIf { it != c.currencyCode && it.length <= 3 } ?: c.currencyCode,
            name = c.getDisplayName(Locale.ENGLISH),
            country = country?.getDisplayCountry(Locale.ENGLISH) ?: c.getDisplayName(Locale.ENGLISH),
            countryCode = country?.country ?: "UN",
            decimals = c.defaultFractionDigits.coerceAtLeast(0),
        )
    }

    /** The currency used in a country (ISO code like "de"), or null. */
    fun forCountry(countryCode: String): CurrencyInfo? {
        val cc = countryCode.trim().uppercase()
        if (cc.length != 2) return null
        val code = runCatching { Currency.getInstance(Locale("", cc))?.currencyCode }.getOrNull() ?: return null
        return of(code)
    }

    /** Every currency someone can pick as their home currency: the main ones first, then the rest A–Z. */
    fun all(): List<CurrencyInfo> = allCached

    private fun computeAll(): List<CurrencyInfo> {
        val others = Currency.getAvailableCurrencies()
            .map { it.currencyCode }
            .filter { it !in byCode && it.length == 3 && !it.startsWith("X") }
            .mapNotNull { of(it) }
            .filter { it.countryCode != "UN" }
            .sortedBy { it.name }
        return MAIN.sortedBy { if (it.code == "INR") "" else it.name } + others
    }
}

/**
 * The user's home currency, for formatting amounts anywhere in the app. Set by FinanceRepository
 * whenever the data loads or the profile changes; rupees until then (and for existing users).
 */
object HomeCurrency {
    @Volatile
    var current: CurrencyInfo = Currencies.INR
        private set

    fun set(code: String) {
        current = Currencies.of(code) ?: Currencies.INR
    }
}
