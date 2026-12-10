package com.thenummus.app.data.ai

import com.thenummus.app.data.FinanceRepository
import com.thenummus.app.data.FinanceState
import com.thenummus.app.data.json.FileNames
import com.thenummus.app.data.json.JsonFileStore
import com.thenummus.app.data.json.SummaryFile
import com.thenummus.app.domain.model.EntryType
import com.thenummus.app.domain.model.Money
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneOffset

class ModelChooserTest {
    private fun m(id: String, gen: Boolean = true) = GeminiModel(id, if (gen) listOf("generateContent") else listOf("embedContent"))

    @Test
    fun `prefers the latest alias`() {
        assertEquals("gemini-flash-latest", ModelChooser.choose(listOf(m("gemini-3.6-flash"), m("gemini-flash-latest"))))
    }

    @Test
    fun `otherwise the newest plain flash, skipping lite, image and preview`() {
        val models = listOf(
            m("gemini-2.5-flash"), m("gemini-3.6-flash-001"), m("gemini-3.6-flash"), m("gemini-3.5-flash-lite"),
            m("gemini-3.8-flash-image"), m("gemini-3.8-flash-preview-09"), m("gemini-3.6-pro"), m("gemini-9-flash", gen = false),
        )
        assertEquals("gemini-3.6-flash", ModelChooser.choose(models))
    }

    @Test
    fun `nothing usable gives null`() {
        assertNull(ModelChooser.choose(listOf(m("gemini-3.6-pro"), m("text-embedding-004", gen = false))))
    }
}

class GeminiParsingTest {
    @Test
    fun `joins text parts and drops thoughts`() {
        val response = Json.parseToJsonElement(
            """{"candidates":[{"content":{"parts":[{"text":"thinking…","thought":true},{"text":"You spent ₹640. "},{"text":"All good."}]}}]}""",
        ).jsonObject
        assertEquals("You spent ₹640. All good.", HttpGeminiApi.parseText(response))
    }

    @Test
    fun `empty or blocked responses give null`() {
        assertNull(HttpGeminiApi.parseText(Json.parseToJsonElement("""{"candidates":[]}""").jsonObject))
        assertNull(HttpGeminiApi.parseText(Json.parseToJsonElement("""{"promptFeedback":{"blockReason":"OTHER"}}""").jsonObject))
    }

    @Test
    fun `errors say whether to try again`() {
        assertFalse(HttpGeminiApi.errorFor(403).retryable)
        assertTrue(HttpGeminiApi.errorFor(429).retryable)
        assertTrue(HttpGeminiApi.errorFor(503).retryable)
        assertFalse(HttpGeminiApi.errorFor(404).retryable)
    }

    @Test
    fun `a rejected key says what Google objected to`() {
        fun msg(code: Int, body: String) = HttpGeminiApi.errorFor(code, body).message.orEmpty()
        assertTrue(msg(400, """{"error":{"code":400,"message":"API key not valid. Please pass a valid API key.","status":"INVALID_ARGUMENT","details":[{"reason":"API_KEY_INVALID"}]}}""").contains("isn't valid"))
        assertTrue(msg(403, """{"error":{"message":"Generative Language API has not been used in project 123 before or it is disabled.","status":"PERMISSION_DENIED","details":[{"reason":"SERVICE_DISABLED"}]}}""").contains("turned off"))
        assertTrue(msg(403, """{"error":{"message":"Requests from this Android client application <empty> are blocked.","status":"PERMISSION_DENIED","details":[{"reason":"API_KEY_ANDROID_APP_BLOCKED"}]}}""").contains("API_KEY_ANDROID_APP_BLOCKED"))
        assertEquals("Gemini didn't accept this key. Google says: Something new.", msg(401, """{"error":{"message":"Something new.","status":"UNAUTHENTICATED"}}"""))
        assertEquals("Gemini turned the request down. Google says: Invalid schema.", msg(400, """{"error":{"message":"Invalid schema.","status":"INVALID_ARGUMENT"}}"""))
        assertTrue(HttpGeminiApi.errorFor(429, "not json").retryable)
    }

    @Test
    fun `a used-up limit says whether to wait a little or until tomorrow`() {
        val perMinute = HttpGeminiApi.errorFor(
            429,
            """{"error":{"code":429,"status":"RESOURCE_EXHAUSTED","message":"Quota exceeded","details":[
              {"@type":"type.googleapis.com/google.rpc.QuotaFailure","violations":[{"quotaId":"GenerateRequestsPerMinutePerProjectPerModel-FreeTier"}]},
              {"@type":"type.googleapis.com/google.rpc.RetryInfo","retryDelay":"36.4s"}]}}""",
        )
        assertTrue(perMinute.retryable)
        assertEquals(37, perMinute.retryAfterSeconds)
        assertFalse(perMinute.dailyLimit)

        val perDay = HttpGeminiApi.errorFor(
            429,
            """{"error":{"code":429,"status":"RESOURCE_EXHAUSTED","message":"Quota exceeded","details":[
              {"@type":"type.googleapis.com/google.rpc.QuotaFailure","violations":[{"quotaId":"GenerateRequestsPerDayPerProjectPerModel-FreeTier"}]}]}}""",
        )
        assertFalse(perDay.retryable)
        assertTrue(perDay.dailyLimit)
        // Each model has its own quota, so the lighter one is worth a try.
        assertTrue(perDay.modelUnavailable)
        assertTrue(perMinute.modelUnavailable)

        // A key with no free use of the model at all: waiting won't help.
        val none = HttpGeminiApi.errorFor(
            429,
            """{"error":{"code":429,"status":"RESOURCE_EXHAUSTED","message":"Quota exceeded for metric: generativelanguage.googleapis.com/generate_content_free_tier_input_token_count, limit: 0, model: gemini-3-flash","details":[
              {"@type":"type.googleapis.com/google.rpc.RetryInfo","retryDelay":"20s"}]}}""",
        )
        assertFalse(none.retryable)
        assertTrue(none.message!!.contains("no free use"))
    }
}

private class FakeCipher : SecretCipher {
    override fun encrypt(plain: String) = "enc:" + plain.reversed()
    override fun decrypt(encoded: String) = encoded.removePrefix("enc:").reversed()
}

private class FakeGemini : GeminiApi {
    var models = listOf(GeminiModel("gemini-3.6-flash", listOf("generateContent")))
    var reply: () -> String = { "Quiet spending day." }
    val prompts = mutableListOf<String>()
    var keysSeen = mutableListOf<String>()
    override fun listModels(apiKey: String): List<GeminiModel> {
        keysSeen += apiKey
        if (apiKey == "bad") throw HttpGeminiApi.errorFor(403)
        return models
    }
    override fun generate(apiKey: String, model: String, prompt: String): String {
        keysSeen += apiKey
        prompts += prompt
        return reply()
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class AiRepositoryTest {

    @get:Rule val tmp = TemporaryFolder()

    private val today = LocalDate.of(2026, 12, 7)
    private val clock = Clock.fixed(today.atStartOfDay(ZoneOffset.UTC).toInstant(), ZoneOffset.UTC)
    private val gemini = FakeGemini()
    private var ids = 0

    private suspend fun TestScope.setUp(): Triple<FinanceRepository, AiRepository, JsonFileStore> {
        val io = UnconfinedTestDispatcher(testScheduler)
        val store = JsonFileStore(File(tmp.root, "data"))
        val finance = FinanceRepository(store, clock, io) { "id-${++ids}" }
        finance.load()
        finance.setUp(1, Money.rupees(30_000))
        val ai = AiRepository(store, FakeCipher(), gemini, finance, clock, io)
        ai.load()
        return Triple(finance, ai, store)
    }

    private val FinanceRepository.data get() = (state.value as FinanceState.Ready).data

    @Test
    fun `saving a key checks it, picks a model and stores it encrypted`() = runTest {
        val (_, ai, _) = setUp()
        ai.saveKey("  AIza-good  ")
        assertEquals(AiSettings(hasKey = true, model = "gemini-3.6-flash", summaryEnabled = true), ai.settings.value)
        assertEquals("AIza-good", gemini.keysSeen.last())
        val onDisk = File(tmp.root, "data/${FileNames.SECRETS}").readText()
        assertFalse(onDisk.contains("AIza-good"))
    }

    @Test
    fun `the Drive copy of secrets carries the key, and each phone re-encrypts it`() = runTest {
        val (_, ai, store) = setUp()
        ai.saveKey("AIza-good")
        val local = store.readBytes(FileNames.SECRETS)!!
        val remote = ai.syncTransform.toRemote(local).toString(Charsets.UTF_8)
        assertTrue(remote.contains("\"geminiKey\": \"AIza-good\""))
        assertTrue(remote.contains("\"geminiKeyEncrypted\": null"))
        val back = ai.syncTransform.toLocal(remote.toByteArray()).toString(Charsets.UTF_8)
        assertFalse(back.contains("AIza-good"))
        assertTrue(back.contains("\"geminiKey\": null"))
    }

    @Test
    fun `a bad key is not saved`() = runTest {
        val (_, ai, _) = setUp()
        val error = runCatching { ai.saveKey("bad") }.exceptionOrNull()
        assertTrue(error is GeminiException)
        assertFalse(ai.settings.value.hasKey)
    }

    @Test
    fun `no key means no calls`() = runTest {
        val (_, ai, _) = setUp()
        ai.ensureYesterday()
        assertNull(ai.summary.value)
        assertTrue(gemini.prompts.isEmpty())
    }

    @Test
    fun `a quiet day is summarised without calling Gemini`() = runTest {
        val (_, ai, _) = setUp()
        ai.saveKey("good")
        ai.ensureYesterday()
        val s = ai.summary.value as DailySummary.Ready
        assertEquals(today.minusDays(1), s.day)
        assertFalse(s.fromAi)
        assertTrue(gemini.prompts.isEmpty())
    }

    @Test
    fun `yesterday's entries are summarised once and cached`() = runTest {
        val (finance, ai, store) = setUp()
        val upi = finance.data.profile.paymentMethods.first { it.name == "UPI" }.id
        val food = finance.data.profile.categories.first().id
        finance.addEntry(EntryType.EXPENSE, Money.rupees(640), today.minusDays(1), food, upi, "Swiggy dinner")
        ai.saveKey("good")

        ai.ensureYesterday()
        ai.ensureYesterday()
        assertEquals(1, gemini.prompts.size)
        assertTrue(gemini.prompts.single().contains("₹640 spend, category: Online food orders, paid with: UPI, note: \"Swiggy dinner\""))
        assertEquals(DailySummary.Ready(today.minusDays(1), "Quiet spending day.", fromAi = true), ai.summary.value)

        // A fresh process reads the cache instead of calling again.
        val again = AiRepository(store, FakeCipher(), gemini, finance, clock, UnconfinedTestDispatcher(testScheduler))
        again.load()
        again.ensureYesterday()
        assertEquals(1, gemini.prompts.size)
    }

    @Test
    fun `the daily note coaches on habits, and an old-style note is made again`() = runTest {
        val (finance, ai, store) = setUp()
        val upi = finance.data.profile.paymentMethods.first { it.name == "UPI" }.id
        val food = finance.data.profile.categories.first().id
        val day = today.minusDays(1)
        if (finance.data.currentCycle.start.isBefore(day)) {
            finance.addEntry(EntryType.EXPENSE, Money.rupees(300), finance.data.currentCycle.start, food, upi, "Zomato")
        }
        finance.addEntry(EntryType.EXPENSE, Money.rupees(640), day, food, upi, "Swiggy dinner")
        ai.saveKey("good")
        // A note kept from before the coach style.
        store.write(FileNames.SUMMARY, SummaryFile.serializer(), SummaryFile(date = day.toString(), text = "Old recap.", fromAi = true))

        val fresh = AiRepository(store, FakeCipher(), gemini, finance, clock, UnconfinedTestDispatcher(testScheduler))
        fresh.load()
        fresh.ensureYesterday()
        val prompt = gemini.prompts.single()
        assertTrue(prompt.contains("This cycle so far"))
        assertTrue(prompt.contains(Regex("- Online food orders: ₹[0-9,]+ in [12] spends?")))
        assertTrue(prompt.contains("Praise anything that builds wealth"))
        assertTrue(prompt.contains("Never criticise needs"))
        assertEquals("Quiet spending day.", (fresh.summary.value as DailySummary.Ready).text)
    }

    @Test
    fun `a retryable failure is tried again, a rejected key is not`() = runTest {
        val (finance, ai, _) = setUp()
        finance.addEntry(EntryType.INCOME, Money.rupees(5_000), today.minusDays(1), null, null)
        ai.saveKey("good")

        gemini.reply = { throw HttpGeminiApi.errorFor(429) }
        ai.ensureYesterday()
        assertTrue((ai.summary.value as DailySummary.Failed).retryable)
        ai.ensureYesterday()
        // Each try also asks the lighter model, which has its own quota.
        assertEquals(4, gemini.prompts.size)

        gemini.reply = { throw HttpGeminiApi.errorFor(403) }
        ai.ensureYesterday()
        ai.ensureYesterday()
        assertEquals(5, gemini.prompts.size)
        assertFalse((ai.summary.value as DailySummary.Failed).retryable)
    }

    @Test
    fun `turning the summary off stops calls, removing the key clears it`() = runTest {
        val (finance, ai, _) = setUp()
        finance.addEntry(EntryType.INCOME, Money.rupees(5_000), today.minusDays(1), null, null)
        ai.saveKey("good")
        ai.setSummaryEnabled(false)
        ai.ensureYesterday()
        assertTrue(gemini.prompts.isEmpty())

        ai.setSummaryEnabled(true)
        ai.ensureYesterday()
        ai.removeKey()
        assertFalse(ai.settings.value.hasKey)
        assertNull(ai.summary.value)
    }
}
