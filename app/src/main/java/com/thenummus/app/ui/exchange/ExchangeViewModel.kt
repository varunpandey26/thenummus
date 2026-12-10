package com.thenummus.app.ui.exchange

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.thenummus.app.data.FinanceRepository
import com.thenummus.app.data.FinanceState
import com.thenummus.app.data.device.DeviceSettings
import com.thenummus.app.data.location.Here
import com.thenummus.app.data.location.WhereYouAre
import com.thenummus.app.data.location.moneyLeft
import com.thenummus.app.data.rates.Rates
import com.thenummus.app.data.rates.RatesRepository
import com.thenummus.app.domain.Currencies
import com.thenummus.app.domain.CurrencyInfo
import com.thenummus.app.domain.model.Money
import com.thenummus.app.ui.format.dayMonth
import com.thenummus.app.ui.format.formatMoney
import com.thenummus.app.ui.format.formatRate
import com.thenummus.app.ui.format.parseAmount
import com.thenummus.app.ui.format.toPlainAmount
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.math.RoundingMode
import javax.inject.Inject

data class ExchangeRow(
    val currency: CurrencyInfo,
    /** "€1 = ₹94.20"; null without rates. */
    val rateText: String?,
    /** The amount in this currency; null without rates. */
    val amountText: String?,
    val favourite: Boolean,
)

data class ExchangeUi(
    val home: CurrencyInfo,
    val here: Here,
    val amountCurrency: CurrencyInfo,
    val amountText: String,
    /** "Your money left this cycle", or null once the user typed their own amount. */
    val amountLabel: String?,
    /** What the amount is in the home currency, when it's in another currency. */
    val homeEquivalent: String?,
    val ratesLine: String?,
    val error: String?,
    val favourites: List<ExchangeRow>,
    val rows: List<ExchangeRow>,
    /** A 4th favourite was starred: which one should it replace? */
    val replacing: CurrencyInfo?,
)

/** What the user changed on the screen. */
data class ExchangeEdits(
    /** Null = the money left. */
    val typed: String? = null,
    /** Null = where you are. */
    val currency: String? = null,
    val replacing: String? = null,
)

@HiltViewModel
class ExchangeViewModel @Inject constructor(
    private val finance: FinanceRepository,
    private val rates: RatesRepository,
    private val where: WhereYouAre,
    device: DeviceSettings,
) : ViewModel() {

    private val edits = MutableStateFlow(ExchangeEdits())

    val ui: StateFlow<ExchangeUi?> = combine(finance.state, rates.rates, rates.error, device.state, edits) { s, r, err, _, e ->
        val data = (s as? FinanceState.Ready)?.data ?: return@combine null
        val home = Currencies.of(data.profile.currency) ?: Currencies.INR
        val left = data.moneyLeft()
        build(home, where.here(home), left.amount, left.label, data.profile.favoriteCurrencies, r, err, e)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Shown when nothing says where you are: asks once to use approximate location. */
    val offerLocation = MutableStateFlow(where.shouldOfferLocation())

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch { rates.refresh() }
        // A country found this way is saved in device settings, which the screen already follows.
        viewModelScope.launch { where.refreshLocation() }
    }

    /** After the permission prompt (or Not now). */
    fun locationAnswered() {
        where.locationAnswered()
        offerLocation.value = false
        refresh()
    }


    fun type(text: String) = edits.update { it.copy(typed = text.filter { ch -> ch.isDigit() || ch == '.' || ch == ',' }) }

    fun setAmountCurrency(code: String) = edits.update { it.copy(currency = code, typed = it.typed) }

    fun reset() = edits.update { ExchangeEdits() }

    /** Null = automatic. */
    fun setHere(code: String?) {
        where.setManual(code)
        edits.update { it.copy(currency = null) }
    }

    fun toggleFavourite(code: String) {
        val favs = (finance.state.value as? FinanceState.Ready)?.data?.profile?.favoriteCurrencies ?: return
        when {
            code in favs -> saveFavourites(favs - code)
            favs.size < MAX_FAVOURITES -> saveFavourites(favs + code)
            else -> edits.update { it.copy(replacing = code) }
        }
    }

    fun replaceFavourite(old: String) {
        val new = edits.value.replacing ?: return
        val favs = (finance.state.value as? FinanceState.Ready)?.data?.profile?.favoriteCurrencies ?: return
        saveFavourites(favs.map { if (it == old) new else it })
        cancelReplace()
    }

    fun cancelReplace() = edits.update { it.copy(replacing = null) }

    private fun saveFavourites(list: List<String>) {
        viewModelScope.launch { runCatching { finance.updateProfile { it.copy(favoriteCurrencies = list.distinct().take(MAX_FAVOURITES)) } } }
    }

    companion object {
        const val MAX_FAVOURITES = 3

        /** Pure, for tests: everything the screen shows. */
        fun build(
            home: CurrencyInfo,
            here: Here,
            moneyLeft: Money,
            leftLabel: String,
            favourites: List<String>,
            rates: Rates?,
            error: String?,
            edits: ExchangeEdits,
        ): ExchangeUi {
            // Without rates, money left can only be shown at home.
            val wanted = edits.currency?.let(Currencies::of) ?: here.currency
            val amountCurrency = if (rates == null || !rates.has(wanted.code) || !rates.has(home.code)) home else wanted
            val defaultAmount = rates?.convert(moneyLeft, home.code, amountCurrency.code) ?: moneyLeft
            val amount = edits.typed?.let { parseAmount(it) ?: Money.ZERO } ?: defaultAmount
            // Money left converts straight from the home amount, so going there and back loses nothing.
            val (source, sourceCode) = if (edits.typed == null) moneyLeft to home.code else amount to amountCurrency.code
            val amountText = edits.typed ?: roundTo(defaultAmount, amountCurrency).toPlainAmount()

            fun row(cur: CurrencyInfo): ExchangeRow {
                val r = rates?.rate(amountCurrency.code, cur.code)
                return ExchangeRow(
                    currency = cur,
                    // A rate under 1 ("₹1 = $0.0108") reads better the other way round ("$1 = ₹92.66").
                    rateText = r?.let { if (it >= 1) formatRate(amountCurrency, cur, it) else formatRate(cur, amountCurrency, 1 / it) },
                    amountText = rates?.convert(source, sourceCode, cur.code)?.formatMoney(currency = cur),
                    favourite = cur.code in favourites,
                )
            }

            val listed = (Currencies.MAIN + listOfNotNull(home.takeIf { h -> Currencies.MAIN.none { it.code == h.code } }))
                .filter { it.code != amountCurrency.code }
            val favRows = favourites.mapNotNull(Currencies::of).filter { it.code != amountCurrency.code }.map(::row)
            return ExchangeUi(
                home = home,
                here = here,
                amountCurrency = amountCurrency,
                amountText = amountText,
                amountLabel = if (edits.typed == null) "Your money $leftLabel" else null,
                homeEquivalent = if (amountCurrency.code != home.code) {
                    rates?.convert(source, sourceCode, home.code)?.let { "= ${it.formatMoney(currency = home)}" }
                } else null,
                ratesLine = rates?.let { "Market rates from ${it.asOf.dayMonth()}" },
                error = if (rates == null) error else null,
                favourites = favRows,
                rows = listed.filter { it.code !in favourites }.map(::row),
                replacing = edits.replacing?.let(Currencies::of),
            )
        }

        /** The money-left amount as it would be typed in [currency]: whole yen, cents otherwise. */
        private fun roundTo(m: Money, currency: CurrencyInfo): Money {
            if (currency.shownDecimals >= 2) return m
            val step = if (currency.shownDecimals == 1) 10L else 100L
            return Money(BigDecimal.valueOf(m.paise).divide(BigDecimal.valueOf(step), 0, RoundingMode.HALF_UP).toLong() * step)
        }
    }
}
