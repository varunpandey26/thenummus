package com.thenummus.app.ui.deductions

import com.thenummus.app.data.FinanceData
import com.thenummus.app.domain.Balances
import com.thenummus.app.domain.CARD
import com.thenummus.app.domain.Cycle
import com.thenummus.app.domain.UPI
import com.thenummus.app.domain.d
import com.thenummus.app.domain.deduction
import com.thenummus.app.domain.model.Category
import com.thenummus.app.domain.model.Entry
import com.thenummus.app.domain.model.EntryType
import com.thenummus.app.domain.model.Profile
import com.thenummus.app.domain.rs
import org.junit.Assert.assertEquals
import org.junit.Test

class DeductionsUiTest {

    private val today = d(2026, 12, 7)

    @Test
    fun `each deduction shows where it stands this cycle`() {
        val rent = deduction("rent", 8_000, 15)
        val sip = deduction("sip", 3_000, 5)
        val stream = deduction("stream", 499, 2, method = CARD)
        val gym = deduction("gym", 1_500, 20, active = false)
        val late = deduction("late", 200, 3)
        val data = FinanceData(
            profile = Profile(1, rs(50_000), listOf(Category("home", "Home needs")), listOf(UPI, CARD), listOf(gym, stream, sip, rent, late)),
            entries = listOf(
                Entry("e1", EntryType.EXPENSE, rs(3_000), d(2026, 12, 5), "home", UPI.id, "sip", fixedDeductionId = "sip"),
                Entry("e2", EntryType.EXPENSE, rs(499), d(2026, 12, 2), "home", CARD.id, "stream", fixedDeductionId = "stream"),
            ),
            currentCycle = Cycle(d(2026, 12, 1), d(2026, 12, 31), rs(50_000), appliedDeductionIds = setOf("sip", "stream", "late")),
            balances = Balances(),
            cycleResults = emptyList(),
            transfers = emptyList(),
        )

        val ui = DeductionsUi.from(data, today)
        assertEquals(rs(11_699), ui.perMonth)
        assertEquals(rs(8_000), ui.stillDue)
        assertEquals(listOf("rent", "stream", "sip", "late", "gym"), ui.rows.map { it.id })
        val byId = ui.rows.associateBy { it.id }
        assertEquals(DeductionStatus.Due(d(2026, 12, 15)), byId.getValue("rent").status)
        assertEquals("Auto · Home needs · UPI · due in 8 days", byId.getValue("rent").subtitle)
        assertEquals("Auto · Home needs · UPI · deducted 5 Dec", byId.getValue("sip").subtitle)
        assertEquals("Auto · Home needs · Credit card · card spend", byId.getValue("stream").subtitle)
        assertEquals(DeductionStatus.StartsNext(d(2027, 1, 3)), byId.getValue("late").status)
        assertEquals("Auto · Home needs · UPI · starts 3 Jan", byId.getValue("late").subtitle)
        assertEquals("Paused · was on the 20th", byId.getValue("gym").subtitle)
    }
}
