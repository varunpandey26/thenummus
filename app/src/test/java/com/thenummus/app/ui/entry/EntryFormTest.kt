package com.thenummus.app.ui.entry

import com.thenummus.app.domain.CARD
import com.thenummus.app.domain.CASH
import com.thenummus.app.domain.UPI
import com.thenummus.app.domain.d
import com.thenummus.app.domain.model.EntryType
import com.thenummus.app.domain.rs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EntryFormTest {

    private val methods = listOf(UPI, CASH, CARD)
    private val blank = EntryForm(date = d(2026, 12, 7))

    @Test
    fun `an amount typed abroad counts in the home currency and keeps the original`() {
        val f = blank.copy(amountText = "40", foreignCurrency = "USD", foreignRate = 87.75)
        assertEquals(rs(3510), f.amount)
        assertEquals(com.thenummus.app.domain.model.ForeignAmount(rs(40), "USD", 87.75), f.foreign)
        assertNull(blank.copy(amountText = "40").foreign)
    }

    @Test
    fun `an expense needs an amount, a method and a category`() {
        val f = blank.copy(amountText = "250", paymentMethodId = UPI.id)
        assertFalse(f.isValid(methods))
        assertTrue(f.copy(categoryId = "food").isValid(methods))
        assertFalse(f.copy(categoryId = "food", amountText = "").isValid(methods))
        assertFalse(f.copy(categoryId = "food", paymentMethodId = null).isValid(methods))
        assertEquals(rs(250), f.amount)
    }

    @Test
    fun `income needs only an amount`() {
        val f = blank.copy(type = EntryType.INCOME, amountText = "5000")
        assertFalse(f.needsPaymentMethod)
        assertFalse(f.needsCategory)
        assertTrue(f.isValid(methods))
    }

    @Test
    fun `a card bill can't be paid with a credit card`() {
        val f = blank.copy(type = EntryType.CARD_BILL_PAYMENT, amountText = "9000", paymentMethodId = CARD.id)
        assertEquals(listOf(UPI, CASH), f.allowedMethods(methods))
        assertFalse(f.isValid(methods))
        assertTrue(f.copy(paymentMethodId = CASH.id).isValid(methods))
    }

    @Test
    fun `switching to income clears method and category`() {
        val f = blank.copy(paymentMethodId = UPI.id, categoryId = "food").withType(EntryType.INCOME, methods)
        assertNull(f.paymentMethodId)
        assertNull(f.categoryId)
    }

    @Test
    fun `switching to a card bill swaps a credit card for the first allowed method`() {
        val f = blank.copy(paymentMethodId = CARD.id, categoryId = "food").withType(EntryType.CARD_BILL_PAYMENT, methods)
        assertEquals(UPI.id, f.paymentMethodId)
        assertNull(f.categoryId)
    }

    @Test
    fun `switching to refund keeps what still applies`() {
        val f = blank.copy(paymentMethodId = CASH.id, categoryId = "food").withType(EntryType.REFUND, methods)
        assertEquals(CASH.id, f.paymentMethodId)
        assertEquals("food", f.categoryId)
    }
}
