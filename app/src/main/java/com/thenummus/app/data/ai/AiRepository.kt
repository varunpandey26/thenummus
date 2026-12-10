package com.thenummus.app.data.ai

import com.thenummus.app.data.FinanceRepository
import com.thenummus.app.data.FinanceState
import com.thenummus.app.data.json.FileNames
import com.thenummus.app.data.json.JsonFileStore
import com.thenummus.app.data.json.PeriodSummariesFile
import com.thenummus.app.data.json.PeriodSummaryJson
import com.thenummus.app.data.json.SecretsFile
import com.thenummus.app.data.json.SummaryFile
import com.thenummus.app.data.sync.SyncTransform
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.Clock
import java.time.LocalDate

/** A Gemini client bound to the user's key. Blocking calls: use off the main thread. */
class GeminiSession(private val api: GeminiApi, private val key: String, val model: String) {
    fun generateJson(prompt: String, schema: kotlinx.serialization.json.JsonObject, noThinking: Boolean = false): JsonAnswer =
        HttpGeminiApi.withFallback(model) { m -> api.generateJson(key, m, prompt, schema, noThinking) }
}

data class AiSettings(val hasKey: Boolean, val model: String?, val summaryEnabled: Boolean)

/** The Trends summary of a cycle or month. */
sealed interface PeriodSummary {
    /** [fromAi] false: the app's own line, e.g. nothing was spent. */
    data class Ready(val text: String, val madeOn: LocalDate, val fromAi: Boolean) : PeriodSummary
    data class Failed(val message: String, val retryable: Boolean) : PeriodSummary
}

/** What Home shows in the summary card. */
sealed interface DailySummary {
    /** [tracking]: written for tracking mode, so a mode switch asks for a new one. */
    data class Ready(val day: LocalDate, val text: String, val fromAi: Boolean, val tracking: Boolean = false) : DailySummary
    data class Failed(val day: LocalDate, val message: String, val retryable: Boolean) : DailySummary
}

/**
 * The optional Gemini feature: the user's key, their choices, and the cached daily summary.
 * Without a key, nothing here makes a network call.
 */
class AiRepository(
    private val store: JsonFileStore,
    private val cipher: SecretCipher,
    private val api: GeminiApi,
    private val finance: FinanceRepository,
    private val clock: Clock,
    private val io: CoroutineDispatcher,
) {
    private val mutex = Mutex()

    private val _settings = MutableStateFlow(AiSettings(hasKey = false, model = null, summaryEnabled = true))
    val settings: StateFlow<AiSettings> = _settings.asStateFlow()

    private val _summary = MutableStateFlow<DailySummary?>(null)
    val summary: StateFlow<DailySummary?> = _summary.asStateFlow()

    private val _written = MutableSharedFlow<Set<String>>(extraBufferCapacity = 16)
    /** secrets.json writes, for the sync layer. The summary cache stays on the phone. */
    val written: SharedFlow<Set<String>> = _written.asSharedFlow()

    private var loaded = false

    suspend fun load() = mutex.withLock { withContext(io) { loadLocked() } }

    private fun loadLocked() {
        if (loaded) return
        val s = store.read(FileNames.SECRETS, SecretsFile.serializer())
        _settings.value = AiSettings(s?.geminiKeyEncrypted != null, s?.geminiModel, s?.summaryEnabled ?: true)
        _summary.value = store.read(FileNames.SUMMARY, SummaryFile.serializer())?.takeIf { !it.fromAi || it.style == CoachContext.STYLE }?.let {
            DailySummary.Ready(LocalDate.parse(it.date), it.text, it.fromAi, it.tracking)
        }
        loaded = true
    }

    /**
     * Checks the key against Gemini, picks a model, and saves both. Throws [GeminiException]
     * with a message for the user if the key doesn't work or no suitable model is available.
     */
    suspend fun saveKey(rawKey: String) = mutex.withLock {
        withContext(io) {
            loadLocked()
            // Copying from a browser can bring spaces, line breaks or invisible characters along.
            val key = rawKey.filterNot { it.isWhitespace() || it in "​‌‍⁠﻿\"'" }
            if (key.isEmpty()) throw GeminiException("Paste your Gemini API key.", retryable = false)
            val model = ModelChooser.choose(api.listModels(key))
                ?: throw GeminiException("This key can't use a Gemini Flash model. Check it in Google AI Studio.", retryable = false)
            writeSecrets(cipher.encrypt(key), model, _settings.value.summaryEnabled)
            // A fresh key gets a fresh summary.
            store.delete(FileNames.SUMMARY)
            _summary.value = null
        }
    }

    suspend fun removeKey() = mutex.withLock {
        withContext(io) {
            loadLocked()
            writeSecrets(null, null, _settings.value.summaryEnabled)
            store.delete(FileNames.SUMMARY)
            _summary.value = null
        }
    }

    suspend fun setSummaryEnabled(enabled: Boolean) = mutex.withLock {
        withContext(io) {
            loadLocked()
            val current = store.read(FileNames.SECRETS, SecretsFile.serializer())
            writeSecrets(current?.geminiKeyEncrypted, current?.geminiModel, enabled)
        }
    }

    /**
     * Makes sure there's a summary of yesterday. Calls Gemini at most once per day: a success or
     * a non-retryable failure is kept until the next day; a retryable one is tried again later.
     */
    suspend fun ensureYesterday() = mutex.withLock {
        withContext(io) {
            loadLocked()
            val day = LocalDate.now(clock).minusDays(1)
            val data = (finance.state.value as? FinanceState.Ready)?.data ?: return@withContext
            val current = _summary.value
            if (current is DailySummary.Ready && current.day == day && current.tracking == data.isTracking) return@withContext
            if (current is DailySummary.Failed && current.day == day && !current.retryable) return@withContext
            val settings = _settings.value
            if (!settings.hasKey || !settings.summaryEnabled || settings.model == null) return@withContext

            val prompt = SummaryPrompt.build(data, day)
            val result = if (prompt == null) {
                DailySummary.Ready(day, SummaryPrompt.quietDay(day), fromAi = false, tracking = data.isTracking)
            } else {
                try {
                    val secrets = store.read(FileNames.SECRETS, SecretsFile.serializer())
                    val key = cipher.decrypt(secrets?.geminiKeyEncrypted ?: return@withContext)
                    DailySummary.Ready(day, HttpGeminiApi.withFallback(settings.model) { m -> api.generate(key, m, prompt) }, fromAi = true, tracking = data.isTracking)
                } catch (e: GeminiException) {
                    DailySummary.Failed(day, e.message ?: "Couldn't get the summary.", e.retryable)
                }
            }
            if (result is DailySummary.Ready) {
                store.write(FileNames.SUMMARY, SummaryFile.serializer(), SummaryFile(date = day.toString(), text = result.text, fromAi = result.fromAi, tracking = result.tracking, style = CoachContext.STYLE))
            }
            _summary.value = result
        }
    }

    private val periodMutex = Mutex()

    /**
     * The AI summary of a cycle or month for Trends. Returns a kept one when it is still good (the
     * current period: made today; a past one: its entries haven't changed), unless [force]. Otherwise
     * asks Gemini when [call] is true, or returns null. Without a key, returns null.
     */
    suspend fun periodSummary(input: PeriodSummaryInput, call: Boolean, force: Boolean = false): PeriodSummary? = periodMutex.withLock {
        withContext(io) {
            mutex.withLock { loadLocked() }
            val settings = _settings.value
            if (!settings.hasKey || settings.model == null) return@withContext null
            val data = (finance.state.value as? FinanceState.Ready)?.data ?: return@withContext null
            val today = LocalDate.now(clock)
            val p = input.period
            val fingerprint = PeriodSummaryPrompt.fingerprint(data, p)
            val cache = store.read(FileNames.PERIOD_SUMMARIES, PeriodSummariesFile.serializer()) ?: PeriodSummariesFile()
            val kept = cache.summaries.firstOrNull { it.start == p.start.toString() && it.end == p.end.toString() && it.tracking == data.isTracking }
            // Checked first, so a kept summary never describes spends that have since been deleted.
            val prompt = PeriodSummaryPrompt.build(data, input, today)
                ?: return@withContext PeriodSummary.Ready(PeriodSummaryPrompt.nothingSpent(data.isTracking), today, fromAi = false)
            val fresh = kept != null && kept.style == CoachContext.STYLE && if (input.isCurrent) kept.madeOn == today.toString() else kept.fingerprint == fingerprint
            if (fresh && !force) return@withContext PeriodSummary.Ready(kept!!.text, LocalDate.parse(kept.madeOn), fromAi = true)
            if (!call) return@withContext null
            try {
                val secrets = store.read(FileNames.SECRETS, SecretsFile.serializer())
                val key = cipher.decrypt(secrets?.geminiKeyEncrypted ?: return@withContext null)
                val text = HttpGeminiApi.withFallback(settings.model) { m -> api.generate(key, m, prompt) }
                val entry = PeriodSummaryJson(p.start.toString(), p.end.toString(), text, today.toString(), fingerprint, data.isTracking, CoachContext.STYLE)
                val others = cache.summaries.filterNot { it.start == entry.start && it.end == entry.end }
                // A couple of years of cycles is plenty to keep.
                store.write(
                    FileNames.PERIOD_SUMMARIES, PeriodSummariesFile.serializer(),
                    cache.copy(summaries = (others + entry).sortedByDescending { it.start }.take(KEEP_PERIOD_SUMMARIES)),
                )
                PeriodSummary.Ready(text, today, fromAi = true)
            } catch (e: GeminiException) {
                PeriodSummary.Failed(e.message ?: "Couldn't get the summary.", e.retryable)
            }
        }
    }

    /** Forgets the cached summaries (for Delete everything). The key stays. */
    suspend fun clearSummaries() = mutex.withLock {
        withContext(io) {
            store.delete(FileNames.SUMMARY)
            store.delete(FileNames.PERIOD_SUMMARIES)
            _summary.value = null
        }
    }

    /** Gemini with the user's key and model, for calls the user starts (such as an import). Null without a key. */
    suspend fun session(): GeminiSession? = mutex.withLock {
        withContext(io) {
            loadLocked()
            val s = store.read(FileNames.SECRETS, SecretsFile.serializer()) ?: return@withContext null
            val model = s.geminiModel ?: return@withContext null
            val key = s.geminiKeyEncrypted?.let(cipher::decrypt) ?: return@withContext null
            GeminiSession(api, key, model)
        }
    }

    /** Reads the files again after sync brought newer ones from Drive. */
    suspend fun reload() = mutex.withLock {
        withContext(io) {
            loaded = false
            loadLocked()
        }
    }

    /** secrets.json travels to Drive with the key in plain text, and is re-encrypted here on download. */
    val syncTransform: SyncTransform = object : SyncTransform {
        override fun toRemote(local: ByteArray): ByteArray {
            val f = json.decodeFromString(SecretsFile.serializer(), local.toString(Charsets.UTF_8))
            val remote = f.copy(geminiKey = f.geminiKeyEncrypted?.let(cipher::decrypt), geminiKeyEncrypted = null)
            return json.encodeToString(SecretsFile.serializer(), remote).toByteArray(Charsets.UTF_8)
        }

        override fun toLocal(remote: ByteArray): ByteArray {
            val f = json.decodeFromString(SecretsFile.serializer(), remote.toString(Charsets.UTF_8))
            val local = f.copy(geminiKeyEncrypted = f.geminiKey?.let(cipher::encrypt), geminiKey = null)
            return json.encodeToString(SecretsFile.serializer(), local).toByteArray(Charsets.UTF_8)
        }
    }

    private val json = JsonFileStore.DefaultJson

    private companion object {
        const val KEEP_PERIOD_SUMMARIES = 24
    }

    private fun writeSecrets(encryptedKey: String?, model: String?, summaryEnabled: Boolean) {
        store.write(
            FileNames.SECRETS,
            SecretsFile.serializer(),
            SecretsFile(updatedAt = clock.millis(), geminiKeyEncrypted = encryptedKey, geminiModel = model, summaryEnabled = summaryEnabled),
        )
        _settings.value = AiSettings(encryptedKey != null, model, summaryEnabled)
        _written.tryEmit(setOf(FileNames.SECRETS))
    }
}
