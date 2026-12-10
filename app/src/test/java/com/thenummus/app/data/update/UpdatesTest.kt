package com.thenummus.app.data.update

import com.thenummus.app.data.json.JsonFileStore
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

class UpdatesTest {

    @get:Rule val tmp = TemporaryFolder()

    @Test
    fun `versions compare by number, not text`() {
        fun v(s: String) = AppVersion.parse(s)!!
        assertTrue(v("v0.10.0") > v("0.9.9"))
        assertTrue(v("1.0") > v("0.99.1"))
        assertEquals(0, v("0.2").compareTo(v("v0.2.0")))
        assertEquals("0.3.1", v("v0.3.1-beta").toString())
        assertNull(AppVersion.parse("latest"))
    }

    @Test
    fun `a GitHub release gives its version, notes and APK`() {
        val body = """
            {"tag_name":"v0.2.0","draft":false,"prerelease":false,"body":"- Travel mode\n- Widgets page",
             "assets":[{"name":"notes.txt","browser_download_url":"https://github.com/x/y/notes.txt","size":10},
                       {"name":"TheNummus-0.2.0.apk","browser_download_url":"https://github.com/varunpandey26/thenummus/releases/download/v0.2.0/TheNummus-0.2.0.apk","size":9800000}]}
        """.trimIndent()
        val r = GitHubReleaseApi.parse(body)!!
        assertEquals("0.2.0", r.version)
        assertEquals("- Travel mode\n- Widgets page", r.notes)
        assertTrue(r.apkUrl.endsWith(".apk"))
        assertEquals(9_800_000, r.apkSize)
    }

    @Test
    fun `releases without an APK, drafts and downloads off GitHub are ignored`() {
        assertNull(GitHubReleaseApi.parse("""{"tag_name":"v0.2.0","assets":[]}"""))
        assertNull(GitHubReleaseApi.parse("""{"tag_name":"v0.2.0","prerelease":true,"assets":[{"name":"a.apk","browser_download_url":"https://github.com/a.apk"}]}"""))
        assertNull(GitHubReleaseApi.parse("""{"tag_name":"v0.2.0","assets":[{"name":"a.apk","browser_download_url":"https://evil.example/a.apk"}]}"""))
    }

    private class MutableClock(var now: Instant) : Clock() {
        override fun getZone(): ZoneId = ZoneOffset.UTC
        override fun withZone(zone: ZoneId?) = this
        override fun instant() = now
    }

    private val release = Release("0.2.0", "notes", "https://github.com/a.apk", 100)

    @Test
    fun `only a newer version shows, once a day, and Later puts the card off for 3 days`() = runTest {
        val clock = MutableClock(Instant.parse("2026-12-10T09:00:00Z"))
        var calls = 0
        var latest: Release? = release
        val repo = UpdateRepository(JsonFileStore(tmp.root), { calls++; latest }, clock, UnconfinedTestDispatcher(testScheduler), "0.1.0")

        assertEquals(release, repo.check())
        assertTrue(repo.state.value.showCard)
        repo.check()
        assertEquals(1, calls)

        repo.later()
        assertFalse(repo.state.value.showCard)
        clock.now = clock.now.plusSeconds(3L * 24 * 3600 + 60)
        repo.check()
        assertTrue(repo.state.value.showCard)

        // Already on the newest: nothing to show.
        val current = UpdateRepository(JsonFileStore(tmp.newFolder()), { release }, clock, UnconfinedTestDispatcher(testScheduler), "0.2.0")
        assertNull(current.check())
        assertFalse(current.state.value.showCard)
    }

    @Test
    fun `one notification per version, and offline keeps what was found`() = runTest {
        val clock = MutableClock(Instant.parse("2026-12-10T09:00:00Z"))
        var online = true
        val repo = UpdateRepository(
            JsonFileStore(tmp.root), { if (online) release else throw IOException("offline") },
            clock, UnconfinedTestDispatcher(testScheduler), "0.1.0",
        )
        repo.check()
        assertTrue(repo.shouldNotify())
        assertFalse(repo.shouldNotify())

        online = false
        assertEquals(release, repo.check(force = true))
        assertTrue(repo.state.value.error != null)
    }
}
