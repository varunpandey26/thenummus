package com.thenummus.app.data.importer

import com.thenummus.app.data.FinanceRepository
import com.thenummus.app.data.FinanceState
import com.thenummus.app.data.ai.AiRepository
import com.thenummus.app.data.ai.GeminiException
import com.thenummus.app.data.ai.GeminiSession
import com.thenummus.app.domain.model.ImportRecord
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.time.Clock
import java.time.LocalDate
import java.util.Locale

sealed interface ImportProgress {
    data object Reading : ImportProgress
    data class Converting(val rowsDone: Int, val rowsTotal: Int) : ImportProgress
    /** Gemini's per-minute limit was hit; trying again shortly. */
    data class Waiting(val seconds: Int) : ImportProgress
}

/**
 * Reads a spreadsheet, has Gemini turn its rows into entries batch by batch, and plans the import.
 * Nothing is saved until [save] is called with the reviewed plan.
 */
class SheetImporter(
    private val ai: AiRepository,
    private val finance: FinanceRepository,
    private val clock: Clock,
    private val io: CoroutineDispatcher,
    private val pause: suspend (millis: Long) -> Unit,
) {
    suspend fun read(fileName: String, open: () -> InputStream, onProgress: (ImportProgress) -> Unit): ImportPlan = withContext(io) {
        onProgress(ImportProgress.Reading)
        val session = ai.session() ?: throw GeminiException("Add your Gemini API key in Settings first.", retryable = false)
        val sheets = open().use { XlsxReader.read(it) }
        if (sheets.all { it.rows.isEmpty() }) throw SpreadsheetException("This file has no rows to import.")

        val data = readyData()
        val today = LocalDate.now(clock)
        val categories = data.profile.categories.filterNot { it.archived }.map { it.name }.toMutableList()
        val methods = data.profile.paymentMethods.filterNot { it.archived }.map { it.name to it.isCreditCard }.toMutableList()

        val batches = ImportPrompt.batches(sheets)
        val total = batches.sumOf { it.rowCount }
        var done = 0
        val items = mutableListOf<ReadItem>()
        for (batch in batches) {
            onProgress(ImportProgress.Converting(done, total))
            val read = convert(session, ImportPrompt.build(batch, KnownNames(categories.toList(), methods.toList()), today), onProgress)
            items += read
            // New names found so far are offered to later batches, so the same thing gets the same name.
            read.forEach { item ->
                if (item.category.isNotBlank() && categories.none { it.equals(item.category, ignoreCase = true) }) categories += item.category
                if (item.payment.isNotBlank() && methods.none { it.first.equals(item.payment, ignoreCase = true) }) {
                    methods += item.payment to item.paymentIsCard
                }
            }
            done += batch.rowCount
        }
        onProgress(ImportProgress.Converting(total, total))
        ImportPlanner.plan(fileName, sheets, items, readyData(), today)
    }

    /** One batch, retried after a pause when Gemini is busy or its per-minute limit is used up. */
    private suspend fun convert(session: GeminiSession, prompt: String, onProgress: (ImportProgress) -> Unit): List<ReadItem> {
        var attempt = 0
        while (true) {
            try {
                return ImportPrompt.parse(session.generateJson(prompt, ImportPrompt.schema))
            } catch (e: Exception) {
                val retryable = (e as? GeminiException)?.retryable ?: (e is IllegalStateException)
                if (!retryable || attempt >= RETRY_SECONDS.size) {
                    throw if (e is GeminiException && e.retryable) {
                        GeminiException(e.message.orEmpty().replace(" It will try again later.", " Try the import again in a few minutes."), retryable = true)
                    } else e
                }
                val seconds = RETRY_SECONDS[attempt++]
                onProgress(ImportProgress.Waiting(seconds))
                pause(seconds * 1000L)
            }
        }
    }

    suspend fun save(plan: ImportPlan): ImportRecord {
        val data = readyData()
        val id = finance.newId()
        val resolved = ImportPlanner.resolve(plan, data, id, finance::newId)
        val record = ImportRecord(id, LocalDate.now(clock), plan.fileName, resolved.entries.size)
        finance.applyImport(record, resolved.categories, resolved.methods, resolved.entries)
        return record
    }

    suspend fun undo(id: String) = finance.undoImport(id)

    private fun readyData() = (finance.state.value as? FinanceState.Ready)?.data ?: error("Data is not loaded")

    companion object {
        private val RETRY_SECONDS = listOf(20, 40, 60)

        /** "Money 2025.xlsx" stays as is; a picker's odd names fall back to something readable. */
        fun displayName(name: String?): String = name?.trim()?.takeIf { it.isNotEmpty() } ?: "Spreadsheet.xlsx"

        fun isXlsx(name: String) = name.lowercase(Locale.ROOT).endsWith(".xlsx")
    }
}
