package com.thenummus.app.data.sync

import com.thenummus.app.data.FinanceRepository
import com.thenummus.app.data.FinanceState
import com.thenummus.app.data.ai.AiRepository
import com.thenummus.app.data.ai.GeminiApi
import com.thenummus.app.data.ai.GeminiModel
import com.thenummus.app.data.ai.SecretCipher
import com.thenummus.app.data.json.FileNames
import com.thenummus.app.data.json.JsonFileStore
import com.thenummus.app.domain.model.EntryType
import com.thenummus.app.domain.model.Money
import com.thenummus.app.ui.account.backupLine
import com.thenummus.app.ui.format.agoText
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneOffset

@OptIn(ExperimentalCoroutinesApi::class)
class SyncManagerTest {

    @get:Rule val tmp = TemporaryFolder()

    private val clock = Clock.fixed(LocalDate.of(2026, 12, 7).atStartOfDay(ZoneOffset.UTC).toInstant(), ZoneOffset.UTC)
    private val drive = FakeDrive()
    private var ids = 0
    private var token: String? = "t"
    private var retries = 0

    private val noCipher = object : SecretCipher {
        override fun encrypt(plain: String) = plain
        override fun decrypt(encoded: String) = encoded
    }
    private val noGemini = object : GeminiApi {
        override fun listModels(apiKey: String) = emptyList<GeminiModel>()
        override fun generate(apiKey: String, model: String, prompt: String) = ""
    }

    private class Phone(val finance: FinanceRepository, val sync: SyncManager)

    private fun TestScope.phone(name: String): Phone {
        val io = UnconfinedTestDispatcher(testScheduler)
        val store = JsonFileStore(File(tmp.root, name))
        val finance = FinanceRepository(store, clock, io) { "$name-${++ids}" }
        val ai = AiRepository(store, noCipher, noGemini, finance, clock, io)
        val sync = SyncManager(store, SyncEngine(store, drive), finance, ai, { token }, clock, io) { retries++ }
        sync.start(backgroundScope)
        return Phone(finance, sync)
    }

    private val FinanceRepository.data get() = (state.value as FinanceState.Ready).data

    @Test
    fun `signing in on a new phone restores the backup`() = runTest {
        val a = phone("a")
        a.finance.load()
        a.finance.setUp(25, Money.rupees(42_000))
        assertFalse(a.sync.onSignedIn("me@example.com", "t"))
        assertTrue(drive.files.values.any { it.name == FileNames.PROFILE })

        val b = phone("b")
        b.finance.load()
        assertEquals(FinanceState.NeedsSetup, b.finance.state.value)
        assertTrue(b.sync.onSignedIn("me@example.com", "t"))
        assertEquals(25, b.finance.data.profile.salaryDay)
        assertEquals("me@example.com", b.sync.status.value.email)
    }

    @Test
    fun `changes after sign-in are uploaded as they happen`() = runTest {
        val a = phone("a")
        a.finance.load()
        a.finance.setUp(1, Money.rupees(30_000))
        a.sync.onSignedIn("me@example.com", "t")

        val upi = a.finance.data.profile.paymentMethods.first().id
        val food = a.finance.data.profile.categories.first().id
        a.finance.addEntry(EntryType.EXPENSE, Money.rupees(640), LocalDate.of(2026, 12, 7), food, upi)
        runCurrent()
        assertTrue(drive.files.values.any { it.name == "ledger-2026.json" })
        assertEquals(0, a.sync.status.value.pending)
        assertNotNull(a.sync.status.value.lastSyncedAt)
    }

    @Test
    fun `nothing is queued or sent while signed out`() = runTest {
        val a = phone("a")
        a.finance.load()
        a.finance.setUp(1, Money.rupees(30_000))
        a.sync.sync()
        assertTrue(drive.files.isEmpty())
        assertEquals(0, a.sync.status.value.pending)
    }

    @Test
    fun `withdrawn access asks for sign-in, failures keep changes and schedule a retry`() = runTest {
        val a = phone("a")
        a.finance.load()
        a.finance.setUp(1, Money.rupees(30_000))
        a.sync.onSignedIn("me@example.com", "t")

        token = null
        a.finance.updateProfile { it.copy(salary = Money.rupees(31_000)) }
        runCurrent()
        assertTrue(a.sync.status.value.needsSignIn)
        // Kept for later; may include files queued just before sign-in, which only re-uploads them.
        val waiting = a.sync.status.value.pending
        assertTrue(waiting > 0)

        token = "t"
        val failing = object : DriveApi by drive {
            override fun list(token: String): List<RemoteFile> = throw DriveException("Couldn't reach Google Drive.")
        }
        val store = JsonFileStore(File(tmp.root, "a"))
        val offline = SyncManager(store, SyncEngine(store, failing), a.finance,
            AiRepository(store, noCipher, noGemini, a.finance, clock, UnconfinedTestDispatcher(testScheduler)),
            { "t" }, clock, UnconfinedTestDispatcher(testScheduler)) { retries++ }
        assertTrue(runCatching { offline.sync() }.isFailure)
        assertEquals(1, retries)
        assertEquals("Couldn't reach Google Drive.", offline.status.value.error)
        assertEquals(waiting, offline.status.value.pending)

        a.sync.sync()
        assertEquals(0, a.sync.status.value.pending)
        assertFalse(a.sync.status.value.needsSignIn)
    }

    @Test
    fun `status lines read naturally`() {
        val now = 10 * 24 * 60 * 60_000L
        assertEquals("just now", agoText(now - 20_000, now))
        assertEquals("5 min ago", agoText(now - 5 * 60_000, now))
        assertEquals("3 h ago", agoText(now - 3 * 60 * 60_000, now))
        assertEquals("2 days ago", agoText(now - 2 * 24 * 60 * 60_000, now))
        assertEquals(
            "Backed up to Google Drive · 5 min ago",
            backupLine(SyncStatus(email = "me@example.com", lastSyncedAt = now - 5 * 60_000), configured = true, now),
        )
        assertEquals("2 changes waiting to back up", backupLine(SyncStatus(email = "e", pending = 2), true, now))
        assertEquals("Saved on this phone only. Sign in to back up to Google Drive.", backupLine(SyncStatus(), true, now))
    }
}
