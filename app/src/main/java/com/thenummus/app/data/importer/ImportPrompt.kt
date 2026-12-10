package com.thenummus.app.data.importer

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.time.LocalDate
import kotlin.math.ceil
import kotlin.math.min

/** What Gemini decided a row (or part of a row) is. [code] is the letter used in Gemini's answer. */
enum class RowKind(val code: String) {
    EXPENSE("E"), INCOME("I"), REFUND("R"), CARD_BILL("B"), SALARY("S"), NOT_ENTRY("N");

    companion object {
        fun of(text: String): RowKind? = entries.firstOrNull { it.code.equals(text, ignoreCase = true) || it.name.equals(text, ignoreCase = true) }
    }
}

/** One money movement Gemini found, still in the sheet's own words. */
@Serializable
data class ReadItem(
    val tab: Int,
    val row: Int,
    val kind: RowKind,
    val date: String = "",
    val amount: Double? = null,
    /** The category as written in the sheet, or "" when the sheet has none. */
    val sheetCategory: String = "",
    /** An existing category's exact name, or a short new one. */
    val category: String = "",
    val sheetPayment: String = "",
    val payment: String = "",
    val paymentIsCard: Boolean = false,
    val note: String = "",
)

/** Rows [from] until [to] of one tab, counted in the tab's list of rows (not Excel row numbers). */
@Serializable
data class Slice(val tab: Int, val from: Int, val to: Int) {
    val size: Int get() = to - from
}

/** What one Gemini request covers: a whole file, a tab, a few small tabs, or part of a big tab. */
@Serializable
data class Part(val slices: List<Slice>) {
    val rowCount: Int get() = slices.sumOf { it.size }
}

/** The names already in the app (and those this import has made up so far), for Gemini to reuse. */
data class KnownNames(
    val categories: List<String>,
    val methods: List<Pair<String, Boolean>>,
)

/**
 * Turns spreadsheet rows into Gemini requests and the answers back into [ReadItem]s. To keep within
 * the free tier, a small file goes in one request, a bigger one a tab per request, and only a very
 * big tab is split. Gemini answers in compact, minified JSON. Gemini only interprets; amounts are
 * checked against the sheet afterwards (see ImportPlanner).
 */
object ImportPrompt {
    /** Most rows in one request. Keeps the answer well inside what Gemini can write back at once. */
    const val ROWS_PER_REQUEST = 400
    /** A part this small that still comes back cut off isn't split any further. */
    private const val MIN_SPLIT_ROWS = 10
    private const val CONTEXT_ROWS = 3
    private const val MAX_CELL = 80
    private const val FIELDS = 11

    fun parts(sheets: List<Sheet>): List<Part> {
        val tabs = sheets.withIndex().filter { it.value.rows.isNotEmpty() }
        if (tabs.sumOf { it.value.rows.size } <= ROWS_PER_REQUEST) {
            return if (tabs.isEmpty()) emptyList() else listOf(Part(tabs.map { Slice(it.index, 0, it.value.rows.size) }))
        }
        val parts = mutableListOf<Part>()
        var shared = mutableListOf<Slice>()
        fun flush() {
            if (shared.isNotEmpty()) parts += Part(shared)
            shared = mutableListOf()
        }
        for ((tab, sheet) in tabs) {
            val n = sheet.rows.size
            if (n > ROWS_PER_REQUEST) {
                // A big tab goes on its own, in equal pieces.
                flush()
                val pieces = ceil(n / ROWS_PER_REQUEST.toDouble()).toInt()
                val size = ceil(n / pieces.toDouble()).toInt()
                for (from in 0 until n step size) parts += Part(listOf(Slice(tab, from, min(n, from + size))))
            } else {
                // Each tab is sent once; small neighbouring tabs share a request to save the daily quota.
                if (shared.sumOf { it.size } + n > ROWS_PER_REQUEST) flush()
                shared += Slice(tab, 0, n)
            }
        }
        flush()
        return parts
    }

    /** Two halves of [part], for when Gemini's answer to it was cut off. Null when it's too small to split. */
    fun split(part: Part): List<Part>? {
        val total = part.rowCount
        if (total < MIN_SPLIT_ROWS * 2) return null
        val half = total / 2
        val first = mutableListOf<Slice>()
        val second = mutableListOf<Slice>()
        var count = 0
        for (s in part.slices) {
            when {
                count >= half -> second += s
                count + s.size <= half -> first += s
                else -> {
                    val cut = s.from + (half - count)
                    first += Slice(s.tab, s.from, cut)
                    second += Slice(s.tab, cut, s.to)
                }
            }
            count += s.size
        }
        return listOf(Part(first), Part(second))
    }

    fun build(part: Part, sheets: List<Sheet>, known: KnownNames, today: LocalDate): String = buildString {
        appendLine("You turn rows from a personal finance spreadsheet into entries for a money app. Today is $today.")
        appendLine()
        appendLine("Answer with minified JSON only, no spaces or line breaks, in this shape: {\"e\":[[...],[...]]}")
        appendLine("Each inner array is one money movement: 11 strings in this order:")
        appendLine("[tab,row,kind,date,amount,sheetCategory,category,sheetPayment,payment,card,note]")
        appendLine("- tab, row: the tab number and row number shown below.")
        appendLine("- kind: E expense, I income that isn't salary, R refund or cashback, B paying a credit card bill, S salary credited.")
        appendLine("- date: yyyy-MM-dd. If the row has no full date, work it out from the tab name, the headers or nearby rows. \"\" if it can't be known.")
        appendLine("- amount: a positive number exactly as written in that row, without currency signs or thousands separators, using a point for decimals (1.234,56 becomes 1234.56).")
        appendLine("- sheetCategory: the category as written in the sheet, or \"\". category: the app category below that means the same, written exactly; otherwise a short new name in title case (1-3 words). \"\" for I, B and S.")
        appendLine("- sheetPayment: how it was paid as written in the sheet, or \"\". payment: the app payment method below that means the same, written exactly; otherwise a short new name; \"\" if the sheet doesn't say.")
        appendLine("- card: \"1\" if it was paid by credit card, otherwise \"\".")
        appendLine("- note: what it was for (item, merchant or description), at most 40 characters, or \"\".")
        appendLine("Leave out headers, totals, subtotals, balances, notes and anything else that isn't a single money movement: they get no item. A row with several amounts in different category columns gives one item per amount.")
        appendLine()
        appendLine("Example answer: {\"e\":[[\"0\",\"5\",\"E\",\"2025-03-14\",\"450\",\"Food\",\"Online food orders\",\"GPay\",\"UPI\",\"\",\"Swiggy\"],[\"0\",\"9\",\"S\",\"2025-03-31\",\"50000\",\"\",\"\",\"\",\"\",\"\",\"Salary\"]]}")
        appendLine()
        appendLine("App categories: " + known.categories.joinToString(", ").ifEmpty { "(none)" })
        appendLine("App payment methods: " + known.methods.joinToString(", ") { it.first }.ifEmpty { "(none)" })
        known.methods.filter { it.second }.takeIf { it.isNotEmpty() }?.let { cards ->
            appendLine("Of those, these are credit cards: " + cards.joinToString(", ") { it.first })
        }
        for (slice in part.slices) {
            val rows = sheets[slice.tab].rows
            appendLine()
            appendLine("Tab ${slice.tab}: \"${sheets[slice.tab].name}\"")
            if (slice.from > 0) {
                appendLine("Header rows (context only, don't convert):")
                rows.take(min(CONTEXT_ROWS, slice.from)).forEach { appendLine(line(it)) }
            }
            appendLine("Rows:")
            rows.subList(slice.from, slice.to).forEach { appendLine(line(it)) }
        }
    }

    private fun line(row: SheetRow) =
        "${row.number}: " + row.cells.joinToString(" | ") { cell ->
            cell.replace('\n', ' ').replace("|", "/").let { if (it.length > MAX_CELL) it.take(MAX_CELL) + "…" else it }
        }

    /** {"e": [[string, ...], ...]}: short to write, so Gemini's answer uses few tokens. */
    val schema: JsonObject = buildJsonObject {
        put("type", "OBJECT")
        putJsonObject("properties") {
            putJsonObject("e") {
                put("type", "ARRAY")
                putJsonObject("items") {
                    put("type", "ARRAY")
                    putJsonObject("items") { put("type", "STRING") }
                }
            }
        }
        putJsonArray("required") { add(JsonPrimitive("e")) }
    }

    private val json = Json { ignoreUnknownKeys = true }

    private val LABEL = Regex("""\s*\((?:credit card|card|new|existing)\)\s*$""", RegexOption.IGNORE_CASE)

    /** Drops labels Gemini sometimes copies into a name, e.g. "Credit card (credit card)" → "Credit card". */
    internal fun cleanName(name: String): String = name.replace(LABEL, "").trim()

    /**
     * Reads Gemini's answer. Throws [IllegalStateException] when it isn't JSON at all (for example,
     * cut off). Items that don't make sense are dropped; their rows then show as skipped.
     */
    fun parse(text: String): List<ReadItem> {
        val root = try {
            json.parseToJsonElement(text.trim().removePrefix("```json").removePrefix("```").removeSuffix("```"))
        } catch (e: Exception) {
            throw IllegalStateException("Gemini's answer wasn't in the expected format. Try again.")
        }
        val items = (root as? JsonObject)?.get("e") as? JsonArray ?: (root as? JsonArray) ?: return emptyList()
        return items.mapNotNull { el ->
            val values = (el as? JsonArray)?.map { (it as? JsonPrimitive)?.contentOrNull?.trim().orEmpty() } ?: return@mapNotNull null
            val f = values + List((FIELDS - values.size).coerceAtLeast(0)) { "" }
            ReadItem(
                tab = f[0].toIntOrNull() ?: return@mapNotNull null,
                row = f[1].toIntOrNull() ?: return@mapNotNull null,
                kind = RowKind.of(f[2]) ?: return@mapNotNull null,
                date = f[3],
                amount = f[4].filter { it.isDigit() || it == '.' }.toDoubleOrNull(),
                sheetCategory = f[5],
                category = cleanName(f[6]),
                sheetPayment = f[7],
                payment = cleanName(f[8]),
                paymentIsCard = f[9] == "1" || f[9].equals("true", ignoreCase = true),
                note = f[10].take(60),
            )
        }
    }
}
