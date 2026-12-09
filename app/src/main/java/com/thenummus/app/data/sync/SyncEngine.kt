package com.thenummus.app.data.sync

import com.thenummus.app.data.json.FileNames
import com.thenummus.app.data.json.JsonFileStore

/** Changes a file on its way to or from Drive. Used for secrets.json, whose key is encrypted per phone. */
interface SyncTransform {
    fun toRemote(local: ByteArray): ByteArray
    fun toLocal(remote: ByteArray): ByteArray
}

/**
 * Moves whole files between the phone and the hidden Drive folder. Each file carries its own
 * `updatedAt`; whichever copy is newer wins, file by file (TECH.md, "Sync rules").
 */
class SyncEngine(
    private val store: JsonFileStore,
    private val api: DriveApi,
    private val transforms: Map<String, SyncTransform> = emptyMap(),
) {

    /** Downloads every synced file that is newer on Drive (or missing here). Returns the names written. */
    fun pull(token: String): Set<String> {
        val written = linkedSetOf<String>()
        for (remote in api.list(token).filter { FileNames.isSynced(it.name) }) {
            val local = store.updatedAt(remote.name)
            val remoteAt = remote.updatedAt ?: continue
            if (local != null && local >= remoteAt) continue
            val bytes = api.download(token, remote.id)
            store.writeChecked(remote.name, transforms[remote.name]?.toLocal(bytes) ?: bytes)
            written += remote.name
        }
        return written
    }

    /**
     * Uploads [names] unless Drive already has a newer copy (that one is pulled instead).
     * Returns the names that are now settled: uploaded, newer on Drive, or gone locally.
     */
    fun push(token: String, names: Collection<String>): Set<String> {
        if (names.isEmpty()) return emptySet()
        val remote = api.list(token).associateBy { it.name }
        val done = linkedSetOf<String>()
        for (name in names.filter(FileNames::isSynced).distinct()) {
            val bytes = store.readBytes(name)
            if (bytes == null) {
                done += name
                continue
            }
            val localAt = store.updatedAt(name)
            val existing = remote[name]
            if (existing?.updatedAt != null && localAt != null && existing.updatedAt > localAt) {
                done += name
                continue
            }
            api.upload(token, existing?.id, name, transforms[name]?.toRemote(bytes) ?: bytes, localAt)
            done += name
        }
        return done
    }

    /** Deletes the Drive copies of the user's data. The encrypted Gemini key (secrets.json) stays. */
    fun deleteBackup(token: String) {
        for (remote in api.list(token)) {
            if (remote.name != FileNames.SECRETS) api.delete(token, remote.id)
        }
    }

    /** True if Drive holds a backup of this app's data (a profile). */
    fun hasBackup(token: String): Boolean = api.list(token).any { it.name == FileNames.PROFILE }

    /** Every synced file on this phone, for a full upload after first sign-in. */
    fun localSyncedFiles(): List<String> = store.list().filter(FileNames::isSynced)
}
