package com.thenummus.app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import com.thenummus.app.ui.update.UpdatesSection
import kotlinx.coroutines.delay
import com.thenummus.app.BuildConfig
import com.thenummus.app.ui.components.CoinMark
import com.thenummus.app.ui.theme.StatusBarIcons
import com.thenummus.app.ui.components.SurfaceCard
import com.thenummus.app.ui.components.TitleHeader
import com.thenummus.app.ui.theme.Nummus
import com.thenummus.app.ui.theme.NummusIcons
import com.thenummus.app.ui.theme.NummusType

private const val SITE = "https://vrwebdevs.com"

private data class Promise(val icon: ImageVector, val title: String, val text: String)

/**
 * Why the app exists, what it promises about privacy, and who made it (IDEA 4.12). Every line must
 * stay true of the app as built: change it when what the app does changes.
 */
private val promises = listOf(
    Promise(
        NummusIcons.Cloud, "Your data lives in your own Google account",
        "It's kept on your phone and backed up to a hidden app folder in your Google Drive. We run no servers of our own. We have no copy, no database of users, and no way to see your money even if we wanted to.",
    ),
    Promise(
        NummusIcons.Document, "We can't see your other Drive files",
        "The app asks Google only for its own private app folder. Nothing else in your Drive, Gmail or Photos.",
    ),
    Promise(
        NummusIcons.Shield, "We don't read your SMS, emails or notifications",
        "No inbox scanning, no bank messages, no \"read all notifications\" access. You log what you spend, so nothing is read behind your back.",
    ),
    Promise(
        NummusIcons.Card, "No bank logins, no card numbers, no passwords",
        "The app never asks for them and never connects to your bank.",
    ),
    Promise(
        NummusIcons.Close, "No ads, no trackers, no analytics",
        "There's no advertising or analytics code in the app, and no profile of you is built. Nothing is sold, because nothing is collected.",
    ),
    Promise(
        NummusIcons.Sparkle, "Your AI, your key",
        "Gemini is optional and runs on your own free Gemini key, straight from your phone to Google. The key is encrypted on your phone and synced only to your own Drive app folder. No middleman sees your spending.",
    ),
    Promise(
        NummusIcons.Lock, "Locked behind your fingerprint",
        "The optional app lock uses your phone's own fingerprint, face or PIN. The home-screen widgets only add spends and never show your balance, and reminders hide amounts on the lock screen.",
    ),
    Promise(
        NummusIcons.Alert, "Delete means delete",
        "Delete a date range or everything, from your phone and your Drive backup, whenever you want.",
    ),
    Promise(
        NummusIcons.Globe, "Location only when it has to, and only the country",
        "Used only if your phone has no mobile network while abroad, and only after you allow it, to work out which currency you're spending. The location is never stored or sent anywhere by the app.",
    ),
)

private val leaves = listOf(
    "Your finance data" to "your own Google Drive app folder, when you're signed in.",
    "The day's spending summary" to "Google Gemini, under your key, only if you turned AI on.",
    "A plain request for today's exchange rates" to "open.er-api.com. Nothing about you is in it.",
    "A check for a new version of the app" to "GitHub, once a day. Nothing about you is in it.",
)

private val reasons = listOf(
    "Built around your salary, not the calendar" to "Cycles run from payday to payday, so \"this month\" means your money.",
    "One number that matters" to "The 100% meter shows how much of your salary is left at a glance.",
    "Savings and Debt that carry over" to "What you don't spend goes to Savings; overspending is tracked as Debt, honestly.",
    "Credit cards done right" to "Card spends count when you spend, not when the bill is paid.",
    "Payments, insurance and renewals" to "Remembered for you, with a heads-up before they're due.",
    "Or just track your spending" to "If you don't want a salary budget.",
    "A money coach, not a chatbot" to "A short daily note that praises good habits (SIPs, gold, investments) and points out where money slips away.",
    "Bring your old spreadsheet" to "Import it in one go.",
    "Any currency, and abroad too" to "See what's left in the local currency, log spends in it, and check live market rates.",
    "Home-screen widgets" to "Log a spend in seconds, without opening the app. See Settings → Widgets to add them.",
    "Works offline" to "Logging, budgets and history need no internet; backup catches up when you're back. Only AI and fresh exchange rates need a connection.",
    "Change phones, lose nothing" to "Sign in and it's all back.",
)

@Composable
fun AboutScreen(onBack: () -> Unit, toUpdates: Boolean = false) {
    StatusBarIcons(lightIcons = true)
    val c = Nummus.colors
    val uri = LocalUriHandler.current
    val updatesAt = remember { BringIntoViewRequester() }
    // Opened from the update card or notification: go straight to App updates.
    LaunchedEffect(toUpdates) { if (toUpdates) { delay(300); updatesAt.bringIntoView() } }

    Column(Modifier.fillMaxSize()) {
        TitleHeader("About", onBack = onBack)

        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // The brand block scrolls with the page, so the text gets the screen.
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(c.primary).padding(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CoinMark(44.dp)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text("The Nummus", style = NummusType.title.copy(fontSize = 24.sp, fontWeight = FontWeight.ExtraBold), color = Color.White)
                        Text("Version ${BuildConfig.VERSION_NAME}", style = NummusType.label, color = c.onPrimaryMuted)
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    "Your salary, down to the last rupee. Your data, never anyone else's.",
                    style = NummusType.body.copy(fontWeight = FontWeight.SemiBold, fontStyle = FontStyle.Italic),
                    color = Color.White,
                )
            }

            Heading("Why we're here")
            SurfaceCard(Modifier.fillMaxWidth()) {
                Text(
                    "Most money apps want something from you: your SMS inbox, your bank login, your email, your attention for ads, or your data to sell. We think that's backwards.",
                    style = NummusType.body, color = c.ink,
                )
                Text(
                    "The Nummus is built on a simple idea: your salary is a full tank at the start of every cycle, and you should always know how much of it is left. No feeds, no ads, no upsells. Just you, your money, and the truth about where it goes.",
                    style = NummusType.body, color = c.ink,
                )
            }

            Heading("Your privacy, in plain words")
            promises.forEach { PromiseCard(it) }

            Heading("What leaves your phone")
            SurfaceCard(Modifier.fillMaxWidth()) {
                leaves.forEach { (what, where) ->
                    Column {
                        Text(what, style = NummusType.bodyStrong, color = c.ink)
                        Text("→ $where", style = NummusType.body, color = c.muted)
                    }
                }
                Text("That's all.", style = NummusType.bodyStrong, color = c.primary)
            }

            Heading("Why people choose The Nummus")
            SurfaceCard(Modifier.fillMaxWidth()) {
                reasons.forEach { (title, text) ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(NummusIcons.Check, null, tint = c.savingsText, modifier = Modifier.size(18.dp).padding(top = 2.dp))
                        Column {
                            Text(title, style = NummusType.bodyStrong, color = c.ink)
                            Text(text, style = NummusType.body, color = c.muted)
                        }
                    }
                }
            }

            Column(Modifier.bringIntoViewRequester(updatesAt), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Heading("App updates")
                UpdatesSection()
            }

            Heading("Built by VR Web Devs")
            SurfaceCard(Modifier.fillMaxWidth()) {
                Text(
                    "The Nummus is designed and built by VR Web Devs, a small team that makes software the way we'd want to use it: simple, honest and respectful of your data.",
                    style = NummusType.body, color = c.ink,
                )
                Row(
                    Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(c.primarySoft)
                        .clickable(role = Role.Button, onClickLabel = "Open vrwebdevs.com") { uri.openUri(SITE) }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("vrwebdevs.com", style = NummusType.bodyStrong, color = c.onPrimarySoft)
                    Spacer(Modifier.width(4.dp))
                    Icon(NummusIcons.Chevron, null, tint = c.onPrimarySoft, modifier = Modifier.size(16.dp))
                }
            }

            Text(
                "Made with care by VR Web Devs · Version ${BuildConfig.VERSION_NAME}",
                style = NummusType.label, color = c.muted,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
    }
}

@Composable
private fun Heading(text: String) {
    Text(
        text, style = NummusType.title, color = Nummus.colors.ink,
        modifier = Modifier.padding(top = 8.dp).semantics { heading() },
    )
}

@Composable
private fun PromiseCard(p: Promise) {
    val c = Nummus.colors
    SurfaceCard(Modifier.fillMaxWidth(), padding = 14) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(c.primarySoft),
                contentAlignment = Alignment.Center,
            ) {
                Icon(p.icon, null, tint = c.onPrimarySoft, modifier = Modifier.size(20.dp))
            }
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(p.title, style = NummusType.bodyStrong, color = c.ink)
                Text(p.text, style = NummusType.body, color = c.muted)
            }
        }
    }
}
