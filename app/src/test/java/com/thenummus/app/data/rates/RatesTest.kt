package com.thenummus.app.data.rates

import com.thenummus.app.data.json.JsonFileStore
import com.thenummus.app.data.location.Here
import com.thenummus.app.domain.Currencies
import com.thenummus.app.domain.model.Money
import com.thenummus.app.ui.exchange.ExchangeEdits
import com.thenummus.app.ui.exchange.ExchangeViewModel
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

class RatesTest {

    @get:Rule val tmp = TemporaryFolder()

    private val day = LocalDate.of(2026, 12, 10)
    private val rates = Rates(day, mapOf("USD" to 1.0, "INR" to 88.0, "EUR" to 0.92, "AED" to 3.6725, "JPY" to 155.0))

    @Test
    fun `parses the service's answer`() {
        val r = HttpRatesApi.parse("""{"result":"success","time_last_update_unix":1765324800,"rates":{"USD":1,"INR":88.5,"AED":3.6725}}""")
        assertEquals(LocalDate.of(2025, 12, 10), r.asOf)
        assertEquals(88.5, r.perUsd["INR"]!!, 0.0)
    }

    @Test
    fun `converts through the dollar and rounds to the hundredth`() {
        assertEquals(Money(113_64), rates.convert(Money.rupees(10_000), "INR", "USD"))
        assertEquals(Money(1_04_55), rates.convert(Money.rupees(10_000), "INR", "EUR"))
        assertEquals(Money.rupees(500), rates.convert(Money.rupees(500), "INR", "INR"))
        assertNull(rates.convert(Money.rupees(1), "INR", "XYZ"))
        assertEquals(88.0 / 0.92, rates.rate("EUR", "INR")!!, 1e-9)
    }

    @Test
    fun `keeps rates for a few hours, and keeps old ones when offline`() = runTest {
        var now = 0L
        var calls = 0
        var online = true
        val api = RatesApi { calls++; if (!online) throw IOException("offline") else rates }
        val clock = object : Clock() {
            override fun instant(): Instant = Instant.ofEpochMilli(now)
            override fun getZone() = ZoneOffset.UTC
            override fun withZone(zone: java.time.ZoneId?) = this
        }
        val repo = RatesRepository(JsonFileStore(tmp.root), api, clock, UnconfinedTestDispatcher(testScheduler))
        repo.refresh()
        repo.refresh()
        assertEquals(1, calls)
        now += RatesRepository.MAX_AGE_MILLIS
        online = false
        repo.refresh()
        assertEquals(2, calls)
        assertEquals(rates, repo.rates.value)
        assertNull(repo.error.value)

        // A fresh start reads the kept file.
        val again = RatesRepository(JsonFileStore(tmp.root), api, clock, UnconfinedTestDispatcher(testScheduler))
        again.refresh()
        assertEquals(day, again.rates.value?.asOf)
    }

    @Test
    fun `currency exchange shows money left where you are, and every row against it`() {
        val inr = Currencies.INR
        val eur = Currencies.of("EUR")!!
        val ui = ExchangeViewModel.build(
            home = inr, here = Here(eur, manual = false, known = true), moneyLeft = Money.rupees(80_000),
            leftLabel = "left this cycle", favourites = listOf("USD"), rates = rates, error = null, edits = ExchangeEdits(),
        )
        assertEquals("EUR", ui.amountCurrency.code)
        assertEquals("836.36", ui.amountText)
        assertEquals("Your money left this cycle", ui.amountLabel)
        assertTrue(ui.rows.none { it.currency.code == "EUR" || it.currency.code == "USD" })
        val india = ui.rows.first { it.currency.code == "INR" }
        assertEquals("₹80,000", india.amountText)
        assertNotNull(india.rateText)
        assertEquals("USD", ui.favourites.single().currency.code)

        // Typed amount, and without rates everything falls back to home.
        val typed = ExchangeViewModel.build(inr, Here(eur, false, true), Money.rupees(80_000), "left this cycle", emptyList(), rates, null, ExchangeEdits(typed = "100"))
        assertNull(typed.amountLabel)
        assertEquals("₹9,565.22", typed.rows.first { it.currency.code == "INR" }.amountText)
        val offline = ExchangeViewModel.build(inr, Here(eur, false, true), Money.rupees(80_000), "left this cycle", emptyList(), null, "no rates", ExchangeEdits())
        assertEquals("INR", offline.amountCurrency.code)
        assertEquals("no rates", offline.error)
    }
}
