package com.thenummus.app.ui.lock

import android.content.ActivityNotFoundException
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.thenummus.app.data.lock.AuthPurpose
import com.thenummus.app.ui.components.ButtonStyle
import com.thenummus.app.ui.components.NummusButton
import com.thenummus.app.ui.theme.Nummus
import com.thenummus.app.ui.theme.NummusIcons
import com.thenummus.app.ui.theme.NummusType
import com.thenummus.app.ui.theme.StatusBarIcons

/**
 * "Lock The Nummus?", shown once per phone before Home: after first sign-in or setup, and to people
 * who already use the app with the lock off. Turning it on shows the phone's own check; when that
 * passes, AppLock saves the lock and this screen goes away. "Not now" just marks it answered.
 */
@Composable
fun LockOfferScreen(viewModel: AppLockViewModel = hiltViewModel()) {
    StatusBarIcons(lightIcons = Nummus.colors.isDark)
    val c = Nummus.colors
    val lock = viewModel.lock
    val context = LocalContext.current
    val authenticator = LocalAuthenticator.current
    val message by lock.message.collectAsStateWithLifecycle()
    // Checked again on return from the phone's settings, where a screen lock may just have been set.
    var available by remember { mutableStateOf(authenticator?.canAuthenticate() == true) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { available = authenticator?.canAuthenticate() == true }

    Column(
        Modifier
            .fillMaxSize()
            .background(c.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
        ) {
            Box(Modifier.size(72.dp).clip(CircleShape).background(c.gold), contentAlignment = Alignment.Center) {
                Icon(NummusIcons.Lock, null, tint = c.onGold, modifier = Modifier.size(32.dp))
            }
            Text("Lock The Nummus?", style = NummusType.heading.copy(fontSize = 28.sp), color = c.ink, textAlign = TextAlign.Center)
            Text(
                if (available) {
                    "Ask for your fingerprint, face, PIN or pattern each time the app opens, so no one else can see your money. The Nummus uses your phone's own lock and never stores a PIN."
                } else {
                    "Your phone has no screen lock, so app lock has nothing to check against. Set a PIN, pattern or fingerprint in your phone's settings, then come back here."
                },
                style = NummusType.body, color = c.muted, textAlign = TextAlign.Center,
            )
            message?.let { Text(it, style = NummusType.body, color = c.debtText, textAlign = TextAlign.Center) }
            Spacer(Modifier.size(4.dp))
            Text("You can change this any time in Settings → App lock.", style = NummusType.label, color = c.muted, textAlign = TextAlign.Center)
        }
        if (available) {
            NummusButton(
                "Turn on app lock",
                onClick = { authenticator?.authenticate(AuthPurpose.ENABLE) },
                modifier = Modifier.fillMaxWidth(),
                icon = NummusIcons.Lock,
            )
        } else {
            NummusButton(
                "Open phone settings",
                onClick = {
                    try {
                        context.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS))
                    } catch (_: ActivityNotFoundException) {
                        context.startActivity(Intent(Settings.ACTION_SETTINGS))
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        NummusButton("Not now", onClick = lock::dismissOffer, modifier = Modifier.fillMaxWidth(), style = ButtonStyle.Outline)
    }
}
