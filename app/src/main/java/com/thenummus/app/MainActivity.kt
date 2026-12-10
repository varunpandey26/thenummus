package com.thenummus.app

import android.app.UiModeManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.annotation.RequiresApi
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import com.thenummus.app.data.device.DeviceSettings
import com.thenummus.app.data.json.Appearance
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.thenummus.app.data.lock.AppLock
import com.thenummus.app.data.lock.AuthPurpose
import com.thenummus.app.ui.NummusApp
import com.thenummus.app.ui.lock.Authenticator
import com.thenummus.app.ui.lock.LocalAuthenticator
import com.thenummus.app.ui.lock.LockScreen
import com.thenummus.app.ui.theme.ThenummusTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

// FragmentActivity (a ComponentActivity) because BiometricPrompt needs one.
@AndroidEntryPoint
class MainActivity : FragmentActivity(), Authenticator {

    @Inject lateinit var appLock: AppLock
    @Inject lateinit var deviceSettings: DeviceSettings

    private lateinit var prompt: BiometricPrompt
    private var cancelling = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Created here, not when needed, so a prompt left open across a rotation still reports back.
        prompt = BiometricPrompt(this, ContextCompat.getMainExecutor(this), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = appLock.authSucceeded()

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                // The echo of our own cancelAuthentication(): the new prompt is already up.
                if (cancelling && errorCode == BiometricPrompt.ERROR_CANCELED) {
                    cancelling = false
                    return
                }
                val cancelled = errorCode == BiometricPrompt.ERROR_USER_CANCELED ||
                    errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON ||
                    errorCode == BiometricPrompt.ERROR_CANCELED
                appLock.authFailed(if (cancelled) null else errString.toString())
            }
            // onAuthenticationFailed (a finger not recognised) is left to the prompt, which lets the user retry.
        })

        // Keep the data out of the recent-apps preview while the lock is on.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            lifecycleScope.launch { appLock.enabled.collect { setRecentsScreenshotEnabled(!it) } }
        }

        // Android 12+ can hold the choice itself, so the launch screen and window background match too.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            lifecycleScope.launch {
                deviceSettings.state.map { it.appearance }.distinctUntilChanged().collect { applySystemNightMode(it) }
            }
        }

        if (savedInstanceState == null) takeLink(intent)

        setContent {
            val device by deviceSettings.state.collectAsStateWithLifecycle()
            val dark = Appearance.isDark(device.appearance, isSystemInDarkTheme())
            // Bars follow the app's choice, not just the phone's (the 3-button bar's scrim, mainly).
            DisposableEffect(dark) {
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark },
                    navigationBarStyle = SystemBarStyle.auto(LIGHT_SCRIM, DARK_SCRIM) { dark },
                )
                onDispose {}
            }
            ThenummusTheme(darkTheme = dark) {
                CompositionLocalProvider(LocalAuthenticator provides this) {
                    val locked by appLock.locked.collectAsStateWithLifecycle()
                    Box {
                        // Kept composed underneath, so the screen you were on is still there after unlocking.
                        Box(if (locked) Modifier.clearAndSetSemantics {} else Modifier) { NummusApp() }
                        if (locked) LockScreen(appLock, this@MainActivity)
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        takeLink(intent)
    }

    /** The import and update notifications open their screens (still behind the app lock). */
    private fun takeLink(intent: android.content.Intent?) {
        if (intent?.getBooleanExtra(com.thenummus.app.work.ImportWorker.EXTRA_OPEN_IMPORT, false) == true) {
            intent.removeExtra(com.thenummus.app.work.ImportWorker.EXTRA_OPEN_IMPORT)
            AppLinks.openImport.value = true
        }
        if (intent?.getBooleanExtra(com.thenummus.app.work.UpdateCheckWorker.EXTRA_OPEN_UPDATES, false) == true) {
            intent.removeExtra(com.thenummus.app.work.UpdateCheckWorker.EXTRA_OPEN_UPDATES)
            AppLinks.openUpdates.value = true
        }
    }

    override fun onStart() {
        super.onStart()
        appLock.onShown()
    }

    override fun onStop() {
        super.onStop()
        appLock.onHidden()
    }

    override fun canAuthenticate(): Boolean =
        BiometricManager.from(this).canAuthenticate(AUTHENTICATORS) == BiometricManager.BIOMETRIC_SUCCESS

    override fun authenticate(purpose: AuthPurpose) {
        if (!canAuthenticate()) {
            if (purpose == AuthPurpose.UNLOCK) appLock.unavailable()
            return
        }
        if (appLock.authenticating != null) {
            // A prompt we started can vanish without any callback (seen when the app is left while it's
            // up), which would leave the lock screen dead. Drop it and start again.
            cancelling = true
            prompt.cancelAuthentication()
            appLock.authFailed(null)
        }
        if (!appLock.startAuth(purpose)) return
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(
                when (purpose) {
                    AuthPurpose.ENABLE -> "Turn on app lock"
                    AuthPurpose.CONFIRM -> "Confirm it's you"
                    AuthPurpose.UNLOCK -> "Unlock The Nummus"
                },
            )
            .setSubtitle("Use your fingerprint, face, PIN or pattern")
            .setAllowedAuthenticators(AUTHENTICATORS)
            .build()
        prompt.authenticate(info)
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun applySystemNightMode(appearance: String) {
        val mode = when (appearance) {
            Appearance.LIGHT -> UiModeManager.MODE_NIGHT_NO
            Appearance.DARK -> UiModeManager.MODE_NIGHT_YES
            else -> UiModeManager.MODE_NIGHT_AUTO
        }
        getSystemService(UiModeManager::class.java)?.setApplicationNightMode(mode)
    }

    private companion object {
        // androidx's own default scrims for the 3-button navigation bar.
        val LIGHT_SCRIM = Color.argb(0xe6, 0xFF, 0xFF, 0xFF)
        val DARK_SCRIM = Color.argb(0x80, 0x1b, 0x1b, 0x1b)

        // Weak biometrics or the screen lock: the one combination that works on every Android version we support.
        const val AUTHENTICATORS = BIOMETRIC_WEAK or DEVICE_CREDENTIAL
    }
}
