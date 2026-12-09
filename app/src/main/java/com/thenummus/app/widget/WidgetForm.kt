package com.thenummus.app.widget

import com.thenummus.app.data.FinanceData
import com.thenummus.app.domain.model.Category
import com.thenummus.app.domain.model.EntryType
import com.thenummus.app.domain.model.PaymentMethod
import com.thenummus.app.ui.entry.EntryChoices
import com.thenummus.app.ui.entry.EntryForm
import java.time.LocalDate

/** The amount keypad on the full-page widget. Amounts are typed as plain rupees: "1250.5". */
object Keypad {
    const val DELETE = "del"
    const val POINT = "."

    /** Up to ₹9,99,99,999.99. */
    private const val MAX_WHOLE_DIGITS = 8

    fun press(text: String, key: String): String = when (key) {
        DELETE -> text.dropLast(1)
        POINT -> when {
            '.' in text -> text
            text.isEmpty() -> "0."
            else -> "$text."
        }
        else -> {
            val digit = key.singleOrNull()?.takeIf { it.isDigit() } ?: return text
            val whole = text.substringBefore('.')
            when {
                '.' in text -> if (text.substringAfter('.').length >= 2) text else text + digit
                whole == "0" -> digit.toString()
                whole.length >= MAX_WHOLE_DIGITS -> text
                else -> text + digit
            }
        }
    }

    /** "1250.5" → "₹1,250.5", grouped the Indian way, keeping a trailing point while it's being typed. */
    fun display(text: String): String {
        if (text.isEmpty()) return "₹0"
        val whole = text.substringBefore('.').ifEmpty { "0" }
        val grouped = if (whole.length <= 3) whole else {
            val head = whole.dropLast(3)
            head.reversed().chunked(2).joinToString(",").reversed() + "," + whole.takeLast(3)
        }
        return "₹" + grouped + if ('.' in text) "." + text.substringAfter('.') else ""
    }
}

/** What the widget has stored, before defaults are filled in. */
data class WidgetInput(
    val type: EntryType = EntryType.EXPENSE,
    val amountText: String = "",
    val paymentMethodId: String? = null,
    val categoryId: String? = null,
)

/** The widget's form with defaults filled in, and the chips to show for it. */
data class WidgetForm(
    val form: EntryForm,
    val methods: List<PaymentMethod>,
    val categories: List<Category>,
    /** Index in the profile's category list, for the chip colour. */
    val categoryColors: Map<String, Int>,
) {
    /** Why Save can't go ahead yet, or null when it can. */
    val missing: String?
        get() = when {
            form.amount == null -> "Enter an amount"
            form.needsPaymentMethod && form.paymentMethodId == null -> "Pick how you paid"
            form.needsCategory && form.categoryId == null -> "Pick what it was for"
            else -> null
        }

    companion object {
        fun resolve(input: WidgetInput, data: FinanceData, today: LocalDate): WidgetForm {
            val active = data.profile.paymentMethods.filterNot { it.archived }
            val base = EntryForm(type = input.type, date = today)
            val allowed = base.allowedMethods(active)
            val method = if (!base.needsPaymentMethod) null else
                input.paymentMethodId?.takeIf { id -> allowed.any { it.id == id } }
                    ?: EntryChoices.lastUsedMethodId(data.entries, allowed)
                    ?: allowed.firstOrNull { !it.isCreditCard }?.id
                    ?: allowed.firstOrNull()?.id
            val categories = data.profile.categories.filterNot { it.archived }
            val category = input.categoryId?.takeIf { base.needsCategory && categories.any { c -> c.id == it } }
            val form = base.copy(amountText = input.amountText, paymentMethodId = method, categoryId = category)
            return WidgetForm(
                form = form,
                methods = if (form.needsPaymentMethod) EntryChoices.topMethods(data.entries, allowed, today, keep = method) else emptyList(),
                categories = if (form.needsCategory) EntryChoices.topCategories(data.entries, categories, today, keep = category) else emptyList(),
                categoryColors = data.profile.categories.withIndex().associate { it.value.id to it.index },
            )
        }
    }
}
