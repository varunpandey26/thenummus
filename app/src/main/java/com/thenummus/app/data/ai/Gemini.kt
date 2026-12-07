package com.thenummus.app.data.ai

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** A Gemini failure with a message fit to show the user. */
class GeminiException(message: String, val retryable: Boolean) : IOException(message)

data class GeminiModel(val id: String, val methods: List<String>)

/** The two Gemini calls the app makes. Blocking: call off the main thread. */
interface GeminiApi {
    fun listModels(apiKey: String): List<GeminiModel>
    fun generate(apiKey: String, model: String, prompt: String): String
}

/** Talks to the Gemini REST API directly with the user's own key. */
class HttpGeminiApi(
    private val baseUrl: String = "https://generativelanguage.googleapis.com/v1beta",
) : GeminiApi {

    private val json = Json { ignoreUnknownKeys = true }

    override fun listModels(apiKey: String): List<GeminiModel> {
        val body = request("GET", "$baseUrl/models?pageSize=1000", apiKey, null)
        return json.parseToJsonElement(body).jsonObject["models"]?.jsonArray.orEmpty().map { m ->
            val o = m.jsonObject
            GeminiModel(
                id = o["name"]?.jsonPrimitive?.contentOrNull.orEmpty().removePrefix("models/"),
                methods = o["supportedGenerationMethods"]?.jsonArray.orEmpty().mapNotNull { it.jsonPrimitive.contentOrNull },
            )
        }
    }

    override fun generate(apiKey: String, model: String, prompt: String): String {
        val payload = buildJsonObject {
            putJsonArray("contents") {
                addJsonObject { putJsonArray("parts") { addJsonObject { put("text", prompt) } } }
            }
            put("generationConfig", buildJsonObject { put("temperature", 0.4) })
        }
        val body = request("POST", "$baseUrl/models/$model:generateContent", apiKey, payload.toString())
        return parseText(json.parseToJsonElement(body).jsonObject)
            ?: throw GeminiException("Gemini sent back an empty summary. It will try again tomorrow.", retryable = true)
    }

    private fun request(method: String, url: String, apiKey: String, body: String?): String {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = method
            conn.connectTimeout = 15_000
            conn.readTimeout = 60_000
            conn.setRequestProperty("x-goog-api-key", apiKey)
            if (body != null) {
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
            val code = conn.responseCode
            if (code in 200..299) return conn.inputStream.bufferedReader().use { it.readText() }
            throw errorFor(code)
        } catch (e: GeminiException) {
            throw e
        } catch (e: IOException) {
            throw GeminiException("Couldn't reach Gemini. Check your internet connection.", retryable = true)
        } finally {
            conn.disconnect()
        }
    }

    companion object {
        fun errorFor(code: Int) = when (code) {
            400, 401, 403 -> GeminiException("Gemini didn't accept this key. Check it in Google AI Studio.", retryable = false)
            404 -> GeminiException("The Gemini model is no longer available. Save your key again to pick a new one.", retryable = false)
            429 -> GeminiException("Gemini's free-tier limit is used up for now. It will try again later.", retryable = true)
            else -> GeminiException("Gemini had a problem (error $code). It will try again later.", retryable = code >= 500)
        }

        /** Joins the text parts of the first candidate, leaving out any "thought" parts. */
        fun parseText(response: JsonObject): String? =
            response["candidates"]?.jsonArray?.firstOrNull()?.jsonObject
                ?.get("content")?.jsonObject?.get("parts")?.jsonArray
                ?.map { it.jsonObject }
                ?.filter { it["thought"]?.jsonPrimitive?.booleanOrNull != true }
                ?.mapNotNull { it["text"]?.jsonPrimitive?.contentOrNull }
                ?.joinToString("")
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
    }
}

/**
 * Picks the model for the daily summary from what the key can use. Prefers Google's
 * "gemini-flash-latest" alias, then the newest plain Flash model; skips Lite, image, audio,
 * preview and experimental variants. Model names change often, so this runs whenever the key is
 * saved rather than using a fixed name.
 */
object ModelChooser {
    private const val ALIAS = "gemini-flash-latest"
    private val PLAIN_FLASH = Regex("""gemini-(\d+(?:\.\d+)?)-flash(?:-(\d{3}))?""")

    fun choose(models: List<GeminiModel>): String? {
        val usable = models.filter { "generateContent" in it.methods }
        usable.firstOrNull { it.id == ALIAS }?.let { return it.id }
        return usable
            .mapNotNull { m -> PLAIN_FLASH.matchEntire(m.id)?.let { match -> m.id to match } }
            .maxWithOrNull(
                compareBy<Pair<String, MatchResult>> { it.second.groupValues[1].toDouble() }
                    // Prefer the bare name ("gemini-3.6-flash") over a pinned build of the same version.
                    .thenBy { if (it.second.groupValues[2].isEmpty()) 1 else 0 },
            )
            ?.first
    }
}
