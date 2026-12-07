package com.thenummus.app.ui.onboarding

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.thenummus.app.ui.account.SignInUi
import com.thenummus.app.ui.account.SignInViewModel
import com.thenummus.app.ui.account.rememberSignIn
import com.thenummus.app.ui.components.CoinMark
import com.thenummus.app.ui.components.NummusButton
import com.thenummus.app.ui.components.SurfaceCard
import com.thenummus.app.ui.format.dayMonth
import com.thenummus.app.ui.format.formatRupees
import com.thenummus.app.ui.theme.Nummus
import com.thenummus.app.ui.theme.NummusIcons
import com.thenummus.app.ui.theme.NummusType
import com.thenummus.app.ui.theme.StatusBarIcons

@Composable
fun OnboardingFlow(signIn: SignInViewModel = hiltViewModel()) {
    var onSetup by rememberSaveable { mutableStateOf(false) }
    val signInUi by signIn.ui.collectAsStateWithLifecycle()
    // Signed in with no backup to restore: carry on to salary setup. (A restore loads the data and
    // the app leaves onboarding by itself.)
    LaunchedEffect(signInUi.restored) { if (signInUi.restored == false) onSetup = true }
    if (onSetup) {
        BackHandler { onSetup = false }
        SetupScreen()
    } else {
        WelcomeScreen(signIn, signInUi, onContinue = { onSetup = true })
    }
}

@Composable
private fun WelcomeScreen(signIn: SignInViewModel, signInUi: SignInUi, onContinue: () -> Unit) {
    StatusBarIcons(lightIcons = true)
    val c = Nummus.colors
    val startSignIn = rememberSignIn(signIn)
    Column(
        Modifier
            .fillMaxSize()
            .background(c.header)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 24.dp),
    ) {
        Column(
            Modifier.weight(1f).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
        ) {
            CoinMark(140.dp)
            Text("thenummus", style = NummusType.display.copy(fontSize = 40.sp), color = Color.White)
            Text(
                "See what's left of your salary, every day. It fills back to 100% on payday.",
                style = NummusType.body.copy(fontSize = 17.sp, lineHeight = 25.sp),
                color = c.onPrimaryMuted,
                textAlign = TextAlign.Center,
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Feature(NummusIcons.Repeat, "Resets on your salary day, every month")
            Feature(NummusIcons.Cloud, "Backed up to your own Google Drive")
            Feature(NummusIcons.Lock, "No servers. Your data stays yours.")
        }
        Spacer(Modifier.height(28.dp))
        val configured = signIn.isConfigured
        WhiteButton(
            text = when {
                !configured -> "Get started"
                signInUi.working -> "Signing in…"
                else -> "Continue with Google"
            },
            enabled = !signInUi.working,
            onClick = if (configured) startSignIn else onContinue,
        )
        Spacer(Modifier.height(12.dp))
        when {
            !configured -> Text(
                "Google sign-in isn't set up in this build, so data stays on this phone.",
                style = NummusType.label, color = c.onPrimaryMuted, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            signInUi.error != null -> Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                Text(signInUi.error, style = NummusType.label, color = c.gold, textAlign = TextAlign.Center)
                Text(
                    "Continue without backup",
                    style = NummusType.chip.copy(fontWeight = FontWeight.Bold), color = Color.White,
                    modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable(role = Role.Button, onClick = onContinue).padding(10.dp),
                )
            }
            else -> Text(
                "Signing in restores your data if you've used thenummus before.",
                style = NummusType.label, color = c.onPrimaryMuted, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun WhiteButton(text: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(Color.White.copy(alpha = if (enabled) 1f else 0.7f))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = NummusType.title, color = Nummus.colors.onGold)
    }
}

@Composable
private fun Feature(icon: ImageVector, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(36.dp).clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, null, tint = Nummus.colors.gold, modifier = Modifier.size(18.dp)) }
        Spacer(Modifier.width(12.dp))
        Text(text, style = NummusType.body, color = Color(0xFFE8E5FF))
    }
}

@Composable
private fun SetupScreen(viewModel: SetupViewModel = hiltViewModel()) {
    StatusBarIcons(lightIcons = Nummus.colors.isDark)
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val c = Nummus.colors
    Column(
        Modifier
            .fillMaxSize()
            .background(c.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text("Tell us about your salary", style = NummusType.heading.copy(fontSize = 28.sp), color = c.ink)
            Text("This sets your 100%. You can change both later in Profile.", style = NummusType.body, color = c.muted)

            SurfaceCard(Modifier.fillMaxWidth(), padding = 18) {
                Text("Monthly salary", style = NummusType.label, color = c.muted)
                Row(verticalAlignment = Alignment.Bottom) {
                    Text("₹", style = NummusType.amountLarge.copy(fontSize = 26.sp), color = c.muted)
                    Spacer(Modifier.width(6.dp))
                    BasicTextField(
                        value = ui.salaryText,
                        onValueChange = viewModel::onSalaryChange,
                        textStyle = NummusType.display.copy(fontSize = 34.sp, color = c.ink),
                        cursorBrush = SolidColor(c.primary),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Monthly salary in rupees" },
                    )
                }
                Box(Modifier.fillMaxWidth().height(2.dp).background(c.primary))
            }

            SurfaceCard(Modifier.fillMaxWidth(), padding = 18) {
                Text("Salary day of the month", style = NummusType.label, color = c.muted)
                DayGrid(selected = ui.salaryDay, onSelect = viewModel::onDayChange)
                Text("Picked 29–31? In shorter months the cycle starts on the last day.", style = NummusType.label, color = c.muted)
            }

            ui.preview?.let { p ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(c.primarySoft).padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(40.dp).clip(RoundedCornerShape(20.dp)).background(c.gold))
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text("First cycle: ${p.start.dayMonth()} – ${p.end.dayMonth()}", style = NummusType.bodyStrong, color = c.ink)
                        Text("${p.salary.formatRupees()} = 100%. Next reset ${p.end.plusDays(1).dayMonth()}.", style = NummusType.body, color = c.muted)
                    }
                }
            }
            ui.error?.let { Text(it, style = NummusType.body, color = c.debtText) }
        }
        NummusButton("Start tracking", viewModel::submit, Modifier.fillMaxWidth(), enabled = ui.canSubmit && !ui.saving)
    }
}

@Composable
internal fun DayGrid(selected: Int?, onSelect: (Int) -> Unit) {
    val c = Nummus.colors
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        (1..31).chunked(7).forEach { week ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                week.forEach { day ->
                    val on = day == selected
                    Box(
                        Modifier
                            .weight(1f)
                            .height(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (on) c.primary else c.background)
                            .selectable(on, role = Role.RadioButton) { onSelect(day) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("$day", style = NummusType.chip.copy(fontSize = 14.sp), color = if (on) c.onPrimary else c.ink)
                    }
                }
                repeat(7 - week.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}
