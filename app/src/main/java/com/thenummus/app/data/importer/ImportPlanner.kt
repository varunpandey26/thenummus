package com.thenummus.app.data.importer

import com.thenummus.app.data.FinanceData
import com.thenummus.app.domain.model.Category
import com.thenummus.app.domain.model.Entry
import com.thenummus.app.domain.model.EntryType
import com.thenummus.app.domain.model.Money
import com.thenummus.app.domain.model.PaymentMethod
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.util.Locale

enum class SkipReason(val label: String) {
    SALARY("Salary rows"),
    /** Also every row Gemini left out of its answer: it is asked to leave out anything that isn't an entry. */
    NOT_ENTRY("Headers, totals and other rows that aren't entries"),
    NO_DATE("No date found"),
    FUTURE("Dated in the future"),
    NO_AMOUNT("Amount not found in the row"),
    CLOSED_CYCLE("In a cycle already closed in the app"),
}

data class SkippedRow(val tabName: String, val row: Int, val reason: SkipReason, val text: String)

/** Where a category or payment method name from the sheet goes. */
sealed interface Target {
    data class Existing(val id: String) : Target
    data class New(val name: String, val isCard: Boolean = false) : Target
    /** Left without a category or payment method. */
    data object None : Target
}

/**
 * One name from the sheet and where it goes. [sheetLabel] is "" when the sheet had no name and
 * Gemini guessed from the note; [suggested] is Gemini's pick.
 */
data class Mapping(val key: String, val sheetLabel: String, val suggested: String, val count: Int, val target: Target)

data class PlannedEntry(
    val type: EntryType,
    val amount: Money,
    val date: LocalDate,
    val categoryKey: String?,
    val methodKey: String?,
    val note: String,
)

/** Everything the review screen shows, before anything is saved. */
data class ImportPlan(
    val fileName: String,
    val entries: List<PlannedEntry>,
    val categories: List<Mapping>,
    val methods: List<Mapping>,
    val skipped: List<SkippedRow>,
    /** Rows that match an entry already in the app (same date, amount and type). */
    val duplicates: Int,
    /** Entries in the current cycle; the rest go to earlier months. */
    val currentCount: Int,
) {
    val earlierCount: Int get() = entries.size - currentCount
    val newCategoryCount: Int get() = categories.map { it.target }.filterIsInstance<Target.New>().distinctBy { it.name.lowercase() }.size
    val newMethodCount: Int get() = methods.map { it.target }.filterIsInstance<Target.New>().distinctBy { it.name.lowercase() }.size
}

/** What gets saved: new names and entries with ids, ready for the repository. */
data class ResolvedImport(
    val categories: List<Category>,
    val methods: List<PaymentMethod>,
    val entries: List<Entry>,
)

/**
 * Checks Gemini's reading against the sheet and the app's rules, and builds the [ImportPlan].
 * Pure: no files, no network.
 */
object ImportPlanner {

    fun plan(fileName: String, sheets: List<Sheet>, items: List<ReadItem>, data: FinanceData, today: LocalDate): ImportPlan {
        val rows = HashMap<Pair<Int, Int>, SheetRow>()
        sheets.forEachIndexed { tab, sheet -> sheet.rows.forEach { rows[tab to it.number] = it } }
        val current = data.currentCycle
        // Entries from here up to the current cycle belong to cycles the app has already closed.
        val appStart = (data.cycleResults.map { it.start } + current.start).min()

        val skipped = mutableListOf<SkippedRow>()
        val planned = mutableListOf<Pair<PlannedEntry, ReadItem>>()
        val seen = HashSet<Pair<Int, Int>>()

        for (item in items) {
            val row = rows[item.tab to item.row] ?: continue
            seen += item.tab to item.row
            fun skip(reason: SkipReason) {
                skipped += SkippedRow(sheets[item.tab].name, item.row, reason, row.cells.filter { it.isNotBlank() }.joinToString(" · "))
            }
            val type = when (item.kind) {
                RowKind.SALARY -> { skip(SkipReason.SALARY); continue }
                RowKind.NOT_ENTRY -> { skip(SkipReason.NOT_ENTRY); continue }
                RowKind.EXPENSE -> EntryType.EXPENSE
                RowKind.INCOME -> EntryType.INCOME
                RowKind.REFUND -> EntryType.REFUND
                RowKind.CARD_BILL -> EntryType.CARD_BILL_PAYMENT
            }
            val date = runCatching { LocalDate.parse(item.date) }.getOrNull()
            if (date == null) { skip(SkipReason.NO_DATE); continue }
            if (date.isAfter(today)) { skip(SkipReason.FUTURE); continue }
            val amount = item.amount?.let(::toMoney)?.takeIf { it.isPositive && amountInRow(it, row) }
            if (amount == null) { skip(SkipReason.NO_AMOUNT); continue }
            // Tracking mode closes nothing, so every past month is open.
            if (!data.isTracking && !date.isBefore(appStart) && date.isBefore(current.start)) { skip(SkipReason.CLOSED_CYCLE); continue }

            val hasCategory = type == EntryType.EXPENSE || type == EntryType.REFUND
            planned += PlannedEntry(
                type = type,
                amount = amount,
                date = date,
                categoryKey = if (hasCategory) key(item.sheetCategory, item.category) else null,
                methodKey = key(item.sheetPayment, item.payment),
                note = item.note,
            ) to item
        }

        sheets.forEachIndexed { tab, sheet ->
            sheet.rows.filter { (tab to it.number) !in seen }.forEach {
                skipped += SkippedRow(sheet.name, it.number, SkipReason.NOT_ENTRY, it.cells.filter { c -> c.isNotBlank() }.joinToString(" · "))
            }
        }

        // Same date, amount and type as an entry already in the app: count each existing one once.
        val existing = HashMap<Triple<LocalDate, Long, EntryType>, Int>()
        data.entries.forEach { e -> existing.merge(Triple(e.date, e.amount.paise, e.type), 1, Int::plus) }
        var duplicates = 0
        val kept = planned.filter { (p, _) ->
            val k = Triple(p.date, p.amount.paise, p.type)
            val n = existing[k] ?: 0
            if (n > 0) { existing[k] = n - 1; duplicates++; false } else true
        }

        val categories = mappings(kept.mapNotNull { (p, i) -> p.categoryKey?.let { Triple(it, i.sheetCategory, i.category) } }) { suggested, _ ->
            data.profile.categories.firstOrNull { !it.archived && it.name.equals(suggested, ignoreCase = true) }?.let { Target.Existing(it.id) }
                ?: if (suggested.isBlank()) Target.None else Target.New(titleCase(suggested))
        }
        val cardNames = kept.filter { it.second.paymentIsCard }.mapNotNull { it.first.methodKey }.toSet()
        val methods = mappings(kept.mapNotNull { (p, i) -> p.methodKey?.let { Triple(it, i.sheetPayment, i.payment) } }) { suggested, key ->
            data.profile.paymentMethods.firstOrNull { !it.archived && it.name.equals(suggested, ignoreCase = true) }?.let { Target.Existing(it.id) }
                ?: if (suggested.isBlank()) Target.None else Target.New(titleCase(suggested), isCard = key in cardNames)
        }

        return ImportPlan(
            fileName = fileName,
            entries = kept.map { it.first },
            categories = categories,
            methods = methods,
            skipped = skipped.sortedWith(compareBy({ it.reason.ordinal }, { it.tabName }, { it.row })),
            duplicates = duplicates,
            currentCount = kept.count { !it.first.date.isBefore(current.start) },
        )
    }

    /** "s:" keys group by the sheet's own name; "g:" keys group Gemini's guesses for rows with none. */
    private fun key(sheetName: String, suggested: String): String? = when {
        sheetName.isNotBlank() -> "s:" + sheetName.trim().lowercase(Locale.ROOT)
        suggested.isNotBlank() -> "g:" + suggested.trim().lowercase(Locale.ROOT)
        else -> null
    }

    private fun mappings(uses: List<Triple<String, String, String>>, target: (suggested: String, key: String) -> Target): List<Mapping> =
        uses.groupBy { it.first }.map { (key, group) ->
            val suggested = group.groupingBy { it.third }.eachCount().maxByOrNull { it.value }?.key.orEmpty()
                .ifBlank { group.first().second }
            Mapping(
                key = key,
                sheetLabel = if (key.startsWith("s:")) group.first().second.trim() else "",
                suggested = suggested,
                count = group.size,
                target = target(suggested, key),
            )
        }.sortedByDescending { it.count }

    private fun titleCase(name: String) = name.trim().replaceFirstChar { it.titlecase(Locale.ENGLISH) }

    internal fun toMoney(amount: Double): Money? {
        if (amount.isNaN() || amount.isInfinite()) return null
        return Money(BigDecimal(amount).abs().setScale(2, RoundingMode.HALF_UP).movePointRight(2).toLong())
    }

    private val NUMBER = Regex("""\d[\d,]*(?:\.\d+)?|\.\d+""")

    /** True when [amount] is one of the numbers written in the row, so Gemini can't invent figures. */
    internal fun amountInRow(amount: Money, row: SheetRow): Boolean = row.cells.any { cell ->
        NUMBER.findAll(cell).any { m ->
            m.value.replace(",", "").toBigDecimalOrNull()
                ?.setScale(2, RoundingMode.HALF_UP)?.movePointRight(2)?.toLong() == amount.paise
        }
    }

    /**
     * Turns the reviewed plan into new categories, payment methods and entries. Mappings left as
     * [Target.New] with the same name share one new item; a new name that matches an existing one
     * uses the existing one.
     */
    fun resolve(plan: ImportPlan, data: FinanceData, importId: String, newId: () -> String): ResolvedImport {
        val newCategories = linkedMapOf<String, Category>()
        val categoryIds = plan.categories.associate { m ->
            m.key to when (val t = m.target) {
                is Target.Existing -> t.id
                Target.None -> null
                is Target.New -> {
                    val name = t.name.trim()
                    data.profile.categories.firstOrNull { !it.archived && it.name.equals(name, ignoreCase = true) }?.id
                        ?: newCategories.getOrPut(name.lowercase(Locale.ROOT)) { Category(newId(), name) }.id
                }
            }
        }
        val newMethods = linkedMapOf<String, PaymentMethod>()
        val methodIds = plan.methods.associate { m ->
            m.key to when (val t = m.target) {
                is Target.Existing -> t.id
                Target.None -> null
                is Target.New -> {
                    val name = t.name.trim()
                    data.profile.paymentMethods.firstOrNull { !it.archived && it.name.equals(name, ignoreCase = true) }?.id
                        ?: newMethods.getOrPut(name.lowercase(Locale.ROOT)) { PaymentMethod(newId(), name, t.isCard) }.id
                }
            }
        }
        val entries = plan.entries.map { p ->
            Entry(
                id = newId(),
                type = p.type,
                amount = p.amount,
                date = p.date,
                categoryId = p.categoryKey?.let { categoryIds[it] },
                paymentMethodId = p.methodKey?.let { methodIds[it] },
                note = p.note.trim(),
                importId = importId,
            )
        }
        return ResolvedImport(newCategories.values.toList(), newMethods.values.toList(), entries)
    }
}
