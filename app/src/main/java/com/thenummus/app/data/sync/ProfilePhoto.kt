package com.thenummus.app.data.sync

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * The signed-in Google account's photo, shown on the profile button. Fetched while syncing (Drive's
 * account info gives the link), saved in the app's private storage and kept on this phone only.
 * Downloaded again only when the link changes.
 */
class ProfilePhoto(private val dir: File, private val api: DriveApi) {

    private val image = File(dir, "profile-photo.img")
    private val link = File(dir, "profile-photo.url")

    private val _photo = MutableStateFlow<Bitmap?>(null)
    val photo: StateFlow<Bitmap?> = _photo.asStateFlow()

    init {
        _photo.value = runCatching { BitmapFactory.decodeFile(image.path) }.getOrNull()
    }

    /** Checks the account's photo link and downloads it if it changed. Blocking: call off the main thread. */
    fun refresh(token: String) {
        val url = api.photoUrl(token)?.let(::sized)
        if (url == null) {
            clear()
            return
        }
        if (image.exists() && runCatching { link.readText() }.getOrNull() == url && _photo.value != null) return
        val bytes = download(url)
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return
        dir.mkdirs()
        val tmp = File(dir, "profile-photo.tmp")
        tmp.writeBytes(bytes)
        if (!tmp.renameTo(image)) {
            image.delete()
            tmp.renameTo(image)
        }
        link.writeText(url)
        _photo.value = bitmap
    }

    /** Forgets the photo, e.g. after signing out. */
    fun clear() {
        image.delete()
        link.delete()
        _photo.value = null
    }

    private fun download(url: String): ByteArray {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 15_000
            conn.readTimeout = 20_000
            if (conn.responseCode !in 200..299) throw IOException("Photo download failed (${conn.responseCode}).")
            return conn.inputStream.use { it.readBytes() }
        } finally {
            conn.disconnect()
        }
    }

    companion object {
        /** Google photo links end in a size such as "=s64"; ask for one big enough for a sharp 44dp circle. */
        internal fun sized(url: String): String {
            val size = Regex("""=s\d+(-c)?$""")
            return if (size.containsMatchIn(url)) url.replace(size, "=s192-c") else url
        }
    }
}
