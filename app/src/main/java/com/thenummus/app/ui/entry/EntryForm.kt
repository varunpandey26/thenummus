package com.thenummus.app.ui.entry

import com.thenummus.app.domain.model.EntryType
import com.thenummus.app.domain.model.ForeignAmount
import com.thenummus.app.domain.model.Money
import com.thenummus.app.domain.model.PaymentMethod
import com.thenummus.app.ui.format.parseAmount
import java.time.LocalDate
import kotlin.math.roundToLong

/** What the user has filled in on the Add entry screen, and the rules for each entry type. */
data class EntryForm(
    val type: EntryType = EntryType.EXPENSE,
    val amountText: String = "",
    val paymentMethodId: String? = null,
    val categoryId: String? = null,
    val date: LocalDate,
    val note: String = "",
    /** Set while the amount is typed in another currency (abroad): its code and home units per 1 of it. */
    val foreignCurrency: String? = null,
    val foreignRate: Double? = null,
) {
    /** What was typed, in the currency it was typed in. */
    val typedAmount: Money? get() = parseAmount(amountText)

    /** In the home currency: what the entry counts as. */
    val amount: Money? get() {
        val typed = typedAmount ?: return null
        val rate = foreignRate ?: return typed
        return Money((typed.paise * rate).roundToLong()).takeIf { it.isPositive }
    }

    val foreign: ForeignAmount? get() {
        val code = foreignCurrency ?: return null
        val rate = foreignRate ?: return null
        return typedAmount?.let { ForeignAmount(it, code, rate) }
    }

    /** Income has no payment method; everything else does. */
    val needsPaymentMethod: Boolean get() = type != EntryType.INCOME

    /** Expenses and refunds belong to a category; income and card bills don't. */
    val needsCategory: Boolean get() = type == EntryType.EXPENSE || type == EntryType.REFUND

    /** A card bill is paid from your own money, so credit cards aren't offered for it. */
    fun allowedMethods(all: List<PaymentMethod>): List<PaymentMethod> =
        if (type == EntryType.CARD_BILL_PAYMENT) all.filterNot { it.isCreditCard } else all

    fun isValid(methods: List<PaymentMethod>): Boolean =
        amount != null &&
            (!needsPaymentMethod || allowedMethods(methods).any { it.id == paymentMethodId }) &&
            (!needsCategory || categoryId != null)

    /** Switching type keeps what still makes sense and clears what doesn't. */
    fun withType(newType: EntryType, methods: List<PaymentMethod>): EntryForm {
        val next = copy(type = newType)
        val allowed = next.allowedMethods(methods)
        val method = when {
            !next.needsPaymentMethod -> null
            allowed.any { it.id == paymentMethodId } -> paymentMethodId
            else -> allowed.firstOrNull()?.id
        }
        return next.copy(
            paymentMethodId = method,
            categoryId = if (next.needsCategory) categoryId else null,
        )
    }
}
