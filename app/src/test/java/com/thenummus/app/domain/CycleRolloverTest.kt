package com.thenummus.app.domain

import com.thenummus.app.domain.model.Entry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CycleRolloverTest {

    private val dec = Cycle.containing(d(2026, 12, 10), salaryDay = 1, salary = rs(30_000))

    private fun advance(
        today: java.time.LocalDate,
        entries: List<Entry> = emptyList(),
        deductions: List<com.thenummus.app.domain.model.FixedDeduction> = emptyList(),
        cycle: Cycle = dec,
        balances: Balances = Balances(),
    ) = CycleRollover.advance(
        current = cycle,
        today = today,
        salaryDay = 1,
        salary = rs(30_000),
        entries = entries,
        paymentMethods = METHODS,
        fixedDeductions = deductions,
        balances = balances,
        newId = ::nextId,
    )

    @Test
    fun `nothing closes mid cycle`() {
        val r = advance(d(2026, 12, 20))
        assertEquals(dec, r.current)
        assertTrue(r.closed.isEmpty())
    }

    @Test
    fun `leftover goes to savings on salary day`() {
        val r = advance(d(2027, 1, 1), listOf(expense(25_000, d(2026, 12, 5))))
        assertEquals(d(2027, 1, 1), r.current.start)
        assertEquals(rs(5_000), r.balances.savings)
        assertEquals(rs(0), r.balances.debt)
        assertEquals(rs(5_000), r.closed.single().balance)
    }

    @Test
    fun `overspend goes to debt and the new cycle starts at 100 percent`() {
        val r = advance(d(2027, 1, 1), listOf(expense(40_000, d(2026, 12, 5))))
        assertEquals(rs(10_000), r.balances.debt)
        val next = CycleCalculator.summarize(r.current, emptyList(), METHODS, emptyList())
        assertEquals(1.0, next.remainingFraction, 0.0)
    }

    @Test
    fun `missed cycles are all closed in order`() {
        val r = advance(
            d(2027, 3, 15),
            listOf(expense(40_000, d(2026, 12, 5)), expense(10_000, d(2027, 1, 5))),
        )
        // Dec: -10k → debt. Jan: +20k. Feb: +30k.
        assertEquals(3, r.closed.size)
        assertEquals(listOf(rs(-10_000), rs(20_000), rs(30_000)), r.closed.map { it.balance })
        assertEquals(rs(10_000), r.balances.debt)
        assertEquals(rs(50_000), r.balances.savings)
        assertEquals(d(2027, 3, 1), r.current.start)
    }

    @Test
    fun `due deductions are applied before the cycle closes`() {
        val rent = deduction("rent", 20_000, 5)
        val r = advance(d(2027, 1, 3), deductions = listOf(rent))
        // Dec rent applied and counted; Jan rent (5 Jan) not yet due.
        assertEquals(1, r.newEntries.size)
        assertEquals(d(2026, 12, 5), r.newEntries.single().date)
        assertEquals(rs(10_000), r.balances.savings)
        assertTrue(r.current.appliedDeductionIds.isEmpty())
    }

    @Test
    fun `deductions are applied in every missed cycle`() {
        val rent = deduction("rent", 20_000, 5)
        val r = advance(d(2027, 2, 10), deductions = listOf(rent))
        assertEquals(listOf(d(2026, 12, 5), d(2027, 1, 5), d(2027, 2, 5)), r.newEntries.map { it.date })
        assertEquals(setOf("rent"), r.current.appliedDeductionIds)
    }
}
