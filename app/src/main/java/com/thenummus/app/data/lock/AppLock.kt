package com.thenummus.app.data.lock

import com.thenummus.app.data.device.DeviceSettings
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

/** Why the phone's own unlock (fingerprint, face, PIN or pattern) is being asked for. CONFIRM: before something serious, like deleting data. */
enum class AuthPurpose { UNLOCK, ENABLE, CONFIRM }

/**
 * App lock. When on, the app is locked at launch and after it has been out of sight for
 * [GRACE_MILLIS], and only the phone's own unlock opens it. The app never stores a PIN.
 * The setting is kept per phone (device.json) and is not backed up.
 *
 * @param now a clock that keeps running while the phone sleeps (SystemClock.elapsedRealtime).
 */
class AppLock(
    private val settings: DeviceSettings,
    private val now: () -> Long,
) {
    private val _enabled = MutableStateFlow(settings.state.value.appLock)
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    private val _locked = MutableStateFlow(_enabled.value)
    val locked: StateFlow<Boolean> = _locked.asStateFlow()

    /** Shown under the unlock button or the Settings switch, e.g. "Too many attempts". */
    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    /** Set while the system prompt is up. The PIN screen hides the app, which must not lock it again. */
    var authenticating: AuthPurpose? = null
        private set

    private var hiddenAt: Long? = null

    /** Each time a CONFIRM check passes. */
    private val _confirmed = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val confirmed: SharedFlow<Unit> = _confirmed.asSharedFlow()

    fun onHidden() {
        if (_enabled.value && authenticating == null) hiddenAt = now()
    }

    fun onShown() {
        val at = hiddenAt ?: return
        hiddenAt = null
        if (_enabled.value && now() - at >= GRACE_MILLIS) _locked.value = true
    }

    /** Returns false if a prompt is already up. */
    fun startAuth(purpose: AuthPurpose): Boolean {
        if (authenticating != null) return false
        authenticating = purpose
        _message.value = null
        return true
    }

    fun authSucceeded() {
        when (authenticating) {
            AuthPurpose.ENABLE -> save(true)
            AuthPurpose.CONFIRM -> _confirmed.tryEmit(Unit)
            AuthPurpose.UNLOCK, null -> Unit
        }
        authenticating = null
        _locked.value = false
    }

    /** [message] is null when the user just cancelled. */
    fun authFailed(message: String?) {
        authenticating = null
        _message.value = message
    }

    /**
     * The phone has no screen lock any more, so there is nothing to check against. Lets the user
     * in rather than locking them out of their own data; Settings explains why the lock is idle.
     */
    fun unavailable() {
        authenticating = null
        _locked.value = false
    }

    fun disable() {
        save(false)
        _locked.value = false
        _message.value = null
    }

    /** "Not now" on the Lock The Nummus? screen. It isn't shown again on this phone. */
    fun dismissOffer() {
        settings.update { it.copy(lockOffered = true) }
    }

    private fun save(on: Boolean) {
        // Any choice made in Settings also answers the offer, so turning the lock off doesn't bring it up.
        settings.update { it.copy(appLock = on, lockOffered = true) }
        _enabled.value = on
    }

    companion object {
        /** Switching away briefly (to copy a UPI reference, say) doesn't lock the app. */
        const val GRACE_MILLIS = 30_000L
    }
}
