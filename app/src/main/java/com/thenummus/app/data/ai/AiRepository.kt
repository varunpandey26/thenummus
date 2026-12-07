package com.thenummus.app.data.ai

import com.thenummus.app.data.FinanceRepository
import com.thenummus.app.data.FinanceState
import com.thenummus.app.data.json.FileNames
import com.thenummus.app.data.json.JsonFileStore
import com.thenummus.app.data.json.SecretsFile
import com.thenummus.app.data.json.SummaryFile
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

data class AiSettings(val hasKey: Boolean, val model: String?, val summaryEnabled: Boolean)

/** What Home shows in the summary card. */
sealed interface DailySummary {
    data class Ready(val day: LocalDate, val text: String, val fromAi: Boolean) : DailySummary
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
        _summary.value = store.read(FileNames.SUMMARY, SummaryFile.serializer())?.let {
            DailySummary.Ready(LocalDate.parse(it.date), it.text, it.fromAi)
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
            val key = rawKey.trim()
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
            val current = _summary.value
            if (current is DailySummary.Ready && current.day == day) return@withContext
            if (current is DailySummary.Failed && current.day == day && !current.retryable) return@withContext
            val settings = _settings.value
            if (!settings.hasKey || !settings.summaryEnabled || settings.model == null) return@withContext
            val data = (finance.state.value as? FinanceState.Ready)?.data ?: return@withContext

            val prompt = SummaryPrompt.build(data, day)
            val result = if (prompt == null) {
                DailySummary.Ready(day, SummaryPrompt.quietDay(day), fromAi = false)
            } else {
                try {
                    val secrets = store.read(FileNames.SECRETS, SecretsFile.serializer())
                    val key = cipher.decrypt(secrets?.geminiKeyEncrypted ?: return@withContext)
                    DailySummary.Ready(day, api.generate(key, settings.model, prompt), fromAi = true)
                } catch (e: GeminiException) {
                    DailySummary.Failed(day, e.message ?: "Couldn't get the summary.", e.retryable)
                }
            }
            if (result is DailySummary.Ready) {
                store.write(FileNames.SUMMARY, SummaryFile.serializer(), SummaryFile(date = day.toString(), text = result.text, fromAi = result.fromAi))
            }
            _summary.value = result
        }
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
