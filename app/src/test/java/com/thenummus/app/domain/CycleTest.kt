package com.thenummus.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CycleTest {

    @Test
    fun `cycle runs from salary day to the day before the next`() {
        val cycle = Cycle.containing(d(2026, 12, 10), salaryDay = 1, salary = rs(50_000))
        assertEquals(d(2026, 12, 1), cycle.start)
        assertEquals(d(2026, 12, 31), cycle.end)
    }

    @Test
    fun `salary day itself starts a new cycle`() {
        val cycle = Cycle.containing(d(2026, 12, 25), salaryDay = 25, salary = rs(1))
        assertEquals(d(2026, 12, 25), cycle.start)
        assertEquals(d(2027, 1, 24), cycle.end)
    }

    @Test
    fun `day before salary day belongs to the previous cycle`() {
        val cycle = Cycle.containing(d(2026, 12, 24), salaryDay = 25, salary = rs(1))
        assertEquals(d(2026, 11, 25), cycle.start)
        assertEquals(d(2026, 12, 24), cycle.end)
    }

    @Test
    fun `salary day 31 moves to the last day of shorter months`() {
        val feb = Cycle.containing(d(2026, 3, 1), salaryDay = 31, salary = rs(1))
        assertEquals(d(2026, 2, 28), feb.start)
        assertEquals(d(2026, 3, 30), feb.end)

        val next = Cycle.after(feb, salaryDay = 31, salary = rs(1))
        assertEquals(d(2026, 3, 31), next.start)
        assertEquals(d(2026, 4, 29), next.end)
    }

    @Test
    fun `salary day 30 in a leap year February`() {
        val cycle = Cycle.containing(d(2028, 2, 29), salaryDay = 30, salary = rs(1))
        assertEquals(d(2028, 2, 29), cycle.start)
        assertEquals(d(2028, 3, 29), cycle.end)
    }

    @Test
    fun `cycle crosses the year end`() {
        val cycle = Cycle.containing(d(2027, 1, 5), salaryDay = 28, salary = rs(1))
        assertEquals(d(2026, 12, 28), cycle.start)
        assertEquals(d(2027, 1, 27), cycle.end)
    }

    @Test
    fun `changing salary day takes effect from the next cycle`() {
        val dec = Cycle.containing(d(2026, 12, 10), salaryDay = 1, salary = rs(1))
        val next = Cycle.after(dec, salaryDay = 15, salary = rs(1))
        assertEquals(d(2027, 1, 1), next.start)
        assertEquals(d(2027, 1, 14), next.end)

        val following = Cycle.after(next, salaryDay = 15, salary = rs(1))
        assertEquals(d(2027, 1, 15), following.start)
        assertEquals(d(2027, 2, 14), following.end)
    }

    @Test
    fun `new salary amount applies to the next cycle only`() {
        val dec = Cycle.containing(d(2026, 12, 10), salaryDay = 1, salary = rs(50_000))
        val next = Cycle.after(dec, salaryDay = 1, salary = rs(60_000))
        assertEquals(rs(50_000), dec.salary)
        assertEquals(rs(60_000), next.salary)
    }

    @Test
    fun `contains and days left`() {
        val cycle = Cycle.containing(d(2026, 12, 10), salaryDay = 1, salary = rs(1))
        assertTrue(d(2026, 12, 1) in cycle)
        assertTrue(d(2026, 12, 31) in cycle)
        assertFalse(d(2027, 1, 1) in cycle)
        assertEquals(1, cycle.daysLeft(d(2026, 12, 31)))
        assertEquals(31, cycle.daysLeft(d(2026, 12, 1)))
        assertEquals(0, cycle.daysLeft(d(2027, 1, 1)))
    }
}
