package com.thenummus.app.data

import com.thenummus.app.data.json.CategoryJson
import com.thenummus.app.data.json.FileNames
import com.thenummus.app.data.json.JsonFileStore
import com.thenummus.app.data.json.ProfileFile
import com.thenummus.app.data.json.UnsupportedSchemaException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class JsonFileStoreTest {

    @get:Rule val tmp = TemporaryFolder()

    private val store by lazy { JsonFileStore(File(tmp.root, "data")) }

    private fun profile(salary: Long) = ProfileFile(
        updatedAt = 1,
        salaryDay = 1,
        salaryPaise = salary,
        categories = listOf(CategoryJson("c1", "Food")),
        paymentMethods = emptyList(),
    )

    @Test
    fun `missing file reads as null`() {
        assertNull(store.read(FileNames.PROFILE, ProfileFile.serializer()))
    }

    @Test
    fun `written file reads back the same`() {
        store.write(FileNames.PROFILE, ProfileFile.serializer(), profile(100))
        assertEquals(profile(100), store.read(FileNames.PROFILE, ProfileFile.serializer()))
    }

    @Test
    fun `overwriting replaces the file and leaves no temporary file`() {
        store.write(FileNames.PROFILE, ProfileFile.serializer(), profile(100))
        store.write(FileNames.PROFILE, ProfileFile.serializer(), profile(200))
        assertEquals(200L, store.read(FileNames.PROFILE, ProfileFile.serializer())!!.salaryPaise)
        assertFalse(File(tmp.root, "data/${FileNames.PROFILE}.tmp").exists())
        assertEquals(listOf(FileNames.PROFILE), store.list())
    }

    @Test
    fun `leftover temporary files are not listed`() {
        store.write(FileNames.PROFILE, ProfileFile.serializer(), profile(100))
        File(tmp.root, "data/balances.json.tmp").writeText("{")
        assertEquals(listOf(FileNames.PROFILE), store.list())
    }

    @Test
    fun `unknown fields from a newer app are ignored`() {
        File(tmp.root, "data").mkdirs()
        File(tmp.root, "data/${FileNames.PROFILE}").writeText(
            """{"schemaVersion":1,"updatedAt":1,"salaryDay":5,"salaryPaise":9,"categories":[],"paymentMethods":[],"theme":"dark"}""",
        )
        assertEquals(5, store.read(FileNames.PROFILE, ProfileFile.serializer())!!.salaryDay)
    }

    @Test(expected = UnsupportedSchemaException::class)
    fun `a file from a newer schema version is refused`() {
        File(tmp.root, "data").mkdirs()
        File(tmp.root, "data/${FileNames.PROFILE}").writeText(
            """{"schemaVersion":99,"updatedAt":1,"salaryDay":5,"salaryPaise":9,"categories":[],"paymentMethods":[]}""",
        )
        store.read(FileNames.PROFILE, ProfileFile.serializer())
    }

    @Test
    fun `ledger file names map to years`() {
        assertEquals("ledger-2026.json", FileNames.ledger(2026))
        assertEquals(2026, FileNames.ledgerYear("ledger-2026.json"))
        assertNull(FileNames.ledgerYear("profile.json"))
    }
}
