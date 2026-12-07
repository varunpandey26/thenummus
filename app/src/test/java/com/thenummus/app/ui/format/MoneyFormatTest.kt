package com.thenummus.app.ui.format

import com.thenummus.app.domain.model.Money
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class MoneyFormatTest {

    @Test
    fun `groups digits the Indian way`() {
        assertEquals("₹0", Money(0).formatRupees())
        assertEquals("₹640", Money.rupees(640).formatRupees())
        assertEquals("₹23,800", Money.rupees(23_800).formatRupees())
        assertEquals("₹1,25,000", Money.rupees(125_000).formatRupees())
        assertEquals("₹1,00,00,000", Money.rupees(10_000_000).formatRupees())
    }

    @Test
    fun `shows paise only when not zero`() {
        assertEquals("₹1,25,000.50", Money(12_500_050).formatRupees())
        assertEquals("₹12.05", Money(1_205).formatRupees())
    }

    @Test
    fun `signs use a real minus and an optional plus`() {
        assertEquals("−₹640", Money.rupees(-640).formatRupees())
        assertEquals("+₹640", Money.rupees(640).formatRupees(showSign = true))
        assertEquals("₹0", Money(0).formatRupees(showSign = true))
    }

    @Test
    fun `parses what people type`() {
        assertEquals(Money.rupees(640), parseRupees("640"))
        assertEquals(Money.rupees(23_800), parseRupees("23,800"))
        assertEquals(Money(12_550), parseRupees("125.5"))
        assertEquals(Money(12_505), parseRupees(" 125.05 "))
        assertEquals(Money.rupees(125), parseRupees("125."))
    }

    @Test
    fun `plain rupees round-trip through the parser`() {
        assertEquals("640", Money.rupees(640).toPlainRupees())
        assertEquals("125.5", Money(12_550).toPlainRupees())
        assertEquals("125.05", Money(12_505).toPlainRupees())
        assertEquals("125000", Money.rupees(125_000).toPlainRupees())
        listOf(Money(1), Money(12_550), Money.rupees(125_000)).forEach {
            assertEquals(it, parseRupees(it.toPlainRupees()))
        }
    }

    @Test
    fun `rejects junk and zero`() {
        assertNull(parseRupees(""))
        assertNull(parseRupees("0"))
        assertNull(parseRupees("0.00"))
        assertNull(parseRupees("12.345"))
        assertNull(parseRupees("1.2.3"))
        assertNull(parseRupees("-5"))
        assertNull(parseRupees("abc"))
        assertNull(parseRupees("1234567890"))
    }

    @Test
    fun `dates and ordinals`() {
        assertEquals("7 Dec", LocalDate.of(2026, 12, 7).dayMonth())
        assertEquals("December", LocalDate.of(2026, 12, 7).monthName())
        assertEquals(listOf("1st", "2nd", "3rd", "4th", "11th", "12th", "13th", "21st", "22nd", "23rd", "31st"),
            listOf(1, 2, 3, 4, 11, 12, 13, 21, 22, 23, 31).map(::ordinal))
    }
}
