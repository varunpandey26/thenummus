package com.thenummus.app.domain

import com.thenummus.app.domain.model.RecurringItem
import com.thenummus.app.domain.model.RecurringKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecurringScheduleTest {

    private fun item(
        kind: RecurringKind,
        next: java.time.LocalDate,
        every: Int = 12,
        amount: Long? = 2_000,
        method: String? = UPI.id,
    ) = RecurringItem("x", kind, "Item", amount = amount?.let(::rs), everyMonths = every, nextDate = next, paymentMethodId = method)

    @Test
    fun `a payment keeps its schedule, even when paid early or late`() {
        val gym = item(RecurringKind.PAYMENT, d(2026, 12, 10), every = 3)
        assertEquals(d(2027, 3, 10), RecurringSchedule.suggestedNext(gym, d(2026, 12, 7)))
        assertEquals(d(2027, 3, 10), RecurringSchedule.suggestedNext(gym, d(2026, 12, 20)))
        // Paid so late that the next step has passed too: it goes to the one after.
        assertEquals(d(2027, 6, 10), RecurringSchedule.suggestedNext(gym, d(2027, 3, 12)))
    }

    @Test
    fun `insurance runs on from where cover ends, or from the renewal day if it lapsed`() {
        val bike = item(RecurringKind.INSURANCE, d(2026, 12, 22))
        assertEquals(d(2026, 12, 23), RecurringSchedule.suggestedCoverStart(bike, d(2026, 12, 10)))
        assertEquals(d(2027, 12, 22), RecurringSchedule.suggestedNext(bike, d(2026, 12, 10)))
        assertEquals(d(2027, 1, 5), RecurringSchedule.suggestedCoverStart(bike, d(2027, 1, 5)))
        assertEquals(d(2028, 1, 4), RecurringSchedule.suggestedNext(bike, d(2027, 1, 5)))
    }

    @Test
    fun `renewals and services count from the day they were done`() {
        val puc = item(RecurringKind.RENEWAL, d(2026, 12, 15), every = 6, amount = null)
        assertEquals(d(2027, 6, 12), RecurringSchedule.suggestedNext(puc, d(2026, 12, 12)))
        val service = item(RecurringKind.SERVICE, d(2026, 12, 1), every = 4, amount = null)
        assertEquals(d(2027, 4, 9), RecurringSchedule.suggestedNext(service, d(2026, 12, 9)))
    }

    @Test
    fun `marking done moves the date, keeps the latest price and adds to history`() {
        val bike = item(RecurringKind.INSURANCE, d(2026, 12, 22), amount = 1_800)
        val done = RecurringSchedule.markDone(bike, d(2026, 12, 10), rs(2_100), d(2027, 12, 22), coverStart = d(2026, 12, 23), entryId = "e1")
        assertEquals(d(2027, 12, 22), done.nextDate)
        assertEquals(rs(2_100), done.amount)
        assertEquals(d(2026, 12, 23), done.coverStart)
        val record = done.history.single()
        assertEquals(d(2026, 12, 10), record.date)
        assertEquals(d(2026, 12, 23), record.coverStart)
        assertEquals(d(2027, 12, 22), record.coverEnd)
        assertEquals("e1", record.entryId)
    }

    @Test
    fun `skipping moves on one step and logs nothing`() {
        val gym = item(RecurringKind.PAYMENT, d(2026, 12, 10), every = 3)
        val skipped = RecurringSchedule.skip(gym, d(2026, 12, 12))
        assertEquals(d(2027, 3, 10), skipped.nextDate)
        assertTrue(skipped.history.single().skipped)
        assertEquals(rs(2_000), skipped.amount)
    }

    @Test
    fun `still due counts items with an amount due by the end, overdue ones too`() {
        val end = d(2026, 12, 31)
        val items = listOf(
            item(RecurringKind.PAYMENT, d(2026, 12, 20)).copy(id = "a"),
            item(RecurringKind.PAYMENT, d(2026, 11, 28), amount = 500).copy(id = "b"),
            item(RecurringKind.INSURANCE, d(2027, 1, 2), amount = 9_000).copy(id = "c"),
            item(RecurringKind.RENEWAL, d(2026, 12, 15), amount = null).copy(id = "d"),
            item(RecurringKind.PAYMENT, d(2026, 12, 5), amount = 700, method = CARD.id).copy(id = "e"),
        )
        assertEquals(rs(2_500), RecurringSchedule.committed(items, end, METHODS, includeCards = false))
        assertEquals(rs(3_200), RecurringSchedule.committed(items, end, METHODS, includeCards = true))
    }

    @Test
    fun `coming up lists overdue ones and the next 30 days, soonest first`() {
        val today = d(2026, 12, 7)
        val items = listOf(
            item(RecurringKind.PAYMENT, d(2027, 1, 6)).copy(id = "in30"),
            item(RecurringKind.PAYMENT, d(2027, 1, 7)).copy(id = "in31"),
            item(RecurringKind.PAYMENT, d(2026, 12, 1)).copy(id = "late"),
        )
        assertEquals(listOf("late", "in30"), RecurringSchedule.comingUp(items, today).map { it.id })
        assertTrue(RecurringSchedule.isOverdue(items[2], today))
        assertFalse(RecurringSchedule.isOverdue(items[0], today))
    }
}
