package com.thenummus.app.domain

import com.thenummus.app.domain.model.Category
import com.thenummus.app.domain.model.Money
import com.thenummus.app.domain.model.Profile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class ProfileDefaultsTest {

    private fun profile(vararg names: String, version: Int = 0) = Profile(
        5, Money.rupees(50_000), names.mapIndexed { i, n -> Category("c$i", n) }, emptyList(), emptyList(),
        defaultsVersion = version,
    )

    @Test
    fun `existing users get Investments once, before Other`() {
        val up = ProfileDefaults.upgrade(profile("Food", "Other")) { "new" }
        assertEquals(listOf("Food", ProfileDefaults.INVESTMENTS, "Other"), up.categories.map { it.name })
        assertEquals(ProfileDefaults.VERSION, up.defaultsVersion)
        assertSame(up, ProfileDefaults.upgrade(up) { "again" })
    }

    @Test
    fun `a removed Investments category is not added back`() {
        val removed = profile("Food", version = ProfileDefaults.VERSION)
        assertSame(removed, ProfileDefaults.upgrade(removed) { "new" })
    }

    @Test
    fun `an existing category with that name is kept as it is`() {
        val up = ProfileDefaults.upgrade(profile("investments", "Food")) { "new" }
        assertEquals(listOf("investments", "Food"), up.categories.map { it.name })
        assertEquals(ProfileDefaults.VERSION, up.defaultsVersion)
    }

    @Test
    fun `with no Other it goes at the end`() {
        val up = ProfileDefaults.upgrade(profile("Food")) { "new" }
        assertEquals(listOf("Food", ProfileDefaults.INVESTMENTS), up.categories.map { it.name })
    }
}
