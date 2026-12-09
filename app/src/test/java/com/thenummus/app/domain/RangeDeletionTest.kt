package com.thenummus.app.domain

import com.thenummus.app.domain.model.BalanceTransfer
import com.thenummus.app.domain.model.TransferKind
import org.junit.Assert.assertEquals
import org.junit.Test

class RangeDeletionTest {

    // Salary 30,000, cycles on the 1st. November: income 2,000, spends 35,000 (3,000 over, to Debt).
    // October: spends 25,000 (5,000 left, to Savings).
    private val oct = listOf(expense(25_000, d(2026, 10, 5)))
    private val nov = listOf(income(2_000, d(2026, 11, 3)), expense(20_000, d(2026, 11, 10)), expense(15_000, d(2026, 11, 20)))
    private val results = listOf(
        CycleResult(d(2026, 10, 1), d(2026, 10, 31), rs(30_000), rs(25_000), rs(5_000)),
        CycleResult(d(2026, 11, 1), d(2026, 11, 30), rs(32_000), rs(35_000), rs(-3_000)),
    )

    private fun run(
        start: java.time.LocalDate,
        end: java.time.LocalDate,
        transfers: List<BalanceTransfer> = emptyList(),
        balances: Balances = RangeDeletion.replay(results, transfers).first,
    ) = RangeDeletion.apply(oct + nov, results, transfers, balances, start, end, METHODS, emptyList())

    @Test
    fun `entries in range go and the cycle is worked out again`() {
        val r = run(d(2026, 11, 15), d(2026, 11, 25))
        assertEquals(1, r.removed)
        assertEquals(3, r.entries.size)
        val novResult = r.cycleResults[1]
        // Pool stays salary + income; only 20,000 spent now.
        assertEquals(rs(32_000), novResult.pool)
        assertEquals(rs(20_000), novResult.salarySpent)
        assertEquals(rs(12_000), novResult.balance)
        assertEquals(results[0], r.cycleResults[0])
        assertEquals(Balances(savings = rs(17_000), debt = rs(0)), r.balances)
    }

    @Test
    fun `deleted income makes the pool smaller`() {
        val r = run(d(2026, 11, 1), d(2026, 11, 5))
        assertEquals(rs(30_000), r.cycleResults[1].pool)
        assertEquals(rs(-5_000), r.cycleResults[1].balance)
        assertEquals(Balances(savings = rs(5_000), debt = rs(5_000)), r.balances)
    }

    @Test
    fun `a transfer that no longer fits is made smaller or dropped`() {
        // On 2 Dec the user moved 3,000 of savings to the debt.
        val transfers = listOf(BalanceTransfer("t1", d(2026, 12, 2), TransferKind.SAVINGS_TO_DEBT, rs(3_000)))
        assertEquals(Balances(savings = rs(2_000), debt = rs(0)), RangeDeletion.replay(results, transfers).first)

        // Without November's big spend there's no debt left to pay, so the transfer goes.
        val r = run(d(2026, 11, 15), d(2026, 11, 25), transfers)
        assertEquals(emptyList<BalanceTransfer>(), r.transfers)
        assertEquals(Balances(savings = rs(17_000), debt = rs(0)), r.balances)

        // Without October's spend Savings grow; the transfer stays whole.
        val r2 = run(d(2026, 10, 1), d(2026, 10, 31), transfers)
        assertEquals(rs(3_000), r2.transfers.single().amount)
        assertEquals(Balances(savings = rs(27_000), debt = rs(0)), r2.balances)
    }

    @Test
    fun `stored totals that don't match the history are adjusted by the difference`() {
        // An older version kept a different total; the change from the deletion is still applied.
        val r = run(d(2026, 11, 15), d(2026, 11, 25), balances = Balances(savings = rs(1_000), debt = rs(4_000)))
        assertEquals(Balances(savings = rs(13_000), debt = rs(1_000)), r.balances)
    }

    @Test
    fun `nothing in range changes nothing`() {
        val r = run(d(2027, 1, 1), d(2027, 1, 31))
        assertEquals(0, r.removed)
        assertEquals(results, r.cycleResults)
    }
}
