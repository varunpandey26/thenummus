package com.thenummus.app.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class BalancesTest {

    private fun result(balance: Long) =
        CycleResult(d(2026, 12, 1), d(2026, 12, 31), rs(0), rs(0), rs(balance))

    @Test
    fun `positive balance goes to savings, negative to debt, and both add up`() {
        val b = Balances()
            .withCycleResult(result(5_000))
            .withCycleResult(result(3_000))
            .withCycleResult(result(-2_000))
        assertEquals(rs(8_000), b.savings)
        assertEquals(rs(2_000), b.debt)
    }

    @Test
    fun `savings can clear debt`() {
        val b = Balances(savings = rs(8_000), debt = rs(2_000)).useSavingsForDebt(rs(2_000))
        assertEquals(rs(6_000), b.savings)
        assertEquals(rs(0), b.debt)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `cannot use more savings than you have`() {
        Balances(savings = rs(1_000), debt = rs(5_000)).useSavingsForDebt(rs(2_000))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `cannot pay more than the debt`() {
        Balances(savings = rs(10_000), debt = rs(1_000)).useSavingsForDebt(rs(2_000))
    }

    @Test
    fun `debt can be repaid by other means`() {
        assertEquals(rs(1_500), Balances(debt = rs(2_000)).repayDebt(rs(500)).debt)
    }
}
