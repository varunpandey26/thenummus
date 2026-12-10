package com.thenummus.app.ui.settings

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.thenummus.app.data.device.DeviceSettings
import com.thenummus.app.data.json.Appearance
import com.thenummus.app.data.json.DeviceFile
import com.thenummus.app.ui.theme.Nummus
import com.thenummus.app.ui.theme.NummusIcons
import com.thenummus.app.ui.theme.NummusType
import com.thenummus.app.work.Reminders
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.StateFlow
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject

@HiltViewModel
class ReminderViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: DeviceSettings,
) : ViewModel() {
    val state: StateFlow<DeviceFile> = settings.state

    fun update(change: (DeviceFile) -> DeviceFile) {
        settings.update(change)
        Reminders.schedule(context, settings.state.value, changed = true)
    }
}

/** The "Appearance" group in Settings: light, dark or follow the phone. Per phone, so it lives with reminders. */
@Composable
fun AppearanceGroup(viewModel: ReminderViewModel = hiltViewModel()) {
    val s by viewModel.state.collectAsStateWithLifecycle()
    var choosing by rememberSaveable { mutableStateOf(false) }
    GroupLabel("Appearance", NummusIcons.Theme, "Light, dark, or follow your phone's setting.")
    SettingsGroup(listOf({ SettingsRow("Theme", Appearance.label(s.appearance)) { choosing = true } }))
    if (choosing) {
        ChoiceDialog(
            title = "Theme",
            options = listOf(Appearance.SYSTEM, Appearance.LIGHT, Appearance.DARK),
            selected = s.appearance,
            label = Appearance::label,
            onChoose = { choice -> choosing = false; viewModel.update { it.copy(appearance = choice) } },
            onDismiss = { choosing = false },
        )
    }
}

private const val DAILY = "daily"
private const val ALERTS = "alerts"

/** "9:00 PM", or "21:00" on phones set to 24-hour time. */
fun reminderTimeText(minutes: Int, is24Hour: Boolean): String =
    LocalTime.of(minutes / 60, minutes % 60).format(DateTimeFormatter.ofPattern(if (is24Hour) "HH:mm" else "h:mm a", Locale.ENGLISH))

/** The "Reminders" group in Settings. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReminderGroup(viewModel: ReminderViewModel = hiltViewModel()) {
    val c = Nummus.colors
    val context = LocalContext.current
    val s by viewModel.state.collectAsStateWithLifecycle()
    val is24Hour = DateFormat.is24HourFormat(context)
    val time = reminderTimeText(s.reminderMinutes, is24Hour)

    var blocked by remember { mutableStateOf(!Reminders.canNotify(context)) }
    var denied by rememberSaveable { mutableStateOf(false) }
    var pickingTime by rememberSaveable { mutableStateOf(false) }
    // The switch waiting on the permission answer. Saveable: the screen can be rebuilt while the
    // system prompt is up, and a plain remember would forget which switch was tapped.
    var waiting by rememberSaveable { mutableStateOf<String?>(null) }

    fun apply(key: String) = viewModel.update {
        if (key == DAILY) it.copy(dailyReminder = true) else it.copy(deductionAlerts = true)
    }

    // Back from the phone's notification settings: check again.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { blocked = !Reminders.canNotify(context) }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        blocked = !Reminders.canNotify(context)
        denied = !granted
        val key = waiting
        waiting = null
        if (granted && key != null) apply(key)
    }

    fun turnOn(key: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            waiting = key
            permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            apply(key)
        }
    }

    val anyOn = s.dailyReminder || s.deductionAlerts
    GroupLabel(
        "Reminders", NummusIcons.Bell,
        when {
            s.dailyReminder && s.deductionAlerts -> "At $time: a nudge to log the day's spends, and a heads-up before fixed deductions, payments, insurance, renewals and services are due."
            s.dailyReminder -> "A nudge at $time to log the day's spends."
            s.deductionAlerts -> "A heads-up at $time before fixed deductions, payments, insurance, renewals and services are due."
            else -> "An evening nudge to log your spends, and a heads-up before things you keep track of are due. Amounts are hidden on the lock screen."
        },
    )
    SettingsGroup(
        buildList {
            add {
                SettingsSwitchRow("Daily reminder", s.dailyReminder) { on ->
                    if (on) turnOn(DAILY) else viewModel.update { it.copy(dailyReminder = false) }
                }
            }
            add {
                SettingsSwitchRow("Recurring & renewal alerts", s.deductionAlerts) { on ->
                    if (on) turnOn(ALERTS) else viewModel.update { it.copy(deductionAlerts = false) }
                }
            }
            if (anyOn) add { SettingsRow("Time", time) { pickingTime = true } }
            if (blocked && (anyOn || denied)) {
                add {
                    SettingsRow("Allow notifications", "Off") {
                        context.startActivity(
                            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
                        )
                    }
                }
            }
        },
    )
    if (blocked && (anyOn || denied)) {
        Text("Notifications are off for The Nummus, so reminders can't show. Allow them in your phone's settings.", style = NummusType.label, color = c.debtText, modifier = Modifier.padding(horizontal = 4.dp))
    }

    if (pickingTime) {
        val picker = rememberTimePickerState(s.reminderMinutes / 60, s.reminderMinutes % 60, is24Hour)
        AlertDialog(
            onDismissRequest = { pickingTime = false },
            title = { Text("Reminder time") },
            text = { Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { TimePicker(picker) } },
            confirmButton = {
                TextButton(onClick = {
                    pickingTime = false
                    viewModel.update { it.copy(reminderMinutes = picker.hour * 60 + picker.minute) }
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { pickingTime = false }) { Text("Cancel") } },
        )
    }
}
