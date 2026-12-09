package com.thenummus.app.data.importer

import com.thenummus.app.data.FinanceData
import com.thenummus.app.data.FinanceRepository
import com.thenummus.app.data.FinanceState
import com.thenummus.app.data.ai.AiRepository
import com.thenummus.app.data.ai.GeminiException
import com.thenummus.app.data.ai.GeminiSession
import com.thenummus.app.data.json.JsonFileStore
import com.thenummus.app.domain.model.ImportRecord
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.io.InputStream
import java.time.Clock
import java.time.LocalDate
import java.util.Locale

/** Where the background import stands. */
sealed interface ImportStatus {
    data object None : ImportStatus
    /** [waitingSeconds]: paused for Gemini's per-minute limit. */
    data class Working(val fileName: String, val partsDone: Int, val partsTotal: Int, val waitingSeconds: Int? = null) : ImportStatus
    /** Stopped before the end. What was read so far is kept, so it can carry on from there. */
    data class Failed(val fileName: String, val message: String, val partsDone: Int, val partsTotal: Int) : ImportStatus
    data class Ready(val fileName: String) : ImportStatus
}

/** One Gemini request of an import, and its answer once read. */
@Serializable
data class PartJob(val part: Part, val items: List<ReadItem>? = null)

/** An import in progress, kept on the phone only so it survives the app being closed. */
@Serializable
data class ImportJobFile(
    val fileName: String,
    val sheets: List<Sheet>,
    val parts: List<PartJob>,
    val failed: String? = null,
) {
    val done: Int get() = parts.count { it.items != null }
}

/**
 * Reads a spreadsheet, has Gemini turn it into entries (in the background, see ImportWorker), and
 * plans the import. Nothing is added to the user's data until [save] is called with the reviewed plan.
 */
class SheetImporter(
    private val ai: AiRepository,
    private val finance: FinanceRepository,
    private val store: JsonFileStore,
    private val clock: Clock,
    private val io: CoroutineDispatcher,
    private val pause: suspend (millis: Long) -> Unit,
) {
    private val mutex = Mutex()
    private val _status = MutableStateFlow<ImportStatus>(ImportStatus.None)
    val status: StateFlow<ImportStatus> = _status.asStateFlow()

    /** Picks up an import left from before, for example after the app was closed. */
    suspend fun refresh() = mutex.withLock {
        withContext(io) { _status.value = statusOf(readJob()) }
    }

    /**
     * Reads the file on the phone and sets up the requests. Throws with a message for the user if
     * there's no key or the file can't be read. The Gemini part is done by [run].
     */
    suspend fun start(fileName: String, open: () -> InputStream) = mutex.withLock {
        withContext(io) {
            ai.session() ?: throw GeminiException("Add your Gemini API key in Settings first.", retryable = false)
            val sheets = open().use { XlsxReader.read(it) }
            val parts = ImportPrompt.parts(sheets)
            if (parts.isEmpty()) throw SpreadsheetException("This file has no rows to import.")
            val job = ImportJobFile(fileName, sheets, parts.map { PartJob(it) })
            writeJob(job)
            _status.value = statusOf(job)
        }
    }

    /** Lets a stopped import carry on from where it got to. Call [run] (through ImportWorker) next. */
    suspend fun resume() = mutex.withLock {
        withContext(io) {
            val job = readJob() ?: return@withContext
            writeJob(job.copy(failed = null))
            _status.value = statusOf(job.copy(failed = null))
        }
    }

    /**
     * Sends each unread part to Gemini, saving each answer as it comes. An answer that was cut off
     * splits its part in two. Returns the final status.
     */
    suspend fun run(): ImportStatus = withContext(io) {
        var job = mutex.withLock { readJob() } ?: return@withContext ImportStatus.None.also { _status.value = it }
        if (job.failed != null) return@withContext statusOf(job).also { _status.value = it }
        val session = ai.session()
            ?: return@withContext fail(job, "Add your Gemini API key in Settings first.")
        val data = readyData() ?: return@withContext fail(job, "Open the app once, then try again.")
        val today = LocalDate.now(clock)

        while (true) {
            val index = job.parts.indexOfFirst { it.items == null }
            if (index < 0) break
            _status.value = statusOf(job)
            val part = job.parts[index].part
            val prompt = ImportPrompt.build(part, job.sheets, knownNames(data, job), today)
            val outcome = try {
                ask(session, prompt) { seconds -> _status.value = (statusOf(job) as ImportStatus.Working).copy(waitingSeconds = seconds) }
            } catch (e: GeminiException) {
                return@withContext fail(job, e.message ?: "Gemini had a problem.")
            }
            job = when (outcome) {
                is Answer.Items -> job.copy(parts = job.parts.toMutableList().also { it[index] = PartJob(part, outcome.items) })
                Answer.TooLong -> {
                    val halves = ImportPrompt.split(part)
                        ?: return@withContext fail(job, "Gemini couldn't read part of this sheet. Try again, or split the file into smaller ones.")
                    job.copy(parts = job.parts.toMutableList().also { it.removeAt(index); it.addAll(index, halves.map(::PartJob)) })
                }
            }
            mutex.withLock { writeJob(job) }
        }
        ImportStatus.Ready(job.fileName).also { _status.value = it }
    }

    private sealed interface Answer {
        data class Items(val items: List<ReadItem>) : Answer
        /** Cut off, or garbled twice: ask again in smaller pieces. */
        data object TooLong : Answer
    }

    /** One request, tried again after a pause when Gemini is busy or its per-minute limit is used up. */
    private suspend fun ask(session: GeminiSession, prompt: String, onWait: (Int) -> Unit): Answer {
        var attempt = 0
        var garbled = 0
        while (true) {
            try {
                val answer = session.generateJson(prompt, ImportPrompt.schema, noThinking = true)
                if (answer.cutOff) return Answer.TooLong
                val items = runCatching { ImportPrompt.parse(answer.text) }.getOrNull()
                if (items != null) return Answer.Items(items)
                // Not JSON: ask once more, then in smaller pieces.
                if (++garbled >= 2) return Answer.TooLong
            } catch (e: GeminiException) {
                if (!e.retryable || attempt >= RETRY_SECONDS.size) {
                    val google = e.detail?.let { " Google says: $it" }.orEmpty()
                    throw if (e.retryable) {
                        GeminiException("Gemini is still busy or at its limit. Tap Try again in a few minutes; what's read so far is kept.$google", retryable = true)
                    } else e
                }
                val seconds = maxOf(e.retryAfterSeconds ?: 0, RETRY_SECONDS[attempt++])
                onWait(seconds)
                pause(seconds * 1000L)
            }
        }
    }

    /** The app's names plus those Gemini made up in parts already read, so the same thing gets the same name. */
    private fun knownNames(data: FinanceData, job: ImportJobFile): KnownNames {
        val categories = data.profile.categories.filterNot { it.archived }.map { it.name }.toMutableList()
        val methods = data.profile.paymentMethods.filterNot { it.archived }.map { it.name to it.isCreditCard }.toMutableList()
        job.parts.flatMap { it.items.orEmpty() }.forEach { item ->
            if (item.category.isNotBlank() && categories.none { it.equals(item.category, ignoreCase = true) }) categories += item.category
            if (item.payment.isNotBlank() && methods.none { it.first.equals(item.payment, ignoreCase = true) }) methods += item.payment to item.paymentIsCard
        }
        return KnownNames(categories, methods)
    }

    private suspend fun fail(job: ImportJobFile, message: String): ImportStatus {
        val failed = job.copy(failed = message)
        mutex.withLock { writeJob(failed) }
        return statusOf(failed).also { _status.value = it }
    }

    /** The plan to review, once every part is read. */
    suspend fun plan(): ImportPlan? = mutex.withLock {
        withContext(io) {
            val job = readJob()?.takeIf { j -> j.parts.all { it.items != null } } ?: return@withContext null
            val data = readyData() ?: return@withContext null
            ImportPlanner.plan(job.fileName, job.sheets, job.parts.flatMap { it.items.orEmpty() }, data, LocalDate.now(clock))
        }
    }

    /** Forgets the import in progress. */
    suspend fun discard() = mutex.withLock {
        withContext(io) {
            store.delete(JOB_FILE)
            _status.value = ImportStatus.None
        }
    }

    suspend fun save(plan: ImportPlan): ImportRecord {
        val data = readyData() ?: error("Data is not loaded")
        val id = finance.newId()
        val resolved = ImportPlanner.resolve(plan, data, id, finance::newId)
        val record = ImportRecord(id, LocalDate.now(clock), plan.fileName, resolved.entries.size)
        finance.applyImport(record, resolved.categories, resolved.methods, resolved.entries)
        discard()
        return record
    }

    suspend fun undo(id: String) = finance.undoImport(id)

    private fun readyData() = (finance.state.value as? FinanceState.Ready)?.data

    private fun readJob(): ImportJobFile? = runCatching { store.read(JOB_FILE, ImportJobFile.serializer()) }.getOrNull()

    private fun writeJob(job: ImportJobFile) = store.write(JOB_FILE, ImportJobFile.serializer(), job)

    private fun statusOf(job: ImportJobFile?): ImportStatus = when {
        job == null -> ImportStatus.None
        job.failed != null -> ImportStatus.Failed(job.fileName, job.failed, job.done, job.parts.size)
        job.parts.all { it.items != null } -> ImportStatus.Ready(job.fileName)
        else -> ImportStatus.Working(job.fileName, job.done, job.parts.size)
    }

    companion object {
        /** On the phone only (not backed up). Deleted once the import is saved or discarded. */
        const val JOB_FILE = "import-job.json"

        /** In the background there's time to wait out the per-minute limit: about 8 minutes in all. */
        private val RETRY_SECONDS = listOf(30, 45, 60, 90, 120, 120)

        /** "Money 2025.xlsx" stays as is; a picker's odd names fall back to something readable. */
        fun displayName(name: String?): String = name?.trim()?.takeIf { it.isNotEmpty() } ?: "Spreadsheet.xlsx"

        fun isXlsx(name: String) = name.lowercase(Locale.ROOT).endsWith(".xlsx")
    }
}
