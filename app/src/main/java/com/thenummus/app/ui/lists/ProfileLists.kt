package com.thenummus.app.ui.lists

import com.thenummus.app.domain.model.Category
import com.thenummus.app.domain.model.PaymentMethod
import com.thenummus.app.domain.model.Profile

/** A change to the user's lists that isn't allowed, with a message fit to show them. */
class ListRuleException(message: String) : IllegalArgumentException(message)

/**
 * Rules for editing categories and payment methods. Removing archives, so past entries keep
 * their names; positions never change, so category colours stay put.
 */
object ProfileLists {

    fun addCategory(p: Profile, id: String, name: String): Profile {
        val clean = cleanName(name)
        requireUnique(clean, p.categories.filterNot { it.archived }.map { it.name })
        return p.copy(categories = p.categories + Category(id, clean))
    }

    fun renameCategory(p: Profile, id: String, name: String): Profile {
        val clean = cleanName(name)
        requireUnique(clean, p.categories.filter { !it.archived && it.id != id }.map { it.name })
        return p.copy(categories = p.categories.map { if (it.id == id) it.copy(name = clean) else it })
    }

    fun archiveCategory(p: Profile, id: String): Profile {
        if (p.categories.count { !it.archived } <= 1) throw ListRuleException("Keep at least one category.")
        return p.copy(categories = p.categories.map { if (it.id == id) it.copy(archived = true) else it })
    }

    fun restoreCategory(p: Profile, id: String): Profile {
        val c = p.categories.first { it.id == id }
        requireUnique(c.name, p.categories.filter { !it.archived && it.id != id }.map { it.name })
        return p.copy(categories = p.categories.map { if (it.id == id) it.copy(archived = false) else it })
    }

    fun addMethod(p: Profile, id: String, name: String, isCreditCard: Boolean): Profile {
        val clean = cleanName(name)
        requireUnique(clean, p.paymentMethods.filterNot { it.archived }.map { it.name })
        return p.copy(paymentMethods = p.paymentMethods + PaymentMethod(id, clean, isCreditCard))
    }

    fun renameMethod(p: Profile, id: String, name: String): Profile {
        val clean = cleanName(name)
        requireUnique(clean, p.paymentMethods.filter { !it.archived && it.id != id }.map { it.name })
        return p.copy(paymentMethods = p.paymentMethods.map { if (it.id == id) it.copy(name = clean) else it })
    }

    fun archiveMethod(p: Profile, id: String): Profile {
        val method = p.paymentMethods.first { it.id == id }
        if (!method.isCreditCard && p.paymentMethods.count { !it.archived && !it.isCreditCard } <= 1) {
            throw ListRuleException("Keep at least one way to pay that isn't a credit card.")
        }
        p.fixedDeductions.firstOrNull { it.active && it.paymentMethodId == id }?.let {
            throw ListRuleException("${it.name} is paid with ${method.name}. Change or pause that deduction first.")
        }
        return p.copy(paymentMethods = p.paymentMethods.map { if (it.id == id) it.copy(archived = true) else it })
    }

    fun restoreMethod(p: Profile, id: String): Profile {
        val m = p.paymentMethods.first { it.id == id }
        requireUnique(m.name, p.paymentMethods.filter { !it.archived && it.id != id }.map { it.name })
        return p.copy(paymentMethods = p.paymentMethods.map { if (it.id == id) it.copy(archived = false) else it })
    }

    private fun cleanName(name: String): String {
        val clean = name.trim().replace(Regex("\\s+"), " ")
        if (clean.isEmpty()) throw ListRuleException("Give it a name.")
        if (clean.length > 30) throw ListRuleException("Keep the name under 30 characters.")
        return clean
    }

    private fun requireUnique(name: String, others: List<String>) {
        if (others.any { it.equals(name, ignoreCase = true) }) throw ListRuleException("You already have $name.")
    }
}
