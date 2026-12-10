package com.thenummus.app.data

import com.thenummus.app.domain.Balances
import com.thenummus.app.domain.CARD
import com.thenummus.app.domain.CycleResult
import com.thenummus.app.domain.UPI
import com.thenummus.app.domain.d
import com.thenummus.app.domain.Cycle
import com.thenummus.app.domain.model.Entry
import com.thenummus.app.domain.model.EntryType
import com.thenummus.app.domain.model.ForeignAmount
import com.thenummus.app.domain.model.Profile
import com.thenummus.app.domain.rs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class CurrencyChangeTest {

    private val data = FinanceData(
        profile = Profile(1, rs(100_000), emptyList(), listOf(UPI, CARD), emptyList()),
        entries = listOf(
            Entry("a", EntryType.EXPENSE, rs(3_500), d(2026, 12, 2), "food", UPI.id),
            Entry("b", EntryType.EXPENSE, rs(1_000), d(2026, 12, 3), "food", UPI.id, foreign = ForeignAmount(rs(10), "EUR", 100.0)),
        ),
        currentCycle = Cycle(d(2026, 12, 1), d(2026, 12, 31), rs(100_000)),
        balances = Balances(savings = rs(20_000)),
        cycleResults = listOf(CycleResult(d(2026, 11, 1), d(2026, 11, 30), rs(100_000), rs(80_000), rs(20_000))),
        transfers = emptyList(),
    )

    @Test
    fun `everything moves to the new currency and entries keep their old amount`() {
        val eur = data.convertedTo("EUR", 0.01)
        assertEquals("EUR", eur.profile.currency)
        assertEquals(rs(1_000), eur.profile.salary)
        assertEquals(rs(1_000), eur.currentCycle.salary)
        assertEquals(rs(200), eur.balances.savings)
        assertEquals(rs(200), eur.cycleResults.single().balance)
        val a = eur.entries[0]
        assertEquals(rs(35), a.amount)
        assertEquals(ForeignAmount(rs(3_500), "INR", 100.0), a.foreign)
        // Paid abroad in euros: keeps the €10, now at 1 EUR = 1 EUR.
        val b = eur.entries[1]
        assertEquals(rs(10), b.amount)
        assertEquals(ForeignAmount(rs(10), "EUR", 1.0), b.foreign)
    }

    @Test
    fun `the same currency changes nothing`() {
        assertSame(data, data.convertedTo("INR", 1.0))
    }
}
