package com.thenummus.app.domain

import com.thenummus.app.domain.model.Money
import com.thenummus.app.domain.model.PaymentMethod
import com.thenummus.app.domain.model.RecurringItem
import com.thenummus.app.domain.model.RecurringKind
import com.thenummus.app.domain.model.RecurringRecord
import com.thenummus.app.domain.model.sum
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * Dates and sums for recurring items. They're reminded and then marked done by the user; nothing
 * here logs or deducts anything on its own.
 */
object RecurringSchedule {

    fun daysUntil(item: RecurringItem, today: LocalDate): Long = ChronoUnit.DAYS.between(today, item.nextDate)

    fun isOverdue(item: RecurringItem, today: LocalDate): Boolean = item.nextDate.isBefore(today)

    /** Overdue ones and those due within [days] of [today], soonest first. */
    fun comingUp(items: List<RecurringItem>, today: LocalDate, days: Long = 30): List<RecurringItem> =
        items.filter { !it.nextDate.isAfter(today.plusDays(days)) }.sortedBy { it.nextDate }

    /**
     * Where the next date should go once the item is done on [doneOn]. The user can change it.
     * - Payments keep their schedule: the next step after [doneOn], counted from the current due date.
     * - Insurance runs on from where cover ends; if it had lapsed, from the day it's renewed.
     * - Renewals and services count from the day they were done.
     */
    fun suggestedNext(item: RecurringItem, doneOn: LocalDate): LocalDate = when (item.kind) {
        RecurringKind.PAYMENT -> {
            var steps = 1L
            while (!item.nextDate.plusMonths(item.everyMonths * steps).isAfter(doneOn)) steps++
            item.nextDate.plusMonths(item.everyMonths * steps)
        }
        RecurringKind.INSURANCE -> suggestedCoverStart(item, doneOn).plusMonths(item.everyMonths.toLong()).minusDays(1)
        RecurringKind.RENEWAL, RecurringKind.SERVICE -> doneOn.plusMonths(item.everyMonths.toLong())
    }

    /** Insurance: new cover starts the day after the old one ends, or on the renewal day if it had lapsed. */
    fun suggestedCoverStart(item: RecurringItem, doneOn: LocalDate): LocalDate =
        if (doneOn.isAfter(item.nextDate)) doneOn else item.nextDate.plusDays(1)

    /**
     * The item after being done on [doneOn]. [amount], when given, becomes its usual amount, so next
     * time starts from the latest price.
     */
    fun markDone(
        item: RecurringItem,
        doneOn: LocalDate,
        amount: Money?,
        next: LocalDate,
        note: String = "",
        coverStart: LocalDate? = null,
        entryId: String? = null,
    ): RecurringItem {
        require(next.isAfter(doneOn)) { "The next date must be after the day it was done" }
        val insurance = item.kind == RecurringKind.INSURANCE
        val record = RecurringRecord(
            date = doneOn,
            amount = amount,
            note = note.trim(),
            coverStart = if (insurance) coverStart else null,
            coverEnd = if (insurance) next else null,
            entryId = entryId,
        )
        return item.copy(
            nextDate = next,
            amount = amount ?: item.amount,
            coverStart = if (insurance) coverStart ?: item.coverStart else item.coverStart,
            history = item.history + record,
        )
    }

    /** Not done this time: moves on one step without logging anything. */
    fun skip(item: RecurringItem, today: LocalDate): RecurringItem = item.copy(
        nextDate = item.nextDate.plusMonths(item.everyMonths.toLong()),
        history = item.history + RecurringRecord(date = today, skipped = true),
    )

    /**
     * Money still to pay for items due on or before [end] (overdue ones included). Items without an
     * amount don't count. Card-paid ones count only when [includeCards] (tracking mode counts all spending).
     */
    fun committed(
        items: List<RecurringItem>,
        end: LocalDate,
        paymentMethods: Map<String, PaymentMethod>,
        includeCards: Boolean,
    ): Money = items
        .filter { it.amount != null && !it.nextDate.isAfter(end) }
        .filter { includeCards || !paymentMethods.isCard(it.paymentMethodId) }
        .map { it.amount!! }
        .sum()
}
