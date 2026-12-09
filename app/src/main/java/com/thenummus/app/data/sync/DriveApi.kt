package com.thenummus.app.data.sync

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import kotlinx.serialization.json.add
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.UUID

/** A file in the app's hidden Drive folder. [updatedAt] is the data's own timestamp, kept as a Drive app property. */
data class RemoteFile(val id: String, val name: String, val updatedAt: Long?)

/** A Drive failure. [authExpired] means the access token must be fetched again. */
class DriveException(message: String, val authExpired: Boolean = false) : IOException(message)

/** The Drive calls sync needs, limited to the hidden appDataFolder. Blocking: call off the main thread. */
interface DriveApi {
    fun list(token: String): List<RemoteFile>
    fun download(token: String, id: String): ByteArray
    /** Creates the file if [id] is null, otherwise replaces its content. */
    fun upload(token: String, id: String?, name: String, bytes: ByteArray, updatedAt: Long?): RemoteFile

    /** The signed-in account's profile photo link, or null if it has none. */
    fun photoUrl(token: String): String? = null

    /** Deletes a file for good (appDataFolder files have no trash). */
    fun delete(token: String, id: String)
}

/** Drive REST API v3 over plain HTTP, with the drive.appdata scope only. */
class HttpDriveApi : DriveApi {

    private val json = Json { ignoreUnknownKeys = true }

    override fun list(token: String): List<RemoteFile> {
        val files = mutableListOf<RemoteFile>()
        var pageToken: String? = null
        do {
            val url = buildString {
                append("$API/files?spaces=appDataFolder&pageSize=1000")
                append("&fields=").append(enc("nextPageToken,files(id,name,appProperties)"))
                pageToken?.let { append("&pageToken=").append(enc(it)) }
            }
            val body = json.parseToJsonElement(call("GET", url, token).toString(Charsets.UTF_8)).jsonObject
            body["files"]?.jsonArray.orEmpty().forEach { f ->
                val o = f.jsonObject
                files += RemoteFile(
                    id = o["id"]!!.jsonPrimitive.content,
                    name = o["name"]!!.jsonPrimitive.content,
                    updatedAt = o["appProperties"]?.jsonObject?.get(UPDATED_AT)?.jsonPrimitive?.contentOrNull?.toLongOrNull(),
                )
            }
            pageToken = body["nextPageToken"]?.jsonPrimitive?.contentOrNull
        } while (pageToken != null)
        return files
    }

    override fun download(token: String, id: String): ByteArray = call("GET", "$API/files/${enc(id)}?alt=media", token)

    override fun upload(token: String, id: String?, name: String, bytes: ByteArray, updatedAt: Long?): RemoteFile {
        val metadata = buildJsonObject {
            put("name", name)
            if (id == null) putJsonArray("parents") { add("appDataFolder") }
            putJsonObject("appProperties") { put(UPDATED_AT, updatedAt?.toString() ?: "") }
        }
        val boundary = "thenummus-" + UUID.randomUUID()
        val body = buildString {
            append("--$boundary\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n")
            append(metadata.toString()).append("\r\n")
            append("--$boundary\r\nContent-Type: application/json\r\n\r\n")
        }.toByteArray(Charsets.UTF_8) + bytes + "\r\n--$boundary--\r\n".toByteArray(Charsets.UTF_8)

        val url = if (id == null) "$UPLOAD/files?uploadType=multipart&fields=id,name"
        else "$UPLOAD/files/${enc(id)}?uploadType=multipart&fields=id,name"
        val response = call(if (id == null) "POST" else "PATCH", url, token, body, "multipart/related; boundary=$boundary")
        val o = json.parseToJsonElement(response.toString(Charsets.UTF_8)).jsonObject
        return RemoteFile(o["id"]!!.jsonPrimitive.content, name, updatedAt)
    }

    override fun delete(token: String, id: String) {
        try {
            call("DELETE", "$API/files/${enc(id)}", token)
        } catch (e: DriveException) {
            // Already gone is fine.
            if (e.message != "Google Drive error 404.") throw e
        }
    }

    override fun photoUrl(token: String): String? {
        val body = call("GET", "$API/about?fields=" + enc("user(photoLink)"), token).toString(Charsets.UTF_8)
        return json.parseToJsonElement(body).jsonObject["user"]?.jsonObject?.get("photoLink")?.jsonPrimitive?.contentOrNull
            ?.takeIf { it.startsWith("https://") }
    }

    private fun call(method: String, url: String, token: String, body: ByteArray? = null, contentType: String? = null): ByteArray {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            // HttpURLConnection has no PATCH; Drive accepts the override header.
            if (method == "PATCH") {
                conn.requestMethod = "POST"
                conn.setRequestProperty("X-HTTP-Method-Override", "PATCH")
            } else {
                conn.requestMethod = method
            }
            conn.connectTimeout = 15_000
            conn.readTimeout = 30_000
            conn.setRequestProperty("Authorization", "Bearer $token")
            if (body != null) {
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", contentType)
                conn.setFixedLengthStreamingMode(body.size)
                conn.outputStream.use { it.write(body) }
            }
            val code = conn.responseCode
            if (code in 200..299) return conn.inputStream.use { it.readBytes() }
            throw when (code) {
                401 -> DriveException("Google sign-in expired.", authExpired = true)
                403 -> DriveException("Google Drive refused the request (403).")
                else -> DriveException("Google Drive error $code.")
            }
        } catch (e: DriveException) {
            throw e
        } catch (e: IOException) {
            throw DriveException("Couldn't reach Google Drive.")
        } finally {
            conn.disconnect()
        }
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private companion object {
        const val API = "https://www.googleapis.com/drive/v3"
        const val UPLOAD = "https://www.googleapis.com/upload/drive/v3"
        const val UPDATED_AT = "updatedAt"
    }
}
