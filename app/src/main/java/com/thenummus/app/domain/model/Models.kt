package com.thenummus.app.domain.model

import java.time.LocalDate

enum class EntryType {
    /** Money spent. Paid from salary, or from a credit card if the method is a card. */
    EXPENSE,

    /** Extra income (freelance, bonus…). Increases the current cycle's pool. */
    INCOME,

    /** Refund or cashback. Gives money back to the salary pool or the card, per payment method. */
    REFUND,

    /** Paying a credit card bill. A salary spend, but left out of the category breakdown. */
    CARD_BILL_PAYMENT,
}

/** Removing a payment method archives it, so past entries still show its name. */
data class PaymentMethod(
    val id: String,
    val name: String,
    val isCreditCard: Boolean,
    val archived: Boolean = false,
)

/** Removing a category archives it, so past entries still show its name. */
data class Category(
    val id: String,
    val name: String,
    val archived: Boolean = false,
)

/** How the app is used. */
enum class AppMode {
    /** Budget from one salary day to the next, with Savings and Debt. */
    SALARY,

    /** Just track spending by calendar month, with an optional monthly limit. No salary. */
    TRACKING,
}

/**
 * Settings from the Profile screen plus the user's editable lists.
 *
 * In tracking mode [salaryDay] and [salary] are kept (or placeholders for someone who never set a
 * salary) but not used, so switching back to salary mode finds them as they were.
 */
data class Profile(
    val salaryDay: Int,
    val salary: Money,
    val categories: List<Category>,
    val paymentMethods: List<PaymentMethod>,
    val fixedDeductions: List<FixedDeduction>,
    /** Spreadsheet imports that can still be undone, oldest first. */
    val imports: List<ImportRecord> = emptyList(),
    val mode: AppMode = AppMode.SALARY,
    /** Tracking mode's spending target for each calendar month; null when none is set. */
    val monthlyLimit: Money? = null,
    /** Payments every few months, insurance, renewals and services. Monthly automatic ones are [fixedDeductions]. */
    val recurring: List<RecurringItem> = emptyList(),
    /** Which round of new default categories has been offered (see ProfileDefaults). */
    val defaultsVersion: Int = 0,
    /** ISO code of the home currency: what the salary comes in and every amount is kept in. */
    val currency: String = "INR",
    /** Up to 3 currency codes pinned at the top of Currency exchange. */
    val favoriteCurrencies: List<String> = emptyList(),
) {
    init {
        require(salaryDay in 1..31) { "Salary day must be 1–31, was $salaryDay" }
        require(!salary.isNegative) { "Salary cannot be negative" }
        require(monthlyLimit == null || monthlyLimit.isPositive) { "Monthly limit must be positive" }
    }

    val isTracking: Boolean get() = mode == AppMode.TRACKING

    val paymentMethodsById: Map<String, PaymentMethod> get() = paymentMethods.associateBy { it.id }
}

enum class TransferKind {
    /** Savings used to pay off debt. */
    SAVINGS_TO_DEBT,

    /** Debt paid off by other means. */
    DEBT_REPAID,
}

/** A manual move recorded in the Savings & Debt section. */
data class BalanceTransfer(
    val id: String,
    val date: LocalDate,
    val kind: TransferKind,
    val amount: Money,
)

data class Entry(
    val id: String,
    val type: EntryType,
    val amount: Money,
    val date: LocalDate,
    val categoryId: String? = null,
    val paymentMethodId: String? = null,
    val note: String = "",
    /** Set when this entry was created automatically from a fixed deduction. */
    val fixedDeductionId: String? = null,
    /** Set when this entry came from a spreadsheet import, so the import can be undone as a whole. */
    val importId: String? = null,
    /** What was actually paid in another currency (abroad), or the old amount after a home-currency change. */
    val foreign: ForeignAmount? = null,
) {
    init {
        require(amount.isPositive) { "Entry amount must be positive, was $amount" }
    }
}

/** An amount in another currency and the rate used: [rate] home units per 1 unit of [currency]. */
data class ForeignAmount(val amount: Money, val currency: String, val rate: Double)

/** One spreadsheet import: what it added, so it can be undone together. */
data class ImportRecord(
    val id: String,
    val date: LocalDate,
    val fileName: String,
    val entryCount: Int,
    /** Categories and payment methods the import created. Undo removes them if nothing else uses them. */
    val categoryIds: List<String> = emptyList(),
    val paymentMethodIds: List<String> = emptyList(),
)

data class FixedDeduction(
    val id: String,
    val name: String,
    val amount: Money,
    val dayOfMonth: Int,
    val categoryId: String?,
    val paymentMethodId: String?,
    val active: Boolean = true,
    /** "Belongs to" label shared with recurring items, e.g. "Home"; null for none. */
    val group: String? = null,
) {
    init {
        require(amount.isPositive) { "Deduction amount must be positive" }
        require(dayOfMonth in 1..31) { "Day of month must be 1–31, was $dayOfMonth" }
    }
}

/** What a recurring item is. Each kind keeps slightly different details and is reminded at its own pace. */
enum class RecurringKind(val label: String, val defaultRemindDays: Int) {
    /** Paid every few months: gym, Prime, school fees. A monthly one can instead be a [FixedDeduction]. */
    PAYMENT("Payment", 3),

    /** A policy that runs out: bike, car, health, life. [RecurringItem.nextDate] is the day cover ends. */
    INSURANCE("Insurance", 15),

    /** A document that expires: PUC, passport, licence. [RecurringItem.nextDate] is the expiry date. */
    RENEWAL("Renewal", 30),

    /** Upkeep done every so often: bike servicing, AC servicing. */
    SERVICE("Service", 7),
}

/** One time a recurring item was done (paid, renewed, serviced) or skipped. */
data class RecurringRecord(
    val date: LocalDate,
    val amount: Money? = null,
    val skipped: Boolean = false,
    val note: String = "",
    /** Insurance: the period the renewal covers. */
    val coverStart: LocalDate? = null,
    val coverEnd: LocalDate? = null,
    /** The expense logged for it, if any. */
    val entryId: String? = null,
)

/**
 * Something that comes back on a date and is reminded before it, then marked done by the user.
 * Nothing is logged or set aside automatically.
 */
data class RecurringItem(
    val id: String,
    val kind: RecurringKind,
    val name: String,
    /** "Belongs to" label, e.g. "Bike"; items with the same label are listed together. */
    val group: String? = null,
    /** The usual amount (premium, fee, cost); null when there isn't one. */
    val amount: Money? = null,
    /** How often it comes back, in months (12 a year). */
    val everyMonths: Int,
    /** When it's next due: the payment day, or the day cover or the document runs out. */
    val nextDate: LocalDate,
    val remindDaysBefore: Int = kind.defaultRemindDays,
    val categoryId: String? = null,
    val paymentMethodId: String? = null,
    /** Insurance only. */
    val insurer: String = "",
    val policyNumber: String = "",
    val coverStart: LocalDate? = null,
    /** Oldest first. */
    val history: List<RecurringRecord> = emptyList(),
) {
    init {
        require(amount == null || amount.isPositive) { "Amount must be positive" }
        require(everyMonths in 1..MAX_MONTHS) { "Every must be 1–$MAX_MONTHS months, was $everyMonths" }
        require(remindDaysBefore in 0..365) { "Remind days must be 0–365, was $remindDaysBefore" }
    }

    companion object {
        const val MAX_MONTHS = 240
    }
}
