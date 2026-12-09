package com.thenummus.app.data.sync

import com.thenummus.app.data.json.JsonFileStore
import com.thenummus.app.data.json.UnsupportedSchemaException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

/** An in-memory appDataFolder. */
class FakeDrive : DriveApi {
    data class Stored(val name: String, val bytes: ByteArray, val updatedAt: Long?)

    val files = linkedMapOf<String, Stored>()
    var uploads = 0
    private var nextId = 0

    override fun list(token: String) = files.map { (id, f) -> RemoteFile(id, f.name, f.updatedAt) }
    override fun download(token: String, id: String) = files.getValue(id).bytes
    override fun upload(token: String, id: String?, name: String, bytes: ByteArray, updatedAt: Long?): RemoteFile {
        uploads++
        val fileId = id ?: "f${++nextId}"
        files[fileId] = Stored(name, bytes, updatedAt)
        return RemoteFile(fileId, name, updatedAt)
    }

    override fun delete(token: String, id: String) {
        files.remove(id)
    }

    fun text(name: String) = files.values.first { it.name == name }.bytes.toString(Charsets.UTF_8)
}

class SyncEngineTest {

    @get:Rule val tmp = TemporaryFolder()

    private val phoneA by lazy { JsonFileStore(File(tmp.root, "a")) }
    private val phoneB by lazy { JsonFileStore(File(tmp.root, "b")) }
    private val drive = FakeDrive()

    private fun JsonFileStore.put(name: String, updatedAt: Long, extra: String = "") =
        writeChecked(name, """{"schemaVersion":1,"updatedAt":$updatedAt$extra}""".toByteArray())

    private fun JsonFileStore.text(name: String) = readBytes(name)!!.toString(Charsets.UTF_8)

    @Test
    fun `a backup made on one phone restores on another`() {
        phoneA.put("profile.json", 100)
        phoneA.put("ledger-2026.json", 120)
        phoneA.put("summary.json", 130)
        val a = SyncEngine(phoneA, drive)
        a.push("t", a.localSyncedFiles())
        assertEquals(setOf("profile.json", "ledger-2026.json"), drive.files.values.map { it.name }.toSet())

        val b = SyncEngine(phoneB, drive)
        assertTrue(b.hasBackup("t"))
        assertEquals(setOf("profile.json", "ledger-2026.json"), b.pull("t"))
        assertEquals(phoneA.text("profile.json"), phoneB.text("profile.json"))
        assertNull(phoneB.readBytes("summary.json"))
    }

    @Test
    fun `the newer copy wins in both directions`() {
        phoneA.put("balances.json", 200, ""","from":"A"""")
        SyncEngine(phoneA, drive).push("t", listOf("balances.json"))

        // B has a newer local copy: pull keeps it, push uploads it.
        phoneB.put("balances.json", 300, ""","from":"B"""")
        val b = SyncEngine(phoneB, drive)
        assertTrue(b.pull("t").isEmpty())
        b.push("t", listOf("balances.json"))
        assertTrue(drive.text("balances.json").contains("\"B\""))

        // A is now older: its push doesn't overwrite, its pull brings B's copy.
        val a = SyncEngine(phoneA, drive)
        val uploadsBefore = drive.uploads
        assertEquals(setOf("balances.json"), a.push("t", listOf("balances.json")))
        assertEquals(uploadsBefore, drive.uploads)
        assertEquals(setOf("balances.json"), a.pull("t"))
        assertTrue(phoneA.text("balances.json").contains("\"B\""))
    }

    @Test
    fun `an upload replaces the same Drive file instead of adding another`() {
        val a = SyncEngine(phoneA, drive)
        phoneA.put("profile.json", 1)
        a.push("t", listOf("profile.json"))
        phoneA.put("profile.json", 2)
        a.push("t", listOf("profile.json"))
        assertEquals(1, drive.files.size)
        assertEquals(2L, drive.files.values.single().updatedAt)
    }

    @Test
    fun `transforms change secrets on the way out and in`() {
        val upper = object : SyncTransform {
            override fun toRemote(local: ByteArray) = local.toString(Charsets.UTF_8).replace("local", "remote").toByteArray()
            override fun toLocal(remote: ByteArray) = remote.toString(Charsets.UTF_8).replace("remote", "local").toByteArray()
        }
        phoneA.put("secrets.json", 5, ""","k":"local"""")
        SyncEngine(phoneA, drive, mapOf("secrets.json" to upper)).push("t", listOf("secrets.json"))
        assertTrue(drive.text("secrets.json").contains("remote"))
        SyncEngine(phoneB, drive, mapOf("secrets.json" to upper)).pull("t")
        assertTrue(phoneB.text("secrets.json").contains("\"local\""))
    }

    @Test
    fun `bad downloads never replace local data`() {
        assertThrows(IOException::class.java) { phoneA.writeChecked("profile.json", "not json".toByteArray()) }
        assertThrows(UnsupportedSchemaException::class.java) {
            phoneA.writeChecked("profile.json", """{"schemaVersion":99,"updatedAt":1}""".toByteArray())
        }
        assertNull(phoneA.readBytes("profile.json"))
    }

    @Test
    fun `a file deleted locally counts as settled`() {
        assertEquals(setOf("ledger-2025.json"), SyncEngine(phoneA, drive).push("t", listOf("ledger-2025.json")))
        assertTrue(drive.files.isEmpty())
    }

    @Test
    fun `deleting the backup keeps only the encrypted key`() {
        listOf("profile.json", "balances.json", "ledger-2026.json", "secrets.json").forEach { phoneA.put(it, 1) }
        val a = SyncEngine(phoneA, drive)
        a.push("t", a.localSyncedFiles())
        a.deleteBackup("t")
        assertEquals(listOf("secrets.json"), drive.files.values.map { it.name })
        assertTrue(!a.hasBackup("t"))
    }
}
