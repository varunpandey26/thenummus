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
) {
    init {
        require(amount.isPositive) { "Entry amount must be positive, was $amount" }
    }
}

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
) {
    init {
        require(amount.isPositive) { "Deduction amount must be positive" }
        require(dayOfMonth in 1..31) { "Day of month must be 1–31, was $dayOfMonth" }
    }
}
