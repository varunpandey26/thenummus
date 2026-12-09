package com.thenummus.app.ui.entry

import com.thenummus.app.domain.model.Category
import com.thenummus.app.domain.model.Entry
import com.thenummus.app.domain.model.EntryType
import com.thenummus.app.domain.model.Money
import com.thenummus.app.domain.model.PaymentMethod
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class EntryChoicesTest {

    private val today = LocalDate.of(2026, 12, 9)
    private val upi = PaymentMethod("upi", "UPI", false)
    private val cash = PaymentMethod("cash", "Cash", false)
    private val card = PaymentMethod("card", "Credit card", true)
    private val methods = listOf(upi, cash, card)

    private fun spend(method: String?, daysAgo: Long = 0, category: String? = null, auto: Boolean = false) =
        Entry("e", EntryType.EXPENSE, Money(100), today.minusDays(daysAgo), category, method, fixedDeductionId = if (auto) "rent" else null)

    @Test
    fun `last used method is the newest entry the user logged`() {
        val entries = listOf(spend("upi"), spend("card"), spend("cash", auto = true))
        assertEquals("card", EntryChoices.lastUsedMethodId(entries, methods))
        // Card bills can't be paid by card, so the last other method is used.
        assertEquals("upi", EntryChoices.lastUsedMethodId(entries, listOf(upi, cash)))
        assertNull(EntryChoices.lastUsedMethodId(emptyList(), methods))
    }

    @Test
    fun `shortlist puts the most used first and list order fills in`() {
        val cats = (1..8).map { Category("c$it", "Cat $it") }
        val entries = listOf(
            spend("upi", category = "c5"), spend("upi", category = "c5"), spend("upi", category = "c7"),
            spend("upi", daysAgo = 200, category = "c8"),
        )
        assertEquals(listOf("c5", "c7", "c1", "c2", "c3", "c4"), EntryChoices.topCategories(entries, cats, today).map { it.id })
    }

    @Test
    fun `the current choice stays on the shortlist`() {
        val cats = (1..8).map { Category("c$it", "Cat $it") }
        val top = EntryChoices.topCategories(emptyList(), cats, today, keep = "c8").map { it.id }
        assertEquals(listOf("c1", "c2", "c3", "c4", "c5", "c8"), top)
    }
}
