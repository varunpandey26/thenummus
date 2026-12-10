package com.thenummus.app.ui.trends

import com.thenummus.app.data.FinanceData
import com.thenummus.app.domain.Period
import com.thenummus.app.domain.Periods
import com.thenummus.app.domain.Spending
import com.thenummus.app.domain.SpendingTotals
import com.thenummus.app.domain.model.Money
import com.thenummus.app.ui.format.dayMonth
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

private val shortMonth = DateTimeFormatter.ofPattern("MMM", Locale.ENGLISH)
private val shortMonthYear = DateTimeFormatter.ofPattern("MMM yyyy", Locale.ENGLISH)
private val weekday = DateTimeFormatter.ofPattern("EEEE", Locale.ENGLISH)

/** How far the chart is zoomed: [periods] cycles (or months) at a time, drawn as days, weeks or whole periods. */
enum class Zoom(val label: String, val periods: Int) {
    DAYS("1M", 1),
    WEEKS("3M", 3),
    HALF("6M", 6),
    YEAR("1Y", 12),
    ALL("All", Int.MAX_VALUE);

    fun zoomIn(): Zoom = entries.getOrElse(ordinal - 1) { this }
    fun zoomOut(): Zoom = entries.getOrElse(ordinal + 1) { this }
}

/** How the chart is drawn. */
enum class ChartStyle(val label: String) { BARS("Bars"), WAVE("Wave"), PACE("Pace") }

/** What the user has chosen on the chart; kept across rotation and tab swipes. */
data class TrendsView(
    val zoom: Zoom = Zoom.HALF,
    /** How many periods back from the newest the chart's last period is. */
    val back: Int = 0,
    val style: ChartStyle = ChartStyle.BARS,
    /** On 1M, leave out entries made from recurring payments. */
    val hideFixed: Boolean = false,
    /** The chosen point on the chart; null picks today's (or the newest). */
    val selected: Int? = null,
)

/** One point of the chart: a day, a week, or a whole cycle or month. */
data class ChartPoint(
    /** Under the chart: "14", "1 Dec", "Dec". */
    val label: String,
    /** In the bubble and the header: "Mon, 14 Dec", "1 – 7 Dec", "1 Nov – 30 Nov". */
    val title: String,
    val start: LocalDate,
    val end: LocalDate,
    val spent: Money,
    /** Not reached yet: drawn as an empty slot. */
    val isFuture: Boolean,
    /** Holds today. */
    val isCurrent: Boolean,
)

/** A category in the chosen point, and what it was in the one before. */
data class CategoryChange(val label: String, val amount: Money, val previous: Money, val colorIndex: Int) {
    val change: Money get() = amount - previous
}

/** How a closed salary cycle ended. */
sealed interface PeriodOutcome {
    data class Saved(val amount: Money) : PeriodOutcome
    data class Debt(val amount: Money) : PeriodOutcome
}

data class TrendsUi(
    /** "month" or "cycle". */
    val unit: String,
    val view: TrendsView,
    /** What one point is: "day", "week", or [unit]. */
    val pointUnit: String,
    /** Oldest first. */
    val points: List<ChartPoint>,
    val selected: Int,
    /** "1 – 31 Dec", "Oct – Dec 2026". */
    val windowLabel: String,
    val canGoOlder: Boolean,
    val canGoNewer: Boolean,
    /** Average of finished points (days and weeks count empty ones; cycles skip empty ones). */
    val average: Money?,
    val averageOf: Int,
    /** Running total at each point, null for points still to come. */
    val pace: List<Money?>,
    /** The window before this one, as a running total by position; null when there is none. */
    val paceBefore: List<Money>?,
    /** The salary (or limit) the running total is measured against, on 1M. */
    val budget: Money?,
    /** For a 1M window in progress: where the total ends at the rate so far. */
    val projected: Money?,
    // The chosen point.
    val rangeLabel: String,
    val spent: Money,
    val moneyIn: Money,
    val cardSpent: Money,
    val outcome: PeriodOutcome?,
    val categories: List<CategoryChange>,
    /** The point before the chosen one, to compare against; null when there is none. */
    val previousLabel: String?,
    /** The cycle or month holding the chosen point, and the one before it, for the AI summary. */
    val period: Period,
    val previousPeriod: Period?,
) {
    val selectedPoint: ChartPoint get() = points[selected]
    val isPeriodLevel: Boolean get() = view.zoom >= Zoom.HALF
    val isCurrentPeriod: Boolean get() = period.kind == Period.Kind.CURRENT

    companion object {
        const val TOP_CATEGORIES = 5
        /** Months back tracking mode can go, at most. */
        private const val MAX_MONTHS = 240

        fun from(data: FinanceData, view: TrendsView = TrendsView(), today: LocalDate = LocalDate.now()): TrendsUi {
            val periods = allPeriods(data)
            val last = periods.lastIndex
            val zoom = view.zoom
            val span = if (zoom == Zoom.ALL) periods.size else minOf(zoom.periods, periods.size)
            // The newest period in the window; the window can't start before the first period.
            val anchor = if (zoom == Zoom.ALL) last else (last - view.back).coerceIn(span - 1, last)
            val first = anchor - span + 1
            val window = periods.subList(first, anchor + 1)
            val hideFixed = view.hideFixed && zoom == Zoom.DAYS
            val entries = if (hideFixed) data.entries.filter { it.fixedDeductionId == null } else data.entries
            val methods = data.profile.paymentMethodsById
            fun totals(start: LocalDate, end: LocalDate) = Spending.totals(entries, start, end, methods)

            val ranges = ranges(zoom, window)
            val points = ranges.map { (start, end) ->
                val spent = totals(start, end).spent.atLeastZero()
                when (zoom) {
                    Zoom.DAYS -> ChartPoint(
                        start.dayOfMonth.toString(), "${start.format(weekday).take(3)}, ${start.dayMonth()}",
                        start, end, spent, start.isAfter(today), start == today,
                    )
                    Zoom.WEEKS -> ChartPoint(start.dayMonth(), "${start.dayMonth()} – ${end.dayMonth()}", start, end, spent, start.isAfter(today), !today.isBefore(start) && !today.isAfter(end))
                    else -> ChartPoint(start.format(shortMonth), "${start.dayMonth()} – ${end.dayMonth()}", start, end, spent, false, !today.isBefore(start) && !today.isAfter(end))
                }
            }
            val defaultIndex = points.indexOfFirst { it.isCurrent }.takeIf { it >= 0 } ?: points.indexOfLast { !it.isFuture }.coerceAtLeast(0)
            val index = (view.selected ?: defaultIndex).coerceIn(points.indices)
            val point = points[index]

            val past = when (zoom) {
                Zoom.DAYS, Zoom.WEEKS -> points.filter { !it.isFuture && !it.isCurrent }
                else -> points.filter { !it.isCurrent && it.spent.isPositive }
            }
            // Whole rupees: an average day of ₹5,778.10 reads as false precision.
            val average = past.takeIf { it.isNotEmpty() }?.let { list -> Money((list.sumOf { it.spent.paise } / list.size + 50) / 100 * 100) }

            // Running totals: this window, and the one before it lined up by position.
            var running = Money.ZERO
            val pace = points.map { p -> if (p.isFuture) null else { running += p.spent; running } }
            val before = previousWindow(zoom, periods, first, span)?.let { prev ->
                var r = Money.ZERO
                ranges(zoom, prev).map { (s, e) -> r += totals(s, e).spent.atLeastZero(); r }
            }
            val windowPeriod = window.last()
            val budget = if (zoom != Zoom.DAYS) null else when {
                data.isTracking -> if (windowPeriod.kind == Period.Kind.CURRENT) data.trackingSummary().limit else null
                windowPeriod.result != null -> windowPeriod.result.pool
                windowPeriod.kind == Period.Kind.CURRENT -> data.summary().pool
                else -> null
            }
            val elapsed = points.count { !it.isFuture }
            val projected = if (zoom == Zoom.DAYS && points.any { it.isCurrent } && elapsed in 1 until points.size) {
                Money(running.paise * points.size / elapsed)
            } else {
                null
            }

            // The chosen point, against the one before it (which may sit just outside the window).
            val now = totals(point.start, point.end)
            val previousRange = if (index > 0) points[index - 1].let { it.start to it.end } else previousRange(zoom, point, periods)
            val previous = previousRange?.let { (s, e) -> totals(s, e) }
            val previousLabel = when {
                previousRange == null -> null
                index > 0 -> points[index - 1].label.let { if (zoom == Zoom.DAYS) points[index - 1].title else it }
                zoom == Zoom.DAYS -> previousRange.first.dayMonth()
                zoom == Zoom.WEEKS -> "${previousRange.first.dayMonth()} – ${previousRange.second.dayMonth()}"
                else -> previousRange.first.format(shortMonth)
            }
            val periodIndex = periods.indexOfLast { !it.start.isAfter(point.end) }.coerceAtLeast(0)
            val period = periods[periodIndex]
            val result = if (zoom >= Zoom.HALF) period.result else null

            return TrendsUi(
                unit = if (data.isTracking) "month" else "cycle",
                view = view.copy(back = last - anchor, selected = view.selected?.let { index }),
                pointUnit = when (zoom) {
                    Zoom.DAYS -> "day"
                    Zoom.WEEKS -> "week"
                    else -> if (data.isTracking) "month" else "cycle"
                },
                points = points,
                selected = index,
                windowLabel = windowLabel(zoom, window),
                canGoOlder = zoom != Zoom.ALL && first > 0,
                canGoNewer = zoom != Zoom.ALL && anchor < last,
                average = average,
                averageOf = past.size,
                pace = pace,
                paceBefore = before,
                budget = budget,
                projected = projected,
                rangeLabel = if (zoom == Zoom.DAYS) point.title else "${point.start.dayMonth()} – ${point.end.dayMonth()}",
                spent = now.spent,
                moneyIn = now.moneyIn,
                cardSpent = now.cardSpent,
                outcome = result?.let { if (it.balance.isNegative) PeriodOutcome.Debt(-it.balance) else PeriodOutcome.Saved(it.balance) },
                categories = changes(now, previous, data),
                previousLabel = previousLabel,
                period = period,
                previousPeriod = periods.getOrNull(periodIndex - 1),
            )
        }

        /** Every cycle (salary mode) or month since the first entry (tracking), oldest first. */
        private fun allPeriods(data: FinanceData): List<Period> {
            if (!data.isTracking) return data.periods().reversed()
            val firstEntry = data.entries.minOfOrNull { it.date } ?: data.currentCycle.start
            val months = ChronoUnit.MONTHS.between(firstEntry.withDayOfMonth(1), data.currentCycle.start.withDayOfMonth(1)).toInt()
            return Periods.lastMonths(data.currentCycle, (months + 1).coerceIn(1, MAX_MONTHS))
        }

        /** The date ranges the points of [window] cover. */
        private fun ranges(zoom: Zoom, window: List<Period>): List<Pair<LocalDate, LocalDate>> = when (zoom) {
            Zoom.DAYS -> window.flatMap { p -> generateSequence(p.start) { it.plusDays(1) }.takeWhile { !it.isAfter(p.end) }.map { it to it }.toList() }
            Zoom.WEEKS -> {
                val start = window.first().start
                val end = window.last().end
                generateSequence(start) { it.plusDays(7) }.takeWhile { !it.isAfter(end) }
                    .map { s -> s to minOf(s.plusDays(6), end) }.toList()
            }
            else -> window.map { it.start to it.end }
        }

        /** The same number of periods just before the window, if there are any. */
        private fun previousWindow(zoom: Zoom, periods: List<Period>, first: Int, span: Int): List<Period>? {
            if (zoom == Zoom.ALL || first == 0) return null
            return periods.subList((first - span).coerceAtLeast(0), first)
        }

        /** The point just before the window's first one. */
        private fun previousRange(zoom: Zoom, point: ChartPoint, periods: List<Period>): Pair<LocalDate, LocalDate>? = when (zoom) {
            Zoom.DAYS -> point.start.minusDays(1).let { it to it }
            Zoom.WEEKS -> point.start.minusDays(7) to point.start.minusDays(1)
            else -> periods.getOrNull(periods.indexOfFirst { it.start == point.start } - 1)?.let { it.start to it.end }
        }?.takeIf { periods.isNotEmpty() && !it.second.isBefore(periods.first().start) }

        private fun windowLabel(zoom: Zoom, window: List<Period>): String {
            val a = window.first().start
            val b = window.last().end
            return when (zoom) {
                Zoom.DAYS -> "${a.dayMonth()} – ${b.dayMonth()}"
                else -> if (a.year == b.year) "${a.format(shortMonth)} – ${window.last().start.format(shortMonthYear)}"
                else "${a.format(shortMonthYear)} – ${window.last().start.format(shortMonthYear)}"
            }
        }

        private fun changes(now: SpendingTotals, before: SpendingTotals?, data: FinanceData): List<CategoryChange> {
            val categories = data.profile.categories
            return now.byCategory
                .filter { it.value.isPositive }
                .entries
                .sortedByDescending { it.value }
                .take(TOP_CATEGORIES)
                .map { (id, amount) ->
                    val i = categories.indexOfFirst { it.id == id }
                    CategoryChange(
                        label = categories.getOrNull(i)?.name ?: "Uncategorised",
                        amount = amount,
                        previous = (before?.byCategory?.get(id) ?: Money.ZERO).atLeastZero(),
                        colorIndex = i,
                    )
                }
        }

        private fun Money.atLeastZero() = if (isNegative) Money.ZERO else this
    }
}
