package com.thenummus.app.ui.update

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.thenummus.app.data.update.InstallStep
import com.thenummus.app.data.update.UpdateInstaller
import com.thenummus.app.data.update.UpdateRepository
import com.thenummus.app.data.update.UpdateState
import com.thenummus.app.ui.components.ButtonStyle
import com.thenummus.app.ui.components.NummusButton
import com.thenummus.app.ui.components.SurfaceCard
import com.thenummus.app.ui.theme.Nummus
import com.thenummus.app.ui.theme.NummusIcons
import com.thenummus.app.ui.theme.NummusType
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject

@HiltViewModel
class UpdatesViewModel @Inject constructor(
    private val updates: UpdateRepository,
    private val installer: UpdateInstaller,
) : ViewModel() {
    val state: StateFlow<UpdateState> = updates.state
    val step: StateFlow<InstallStep> = installer.step

    init {
        viewModelScope.launch { updates.load() }
    }

    /** On Home: a quiet check, at most once a day. */
    fun checkQuietly() {
        viewModelScope.launch { updates.check(force = false) }
    }

    fun checkNow() {
        viewModelScope.launch { updates.check(force = true) }
    }

    fun later() {
        viewModelScope.launch { updates.later() }
    }

    fun update() {
        state.value.available?.let(installer::start)
    }

    fun resume() = installer.resume()
    fun dismiss() = installer.dismiss()
    fun permissionIntent() = installer.permissionIntent()
}

/** Home's "Update available" card; shows nothing when there's no update or it was put off. */
@Composable
fun UpdateCard(onOpen: () -> Unit, viewModel: UpdatesViewModel = hiltViewModel()) {
    LifecycleEventEffect(Lifecycle.Event.ON_START) { viewModel.checkQuietly() }
    val s by viewModel.state.collectAsStateWithLifecycle()
    val release = s.available ?: return
    if (!s.showCard) return
    val c = Nummus.colors
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(c.goldSoft).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(NummusIcons.ArrowUp, null, tint = c.ink, modifier = Modifier.size(22.dp))
            Column(Modifier.weight(1f)) {
                Text("Update available", style = NummusType.label, color = c.muted)
                Text("The Nummus ${release.version} is ready", style = NummusType.bodyStrong, color = c.ink)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NummusButton("Update", onClick = { viewModel.update(); onOpen() }, modifier = Modifier.weight(1f))
            NummusButton("Later", onClick = viewModel::later, modifier = Modifier.weight(1f), style = ButtonStyle.Outline)
        }
    }
}

/** About → App updates: the version, what's new, and the one-tap update (IDEA 4.15). */
@Composable
fun UpdatesSection(viewModel: UpdatesViewModel = hiltViewModel()) {
    val c = Nummus.colors
    val context = LocalContext.current
    val s by viewModel.state.collectAsStateWithLifecycle()
    val step by viewModel.step.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_START) { viewModel.checkQuietly() }
    // Back from the "Install unknown apps" setting.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.resume() }

    SurfaceCard(Modifier.fillMaxWidth()) {
        Text("You're on ${s.current}", style = NummusType.bodyStrong, color = c.ink)
        val release = s.available
        if (release == null) {
            Text(
                when {
                    s.checking -> "Checking for a new version…"
                    s.checkedAt != null -> "Up to date · checked ${checkedText(s.checkedAt!!)}"
                    else -> "Not checked yet"
                },
                style = NummusType.body, color = c.muted,
            )
        } else {
            Text(
                "${release.version} is available" + if (release.apkSize > 0) " · ${mb(release.apkSize)} MB" else "",
                style = NummusType.body.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold), color = c.primary,
            )
            if (release.notes.isNotBlank()) {
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(c.primarySoft).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text("What's new", style = NummusType.label, color = c.onPrimarySoft)
                    Text(release.notes.take(1_500), style = NummusType.body, color = c.ink)
                }
            }
            when (val st = step) {
                is InstallStep.Downloading -> {
                    Text(
                        if (st.total > 0) "Downloading… ${mb(st.done)} of ${mb(st.total)} MB" else "Downloading… ${mb(st.done)} MB",
                        style = NummusType.body, color = c.muted,
                    )
                    if (st.total > 0) {
                        LinearProgressIndicator(progress = { (st.done.toFloat() / st.total).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                    } else {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                    }
                }
                InstallStep.Checking -> Text("Checking the file…", style = NummusType.body, color = c.muted)
                InstallStep.Installing -> Text("Confirm the update in Android's box.", style = NummusType.body, color = c.muted)
                else -> NummusButton("Update", onClick = viewModel::update, modifier = Modifier.fillMaxWidth(), icon = NummusIcons.ArrowUp)
            }
        }
        s.error?.let { Text(it, style = NummusType.body, color = c.debtText) }
        TextButton(onClick = viewModel::checkNow, enabled = !s.checking) { Text("Check now") }
    }
    Text(
        "New versions come from The Nummus releases on GitHub. Before installing, the app checks the file is signed with the same key as this app, and Android asks you to confirm.",
        style = NummusType.label, color = c.muted, modifier = Modifier.padding(horizontal = 4.dp),
    )

    when (val st = step) {
        InstallStep.NeedsPermission -> AlertDialog(
            onDismissRequest = viewModel::dismiss,
            title = { Text("Allow updates from The Nummus") },
            text = {
                Text(
                    "Android asks once before an app can install its own updates. On the next screen, turn on \"Allow from this source\", then come back here. The update carries on by itself.",
                    style = NummusType.body, color = c.muted,
                )
            },
            confirmButton = { TextButton(onClick = { context.startActivity(viewModel.permissionIntent()) }) { Text("Open settings") } },
            dismissButton = { TextButton(onClick = viewModel::dismiss) { Text("Not now") } },
        )
        is InstallStep.Failed -> AlertDialog(
            onDismissRequest = viewModel::dismiss,
            title = { Text("Update not installed") },
            text = { Text(st.message, style = NummusType.body, color = c.muted) },
            confirmButton = { TextButton(onClick = { viewModel.dismiss(); viewModel.update() }) { Text("Try again") } },
            dismissButton = { TextButton(onClick = viewModel::dismiss) { Text("Close") } },
        )
        else -> Unit
    }
}

private fun mb(bytes: Long) = String.format(Locale.getDefault(), "%.1f", bytes / 1_048_576.0)

private fun checkedText(millis: Long): String {
    val at = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())
    val time = at.format(DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault()))
    return when (at.toLocalDate()) {
        LocalDate.now() -> "today at $time"
        LocalDate.now().minusDays(1) -> "yesterday at $time"
        else -> at.format(DateTimeFormatter.ofPattern("d MMM", Locale.getDefault()))
    }
}
