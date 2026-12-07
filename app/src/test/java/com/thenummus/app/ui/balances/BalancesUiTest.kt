package com.thenummus.app.ui.balances

import com.thenummus.app.data.FinanceData
import com.thenummus.app.domain.Balances
import com.thenummus.app.domain.CARD
import com.thenummus.app.domain.Cycle
import com.thenummus.app.domain.CycleResult
import com.thenummus.app.domain.UPI
import com.thenummus.app.domain.d
import com.thenummus.app.domain.model.BalanceTransfer
import com.thenummus.app.domain.model.Profile
import com.thenummus.app.domain.model.TransferKind
import com.thenummus.app.domain.rs
import org.junit.Assert.assertEquals
import org.junit.Test

class BalancesUiTest {

    private val aug = CycleResult(d(2026, 8, 1), d(2026, 8, 31), rs(50_000), rs(39_000), rs(11_000))
    private val oct = CycleResult(d(2026, 10, 1), d(2026, 10, 31), rs(50_000), rs(59_500), rs(-9_500))
    private val nov = CycleResult(d(2026, 11, 1), d(2026, 11, 30), rs(50_000), rs(41_800), rs(8_200))

    private fun data(balances: Balances, results: List<CycleResult>, transfers: List<BalanceTransfer> = emptyList()) =
        FinanceData(
            profile = Profile(1, rs(50_000), emptyList(), listOf(UPI, CARD), emptyList()),
            entries = emptyList(),
            currentCycle = Cycle(d(2026, 12, 1), d(2026, 12, 31), rs(50_000)),
            balances = balances,
            cycleResults = results,
            transfers = transfers,
        )

    @Test
    fun `notes say where the totals came from`() {
        val ui = BalancesUi.from(data(Balances(rs(16_200), rs(6_500)), listOf(aug, oct, nov)))
        assertEquals("from 2 cycles", ui.savingsNote)
        assertEquals("from Oct cycle", ui.debtNote)
        assertEquals(rs(6_500), ui.maxFromSavings)
        assertEquals(rs(6_500), ui.maxRepay)
    }

    @Test
    fun `moving savings is capped by whichever is smaller`() {
        val ui = BalancesUi.from(data(Balances(rs(2_000), rs(6_500)), listOf(oct)))
        assertEquals(rs(2_000), ui.maxFromSavings)
        assertEquals("nothing saved yet", ui.savingsNote)
    }

    @Test
    fun `events are newest first and a same-day transfer is listed above its cycle`() {
        val transfers = listOf(
            BalanceTransfer("t1", d(2026, 11, 2), TransferKind.SAVINGS_TO_DEBT, rs(3_000)),
            BalanceTransfer("t2", d(2026, 11, 30), TransferKind.DEBT_REPAID, rs(500)),
        )
        val ui = BalancesUi.from(data(Balances(rs(16_200), rs(6_000)), listOf(aug, oct, nov), transfers))
        assertEquals(
            listOf("Debt paid", "November cycle", "Savings → Debt", "October cycle", "August cycle"),
            ui.events.map { it.title },
        )
        assertEquals("+₹8,200 savings", ui.events[1].badge)
        assertEquals("+₹9,500 debt", ui.events[3].badge)
        assertEquals("Transfer · 2 Nov", ui.events[2].subtitle)
    }

    @Test
    fun `no debt means nothing to move`() {
        val ui = BalancesUi.from(data(Balances(rs(5_000), rs(0)), listOf(nov)))
        assertEquals("all clear", ui.debtNote)
        assertEquals(rs(0), ui.maxFromSavings)
        assertEquals(rs(0), ui.maxRepay)
    }
}
