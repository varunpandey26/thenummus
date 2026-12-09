package com.thenummus.app.data.sync

import com.thenummus.app.data.FinanceRepository
import com.thenummus.app.data.FinanceState
import com.thenummus.app.data.ai.AiRepository
import com.thenummus.app.data.json.FileNames
import com.thenummus.app.data.json.JsonFileStore
import com.thenummus.app.data.json.SyncStateFile
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.Clock

/** Gets a Drive token without showing anything. Null when the user must approve again. */
fun interface TokenSource {
    suspend fun token(email: String): String?
}

data class SyncStatus(
    val email: String? = null,
    val lastSyncedAt: Long? = null,
    val pending: Int = 0,
    val running: Boolean = false,
    /** Set when the last sync failed; cleared by the next good one. */
    val error: String? = null,
    /** Drive access was withdrawn; the user must sign in again from Settings. */
    val needsSignIn: Boolean = false,
)

/**
 * Keeps the phone and Drive in step: every change is queued and uploaded, newer files are pulled
 * on launch, and a backup is restored at sign-in. Retries go through [scheduleRetry], which runs
 * a network-constrained background job.
 */
class SyncManager(
    private val store: JsonFileStore,
    private val engine: SyncEngine,
    private val finance: FinanceRepository,
    private val ai: AiRepository,
    private val tokens: TokenSource,
    private val clock: Clock,
    private val io: CoroutineDispatcher,
    /** Called with a fresh token after each good sync, e.g. to update the profile photo. Its failures are ignored. */
    private val onToken: (String) -> Unit = {},
    private val onSignedOut: () -> Unit = {},
    private val scheduleRetry: () -> Unit,
) {
    private val mutex = Mutex()
    private var state = SyncStateFile()
    private val _status = MutableStateFlow(SyncStatus())
    val status: StateFlow<SyncStatus> = _status.asStateFlow()

    /** Starts listening for local changes. Call once, from the application, before any data is written. */
    fun start(scope: CoroutineScope) {
        scope.launch { mutex.withLock { withContext(io) { readState() } } }
        // Collected directly and undispatched, so both subscriptions exist when start() returns and
        // no early change is missed. (merge() would subscribe later, from its own coroutines.)
        for (changes in listOf(finance.written, ai.written)) {
            scope.launch(start = CoroutineStart.UNDISPATCHED) {
                changes.collect { names ->
                    enqueue(names)
                    runCatching { sync(pull = false) }
                }
            }
        }
    }

    /**
     * Called right after the user signs in and grants Drive access. If this phone has no data yet
     * and Drive has a backup, the backup is restored; otherwise this phone's data is uploaded.
     * Returns true if a backup was restored.
     */
    suspend fun onSignedIn(email: String, token: String): Boolean = mutex.withLock {
        withContext(io) {
            readState()
            val restore = finance.state.value == FinanceState.NeedsSetup && engine.hasBackup(token)
            if (restore) {
                applyPulled(engine.pull(token))
            }
            state = state.copy(accountEmail = email, pending = (state.pending + engine.localSyncedFiles()).distinct())
            val done = engine.push(token, state.pending)
            state = state.copy(pending = state.pending - done, lastSyncedAt = clock.millis())
            saveState(error = null, needsSignIn = false)
            runCatching { onToken(token) }
            restore
        }
    }

    /** Pulls newer files (on launch) and uploads anything pending. Does nothing when signed out. */
    suspend fun sync(pull: Boolean = true) = mutex.withLock {
        withContext(io) {
            readState()
            val email = state.accountEmail ?: return@withContext
            if (!pull && state.pending.isEmpty()) return@withContext
            _status.value = _status.value.copy(running = true)
            try {
                val token = tokens.token(email)
                if (token == null) {
                    saveState(error = null, needsSignIn = true)
                    return@withContext
                }
                if (pull) applyPulled(engine.pull(token))
                val done = engine.push(token, state.pending)
                state = state.copy(pending = state.pending - done, lastSyncedAt = clock.millis())
                saveState(error = null, needsSignIn = false)
                // The full sync on launch also checks the profile photo.
                if (pull) runCatching { onToken(token) }
            } catch (e: Exception) {
                saveState(error = e.message ?: "Sync failed.", needsSignIn = (e as? DriveException)?.authExpired == true)
                scheduleRetry()
                throw e
            } finally {
                _status.value = _status.value.copy(running = false)
            }
        }
    }

    /**
     * Delete everything: the Drive backup first, then this phone's data. If Drive can't be reached
     * nothing is deleted, so the backup never outlives a "deleted" phone. The Gemini key and the
     * Google sign-in stay.
     */
    suspend fun deleteEverything() = mutex.withLock {
        withContext(io) {
            readState()
            state.accountEmail?.let { email ->
                val token = tokens.token(email) ?: throw DriveException("Sign in to Google again from Profile, then try again.", authExpired = true)
                engine.deleteBackup(token)
            }
            finance.deleteEverything()
            ai.clearSummaries()
            state = state.copy(pending = state.pending.filter { it == FileNames.SECRETS })
            saveState(error = null, needsSignIn = false)
        }
    }

    /** Stops syncing on this phone. Data stays here and on Drive. */
    suspend fun signOut() = mutex.withLock {
        withContext(io) {
            readState()
            state = SyncStateFile()
            saveState(error = null, needsSignIn = false)
            runCatching { onSignedOut() }
        }
    }

    private suspend fun enqueue(names: Set<String>) = mutex.withLock {
        withContext(io) {
            readState()
            if (state.accountEmail == null) return@withContext
            val synced = names.filter(FileNames::isSynced)
            if (synced.isEmpty()) return@withContext
            state = state.copy(pending = (state.pending + synced).distinct())
            saveState(_status.value.error, _status.value.needsSignIn)
        }
    }

    /** Reloads whatever sync replaced, so the screens show it. */
    private suspend fun applyPulled(names: Set<String>) {
        if (names.isEmpty()) return
        if (names.any { it != FileNames.SECRETS }) finance.load()
        if (FileNames.SECRETS in names) ai.reload()
    }

    private fun readState() {
        state = store.read(FileNames.SYNC_STATE, SyncStateFile.serializer()) ?: SyncStateFile()
        publish(_status.value.error, _status.value.needsSignIn)
    }

    private fun saveState(error: String?, needsSignIn: Boolean) {
        store.write(FileNames.SYNC_STATE, SyncStateFile.serializer(), state)
        publish(error, needsSignIn)
    }

    private fun publish(error: String?, needsSignIn: Boolean) {
        _status.value = _status.value.copy(
            email = state.accountEmail,
            lastSyncedAt = state.lastSyncedAt,
            pending = state.pending.size,
            error = error,
            needsSignIn = needsSignIn,
        )
    }
}
