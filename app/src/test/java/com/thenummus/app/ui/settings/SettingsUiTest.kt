package com.thenummus.app.ui.settings

import com.thenummus.app.data.FinanceData
import com.thenummus.app.domain.Balances
import com.thenummus.app.domain.CARD
import com.thenummus.app.domain.Cycle
import com.thenummus.app.domain.UPI
import com.thenummus.app.domain.d
import com.thenummus.app.domain.deduction
import com.thenummus.app.domain.income
import com.thenummus.app.domain.model.Category
import com.thenummus.app.domain.model.Profile
import com.thenummus.app.domain.model.RecurringItem
import com.thenummus.app.domain.model.RecurringKind
import com.thenummus.app.domain.rs
import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsUiTest {

    private val data = FinanceData(
        profile = Profile(
            salaryDay = 1,
            salary = rs(35_000),
            categories = listOf(Category("a", "A"), Category("b", "B", archived = true), Category("c", "C")),
            paymentMethods = listOf(UPI, CARD.copy(archived = true)),
            fixedDeductions = listOf(deduction("sip", 3_000, 5), deduction("rent", 8_499, 3), deduction("gym", 999, 10, active = false)),
        ),
        entries = listOf(income(5_000, d(2026, 12, 6))),
        currentCycle = Cycle(d(2026, 12, 1), d(2026, 12, 31), rs(30_000)),
        balances = Balances(),
        cycleResults = emptyList(),
        transfers = emptyList(),
    )

    @Test
    fun `settings counts only what is in use`() {
        val ui = SettingsUi.from(data, d(2026, 12, 7))
        assertEquals("₹35,000 on the 1st", ui.salaryLine)
        assertEquals(2, ui.categoryCount)
        assertEquals(1, ui.methodCount)
        assertEquals("3 items", ui.recurringValue)
        assertEquals(null, ui.recurringNext)
    }

    @Test
    fun `settings shows the next recurring item`() {
        val puc = RecurringItem("puc", RecurringKind.RENEWAL, "PUC", group = "Bike", everyMonths = 12, nextDate = d(2026, 12, 19))
        val gym = RecurringItem("gym", RecurringKind.PAYMENT, "Gym", amount = rs(4_500), everyMonths = 3, nextDate = d(2026, 12, 10))
        val ui = SettingsUi.from(data.copy(profile = data.profile.copy(recurring = listOf(puc, gym))), d(2026, 12, 7))
        assertEquals("5 items", ui.recurringValue)
        assertEquals("Next: Gym due in 3 days.", ui.recurringNext)
    }

    @Test
    fun `profile explains a salary change waits for the next cycle`() {
        val ui = ProfileUi.from(data)
        assertEquals(rs(35_000), ui.salary)
        assertEquals("Changes start from your next cycle on 1 Jan. This cycle keeps ₹30,000 as its 100%.", ui.changeNote)
        assertEquals(rs(5_000), ui.extraIncome)
        assertEquals(rs(35_000), ui.pool)
    }
}
