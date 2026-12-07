package com.thenummus.app.data.sync

import android.accounts.Account
import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import kotlinx.coroutines.tasks.await

/** The result of asking for Drive access. */
sealed interface DriveAccess {
    data class Granted(val token: String) : DriveAccess
    /** The user must approve in a Google screen first; only possible from an Activity. */
    data class NeedsConsent(val intent: PendingIntent) : DriveAccess
}

class SignInCancelled : Exception("Sign-in was cancelled.")

/**
 * Sign in with Google (Credential Manager) and Drive access with the drive.appdata scope only
 * (Google's authorization API). [webClientId] comes from local.properties; blank means sign-in
 * isn't set up in this build.
 */
class GoogleAuth(private val context: Context, private val webClientId: String) {

    val isConfigured: Boolean get() = webClientId.isNotBlank()

    /** Shows the Google account picker. Returns the chosen account's email. */
    suspend fun signIn(activity: Activity): String {
        check(isConfigured) { "Google sign-in isn't set up in this build." }
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(GetSignInWithGoogleOption.Builder(webClientId).build())
            .build()
        val result = try {
            CredentialManager.create(activity).getCredential(activity, request)
        } catch (e: GetCredentialCancellationException) {
            throw SignInCancelled()
        } catch (e: GetCredentialException) {
            throw IllegalStateException("Couldn't sign in with Google: ${e.message}", e)
        }
        val credential = result.credential
        if (credential is CustomCredential && credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
            return GoogleIdTokenCredential.createFrom(credential.data).id
        }
        throw IllegalStateException("Google sign-in returned an unexpected credential.")
    }

    /** Asks for a Drive token for [email]. Silent once the user has approved. */
    suspend fun driveAccess(email: String): DriveAccess {
        val request = AuthorizationRequest.builder()
            .setRequestedScopes(listOf(Scope(DRIVE_APPDATA)))
            .setAccount(Account(email, "com.google"))
            .build()
        val result = Identity.getAuthorizationClient(context).authorize(request).await()
        val pending = result.pendingIntent
        return if (result.hasResolution() && pending != null) {
            DriveAccess.NeedsConsent(pending)
        } else {
            DriveAccess.Granted(result.accessToken ?: error("Google returned no Drive token."))
        }
    }

    /** Reads the token after the consent screen returns. */
    fun tokenFromConsent(data: Intent?): String =
        Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(data).accessToken
            ?: error("Drive access wasn't granted.")

    suspend fun signOut() {
        runCatching { CredentialManager.create(context).clearCredentialState(ClearCredentialStateRequest()) }
    }

    private companion object {
        const val DRIVE_APPDATA = "https://www.googleapis.com/auth/drive.appdata"
    }
}
