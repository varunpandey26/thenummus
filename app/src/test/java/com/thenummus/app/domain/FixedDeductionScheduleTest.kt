package com.thenummus.app.domain

import com.thenummus.app.domain.model.EntryType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FixedDeductionScheduleTest {

    private val cycle = Cycle.containing(d(2026, 12, 10), salaryDay = 25, salary = rs(100_000))
    // Cycle: 25 Nov 2026 – 24 Dec 2026

    @Test
    fun `due date is the matching day within the cycle`() {
        assertEquals(d(2026, 12, 5), FixedDeductionSchedule.dueDate(deduction("rent", 1, 5), cycle))
        assertEquals(d(2026, 11, 28), FixedDeductionSchedule.dueDate(deduction("sip", 1, 28), cycle))
    }

    @Test
    fun `day 31 falls on the 30th in November`() {
        assertEquals(d(2026, 11, 30), FixedDeductionSchedule.dueDate(deduction("x", 1, 31), cycle))
    }

    @Test
    fun `falls back to the last day when the cycle has no matching day`() {
        // Salary day 31: cycle 31 Jan – 27 Feb 2026 has no 28th.
        val short = Cycle.containing(d(2026, 2, 10), salaryDay = 31, salary = rs(1))
        assertEquals(d(2026, 1, 31), short.start)
        assertEquals(d(2026, 2, 27), short.end)
        assertEquals(d(2026, 2, 27), FixedDeductionSchedule.dueDate(deduction("x", 1, 28), short))
    }

    @Test
    fun `applies only deductions due by the given date`() {
        val rent = deduction("rent", 20_000, 5)
        val sip = deduction("sip", 5_000, 15)
        val (updated, entries) = FixedDeductionSchedule.apply(cycle, listOf(rent, sip), d(2026, 12, 10), ::nextId)

        assertEquals(1, entries.size)
        val e = entries.single()
        assertEquals(EntryType.EXPENSE, e.type)
        assertEquals(rs(20_000), e.amount)
        assertEquals(d(2026, 12, 5), e.date)
        assertEquals("rent", e.fixedDeductionId)
        assertEquals(setOf("rent"), updated.appliedDeductionIds)
    }

    @Test
    fun `a deduction is applied only once per cycle`() {
        val rent = deduction("rent", 20_000, 5)
        val (once, _) = FixedDeductionSchedule.apply(cycle, listOf(rent), d(2026, 12, 10), ::nextId)
        val (_, again) = FixedDeductionSchedule.apply(once, listOf(rent), d(2026, 12, 20), ::nextId)
        assertTrue(again.isEmpty())
    }

    @Test
    fun `an existing entry for the deduction is not duplicated`() {
        val rent = deduction("rent", 20_000, 5)
        val existing = expense(20_000, d(2026, 12, 5)).copy(fixedDeductionId = "rent")
        val (updated, entries) =
            FixedDeductionSchedule.apply(cycle, listOf(rent), d(2026, 12, 10), ::nextId, listOf(existing))
        assertTrue(entries.isEmpty())
        assertEquals(setOf("rent"), updated.appliedDeductionIds)
    }

    @Test
    fun `inactive deductions are skipped`() {
        val (_, entries) = FixedDeductionSchedule.apply(
            cycle, listOf(deduction("old", 1_000, 1, active = false)), d(2026, 12, 24), ::nextId,
        )
        assertTrue(entries.isEmpty())
    }

    @Test
    fun `applied and card deductions are not committed`() {
        val rent = deduction("rent", 20_000, 5)
        val sip = deduction("sip", 5_000, 15)
        val ott = deduction("ott", 500, 20, CARD)
        val (updated, _) = FixedDeductionSchedule.apply(cycle, listOf(rent), d(2026, 12, 10), ::nextId)
        assertEquals(rs(5_000), FixedDeductionSchedule.committed(updated, listOf(rent, sip, ott), METHODS))
    }
}
