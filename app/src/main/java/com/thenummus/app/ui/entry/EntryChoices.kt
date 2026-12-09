package com.thenummus.app.ui.entry

import com.thenummus.app.domain.model.Category
import com.thenummus.app.domain.model.Entry
import com.thenummus.app.domain.model.PaymentMethod
import java.time.LocalDate

/** Defaults and shortlists for adding an entry, from what the user has logged before. */
object EntryChoices {

    /** How many chips the full-page widget shows for methods and for categories. */
    const val SHORTLIST = 6

    /** "Most used" looks this far back. */
    const val RECENT_DAYS = 90L

    /**
     * The method of the last entry the user logged themselves (not a fixed deduction or an import),
     * if it's still offered. Entries are kept in the order they were added.
     */
    fun lastUsedMethodId(entries: List<Entry>, allowed: List<PaymentMethod>): String? {
        val ids = allowed.map { it.id }.toSet()
        return entries.lastOrNull { it.paymentMethodId in ids && it.fixedDeductionId == null && it.importId == null }?.paymentMethodId
    }

    /** Up to [SHORTLIST] methods, most used in the last [RECENT_DAYS] first; list order breaks ties and fills in. */
    fun topMethods(entries: List<Entry>, allowed: List<PaymentMethod>, today: LocalDate, keep: String? = null): List<PaymentMethod> =
        shortlist(allowed, { it.id }, recentCounts(entries, today) { it.paymentMethodId }, keep)

    fun topCategories(entries: List<Entry>, allowed: List<Category>, today: LocalDate, keep: String? = null): List<Category> =
        shortlist(allowed, { it.id }, recentCounts(entries, today) { it.categoryId }, keep)

    private fun recentCounts(entries: List<Entry>, today: LocalDate, key: (Entry) -> String?): Map<String, Int> {
        val from = today.minusDays(RECENT_DAYS)
        return entries.asSequence()
            .filter { !it.date.isBefore(from) && it.fixedDeductionId == null }
            .mapNotNull(key)
            .groupingBy { it }
            .eachCount()
    }

    /** [keep] (the current choice) always makes the list, in place of the least used. */
    private fun <T> shortlist(all: List<T>, id: (T) -> String, counts: Map<String, Int>, keep: String?): List<T> {
        val ranked = all.withIndex()
            .sortedWith(compareByDescending<IndexedValue<T>> { counts[id(it.value)] ?: 0 }.thenBy { it.index })
            .map { it.value }
        val top = ranked.take(SHORTLIST)
        if (keep == null || top.any { id(it) == keep }) return top
        val kept = all.firstOrNull { id(it) == keep } ?: return top
        return top.dropLast(1) + kept
    }
}
