package com.thenummus.app.domain

import com.thenummus.app.domain.model.Category
import com.thenummus.app.domain.model.Profile

/**
 * Default categories added after people started using the app. Each round is offered once:
 * [Profile.defaultsVersion] records the last one, so a category the user later removes or
 * renames isn't added back. The profile is synced, so other phones see it as done too.
 */
object ProfileDefaults {

    const val INVESTMENTS = "Investments"

    /** Raise when a new round is added to [upgrade]. */
    const val VERSION = 1

    fun categoryNames() = listOf(
        "Online food orders", "Essential needs", "Personal needs", "Home needs",
        "Bills & utilities", "Travel", "Health", "Entertainment", INVESTMENTS, "Other",
    )

    /** Returns [profile] unchanged when it's already up to date. */
    fun upgrade(profile: Profile, newId: () -> String): Profile {
        if (profile.defaultsVersion >= VERSION) return profile
        var categories = profile.categories
        // Round 1: Investments, placed before "Other" so it sits with the other spending kinds.
        if (categories.none { it.name.trim().equals(INVESTMENTS, ignoreCase = true) }) {
            val other = categories.indexOfFirst { !it.archived && it.name.trim().equals("Other", ignoreCase = true) }
            val added = Category(newId(), INVESTMENTS)
            categories = if (other >= 0) {
                categories.take(other) + added + categories.drop(other)
            } else {
                categories + added
            }
        }
        return profile.copy(categories = categories, defaultsVersion = VERSION)
    }
}
