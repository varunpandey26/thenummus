package com.thenummus.app.ui.lists

import com.thenummus.app.domain.CARD
import com.thenummus.app.domain.CASH
import com.thenummus.app.domain.UPI
import com.thenummus.app.domain.deduction
import com.thenummus.app.domain.model.Category
import com.thenummus.app.domain.model.Profile
import com.thenummus.app.domain.rs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileListsTest {

    private val profile = Profile(
        salaryDay = 1,
        salary = rs(30_000),
        categories = listOf(Category("food", "Food"), Category("home", "Home")),
        paymentMethods = listOf(UPI, CASH, CARD),
        fixedDeductions = listOf(deduction("rent", 8_000, 15, method = CASH)),
    )

    @Test
    fun `adding trims the name and keeps positions`() {
        val p = ProfileLists.addCategory(profile, "fun", "  Going   out ")
        assertEquals(listOf("Food", "Home", "Going out"), p.categories.map { it.name })
    }

    @Test
    fun `names must be unique among active items, ignoring case`() {
        assertThrows(ListRuleException::class.java) { ProfileLists.addCategory(profile, "x", "food") }
        assertThrows(ListRuleException::class.java) { ProfileLists.renameMethod(profile, CASH.id, "upi") }
        assertThrows(ListRuleException::class.java) { ProfileLists.addMethod(profile, "x", "  ", false) }
        // Renaming to its own name in another case is fine.
        assertEquals("FOOD", ProfileLists.renameCategory(profile, "food", "FOOD").categories.first().name)
    }

    @Test
    fun `removing archives, and the last category can't go`() {
        val p = ProfileLists.archiveCategory(profile, "food")
        assertTrue(p.categories.first { it.id == "food" }.archived)
        assertThrows(ListRuleException::class.java) { ProfileLists.archiveCategory(p, "home") }
        // An archived name can be reused, but then the old one can't come back with the same name.
        val reused = ProfileLists.addCategory(p, "food2", "Food")
        assertThrows(ListRuleException::class.java) { ProfileLists.restoreCategory(reused, "food") }
        assertEquals(false, ProfileLists.restoreCategory(p, "food").categories.first().archived)
    }

    @Test
    fun `a method in use by a running deduction can't be removed`() {
        val e = assertThrows(ListRuleException::class.java) { ProfileLists.archiveMethod(profile, CASH.id) }
        assertEquals("rent is paid with Cash. Change or pause that deduction first.", e.message)
        val paused = profile.copy(fixedDeductions = profile.fixedDeductions.map { it.copy(active = false) })
        assertTrue(ProfileLists.archiveMethod(paused, CASH.id).paymentMethods.first { it.id == CASH.id }.archived)
    }

    @Test
    fun `at least one non-card method stays`() {
        val p = ProfileLists.archiveMethod(profile, UPI.id)
        assertThrows(ListRuleException::class.java) {
            ProfileLists.archiveMethod(p.copy(fixedDeductions = emptyList()), CASH.id)
        }
        // Cards can always go.
        assertTrue(ProfileLists.archiveMethod(p, CARD.id).paymentMethods.first { it.id == CARD.id }.archived)
    }

    @Test
    fun `a new card method is marked as a card`() {
        val p = ProfileLists.addMethod(profile, "amex", "Amex", isCreditCard = true)
        assertTrue(p.paymentMethods.last().isCreditCard)
    }
}
