package com.thenummus.app.data.ai

import com.thenummus.app.data.FinanceData
import com.thenummus.app.domain.Period
import com.thenummus.app.domain.Periods
import com.thenummus.app.domain.HomeCurrency
import com.thenummus.app.domain.Spending
import com.thenummus.app.domain.model.EntryType
import com.thenummus.app.domain.model.Money
import com.thenummus.app.ui.format.formatMoney
import java.time.LocalDate

/**
 * What the daily and Trends notes share: the coach's rules, and per-category figures that let
 * Gemini see habits (this cycle so far against the usual cycle) rather than one day alone.
 */
object CoachContext {
    /** Raised when the prompts change enough that kept notes should be made again. */
    const val STYLE = 1

    /** How many earlier cycles or months make up "usual". */
    const val USUAL_OF = 3

    /** The coach's rules, the same for Home and Trends. */
    val RULES = """
        How to write it: you are a sensible, money-wise friend looking at their spending. The app
        already shows the totals, so don't recite them; say what is helping their finances, what is
        hurting them, and what one change would keep more money in hand.
        - Praise anything that builds wealth: the Investments category, or a spend, note or fixed
          deduction about a SIP, gold, mutual funds, stocks, FD, PPF, RD or insurance. Call it a good move.
        - Point out spending that's easy to cut: frequent food delivery or eating out, several online
          shopping orders close together, impulse or late-night buys, small repeat spends that add up
          (coffee, snacks, rides), or a category well above its usual level.
        - Never criticise needs: rent, bills and utilities, groceries and essentials, health, school
          fees, EMIs and loan payments.
        - When you point out a habit, suggest one realistic, specific change and roughly how much it
          would keep, rounded and said as "about" (for example cooking for 2 of 3 food orders).
        - Be crisp and polite, never shaming or preachy. Talk to them as "you".
        - Don't recommend specific funds, stocks, schemes or products, and don't give tax or loan advice.
        - No lists, headings, emoji or markdown.
    """.trimIndent()

    /** Tells Gemini which currency amounts are in and how to write them. */
    fun currencyNote(): String {
        val c = HomeCurrency.current
        return if (c.code == "INR") {
            "They live in India. Amounts are in Indian rupees: write them with ₹ and Indian digit grouping (₹1,00,000)."
        } else {
            "Their money is in ${c.name}s (${c.code}). Write amounts the way they appear below, with ${c.symbol}."
        }
    }

    private fun periods(data: FinanceData): List<Period> =
        if (data.isTracking) Periods.months(data.currentCycle, data.entries)
        else Periods.salary(data.currentCycle, data.cycleResults, data.entries, data.profile.salaryDay)

    /** Earlier cycles (salary mode) or months (tracking mode) that ended before [period] began, newest first. */
    fun earlierPeriods(data: FinanceData, period: Period, count: Int = USUAL_OF): List<Period> =
        periods(data).filter { it.end.isBefore(period.start) }.take(count)

    /**
     * For the daily note: this cycle or month up to and including [day], per category, against the
     * usual whole cycle or month. Null when [day] falls in no known period.
     */
    fun soFar(data: FinanceData, day: LocalDate): String? {
        val unit = if (data.isTracking) "month" else "cycle"
        val period = periods(data).firstOrNull { day in it } ?: return null
        val earlier = earlierPeriods(data, period)
        val usual = usualByCategory(data, earlier)
        val days = java.time.temporal.ChronoUnit.DAYS.between(period.start, day) + 1
        val total = java.time.temporal.ChronoUnit.DAYS.between(period.start, period.end) + 1
        val lines = categoryLines(data, period.start, day, usual, earlier.size, unit)
        return "This $unit so far (day $days of $total), by category:\n$lines\n${usualNote(earlier.size, unit)}"
    }

    /** Average spend per category over [periods]; empty when there are none. */
    fun usualByCategory(data: FinanceData, periods: List<Period>): Map<String?, Money> {
        if (periods.isEmpty()) return emptyMap()
        val methods = data.profile.paymentMethodsById
        val sums = linkedMapOf<String?, Long>()
        for (p in periods) {
            for ((id, amount) in Spending.totals(data.entries, p.start, p.end, methods).byCategory) {
                sums[id] = (sums[id] ?: 0L) + amount.paise
            }
        }
        return sums.mapValues { Money(it.value / periods.size) }
    }

    /**
     * One line per category spent on between [start] and [end]: the total, how many spends,
     * and the usual amount for a whole cycle or month.
     */
    fun categoryLines(
        data: FinanceData,
        start: LocalDate,
        end: LocalDate,
        usual: Map<String?, Money>,
        usualOf: Int,
        unit: String,
    ): String {
        val names = data.profile.categories.associateBy { it.id }
        val methods = data.profile.paymentMethodsById
        val totals = Spending.totals(data.entries, start, end, methods).byCategory
        val counts = data.entries
            .filter { it.type == EntryType.EXPENSE && !it.date.isBefore(start) && !it.date.isAfter(end) }
            .groupingBy { it.categoryId }
            .eachCount()
        return totals.entries
            .filter { it.value.isPositive }
            .sortedByDescending { it.value }
            .joinToString("\n") { (id, amount) ->
                val name = id?.let { names[it]?.name } ?: "Uncategorised"
                val n = counts[id] ?: 0
                val usualText = when {
                    usualOf == 0 -> ""
                    else -> "; usual for a whole $unit: ${usual[id]?.takeIf { it.isPositive }?.formatMoney() ?: "nothing"}"
                }
                "- $name: ${amount.formatMoney()} in $n spend${if (n == 1) "" else "s"}$usualText"
            }
    }

    fun usualNote(usualOf: Int, unit: String) =
        if (usualOf == 0) "There's no earlier $unit yet to say what's usual."
        else "\"Usual\" is the average of the last $usualOf ${unit}${if (usualOf == 1) "" else "s"}."
}
