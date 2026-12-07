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
class GeminiException(message: String, val retryable: Boolean, val code: Int? = null) : IOException(message) {
    /** Busy (503) or gone (404): worth trying another model. */
    val modelUnavailable: Boolean get() = code == 503 || code == 404
}

data class GeminiModel(val id: String, val methods: List<String>)

/** The two Gemini calls the app makes. Blocking: call off the main thread. */
interface GeminiApi {
    fun listModels(apiKey: String): List<GeminiModel>
    fun generate(apiKey: String, model: String, prompt: String): String

    /** Asks for JSON matching [schema] (Gemini's OpenAPI subset) and returns the JSON text. */
    fun generateJson(apiKey: String, model: String, prompt: String, schema: JsonObject): String =
        throw UnsupportedOperationException("generateJson")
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

    override fun generateJson(apiKey: String, model: String, prompt: String, schema: JsonObject): String {
        val payload = buildJsonObject {
            putJsonArray("contents") {
                addJsonObject { putJsonArray("parts") { addJsonObject { put("text", prompt) } } }
            }
            put(
                "generationConfig",
                buildJsonObject {
                    put("temperature", 0.0)
                    put("responseMimeType", "application/json")
                    put("responseSchema", schema)
                },
            )
        }
        // A batch of rows can take Gemini a while, so allow longer than for the summary.
        val body = request("POST", "$baseUrl/models/$model:generateContent", apiKey, payload.toString(), readTimeout = 180_000)
        return parseText(json.parseToJsonElement(body).jsonObject)
            ?: throw GeminiException("Gemini sent back an empty answer. Try again.", retryable = true)
    }

    private fun request(method: String, url: String, apiKey: String, body: String?, readTimeout: Int = 60_000): String {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = method
            conn.connectTimeout = 15_000
            conn.readTimeout = readTimeout
            conn.setRequestProperty("x-goog-api-key", apiKey)
            if (body != null) {
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
            val code = conn.responseCode
            if (code in 200..299) return conn.inputStream.bufferedReader().use { it.readText() }
            val error = runCatching { conn.errorStream?.bufferedReader()?.use { it.readText() } }.getOrNull()
            throw errorFor(code, error)
        } catch (e: GeminiException) {
            throw e
        } catch (e: IOException) {
            throw GeminiException("Couldn't reach Gemini. Check your internet connection.", retryable = true)
        } finally {
            conn.disconnect()
        }
    }

    companion object {
        /** Turns an HTTP error, and Google's JSON explanation if there is one, into words for the user. */
        fun errorFor(code: Int, body: String?): GeminiException {
            val error = body?.let { runCatching { Json.parseToJsonElement(it).jsonObject["error"]?.jsonObject }.getOrNull() }
            val status = error?.get("status")?.jsonPrimitive?.contentOrNull.orEmpty()
            val message = error?.get("message")?.jsonPrimitive?.contentOrNull.orEmpty()
            val reasons = error?.get("details")?.jsonArray.orEmpty()
                .mapNotNull { (it as? JsonObject)?.get("reason")?.jsonPrimitive?.contentOrNull }
            val keyProblem = code == 401 || code == 403 || status == "UNAUTHENTICATED" || status == "PERMISSION_DENIED" ||
                reasons.any { it.startsWith("API_KEY") } || message.contains("API key", ignoreCase = true)
            val google = message.take(200).ifEmpty { null }?.let { " Google says: $it" }.orEmpty()
            return when {
                "API_KEY_INVALID" in reasons || message.contains("API key not valid", ignoreCase = true) ->
                    GeminiException("Google says this key isn't valid. Copy it again from Google AI Studio, with nothing before or after it.", retryable = false)
                "SERVICE_DISABLED" in reasons || "ACCESS_TOKEN_SCOPE_INSUFFICIENT" in reasons || message.contains("has not been used in project") || message.contains("is disabled") ->
                    GeminiException(
                        "The Gemini API is turned off for this key's Google Cloud project. Create a new key in Google AI Studio (see \"How to get a free key\").",
                        retryable = false,
                    )
                reasons.any { it.endsWith("_BLOCKED") } ->
                    GeminiException(
                        "This key has restrictions that block thenummus (${reasons.first { it.endsWith("_BLOCKED") }}). " +
                            "Remove the app or website restriction in Google Cloud, or create a new key in Google AI Studio.",
                        retryable = false,
                    )
                code == 429 -> GeminiException("Gemini's free-tier limit is used up for now. It will try again later.", retryable = true)
                keyProblem -> GeminiException("Gemini didn't accept this key.$google", retryable = false)
                code == 400 -> GeminiException("Gemini turned the request down.$google", retryable = false)
                else -> errorFor(code)
            }
        }

        fun errorFor(code: Int) = when (code) {
            400, 401, 403 -> GeminiException("Gemini didn't accept this key. Check it in Google AI Studio.", retryable = false, code = code)
            404 -> GeminiException("The Gemini model is no longer available. Save your key again to pick a new one.", retryable = false, code = code)
            429 -> GeminiException("Gemini's free-tier limit is used up for now. It will try again later.", retryable = true, code = code)
            503 -> GeminiException("Gemini is very busy right now. It will try again later.", retryable = true, code = code)
            else -> GeminiException("Gemini had a problem (error $code). It will try again later.", retryable = code >= 500, code = code)
        }

        /** Google's lightest Flash model. It is often free when the main one is overloaded. */
        const val FALLBACK_MODEL = "gemini-flash-lite-latest"

        /**
         * Runs [call] with [model]; if that model is overloaded or gone, tries [FALLBACK_MODEL] once.
         * If the fallback fails too, the first model's error is what the user sees.
         */
        fun <T> withFallback(model: String, call: (String) -> T): T = try {
            call(model)
        } catch (e: GeminiException) {
            if (!e.modelUnavailable || model == FALLBACK_MODEL) throw e
            try {
                call(FALLBACK_MODEL)
            } catch (second: GeminiException) {
                throw e
            }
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
