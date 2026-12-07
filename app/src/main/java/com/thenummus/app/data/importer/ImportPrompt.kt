package com.thenummus.app.data.importer

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.time.LocalDate

/** What Gemini decided a row (or part of a row) is. */
enum class RowKind { EXPENSE, INCOME, REFUND, CARD_BILL, SALARY, NOT_ENTRY }

/** One money movement Gemini found, still in the sheet's own words. */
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

/** Part of one tab sent in a request: a few header rows for context, then the rows to convert. */
data class Section(val tab: Int, val tabName: String, val context: List<SheetRow>, val rows: List<SheetRow>)

/** The rows sent to Gemini in one request. */
data class Batch(val sections: List<Section>) {
    val rowCount: Int get() = sections.sumOf { it.rows.size }
}

/** The names already in the app (and those this import has made up so far), for Gemini to reuse. */
data class KnownNames(
    val categories: List<String>,
    val methods: List<Pair<String, Boolean>>,
)

/**
 * Turns spreadsheet rows into a Gemini request and its answer back into [ReadItem]s. Gemini only
 * interprets; amounts are checked against the sheet afterwards (see ImportPlanner).
 */
object ImportPrompt {
    const val ROWS_PER_CALL = 60
    private const val CONTEXT_ROWS = 3
    private const val MAX_CELL = 80

    fun batches(sheets: List<Sheet>): List<Batch> {
        val batches = mutableListOf<Batch>()
        var current = mutableListOf<Section>()
        var count = 0
        sheets.forEachIndexed { tab, sheet ->
            sheet.rows.chunked(ROWS_PER_CALL).forEachIndexed { i, chunk ->
                if (count + chunk.size > ROWS_PER_CALL && current.isNotEmpty()) {
                    batches += Batch(current)
                    current = mutableListOf()
                    count = 0
                }
                val context = if (i == 0) emptyList() else sheet.rows.take(CONTEXT_ROWS)
                current += Section(tab, sheet.name, context, chunk)
                count += chunk.size
            }
        }
        if (current.isNotEmpty()) batches += Batch(current)
        return batches
    }

    fun build(batch: Batch, known: KnownNames, today: LocalDate): String = buildString {
        appendLine("You convert rows from a personal finance spreadsheet into entries for a money app. Today is $today.")
        appendLine()
        appendLine("Return one item per money movement:")
        appendLine("- kind: EXPENSE (money spent), INCOME (money received that isn't salary), REFUND (refund or cashback), CARD_BILL (paying a credit card bill), SALARY (salary credited), NOT_ENTRY (headers, totals, subtotals, balances, notes, anything that isn't a single money movement).")
        appendLine("- Every row listed under \"Rows to convert\" must get at least one item, using its tab and row number. A row holding several amounts in different category columns gives one item per amount.")
        appendLine("- amount: a positive number, exactly as it appears in that row, without currency signs.")
        appendLine("- date: yyyy-MM-dd. If the row has no full date, work it out from the tab name, the header or nearby rows. Use \"\" if it can't be known.")
        appendLine("- sheetCategory: the category as written in the sheet, or \"\". category: if it means the same as one of the app's categories, that name exactly; otherwise a short new name in title case (1–3 words). Use \"\" for INCOME and CARD_BILL.")
        appendLine("- sheetPayment: how it was paid as written in the sheet, or \"\". payment: one of the app's payment methods exactly if it means the same; otherwise a short new name; \"\" if the sheet doesn't say. paymentIsCard: true only if it was paid by credit card.")
        appendLine("- note: what it was for (item, merchant or description), at most 60 characters, or \"\".")
        appendLine()
        appendLine("App categories: " + known.categories.joinToString(", ").ifEmpty { "(none)" })
        appendLine("App payment methods: " + known.methods.joinToString(", ") { it.first }.ifEmpty { "(none)" })
        known.methods.filter { it.second }.takeIf { it.isNotEmpty() }?.let { cards ->
            appendLine("Of those, these are credit cards: " + cards.joinToString(", ") { it.first })
        }
        for (section in batch.sections) {
            appendLine()
            appendLine("Tab ${section.tab}: \"${section.tabName}\"")
            if (section.context.isNotEmpty()) {
                appendLine("Header rows (context only, don't convert):")
                section.context.forEach { appendLine(line(it)) }
            }
            appendLine("Rows to convert:")
            section.rows.forEach { appendLine(line(it)) }
        }
    }

    private fun line(row: SheetRow) =
        "${row.number}: " + row.cells.joinToString(" | ") { cell ->
            cell.replace('\n', ' ').replace("|", "/").let { if (it.length > MAX_CELL) it.take(MAX_CELL) + "…" else it }
        }

    val schema: JsonObject = buildJsonObject {
        put("type", "OBJECT")
        putJsonObject("properties") {
            putJsonObject("items") {
                put("type", "ARRAY")
                putJsonObject("items") {
                    put("type", "OBJECT")
                    putJsonObject("properties") {
                        putJsonObject("tab") { put("type", "INTEGER") }
                        putJsonObject("row") { put("type", "INTEGER") }
                        putJsonObject("kind") {
                            put("type", "STRING")
                            putJsonArray("enum") { RowKind.entries.forEach { add(JsonPrimitive(it.name)) } }
                        }
                        putJsonObject("date") { put("type", "STRING") }
                        putJsonObject("amount") { put("type", "NUMBER") }
                        putJsonObject("sheetCategory") { put("type", "STRING") }
                        putJsonObject("category") { put("type", "STRING") }
                        putJsonObject("sheetPayment") { put("type", "STRING") }
                        putJsonObject("payment") { put("type", "STRING") }
                        putJsonObject("paymentIsCard") { put("type", "BOOLEAN") }
                        putJsonObject("note") { put("type", "STRING") }
                    }
                    putJsonArray("required") { listOf("tab", "row", "kind").forEach { add(JsonPrimitive(it)) } }
                }
            }
        }
        putJsonArray("required") { add(JsonPrimitive("items")) }
    }

    private val json = Json { ignoreUnknownKeys = true }

    private val LABEL = Regex("""\s*\((?:credit card|card|new|existing)\)\s*$""", RegexOption.IGNORE_CASE)

    /** Drops labels Gemini sometimes copies into a name, e.g. "Credit card (credit card)" → "Credit card". */
    internal fun cleanName(name: String): String = name.replace(LABEL, "").trim()

    /** Reads Gemini's answer. Items that don't make sense are dropped; their rows then show as unread. */
    fun parse(text: String): List<ReadItem> {
        val root = try {
            json.parseToJsonElement(text.trim().removePrefix("```json").removePrefix("```").removeSuffix("```"))
        } catch (e: Exception) {
            throw IllegalStateException("Gemini's answer wasn't in the expected format. Try again.")
        }
        val items = (root as? JsonObject)?.get("items") as? JsonArray ?: (root as? JsonArray) ?: return emptyList()
        return items.mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            fun s(key: String) = o[key]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val kind = runCatching { RowKind.valueOf(s("kind")) }.getOrNull() ?: return@mapNotNull null
            ReadItem(
                tab = o["tab"]?.jsonPrimitive?.intOrNull ?: return@mapNotNull null,
                row = o["row"]?.jsonPrimitive?.intOrNull ?: return@mapNotNull null,
                kind = kind,
                date = s("date"),
                amount = o["amount"]?.jsonPrimitive?.doubleOrNull,
                sheetCategory = s("sheetCategory"),
                category = cleanName(s("category")),
                sheetPayment = s("sheetPayment"),
                payment = cleanName(s("payment")),
                paymentIsCard = o["paymentIsCard"]?.jsonPrimitive?.booleanOrNull ?: false,
                note = s("note").take(60),
            )
        }
    }
}
