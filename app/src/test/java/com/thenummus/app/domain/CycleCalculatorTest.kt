package com.thenummus.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CycleCalculatorTest {

    private val cycle = Cycle.containing(d(2026, 12, 10), salaryDay = 1, salary = rs(100_000))

    private fun summarize(vararg entries: com.thenummus.app.domain.model.Entry) =
        CycleCalculator.summarize(cycle, entries.toList(), METHODS, emptyList())

    @Test
    fun `fresh cycle is at 100 percent`() {
        val s = summarize()
        assertEquals(rs(100_000), s.pool)
        assertEquals(1.0, s.remainingFraction, 0.0)
    }

    @Test
    fun `salary spends lower the remaining percent`() {
        val s = summarize(expense(15_000, d(2026, 12, 2)), expense(5_000, d(2026, 12, 3), CASH))
        assertEquals(rs(20_000), s.salarySpent)
        assertEquals(rs(80_000), s.remaining)
        assertEquals(0.8, s.remainingFraction, 1e-9)
    }

    @Test
    fun `extra income grows the pool`() {
        val small = Cycle.containing(d(2026, 12, 10), salaryDay = 1, salary = rs(30_000))
        val s = CycleCalculator.summarize(
            small,
            listOf(expense(10_000, d(2026, 12, 2)), income(10_000, d(2026, 12, 5))),
            METHODS,
            emptyList(),
        )
        assertEquals(rs(40_000), s.pool)
        assertEquals(rs(10_000), s.extraIncome)
        assertEquals(0.75, s.remainingFraction, 1e-9)
    }

    @Test
    fun `overspending shows as debt`() {
        val small = Cycle.containing(d(2026, 12, 10), salaryDay = 1, salary = rs(30_000))
        val s = CycleCalculator.summarize(small, listOf(expense(40_000, d(2026, 12, 2))), METHODS, emptyList())
        assertTrue(s.isOverspent)
        assertEquals(rs(10_000), s.overspent)
        assertTrue(s.remainingFraction < 0)
    }

    @Test
    fun `card spends do not touch the pool but card bills do`() {
        val s = summarize(
            expense(8_000, d(2026, 12, 2), CARD),
            cardBill(8_000, d(2026, 12, 20)),
        )
        assertEquals(rs(8_000), s.cardSpent)
        assertEquals(rs(8_000), s.salarySpent)
        assertEquals(rs(92_000), s.remaining)
    }

    @Test
    fun `card bill payments are left out of the category breakdown`() {
        val s = summarize(
            expense(8_000, d(2026, 12, 2), CARD, category = "food"),
            expense(2_000, d(2026, 12, 3), UPI, category = "food"),
            cardBill(8_000, d(2026, 12, 20)),
        )
        assertEquals(mapOf<String?, Any>("food" to rs(10_000)), s.byCategory)
    }

    @Test
    fun `refunds give money back to where it was paid from`() {
        val s = summarize(
            expense(1_000, d(2026, 12, 2), UPI),
            refund(400, d(2026, 12, 4), UPI),
            expense(3_000, d(2026, 12, 2), CARD),
            refund(500, d(2026, 12, 4), CARD),
        )
        assertEquals(rs(600), s.salarySpent)
        assertEquals(rs(2_500), s.cardSpent)
        assertEquals(rs(3_100), s.byCategory["food"])
    }

    @Test
    fun `entries outside the cycle are ignored`() {
        val s = summarize(expense(1_000, d(2026, 11, 30)), expense(1_000, d(2027, 1, 1)))
        assertEquals(rs(0), s.salarySpent)
    }

    @Test
    fun `unknown payment method counts as salary money`() {
        val e = expense(1_000, d(2026, 12, 2)).copy(paymentMethodId = "deleted-method")
        assertEquals(rs(1_000), summarize(e).salarySpent)
    }

    @Test
    fun `committed fixed deductions reduce what is really left`() {
        val s = CycleCalculator.summarize(
            cycle,
            listOf(expense(10_000, d(2026, 12, 2))),
            METHODS,
            listOf(deduction("rent", 25_000, 5), deduction("netflix", 500, 10, CARD)),
        )
        assertEquals(rs(25_000), s.committed)
        assertEquals(rs(90_000), s.remaining)
        assertEquals(rs(65_000), s.remainingAfterCommitted)
        assertFalse(s.isOverspent)
    }

    @Test
    fun `empty pool reports zero percent`() {
        val zero = Cycle.containing(d(2026, 12, 10), salaryDay = 1, salary = rs(0))
        assertEquals(0.0, CycleCalculator.summarize(zero, emptyList(), METHODS, emptyList()).remainingFraction, 0.0)
    }
}
