package com.thenummus.app.data.json

import kotlinx.serialization.Serializable

/*
 * The on-disk JSON formats. These are what gets backed up to Drive, so change them with care:
 * add fields with defaults, and bump CURRENT_SCHEMA_VERSION with a migration for anything else.
 * Money is whole paise; dates are ISO yyyy-MM-dd; updatedAt is epoch milliseconds.
 */

const val CURRENT_SCHEMA_VERSION = 1

object FileNames {
    const val PROFILE = "profile.json"
    const val BALANCES = "balances.json"
    const val SECRETS = "secrets.json"
    /** Cache of the AI summary. Kept on the phone only; it is cheap to make again. */
    const val SUMMARY = "summary.json"
    /** Cache of the Trends AI summaries. Phone only. */
    const val PERIOD_SUMMARIES = "period-summaries.json"
    /** Sync bookkeeping (what still needs uploading, last sync). Phone only. */
    const val SYNC_STATE = "sync-state.json"
    /** Settings that belong to this phone, such as app lock. Phone only. */
    const val DEVICE = "device.json"
    /** Exchange rates from the day they were fetched. Phone only. */
    const val RATES = "rates.json"
    /** The latest release seen on GitHub and when the update card was put off. Phone only. */
    const val UPDATES = "updates.json"

    /** Files backed up to Drive. Everything else stays on the phone. */
    fun isSynced(name: String) = name == PROFILE || name == BALANCES || name == SECRETS || ledgerYear(name) != null

    private val LEDGER = Regex("""ledger-(\d{4})\.json""")

    fun ledger(year: Int) = "ledger-$year.json"
    fun ledgerYear(name: String): Int? = LEDGER.matchEntire(name)?.groupValues?.get(1)?.toInt()
}

@Serializable
data class ProfileFile(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val updatedAt: Long,
    val salaryDay: Int,
    val salaryPaise: Long,
    val categories: List<CategoryJson>,
    val paymentMethods: List<PaymentMethodJson>,
    val fixedDeductions: List<FixedDeductionJson> = emptyList(),
    val imports: List<ImportRecordJson> = emptyList(),
    /** "salary" or "tracking". Anything else reads as salary. */
    val mode: String = "salary",
    val monthlyLimitPaise: Long? = null,
    val recurring: List<RecurringItemJson> = emptyList(),
    /** Which round of new default categories has been offered. Missing in older files: 0. */
    val defaultsVersion: Int = 0,
    /** ISO code of the home currency. Missing in older files: rupees. */
    val currency: String = "INR",
    /** Up to 3 currency codes pinned at the top of Currency exchange. */
    val favoriteCurrencies: List<String> = emptyList(),
)

@Serializable
data class RecurringItemJson(
    val id: String,
    /** "payment", "insurance", "renewal" or "service". Anything else reads as payment. */
    val kind: String,
    val name: String,
    val group: String? = null,
    val amountPaise: Long? = null,
    val everyMonths: Int,
    val nextDate: String,
    val remindDaysBefore: Int,
    val categoryId: String? = null,
    val paymentMethodId: String? = null,
    val insurer: String = "",
    val policyNumber: String = "",
    val coverStart: String? = null,
    val history: List<RecurringRecordJson> = emptyList(),
)

@Serializable
data class RecurringRecordJson(
    val date: String,
    val amountPaise: Long? = null,
    val skipped: Boolean = false,
    val note: String = "",
    val coverStart: String? = null,
    val coverEnd: String? = null,
    val entryId: String? = null,
)

@Serializable
data class ImportRecordJson(
    val id: String,
    val date: String,
    val fileName: String,
    val entryCount: Int,
    val categoryIds: List<String> = emptyList(),
    val paymentMethodIds: List<String> = emptyList(),
)

@Serializable
data class CategoryJson(
    val id: String,
    val name: String,
    val archived: Boolean = false,
)

@Serializable
data class PaymentMethodJson(
    val id: String,
    val name: String,
    val isCreditCard: Boolean,
    val archived: Boolean = false,
)

@Serializable
data class FixedDeductionJson(
    val id: String,
    val name: String,
    val amountPaise: Long,
    val dayOfMonth: Int,
    val categoryId: String? = null,
    val paymentMethodId: String? = null,
    val active: Boolean = true,
    val group: String? = null,
)

@Serializable
data class LedgerFile(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val updatedAt: Long,
    val year: Int,
    val entries: List<EntryJson>,
)

@Serializable
enum class EntryTypeJson { EXPENSE, INCOME, REFUND, CARD_BILL_PAYMENT }

@Serializable
data class EntryJson(
    val id: String,
    val type: EntryTypeJson,
    val amountPaise: Long,
    val date: String,
    val categoryId: String? = null,
    val paymentMethodId: String? = null,
    val note: String = "",
    val fixedDeductionId: String? = null,
    val importId: String? = null,
    /** Paid in another currency: the amount in hundredths, its ISO code, and home units per 1 of it. */
    val foreignPaise: Long? = null,
    val foreignCurrency: String? = null,
    val foreignRate: Double? = null,
)

@Serializable
data class BalancesFile(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val updatedAt: Long,
    val savingsPaise: Long,
    val debtPaise: Long,
    val currentCycle: CycleJson,
    val cycleResults: List<CycleResultJson> = emptyList(),
    val transfers: List<TransferJson> = emptyList(),
)

@Serializable
data class CycleJson(
    val start: String,
    val end: String,
    val salaryPaise: Long,
    val appliedDeductionIds: List<String> = emptyList(),
)

@Serializable
data class CycleResultJson(
    val start: String,
    val end: String,
    val poolPaise: Long,
    val salarySpentPaise: Long,
    val balancePaise: Long,
)

@Serializable
enum class TransferKindJson { SAVINGS_TO_DEBT, DEBT_REPAID }

@Serializable
data class TransferJson(
    val id: String,
    val date: String,
    val kind: TransferKindJson,
    val amountPaise: Long,
)

/** The Gemini key (encrypted on the phone with an Android Keystore key) and AI choices. */
@Serializable
data class SecretsFile(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val updatedAt: Long,
    /** Base64 of IV + AES-GCM ciphertext. Null when no key is set. */
    val geminiKeyEncrypted: String? = null,
    /** Only in the Drive copy, which each phone re-encrypts with its own Keystore key. Never on the phone. */
    val geminiKey: String? = null,
    /** The Gemini model picked when the key was saved, e.g. "gemini-flash-latest". */
    val geminiModel: String? = null,
    val summaryEnabled: Boolean = true,
)

@Serializable
data class SummaryFile(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    /** The day the summary is about, yyyy-MM-dd. */
    val date: String,
    val text: String,
    /** True when written by Gemini; false for the app's own "nothing logged" line. */
    val fromAi: Boolean,
    /** Written for tracking mode; a summary from the other mode is replaced. */
    val tracking: Boolean = false,
    /** Which prompt style wrote it (CoachContext.STYLE); an older one is made again. */
    val style: Int = 0,
)

/** AI summaries of cycles or months shown on Trends. Phone only; cheap to make again. */
@Serializable
data class PeriodSummariesFile(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val summaries: List<PeriodSummaryJson> = emptyList(),
)

@Serializable
data class PeriodSummaryJson(
    /** yyyy-MM-dd. */
    val start: String,
    val end: String,
    val text: String,
    /** The day it was made, yyyy-MM-dd. */
    val madeOn: String,
    /** What the period's entries were when it was made; a change means it is out of date. */
    val fingerprint: String,
    val tracking: Boolean,
    /** Which prompt style wrote it (CoachContext.STYLE); an older one is made again. */
    val style: Int = 0,
)

@Serializable
data class SyncStateFile(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    /** Local files changed since they were last uploaded. */
    val pending: List<String> = emptyList(),
    /** Epoch millis of the last sync that finished without errors, or null if never. */
    val lastSyncedAt: Long? = null,
    /** The Google account signed in on this phone, or null. */
    val accountEmail: String? = null,
)

@Serializable
data class DeviceFile(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    /** Ask for the phone's fingerprint, face, PIN or pattern when the app opens. */
    val appLock: Boolean = false,
    /** A notification each evening to log the day's spends. */
    val dailyReminder: Boolean = false,
    /** When the reminder (and deduction alerts) go out, in minutes after midnight. */
    val reminderMinutes: Int = 21 * 60,
    /** A notification the day before a fixed deduction is taken. */
    val deductionAlerts: Boolean = false,
    /** "system", "light" or "dark". Per phone, like the lock. */
    val appearance: String = Appearance.SYSTEM,
    /** The "Lock The Nummus?" screen has been answered on this phone (turned on, or Not now). */
    val lockOffered: Boolean = false,
    /** The welcome slides were seen (or skipped) on this phone. */
    val welcomeSeen: Boolean = false,
    /** Where the user said they are, as a currency code; null = work it out automatically. */
    val locationCurrency: String? = null,
    /** Show the "You're in …" card on Home while abroad. */
    val showAbroadCard: Boolean = true,
    /** The country approximate location last found (ISO code), used when there's no mobile network. */
    val locationCountry: String? = null,
    /** The "use approximate location" offer was answered. */
    val locationAsked: Boolean = false,
)

/** The app's colour scheme choice, stored in [DeviceFile.appearance]. */
object Appearance {
    const val SYSTEM = "system"
    const val LIGHT = "light"
    const val DARK = "dark"

    /** Whether to draw dark, given what the phone itself is set to. Unknown values follow the phone. */
    fun isDark(appearance: String, systemDark: Boolean): Boolean = when (appearance) {
        LIGHT -> false
        DARK -> true
        else -> systemDark
    }

    fun label(appearance: String): String = when (appearance) {
        LIGHT -> "Light"
        DARK -> "Dark"
        else -> "System default"
    }
}
