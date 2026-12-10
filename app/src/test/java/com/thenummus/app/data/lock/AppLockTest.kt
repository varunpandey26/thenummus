package com.thenummus.app.data.lock

import com.thenummus.app.data.device.DeviceSettings
import com.thenummus.app.data.json.FileNames
import com.thenummus.app.data.json.JsonFileStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AppLockTest {

    @get:Rule val tmp = TemporaryFolder()

    private var time = 0L
    private fun lock() = AppLock(DeviceSettings(JsonFileStore(tmp.root))) { time }

    @Test
    fun `off by default, and nothing locks`() {
        val lock = lock()
        assertFalse(lock.enabled.value)
        lock.onHidden()
        time += 10 * 60_000
        lock.onShown()
        assertFalse(lock.locked.value)
    }

    @Test
    fun `turning on needs a successful check, and the next launch starts locked`() {
        val lock = lock()
        assertTrue(lock.startAuth(AuthPurpose.ENABLE))
        lock.authFailed(null)
        assertFalse(lock.enabled.value)

        lock.startAuth(AuthPurpose.ENABLE)
        lock.authSucceeded()
        assertTrue(lock.enabled.value)
        assertFalse(lock.locked.value)

        val relaunched = lock()
        assertTrue(relaunched.enabled.value)
        assertTrue(relaunched.locked.value)
        relaunched.startAuth(AuthPurpose.UNLOCK)
        relaunched.authSucceeded()
        assertFalse(relaunched.locked.value)
    }

    @Test
    fun `the lock offer is answered by Not now or by turning the lock on, and stays answered`() {
        val settings = DeviceSettings(JsonFileStore(tmp.root))
        assertFalse(settings.state.value.lockOffered)
        AppLock(settings) { time }.dismissOffer()
        assertTrue(DeviceSettings(JsonFileStore(tmp.root)).state.value.lockOffered)
        assertFalse(settings.state.value.appLock)

        val other = TemporaryFolder().apply { create() }
        val fresh = DeviceSettings(JsonFileStore(other.root))
        val lock = AppLock(fresh) { time }
        lock.startAuth(AuthPurpose.ENABLE)
        lock.authSucceeded()
        lock.disable()
        // Turned off later in Settings: the offer doesn't come back.
        assertTrue(fresh.state.value.lockOffered)
        assertFalse(fresh.state.value.appLock)
        other.delete()
    }

    @Test
    fun `locks only after the app has been away for the grace period`() {
        val lock = lock()
        lock.startAuth(AuthPurpose.ENABLE)
        lock.authSucceeded()

        lock.onHidden()
        time += AppLock.GRACE_MILLIS - 1
        lock.onShown()
        assertFalse(lock.locked.value)

        lock.onHidden()
        time += AppLock.GRACE_MILLIS
        lock.onShown()
        assertTrue(lock.locked.value)
    }

    @Test
    fun `the PIN screen hiding the app doesn't lock it again`() {
        val lock = lock()
        lock.startAuth(AuthPurpose.ENABLE)
        lock.authSucceeded()

        assertTrue(lock.startAuth(AuthPurpose.UNLOCK))
        assertFalse("a second prompt isn't stacked", lock.startAuth(AuthPurpose.UNLOCK))
        lock.onHidden()
        time += 5 * 60_000
        lock.onShown()
        lock.authSucceeded()
        assertFalse(lock.locked.value)
    }

    @Test
    fun `errors are shown, cancelling is not, and turning off clears everything`() {
        val lock = lock()
        lock.startAuth(AuthPurpose.ENABLE)
        lock.authSucceeded()
        lock.startAuth(AuthPurpose.UNLOCK)
        lock.authFailed("Too many attempts. Try again later.")
        assertEquals("Too many attempts. Try again later.", lock.message.value)
        lock.startAuth(AuthPurpose.UNLOCK)
        assertNull(lock.message.value)

        lock.disable()
        assertFalse(lock.enabled.value)
        assertFalse(lock().enabled.value)
        assertTrue(FileNames.DEVICE in JsonFileStore(tmp.root).list())
        assertFalse("app lock stays on this phone", FileNames.isSynced(FileNames.DEVICE))
    }
}
