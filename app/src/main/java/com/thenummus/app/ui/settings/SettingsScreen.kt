package com.thenummus.app.ui.settings

import com.thenummus.app.domain.HomeCurrency
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.thenummus.app.data.FinanceData
import com.thenummus.app.data.FinanceRepository
import com.thenummus.app.data.FinanceState
import com.thenummus.app.data.ai.AiRepository
import com.thenummus.app.data.ai.AiSettings
import com.thenummus.app.domain.model.Money
import com.thenummus.app.domain.model.sum
import com.thenummus.app.ui.account.SignInViewModel
import com.thenummus.app.ui.account.backupLine
import com.thenummus.app.ui.account.rememberSignIn
import com.thenummus.app.ui.components.SurfaceCard
import com.thenummus.app.ui.components.TitleHeader
import com.thenummus.app.ui.format.formatMoney
import com.thenummus.app.ui.format.ordinal
import com.thenummus.app.ui.lock.SecurityGroup
import com.thenummus.app.ui.theme.Nummus
import com.thenummus.app.ui.theme.NummusIcons
import com.thenummus.app.ui.theme.NummusType
import com.thenummus.app.ui.theme.Radius
import com.thenummus.app.ui.theme.StatusBarIcons
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject
import com.thenummus.app.ui.deductions.dueText

data class SettingsUi(
    val profileTitle: String,
    val salaryLine: String,
    val modeLabel: String,
    val categoryCount: Int,
    val methodCount: Int,
    /** Fixed deductions and recurring items, e.g. "6 items". */
    val recurringValue: String,
    /** The next recurring item due, e.g. "Next: Bike insurance runs out in 12 days"; null when none. */
    val recurringNext: String?,
) {
    companion object {
        fun from(data: FinanceData, today: LocalDate = LocalDate.now()): SettingsUi {
            val p = data.profile
            return SettingsUi(
                profileTitle = if (p.isTracking) "Profile & limit" else "Profile & salary",
                salaryLine = when {
                    !p.isTracking -> "${p.salary.formatMoney()} on the ${ordinal(p.salaryDay)}"
                    p.monthlyLimit != null -> "Limit ${p.monthlyLimit.formatMoney()} a month"
                    else -> "No monthly limit"
                },
                modeLabel = if (p.isTracking) "Just tracking" else "By salary",
                categoryCount = p.categories.count { !it.archived },
                methodCount = p.paymentMethods.count { !it.archived },
                recurringValue = (p.fixedDeductions.size + p.recurring.size).let { if (it == 0) "None" else "$it ${if (it == 1) "item" else "items"}" },
                recurringNext = p.recurring.minByOrNull { it.nextDate }?.let { "Next: ${it.name} ${dueText(it, today)}." },
            )
        }
    }
}

@HiltViewModel
class SettingsViewModel @Inject constructor(
    repository: FinanceRepository,
    private val ai: AiRepository,
    private val device: com.thenummus.app.data.device.DeviceSettings,
) : ViewModel() {
    val showAbroadCard: StateFlow<Boolean> = device.state.map { it.showAbroadCard }
        .stateIn(viewModelScope, SharingStarted.Eagerly, device.state.value.showAbroadCard)

    fun setShowAbroadCard(on: Boolean) = device.update { it.copy(showAbroadCard = on) }

    val ui: StateFlow<SettingsUi?> = repository.state
        .map { (it as? FinanceState.Ready)?.data?.let(SettingsUi::from) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val aiSettings: StateFlow<AiSettings> = ai.settings

    private val _keyStatus = MutableStateFlow<Pair<Boolean, String?>>(false to null)
    /** (checking the key, error) for the key dialog. */
    val keyStatus: StateFlow<Pair<Boolean, String?>> = _keyStatus.asStateFlow()

    init {
        viewModelScope.launch { runCatching { ai.load() } }
    }

    fun saveKey(key: String, onDone: () -> Unit) {
        _keyStatus.value = true to null
        viewModelScope.launch {
            runCatching { ai.saveKey(key) }
                .onSuccess { _keyStatus.value = false to null; onDone() }
                .onFailure { _keyStatus.value = false to (it.message ?: "Couldn't check the key.") }
        }
    }

    fun removeKey(onDone: () -> Unit) {
        viewModelScope.launch { runCatching { ai.removeKey() }.onSuccess { onDone() } }
    }

    fun clearKeyError() {
        _keyStatus.value = false to null
    }

    fun setSummaryEnabled(enabled: Boolean) {
        viewModelScope.launch { runCatching { ai.setSummaryEnabled(enabled) } }
    }
}

/** Where each Settings row leads. */
class SettingsNav(
    val back: () -> Unit,
    val profile: () -> Unit,
    val exchange: () -> Unit,
    val categories: () -> Unit,
    val paymentMethods: () -> Unit,
    val deductions: () -> Unit,
    val export: () -> Unit,
    val import: () -> Unit,
    val mode: () -> Unit,
    val about: () -> Unit = {},
    val widgets: () -> Unit = {},
)

@Composable
fun SettingsScreen(nav: SettingsNav, viewModel: SettingsViewModel = hiltViewModel()) {
    StatusBarIcons(lightIcons = true)
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val ai by viewModel.aiSettings.collectAsStateWithLifecycle()
    val keyStatus by viewModel.keyStatus.collectAsStateWithLifecycle()
    val showAbroad by viewModel.showAbroadCard.collectAsStateWithLifecycle()
    var editingKey by rememberSaveable { mutableStateOf(false) }
    var showingKeyHelp by rememberSaveable { mutableStateOf(false) }
    val s = ui ?: return
    val c = Nummus.colors

    Column(Modifier.fillMaxSize()) {
        TitleHeader("Settings", onBack = nav.back)
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SurfaceCard(Modifier.fillMaxWidth().clip(Radius.l).clickable(role = Role.Button, onClick = nav.profile), padding = 0) {
                Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    com.thenummus.app.ui.components.ProfileAvatar(40.dp) {
                        Box(Modifier.size(40.dp).clip(CircleShape).background(c.gold), contentAlignment = Alignment.Center) {
                            Icon(NummusIcons.Profile, null, tint = c.onGold, modifier = Modifier.size(20.dp))
                        }
                    }
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(s.profileTitle, style = NummusType.bodyStrong, color = c.ink)
                        Text(s.salaryLine, style = NummusType.label, color = c.muted)
                    }
                    Icon(NummusIcons.Chevron, null, tint = c.muted, modifier = Modifier.size(18.dp))
                }
            }

            SettingsGroup(listOf(
                { SettingsRow("Currency exchange", "${HomeCurrency.current.flag} ${HomeCurrency.current.code}", nav.exchange) },
                { SettingsSwitchRow("Show local currency while abroad", showAbroad, viewModel::setShowAbroadCard) },
            ))

            GroupLabel("Money", NummusIcons.Coins, "How you use the app, and the categories and payment methods you pick from when you log a spend.")
            SettingsGroup(listOf(
                { SettingsRow("How you use it", s.modeLabel, nav.mode) },
                { SettingsRow("Categories", s.categoryCount.toString(), nav.categories) },
                { SettingsRow("Payment methods", s.methodCount.toString(), nav.paymentMethods) },
            ))

            GroupLabel(
                "Recurring & renewals", NummusIcons.Repeat,
                s.recurringNext ?: "Rent, gym, your bike's insurance and PUC, the next service: get a heads-up before each is due.",
            )
            SettingsGroup(listOf(
                { SettingsRow("Payments, insurance, renewals & services", s.recurringValue, nav.deductions) },
            ))

            SecurityGroup()

            ReminderGroup()

            AppearanceGroup()

            GroupLabel(
                "Gemini AI", NummusIcons.Sparkle,
                if (ai.hasKey) "Once a day, yesterday's entries and your totals so far are sent to Gemini with your key to write a short summary. Importing sends the sheet's rows to Gemini to read them."
                else "Optional. Add your own free key from Google AI Studio to get a short summary of yesterday on Home, and to import a spreadsheet you already keep.",
            )
            SettingsGroup(
                buildList {
                    add { SettingsRow("Gemini API key", if (ai.hasKey) "Added" else "Not set") { viewModel.clearKeyError(); editingKey = true } }
                    add { SettingsRow("How to get a free key", null) { showingKeyHelp = true } }
                    if (ai.hasKey) {
                        add { SettingsSwitchRow("Daily summary on Home", ai.summaryEnabled, viewModel::setSummaryEnabled) }
                        // Import needs Gemini to read the sheet, so it only appears once a key is saved.
                        add { SettingsRow("Import from a spreadsheet", "XLSX", nav.import) }
                    }
                },
            )

            GroupLabel("Data", NummusIcons.Export, "Save all your entries as a spreadsheet (CSV), or one cycle's summary as a PDF.")
            SettingsGroup(listOf({ SettingsRow("Export", "CSV · PDF", nav.export) }))

            GroupLabel("Widgets", NummusIcons.Grid, "Log a spend from your home screen without opening the app. See the two widgets and how to add them.")
            SettingsGroup(listOf({ SettingsRow("Home-screen widgets", "$WIDGET_COUNT widgets", nav.widgets) }))

            GroupLabel("About", NummusIcons.Info, "Why The Nummus exists, how it keeps your data private, and app updates.")
            SettingsGroup(listOf({ SettingsRow("About The Nummus", "Version ${com.thenummus.app.BuildConfig.VERSION_NAME}", nav.about) }))
        }
    }

    if (showingKeyHelp) {
        KeyHelpDialog(
            onPasteKey = { showingKeyHelp = false; viewModel.clearKeyError(); editingKey = true },
            onDismiss = { showingKeyHelp = false },
        )
    }

    if (editingKey) {
        val (checking, error) = keyStatus
        TextFieldDialog(
            title = "Gemini API key",
            initial = "",
            confirmLabel = if (checking) "Checking…" else "Save",
            hint = if (ai.hasKey) "A key is saved. Paste a new one to replace it." else "Paste the key from aistudio.google.com. It's stored encrypted on this phone.",
            error = error,
            // Newer keys ("AQ.…") are 50+ characters; leave plenty of room.
            maxLength = 300,
            autoCorrect = false,
            onConfirm = { if (!checking) viewModel.saveKey(it) { editingKey = false } },
            onDismiss = { editingKey = false },
        ) {
            if (ai.hasKey) {
                Text(
                    "Remove key",
                    style = NummusType.bodyStrong, color = c.debtText,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(role = Role.Button) { viewModel.removeKey { editingKey = false } }
                        .padding(vertical = 8.dp),
                )
            }
        }
    }
}

/** Where Google AI Studio lists and creates API keys. */
const val AI_STUDIO_KEYS_URL = "https://aistudio.google.com/app/apikey"

/** Step-by-step help for getting a Gemini key, with the AI Studio link. */
@Composable
private fun KeyHelpDialog(onPasteKey: () -> Unit, onDismiss: () -> Unit) {
    val c = Nummus.colors
    val uriHandler = LocalUriHandler.current
    val steps = listOf(
        "Open Google AI Studio (link below) and sign in with your Google account.",
        "Tap “Create API key”. If it asks for a project, pick one or let it create one.",
        "Copy the key. It's a long line of letters and numbers.",
        "Come back here, tap Gemini API key and paste it.",
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Get a free Gemini key") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                steps.forEachIndexed { i, step ->
                    Row {
                        Text("${i + 1}.", style = NummusType.bodyStrong, color = c.primary, modifier = Modifier.width(22.dp))
                        Text(step, style = NummusType.body, color = c.ink)
                    }
                }
                Text(
                    buildAnnotatedString {
                        withLink(
                            LinkAnnotation.Url(
                                AI_STUDIO_KEYS_URL,
                                TextLinkStyles(SpanStyle(color = c.primary, fontWeight = FontWeight.Bold, textDecoration = TextDecoration.Underline)),
                            ),
                        ) { append(AI_STUDIO_KEYS_URL) }
                    },
                    style = NummusType.body,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(c.primarySoft)
                        .padding(12.dp),
                )
                Text(
                    "The free tier is plenty for The Nummus. The key is stored encrypted on this phone. Don't share it with anyone.",
                    style = NummusType.label, color = c.muted,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { uriHandler.openUri(AI_STUDIO_KEYS_URL) }) { Text("Open AI Studio") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onPasteKey) { Text("Paste key") }
                TextButton(onClick = onDismiss) { Text("Close") }
            }
        },
    )
}

/** Google account, Back up now and the last backup line. Lives on the Profile screen. */
@Composable
internal fun BackupGroup(signIn: SignInViewModel = hiltViewModel()) {
    val c = Nummus.colors
    val status by signIn.status.collectAsStateWithLifecycle()
    val ui by signIn.ui.collectAsStateWithLifecycle()
    val startSignIn = rememberSignIn(signIn)
    var confirmingSignOut by rememberSaveable { mutableStateOf(false) }

    if (!signIn.isConfigured) {
        Text(backupLine(status, configured = false, System.currentTimeMillis()), style = NummusType.label, color = c.muted, modifier = Modifier.padding(horizontal = 4.dp))
        return
    }
    SettingsGroup(
        buildList {
            if (status.email == null || status.needsSignIn) {
                add { SettingsRow(if (ui.working) "Signing in…" else "Sign in with Google", status.email, startSignIn) }
            } else {
                add { SettingsRow("Google account", status.email) { confirmingSignOut = true } }
                add { SettingsRow("Back up now", if (status.running) "Working…" else null, signIn::syncNow) }
            }
        },
    )
    Text(
        ui.error ?: backupLine(status, configured = true, System.currentTimeMillis()),
        style = NummusType.label, color = if (ui.error != null) c.debtText else c.muted,
        modifier = Modifier.padding(horizontal = 4.dp),
    )

    if (confirmingSignOut) {
        AlertDialog(
            onDismissRequest = { confirmingSignOut = false },
            title = { Text("Sign out?") },
            text = { Text("Backups stop on this phone. Your data stays here and on Google Drive.") },
            confirmButton = { TextButton(onClick = { confirmingSignOut = false; signIn.signOut() }) { Text("Sign out", color = c.debtText) } },
            dismissButton = { TextButton(onClick = { confirmingSignOut = false }) { Text("Cancel") } },
        )
    }
}