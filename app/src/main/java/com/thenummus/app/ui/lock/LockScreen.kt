package com.thenummus.app.ui.lock

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.thenummus.app.data.lock.AppLock
import com.thenummus.app.data.lock.AuthPurpose
import com.thenummus.app.ui.settings.GroupLabel
import com.thenummus.app.ui.settings.SettingsGroup
import com.thenummus.app.ui.settings.SettingsSwitchRow
import com.thenummus.app.ui.theme.Nummus
import com.thenummus.app.ui.theme.NummusIcons
import com.thenummus.app.ui.theme.NummusType
import com.thenummus.app.ui.theme.StatusBarIcons
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

/** Shows the phone's own unlock prompt. Provided by the activity. */
interface Authenticator {
    /** False when the phone has no screen lock (or no way to check one). */
    fun canAuthenticate(): Boolean
    fun authenticate(purpose: AuthPurpose)
}

val LocalAuthenticator = staticCompositionLocalOf<Authenticator?> { null }

@HiltViewModel
class AppLockViewModel @Inject constructor(val lock: AppLock) : ViewModel()

/** Covers the app until the phone's own unlock succeeds. Asks once on its own when it appears. */
@Composable
fun LockScreen(lock: AppLock, authenticator: Authenticator) {
    val c = Nummus.colors
    StatusBarIcons(lightIcons = c.isDark)
    val message by lock.message.collectAsStateWithLifecycle()
    // Ask on its own each time the app comes to the front, unless a prompt is already up (coming back
    // from the PIN screen also resumes the app, and must not restart the check).
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (lock.authenticating == null) authenticator.authenticate(AuthPurpose.UNLOCK)
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(c.background)
            // Takes every touch, so nothing underneath can be tapped.
            .pointerInput(Unit) {}
            .systemBarsPadding()
            .padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(72.dp).clip(CircleShape).background(c.gold), contentAlignment = Alignment.Center) {
                Icon(NummusIcons.Lock, null, tint = c.onGold, modifier = Modifier.size(32.dp))
            }
            Text("The Nummus is locked", style = NummusType.heading, color = c.ink)
            Text(
                message ?: "Use your fingerprint, face, PIN or pattern to open it.",
                style = NummusType.body, color = if (message != null) c.debtText else c.muted, textAlign = TextAlign.Center,
            )
            Box(
                Modifier
                    .padding(top = 12.dp)
                    .fillMaxWidth()
                    .height(52.dp)
                    .clip(CircleShape)
                    .background(c.primary)
                    .clickable(role = Role.Button) { authenticator.authenticate(AuthPurpose.UNLOCK) },
                contentAlignment = Alignment.Center,
            ) {
                Text("Unlock", style = NummusType.bodyStrong, color = c.onPrimary)
            }
        }
    }
}

/** The "Security" group in Settings. */
@Composable
fun SecurityGroup(viewModel: AppLockViewModel = hiltViewModel()) {
    val c = Nummus.colors
    val lock = viewModel.lock
    val authenticator = LocalAuthenticator.current ?: return
    val enabled by lock.enabled.collectAsStateWithLifecycle()
    val message by lock.message.collectAsStateWithLifecycle()
    val available = authenticator.canAuthenticate()

    GroupLabel(
        "Security", NummusIcons.Shield,
        if (enabled) "Asks for your fingerprint, face, PIN or pattern when you open the app."
        else "Ask for your phone's fingerprint, face, PIN or pattern when you open the app. The Nummus never stores a PIN.",
    )
    SettingsGroup(listOf({
        SettingsSwitchRow("App lock", enabled) { on ->
            when {
                !on -> lock.disable()
                available -> authenticator.authenticate(AuthPurpose.ENABLE)
            }
        }
    }))
    // Only something to act on stays under the group; the explanation is behind the eye.
    val warning = when {
        message != null -> message
        !available && enabled -> "Your phone has no screen lock, so app lock can't check it's you. Set one in your phone's settings."
        !available -> "Set a screen lock (PIN, pattern or fingerprint) on your phone first."
        else -> null
    }
    if (warning != null) {
        Text(warning, style = NummusType.label, color = c.debtText, modifier = Modifier.padding(horizontal = 4.dp))
    }
}
