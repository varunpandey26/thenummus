package com.thenummus.app.data.location

import com.thenummus.app.data.FinanceData
import com.thenummus.app.data.device.DeviceSettings
import com.thenummus.app.domain.Currencies
import com.thenummus.app.domain.CurrencyInfo
import com.thenummus.app.domain.model.Money
import javax.inject.Inject
import javax.inject.Singleton

/** The currency of where the phone is, and how it was decided. */
data class Here(
    val currency: CurrencyInfo,
    /** True when the user picked it by hand in Currency exchange. */
    val manual: Boolean,
    /** False when nothing could be detected and the home currency is assumed. */
    val known: Boolean,
)

/**
 * Where the user is, as a currency (IDEA 4.11): their own pick if they made one, else the mobile
 * network's country, else home.
 */
@Singleton
class WhereYouAre @Inject constructor(
    private val countries: CountrySource,
    private val device: DeviceSettings,
) {
    fun here(home: CurrencyInfo): Here {
        device.state.value.locationCurrency?.let(Currencies::of)?.let { return Here(it, manual = true, known = true) }
        countries.fromNetwork()?.let(Currencies::forCountry)?.let { return Here(it, manual = false, known = true) }
        device.state.value.locationCountry?.let(Currencies::forCountry)?.let { return Here(it, manual = false, known = true) }
        return Here(home, manual = false, known = false)
    }

    /** With no mobile network, looks up the country from approximate location (if allowed) and keeps it. */
    suspend fun refreshLocation() = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        if (countries.fromNetwork() != null) return@withContext
        val cc = countries.fromLocation() ?: return@withContext
        if (cc != device.state.value.locationCountry) device.update { it.copy(locationCountry = cc) }
    }

    /** Show the "use approximate location" offer: nothing else told us where we are, and it wasn't answered. */
    fun shouldOfferLocation(): Boolean =
        countries.fromNetwork() == null && !countries.hasLocationPermission() && !device.state.value.locationAsked

    fun locationAnswered() = device.update { it.copy(locationAsked = true) }

    /** Null = automatic. */
    fun setManual(code: String?) = device.update { it.copy(locationCurrency = code) }
}

/** What "your money" means for conversions: what's left to spend, in the home currency. */
data class MoneyLeft(val amount: Money, val label: String)

fun FinanceData.moneyLeft(): MoneyLeft = if (isTracking) {
    val t = trackingSummary()
    when {
        t.limit == null -> MoneyLeft(t.spent, "spent this month")
        t.isOverLimit -> MoneyLeft(Money.ZERO, "left of this month's limit")
        else -> MoneyLeft(t.left!!, "left of this month's limit")
    }
} else {
    val s = summary()
    MoneyLeft(if (s.remaining.isNegative) Money.ZERO else s.remaining, "left this cycle")
}
