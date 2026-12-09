package com.thenummus.app.widget

import org.junit.Assert.assertEquals
import org.junit.Test

class KeypadTest {

    private fun type(vararg keys: String) = keys.fold("") { text, key -> Keypad.press(text, key) }

    @Test
    fun `digits build the amount and delete takes the last one off`() {
        assertEquals("250", type("2", "5", "0"))
        assertEquals("25", type("2", "5", "0", Keypad.DELETE))
        assertEquals("", type(Keypad.DELETE))
    }

    @Test
    fun `no leading zeros, one point, two decimals`() {
        assertEquals("7", type("0", "7"))
        assertEquals("0.5", type(Keypad.POINT, "5"))
        assertEquals("12.5", type("1", "2", Keypad.POINT, Keypad.POINT, "5"))
        assertEquals("12.55", type("1", "2", Keypad.POINT, "5", "5", "9"))
    }

    @Test
    fun `stops at eight whole digits`() {
        assertEquals("99999999", type("9", "9", "9", "9", "9", "9", "9", "9", "9"))
    }

    @Test
    fun `shown grouped the Indian way`() {
        assertEquals("₹0", Keypad.display(""))
        assertEquals("₹250", Keypad.display("250"))
        assertEquals("₹1,250.", Keypad.display("1250."))
        assertEquals("₹12,34,567.5", Keypad.display("1234567.5"))
    }
}
