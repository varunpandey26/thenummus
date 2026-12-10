package com.thenummus.app.ui.format

import com.thenummus.app.domain.model.Money
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class MoneyFormatTest {

    @Test
    fun `groups digits the Indian way`() {
        assertEquals("₹0", Money(0).formatMoney())
        assertEquals("₹640", Money.rupees(640).formatMoney())
        assertEquals("₹23,800", Money.rupees(23_800).formatMoney())
        assertEquals("₹1,25,000", Money.rupees(125_000).formatMoney())
        assertEquals("₹1,00,00,000", Money.rupees(10_000_000).formatMoney())
    }

    @Test
    fun `shows paise only when not zero`() {
        assertEquals("₹1,25,000.50", Money(12_500_050).formatMoney())
        assertEquals("₹12.05", Money(1_205).formatMoney())
    }

    @Test
    fun `signs use a real minus and an optional plus`() {
        assertEquals("−₹640", Money.rupees(-640).formatMoney())
        assertEquals("+₹640", Money.rupees(640).formatMoney(showSign = true))
        assertEquals("₹0", Money(0).formatMoney(showSign = true))
    }

    @Test
    fun `parses what people type`() {
        assertEquals(Money.rupees(640), parseAmount("640"))
        assertEquals(Money.rupees(23_800), parseAmount("23,800"))
        assertEquals(Money(12_550), parseAmount("125.5"))
        assertEquals(Money(12_505), parseAmount(" 125.05 "))
        assertEquals(Money.rupees(125), parseAmount("125."))
    }

    @Test
    fun `plain rupees round-trip through the parser`() {
        assertEquals("640", Money.rupees(640).toPlainAmount())
        assertEquals("125.5", Money(12_550).toPlainAmount())
        assertEquals("125.05", Money(12_505).toPlainAmount())
        assertEquals("125000", Money.rupees(125_000).toPlainAmount())
        listOf(Money(1), Money(12_550), Money.rupees(125_000)).forEach {
            assertEquals(it, parseAmount(it.toPlainAmount()))
        }
    }

    @Test
    fun `rejects junk and zero`() {
        assertNull(parseAmount(""))
        assertNull(parseAmount("0"))
        assertNull(parseAmount("0.00"))
        assertNull(parseAmount("12.345"))
        assertNull(parseAmount("1.2.3"))
        assertNull(parseAmount("-5"))
        assertNull(parseAmount("abc"))
        assertNull(parseAmount("1234567890"))
    }

    @Test
    fun `dates and ordinals`() {
        assertEquals("7 Dec", LocalDate.of(2026, 12, 7).dayMonth())
        assertEquals("December", LocalDate.of(2026, 12, 7).monthName())
        assertEquals(listOf("1st", "2nd", "3rd", "4th", "11th", "12th", "13th", "21st", "22nd", "23rd", "31st"),
            listOf(1, 2, 3, 4, 11, 12, 13, 21, 22, 23, 31).map(::ordinal))
    }

    @Test
    fun `other currencies follow the phone region, with decimals only when needed`() {
        val eur = com.thenummus.app.domain.Currencies.of("EUR")!!
        val jpy = com.thenummus.app.domain.Currencies.of("JPY")!!
        val aed = com.thenummus.app.domain.Currencies.of("AED")!!
        val de = java.util.Locale.GERMANY
        val us = java.util.Locale.US
        assertEquals("1.234,56\u00A0€", formatAbs(123_456, eur, de))
        assertEquals("1.234\u00A0€", formatAbs(123_400, eur, de))
        assertEquals("€1,234.56", formatAbs(123_456, eur, us))
        assertEquals("¥1,235", formatAbs(123_456, jpy, us))
        assertEquals("AED 80", formatAbs(8_000, aed, us))
        // Rupees keep lakh grouping on any phone.
        assertEquals("₹1,00,000", formatAbs(10_000_000, com.thenummus.app.domain.Currencies.INR, de))
    }

    @Test
    fun `a decimal comma is read as typed on European phones`() {
        assertEquals(Money(1250), parseAmount("12,5"))
        assertEquals(Money(123456), parseAmount("1.234,56"))
        assertEquals(Money.rupees(1000), parseAmount("1,000"))
        assertEquals(Money(123456), parseAmount("1,234.56"))
    }

    @Test
    fun `currencies by country`() {
        assertEquals("EUR", com.thenummus.app.domain.Currencies.forCountry("de")?.code)
        assertEquals("AED", com.thenummus.app.domain.Currencies.forCountry("AE")?.code)
        assertEquals("INR", com.thenummus.app.domain.Currencies.forCountry("IN")?.code)
        assertEquals("NPR", com.thenummus.app.domain.Currencies.forCountry("NP")?.code)
        assertEquals("\uD83C\uDDEE\uD83C\uDDF3", com.thenummus.app.domain.Currencies.INR.flag)
        assertEquals(20, com.thenummus.app.domain.Currencies.MAIN.size)
    }
}
