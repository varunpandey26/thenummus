package com.thenummus.app.work

import com.thenummus.app.data.FinanceData
import com.thenummus.app.data.json.DeviceFile
import com.thenummus.app.domain.Balances
import com.thenummus.app.domain.CARD
import com.thenummus.app.domain.Cycle
import com.thenummus.app.domain.UPI
import com.thenummus.app.domain.d
import com.thenummus.app.domain.deduction
import com.thenummus.app.domain.model.Category
import com.thenummus.app.domain.model.Entry
import com.thenummus.app.domain.model.EntryType
import com.thenummus.app.domain.model.FixedDeduction
import com.thenummus.app.domain.model.Profile
import com.thenummus.app.domain.model.RecurringItem
import com.thenummus.app.domain.model.RecurringKind
import com.thenummus.app.domain.rs
import com.thenummus.app.ui.settings.reminderTimeText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.LocalDateTime

class RemindersTest {

    private val both = DeviceFile(dailyReminder = true, deductionAlerts = true)

    private fun data(
        deductions: List<FixedDeduction> = emptyList(),
        entries: List<Entry> = emptyList(),
        cycle: Cycle = Cycle(d(2026, 12, 1), d(2026, 12, 31), rs(50_000)),
    ) = FinanceData(
        profile = Profile(1, rs(50_000), listOf(Category("food", "Food")), listOf(UPI, CARD), deductions),
        entries = entries,
        currentCycle = cycle,
        balances = Balances(),
        cycleResults = emptyList(),
        transfers = emptyList(),
    )

    @Test
    fun `recurring items are reminded on their heads-up day and on the day`() {
        val today = d(2026, 12, 7)
        val bike = RecurringItem(
            "bike", RecurringKind.INSURANCE, "Bike insurance", group = "Bike", amount = rs(2_100),
            everyMonths = 12, nextDate = d(2026, 12, 22), remindDaysBefore = 15,
        )
        val puc = RecurringItem("puc", RecurringKind.RENEWAL, "PUC", everyMonths = 6, nextDate = d(2026, 12, 8))
        fun withItems(vararg items: RecurringItem) = data().let { it.copy(profile = it.profile.copy(recurring = items.toList())) }

        val one = Reminders.recurring(withItems(bike), today)!!
        assertEquals("Bike insurance runs out in 15 days", one.title)
        assertEquals("On 22 Dec · Bike · ₹2,100. Mark it done in the app once it's sorted.", one.text)

        assertEquals(null, Reminders.recurring(withItems(bike), d(2026, 12, 8)))
        assertEquals("Bike insurance runs out today", Reminders.recurring(withItems(bike), d(2026, 12, 22))!!.title)

        // PUC isn't at its 30-day mark, but it is due tomorrow... only the heads-up day and the day itself count.
        assertEquals("Bike insurance runs out in 15 days", Reminders.recurring(withItems(bike, puc), today)!!.title)
        val two = Reminders.recurring(withItems(bike, puc.copy(nextDate = today)), today)!!
        assertEquals("2 things coming up", two.title)
        assertEquals("PUC: today\nBike insurance: in 15 days, on 22 Dec · Bike · ₹2,100", two.text)

        // Alerts off: nothing.
        assertTrue(Reminders.notes(withItems(bike), DeviceFile(dailyReminder = false, deductionAlerts = false), today).isEmpty())
    }

    @Test
    fun `the daily reminder counts what was typed in today`() {
        val today = d(2026, 12, 7)
        assertEquals("Nothing logged today yet. It takes a few seconds.", Reminders.notes(data(), both, today).single().text)

        val entries = listOf(
            Entry("a", EntryType.EXPENSE, rs(640), today, "food", UPI.id),
            Entry("b", EntryType.EXPENSE, rs(160), today, "food", CARD.id),
            Entry("c", EntryType.INCOME, rs(2_000), today),
            Entry("old", EntryType.EXPENSE, rs(99), d(2026, 12, 6), "food", UPI.id),
            Entry("auto", EntryType.EXPENSE, rs(8_000), today, "food", UPI.id, fixedDeductionId = "rent"),
        )
        val note = Reminders.notes(data(entries = entries), both, today).single()
        assertEquals("Anything else today?", note.title)
        assertEquals("3 entries logged today, ₹800 spent.", note.text)
        assertTrue("amounts stay off the lock screen", '₹' !in note.publicText)
    }

    @Test
    fun `deductions due tomorrow are announced the evening before`() {
        val rent = deduction("rent", 8_000, 8)
        val stream = deduction("stream", 499, 8, method = CARD)
        val sip = deduction("sip", 3_000, 9)
        val paused = deduction("gym", 1_500, 8, active = false)
        val today = d(2026, 12, 7)

        val one = Reminders.notes(data(listOf(rent, sip, paused)), DeviceFile(deductionAlerts = true), today).single()
        assertEquals("rent tomorrow", one.title)
        assertEquals("₹8,000 comes out of your salary tomorrow.", one.text)

        val card = Reminders.notes(data(listOf(stream)), DeviceFile(deductionAlerts = true), today).single()
        assertEquals("₹499 goes on Credit card tomorrow.", card.text)

        val two = Reminders.notes(data(listOf(rent, stream)), DeviceFile(deductionAlerts = true), today).single()
        assertEquals("2 fixed deductions tomorrow", two.title)
        assertEquals("rent ₹8,000 · stream ₹499 (₹8,499 in all)", two.text)

        // Already applied this cycle, or set to start next cycle: no alert.
        val skipped = data(listOf(rent), cycle = Cycle(d(2026, 12, 1), d(2026, 12, 31), rs(50_000), appliedDeductionIds = setOf("rent")))
        assertTrue(Reminders.notes(skipped, DeviceFile(deductionAlerts = true), today).isEmpty())
    }

    @Test
    fun `a day-31 deduction is announced before the last day of a short month, even across salary day`() {
        val rent = deduction("rent", 8_000, 31)
        // Rent was applied in the cycle ending 31 Jan; the 28 Feb one belongs to the new cycle too.
        val cycle = Cycle(d(2027, 2, 1), d(2027, 2, 28), rs(50_000), appliedDeductionIds = emptySet())
        assertEquals("rent tomorrow", Reminders.notes(data(listOf(rent), cycle = cycle), DeviceFile(deductionAlerts = true), d(2027, 2, 27)).single().title)

        // Salary on the 1st, rent on the 1st: on the cycle's last day, tomorrow's rent is next cycle's.
        val first = deduction("rent", 8_000, 1)
        val dec = Cycle(d(2026, 12, 1), d(2026, 12, 31), rs(50_000), appliedDeductionIds = setOf("rent"))
        assertEquals(1, Reminders.notes(data(listOf(first), cycle = dec), DeviceFile(deductionAlerts = true), d(2026, 12, 31)).size)
    }

    @Test
    fun `nothing is sent with both switches off, and the time reads naturally`() {
        assertTrue(Reminders.notes(data(listOf(deduction("rent", 8_000, 8))), DeviceFile(), d(2026, 12, 7)).isEmpty())
        assertEquals(Duration.ofHours(6), Reminders.delayUntil(21 * 60, LocalDateTime.of(2026, 12, 7, 15, 0)))
        assertEquals(Duration.ofHours(23), Reminders.delayUntil(21 * 60, LocalDateTime.of(2026, 12, 7, 22, 0)))
        assertEquals("9:00 PM", reminderTimeText(21 * 60, is24Hour = false))
        assertEquals("07:30", reminderTimeText(7 * 60 + 30, is24Hour = true))
    }
}
