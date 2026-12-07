package com.thenummus.app.domain

import com.thenummus.app.domain.model.Money
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import kotlin.math.min

/**
 * Salary dates. A salary day of 29–31 falls on the month's last day in shorter months.
 */
object SalaryCalendar {

    fun salaryDateIn(month: YearMonth, salaryDay: Int): LocalDate {
        require(salaryDay in 1..31) { "Salary day must be 1–31, was $salaryDay" }
        return month.atDay(min(salaryDay, month.lengthOfMonth()))
    }

    fun latestSalaryDateOnOrBefore(date: LocalDate, salaryDay: Int): LocalDate {
        val month = YearMonth.from(date)
        val thisMonth = salaryDateIn(month, salaryDay)
        return if (!thisMonth.isAfter(date)) thisMonth else salaryDateIn(month.minusMonths(1), salaryDay)
    }

    fun nextSalaryDateAfter(date: LocalDate, salaryDay: Int): LocalDate {
        val month = YearMonth.from(date)
        val thisMonth = salaryDateIn(month, salaryDay)
        return if (thisMonth.isAfter(date)) thisMonth else salaryDateIn(month.plusMonths(1), salaryDay)
    }
}

/**
 * One salary cycle, from a salary day to the day before the next one.
 *
 * [salary] is fixed when the cycle starts: a salary change in Profile applies from the next cycle.
 * The same goes for the salary day: the current cycle keeps its end date.
 */
data class Cycle(
    val start: LocalDate,
    val end: LocalDate,
    val salary: Money,
    /** Fixed deductions already applied in this cycle, so a deleted one is not re-applied. */
    val appliedDeductionIds: Set<String> = emptySet(),
) {
    init {
        require(!end.isBefore(start)) { "Cycle end $end is before start $start" }
    }

    operator fun contains(date: LocalDate) = !date.isBefore(start) && !date.isAfter(end)

    /** Days left including today; 0 when today is outside the cycle. */
    fun daysLeft(today: LocalDate): Long =
        if (today in this) ChronoUnit.DAYS.between(today, end) + 1 else 0

    companion object {
        /** The cycle that [today] falls in, for a brand new user. */
        fun containing(today: LocalDate, salaryDay: Int, salary: Money): Cycle {
            val start = SalaryCalendar.latestSalaryDateOnOrBefore(today, salaryDay)
            val end = SalaryCalendar.nextSalaryDateAfter(start, salaryDay).minusDays(1)
            return Cycle(start, end, salary)
        }

        /**
         * The cycle [today] falls in, but starting no earlier than the day after [closedUntil]: used
         * when switching to salary mode, so a new cycle never overlaps one the app already closed.
         */
        fun containingAfter(today: LocalDate, salaryDay: Int, salary: Money, closedUntil: LocalDate?): Cycle {
            val natural = containing(today, salaryDay, salary)
            val earliest = closedUntil?.plusDays(1)
            return if (earliest != null && earliest.isAfter(natural.start)) natural.copy(start = earliest) else natural
        }

        /** The cycle right after [previous], using the salary day and amount set now. */
        fun after(previous: Cycle, salaryDay: Int, salary: Money): Cycle {
            val start = previous.end.plusDays(1)
            val end = SalaryCalendar.nextSalaryDateAfter(start, salaryDay).minusDays(1)
            return Cycle(start, end, salary)
        }
    }
}
