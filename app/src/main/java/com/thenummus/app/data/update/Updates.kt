package com.thenummus.app.data.update

import com.thenummus.app.data.json.FileNames
import com.thenummus.app.data.json.JsonFileStore
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.Clock
import java.time.Duration

/** A version like 0.2.0 (from a tag such as v0.2.0). Missing parts count as 0. */
data class AppVersion(val parts: List<Int>) : Comparable<AppVersion> {
    override fun compareTo(other: AppVersion): Int {
        for (i in 0 until maxOf(parts.size, other.parts.size)) {
            val c = parts.getOrElse(i) { 0 }.compareTo(other.parts.getOrElse(i) { 0 })
            if (c != 0) return c
        }
        return 0
    }

    override fun toString() = parts.joinToString(".")

    companion object {
        /** "v0.2.0", "0.2", "0.2.0-beta" (the suffix is ignored); null if it doesn't start with numbers. */
        fun parse(text: String): AppVersion? {
            val core = text.trim().removePrefix("v").removePrefix("V").takeWhile { it.isDigit() || it == '.' }.trimEnd('.')
            if (core.isEmpty()) return null
            val parts = core.split('.').map { it.toIntOrNull() ?: return null }
            return AppVersion(parts)
        }
    }
}

/** A version published on GitHub, with its APK. */
@Serializable
data class Release(
    /** The version, e.g. "0.2.0". */
    val version: String,
    /** "What's new", from the release notes. */
    val notes: String,
    val apkUrl: String,
    val apkSize: Long,
)

/** Asks GitHub for the latest release. */
fun interface ReleaseApi {
    /** Null when there's no usable release (none yet, or no APK on it). Throws [IOException] offline. */
    fun latest(): Release?
}

/** The public releases of the app's GitHub repository. No account or token. */
class GitHubReleaseApi(private val repo: String = REPO) : ReleaseApi {
    override fun latest(): Release? {
        val conn = URL("https://api.github.com/repos/$repo/releases/latest").openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 15_000
            conn.readTimeout = 20_000
            conn.setRequestProperty("Accept", "application/vnd.github+json")
            conn.setRequestProperty("User-Agent", "TheNummus-Android")
            if (conn.responseCode == 404) return null
            if (conn.responseCode !in 200..299) throw IOException("GitHub answered ${conn.responseCode}")
            return parse(conn.inputStream.bufferedReader().use { it.readText() })
        } finally {
            conn.disconnect()
        }
    }

    companion object {
        const val REPO = "varunpandey26/thenummus"

        fun parse(body: String): Release? {
            val root = Json.parseToJsonElement(body).jsonObject
            if (root["draft"]?.jsonPrimitive?.content == "true" || root["prerelease"]?.jsonPrimitive?.content == "true") return null
            val tag = root["tag_name"]?.jsonPrimitive?.content ?: return null
            val version = AppVersion.parse(tag) ?: return null
            val apk = root["assets"]?.jsonArray?.map { it.jsonObject }
                ?.firstOrNull { it["name"]?.jsonPrimitive?.content?.endsWith(".apk", ignoreCase = true) == true }
                ?: return null
            val url = apk["browser_download_url"]?.jsonPrimitive?.content ?: return null
            // Only ever download from GitHub, over HTTPS.
            if (!url.startsWith("https://github.com/")) return null
            val notes = root["body"]?.jsonPrimitive?.content?.takeIf { it != "null" }.orEmpty().trim()
            return Release(version.toString(), notes, url, apk["size"]?.jsonPrimitive?.long ?: 0)
        }
    }
}

@Serializable
data class UpdatesFile(
    /** Last successful check, epoch millis. */
    val checkedAt: Long? = null,
    val latest: Release? = null,
    /** "Later" on the Home card: hidden for this version until [laterUntil]. */
    val laterVersion: String? = null,
    val laterUntil: Long? = null,
    /** The version a notification was already shown for. */
    val notifiedVersion: String? = null,
)

data class UpdateState(
    val current: String,
    /** Set when GitHub has a newer version than this one. */
    val available: Release? = null,
    val checkedAt: Long? = null,
    val checking: Boolean = false,
    val error: String? = null,
    /** The Home card shows (an update, not put off with Later). */
    val showCard: Boolean = false,
)

/**
 * Whether a newer version is on GitHub (IDEA 4.15). Checked at most once a day in the background,
 * or on demand. What was found is kept on the phone (updates.json, not synced).
 */
class UpdateRepository(
    private val store: JsonFileStore,
    private val api: ReleaseApi,
    private val clock: Clock,
    private val io: CoroutineDispatcher,
    private val currentVersion: String,
) {
    private val mutex = Mutex()
    private var file: UpdatesFile? = null
    private val _state = MutableStateFlow(UpdateState(currentVersion))
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    /** Reads what was found last time. */
    suspend fun load() = mutex.withLock { withContext(io) { ensureLoaded() } }

    /** Asks GitHub, unless [force] is false and it was asked in the last day. Returns a newer release, if any. */
    suspend fun check(force: Boolean = false): Release? = mutex.withLock {
        withContext(io) {
            val f = ensureLoaded()
            val now = clock.millis()
            if (!force && f.checkedAt != null && now - f.checkedAt in 0 until MIN_GAP) return@withContext newer(f.latest)
            _state.value = _state.value.copy(checking = true, error = null)
            try {
                val latest = api.latest()
                save(f.copy(checkedAt = now, latest = latest))
                newer(latest)
            } catch (e: Exception) {
                _state.value = _state.value.copy(checking = false, error = "Couldn't reach GitHub. Check your connection and try again.")
                newer(f.latest)
            }
        }
    }

    /** "Later" on the Home card: hide it for this version for a few days. */
    suspend fun later() = mutex.withLock {
        withContext(io) {
            val f = ensureLoaded()
            val v = f.latest?.version ?: return@withContext
            save(f.copy(laterVersion = v, laterUntil = clock.millis() + LATER.toMillis()))
        }
    }

    /** True once per new version: the caller then posts the notification. */
    suspend fun shouldNotify(): Boolean = mutex.withLock {
        withContext(io) {
            val f = ensureLoaded()
            val r = newer(f.latest) ?: return@withContext false
            if (f.notifiedVersion == r.version) return@withContext false
            save(f.copy(notifiedVersion = r.version))
            true
        }
    }

    private fun newer(r: Release?): Release? {
        r ?: return null
        val theirs = AppVersion.parse(r.version) ?: return null
        val ours = AppVersion.parse(currentVersion) ?: return null
        return r.takeIf { theirs > ours }
    }

    private fun ensureLoaded(): UpdatesFile {
        file?.let { return it }
        val f = runCatching { store.read(FileNames.UPDATES, UpdatesFile.serializer()) }.getOrNull() ?: UpdatesFile()
        publish(f, error = null)
        file = f
        return f
    }

    private fun save(f: UpdatesFile) {
        store.write(FileNames.UPDATES, UpdatesFile.serializer(), f)
        file = f
        publish(f, error = null)
    }

    private fun publish(f: UpdatesFile, error: String?) {
        val available = newer(f.latest)
        val putOff = available != null && f.laterVersion == available.version && (f.laterUntil ?: 0) > clock.millis()
        _state.value = UpdateState(
            current = currentVersion,
            available = available,
            checkedAt = f.checkedAt,
            checking = false,
            error = error,
            showCard = available != null && !putOff,
        )
    }

    companion object {
        /** A little under a day, so the daily background run isn't skipped for being a few minutes early. */
        private const val MIN_GAP = 20 * 60 * 60 * 1000L
        val LATER: Duration = Duration.ofDays(3)
    }
}
