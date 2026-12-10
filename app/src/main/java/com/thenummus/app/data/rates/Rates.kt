package com.thenummus.app.data.rates

import com.thenummus.app.data.json.FileNames
import com.thenummus.app.data.json.JsonFileStore
import com.thenummus.app.domain.model.Money
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.math.roundToLong

/** Market rates, each as units of that currency per 1 US dollar, from one day. */
data class Rates(val asOf: LocalDate, val perUsd: Map<String, Double>) {

    /** How many [to] one [from] buys, or null if either is unknown. */
    fun rate(from: String, to: String): Double? {
        val f = perUsd[from] ?: return null
        val t = perUsd[to] ?: return null
        if (f <= 0.0) return null
        return t / f
    }

    /** [amount] in [from], converted to [to] and rounded to the hundredth. */
    fun convert(amount: Money, from: String, to: String): Money? {
        if (from == to) return amount
        val r = rate(from, to) ?: return null
        return Money((amount.paise * r).roundToLong())
    }

    fun has(code: String) = code in perUsd
}

/** Fetches the day's market rates. No key or account. */
fun interface RatesApi {
    /** Throws [IOException] when there's no connection or the service fails. */
    fun latest(): Rates
}

/** open.er-api.com: free, no key, updated once a day, about 160 currencies (AED included). */
class HttpRatesApi : RatesApi {
    override fun latest(): Rates {
        val conn = URL(URL_LATEST).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 15_000
            conn.readTimeout = 20_000
            conn.setRequestProperty("Accept", "application/json")
            if (conn.responseCode !in 200..299) throw IOException("Rates service answered ${conn.responseCode}")
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            return parse(body)
        } finally {
            conn.disconnect()
        }
    }

    companion object {
        private const val URL_LATEST = "https://open.er-api.com/v6/latest/USD"

        fun parse(body: String): Rates {
            val root = Json.parseToJsonElement(body).jsonObject
            if (root["result"]?.jsonPrimitive?.content != "success") throw IOException("Rates service didn't return rates")
            val time = root["time_last_update_unix"]?.jsonPrimitive?.long
            val asOf = time?.let { Instant.ofEpochSecond(it).atZone(ZoneOffset.UTC).toLocalDate() } ?: LocalDate.now(ZoneOffset.UTC)
            val rates = root["rates"]?.jsonObject?.mapValues { it.value.jsonPrimitive.double }
                ?: throw IOException("Rates service didn't return rates")
            return Rates(asOf, rates)
        }
    }
}

@Serializable
data class RatesFile(
    /** When they were fetched, epoch millis. */
    val fetchedAt: Long,
    /** The day the rates are from, yyyy-MM-dd. */
    val asOf: String,
    val perUsd: Map<String, Double>,
)

/**
 * The day's rates, kept on the phone (rates.json, not synced). Fetched at most every few hours;
 * without a connection the last rates are used, with their date.
 */
class RatesRepository(
    private val store: JsonFileStore,
    private val api: RatesApi,
    private val clock: Clock,
    private val io: CoroutineDispatcher,
) {
    private val mutex = Mutex()
    private var fetchedAt: Long? = null
    private var loaded = false

    private val _rates = MutableStateFlow<Rates?>(null)
    val rates: StateFlow<Rates?> = _rates.asStateFlow()

    /** Set when the last fetch failed and there are no rates at all to show. */
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    /** Reads the kept rates, then fetches new ones if they are older than [MAX_AGE_MILLIS] (or [force]). */
    suspend fun refresh(force: Boolean = false) = mutex.withLock {
        withContext(io) {
            if (!loaded) {
                store.read(FileNames.RATES, RatesFile.serializer())?.let {
                    fetchedAt = it.fetchedAt
                    _rates.value = Rates(LocalDate.parse(it.asOf), it.perUsd)
                }
                loaded = true
            }
            val age = fetchedAt?.let { clock.millis() - it }
            if (!force && age != null && age in 0 until MAX_AGE_MILLIS) return@withContext
            try {
                val fresh = api.latest()
                val now = clock.millis()
                store.write(FileNames.RATES, RatesFile.serializer(), RatesFile(now, fresh.asOf.toString(), fresh.perUsd))
                fetchedAt = now
                _rates.value = fresh
                _error.value = null
            } catch (e: Exception) {
                if (_rates.value == null) _error.value = "Couldn't get exchange rates. Check your connection and try again."
            }
        }
    }

    /** For Delete everything. */
    suspend fun clear() = mutex.withLock {
        withContext(io) {
            store.delete(FileNames.RATES)
            fetchedAt = null
            _rates.value = null
        }
    }

    companion object {
        /** The service updates once a day; checking every few hours catches it soon after. */
        const val MAX_AGE_MILLIS = 6 * 60 * 60 * 1000L
    }
}
