package com.thenummus.app.ui.account

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.thenummus.app.data.sync.DriveAccess
import com.thenummus.app.data.sync.GoogleAuth
import com.thenummus.app.data.sync.SignInCancelled
import com.thenummus.app.data.sync.SyncManager
import com.thenummus.app.data.sync.SyncStatus
import com.thenummus.app.ui.format.agoText
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SignInUi(
    val working: Boolean = false,
    val error: String? = null,
    /** Set once sign-in finished: true if a Drive backup was restored. */
    val restored: Boolean? = null,
)

/** Sign in with Google, then Drive access, then restore or upload. Used by onboarding and Settings. */
@HiltViewModel
class SignInViewModel @Inject constructor(
    private val auth: GoogleAuth,
    private val sync: SyncManager,
) : ViewModel() {

    val isConfigured: Boolean get() = auth.isConfigured
    val status: StateFlow<SyncStatus> = sync.status

    private val _ui = MutableStateFlow(SignInUi())
    val ui: StateFlow<SignInUi> = _ui.asStateFlow()

    /** The account waiting on the Drive consent screen. */
    private var pendingEmail: String? = null

    fun signIn(activity: Activity, askConsent: (IntentSenderRequest) -> Unit) {
        _ui.value = SignInUi(working = true)
        viewModelScope.launch {
            try {
                val email = status.value.email ?: auth.signIn(activity)
                when (val access = auth.driveAccess(email)) {
                    is DriveAccess.Granted -> finish(email, access.token)
                    is DriveAccess.NeedsConsent -> {
                        pendingEmail = email
                        askConsent(IntentSenderRequest.Builder(access.intent.intentSender).build())
                    }
                }
            } catch (e: SignInCancelled) {
                _ui.value = SignInUi()
            } catch (e: Exception) {
                _ui.value = SignInUi(error = e.message ?: "Couldn't sign in.")
            }
        }
    }

    fun onConsentResult(ok: Boolean, data: android.content.Intent?) {
        val email = pendingEmail ?: return
        pendingEmail = null
        if (!ok) {
            _ui.value = SignInUi(error = "Drive access is needed to back up your data.")
            return
        }
        viewModelScope.launch {
            try {
                finish(email, auth.tokenFromConsent(data))
            } catch (e: Exception) {
                _ui.value = SignInUi(error = e.message ?: "Couldn't get Drive access.")
            }
        }
    }

    private suspend fun finish(email: String, token: String) {
        val restored = sync.onSignedIn(email, token)
        _ui.value = SignInUi(restored = restored)
    }

    fun syncNow() {
        viewModelScope.launch {
            _ui.value = _ui.value.copy(error = null)
            runCatching { sync.sync() }.onFailure { _ui.value = _ui.value.copy(error = it.message) }
        }
    }

    fun signOut() {
        viewModelScope.launch {
            sync.signOut()
            auth.signOut()
            _ui.value = SignInUi()
        }
    }
}

/** Returns a function that starts sign-in from the current screen, handling the consent screen. */
@Composable
fun rememberSignIn(viewModel: SignInViewModel): () -> Unit {
    val context = LocalContext.current
    val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        viewModel.onConsentResult(result.resultCode == Activity.RESULT_OK, result.data)
    }
    return { context.findActivity()?.let { viewModel.signIn(it) { request -> consent.launch(request) } } }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/** One line for the backup state, e.g. "Backed up to Google Drive · 2 min ago". */
fun backupLine(status: SyncStatus, configured: Boolean, nowMillis: Long): String = when {
    !configured -> "Saved on this phone. Google Drive backup isn't set up in this build."
    status.email == null -> "Saved on this phone only. Sign in to back up to Google Drive."
    status.needsSignIn -> "Backup paused: sign in again in Settings."
    status.running -> "Backing up…"
    status.error != null -> "Backup will retry: ${status.error}"
    status.pending > 0 -> "${status.pending} change${if (status.pending == 1) "" else "s"} waiting to back up"
    status.lastSyncedAt != null -> "Backed up to Google Drive · ${agoText(status.lastSyncedAt, nowMillis)}"
    else -> "Backed up to Google Drive"
}