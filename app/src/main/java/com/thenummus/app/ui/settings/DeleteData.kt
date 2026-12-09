package com.thenummus.app.ui.settings

import android.content.Context
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.thenummus.app.data.FinanceData
import com.thenummus.app.data.FinanceRepository
import com.thenummus.app.data.FinanceState
import com.thenummus.app.data.importer.SheetImporter
import com.thenummus.app.data.lock.AppLock
import com.thenummus.app.data.lock.AuthPurpose
import com.thenummus.app.data.sync.SyncManager
import com.thenummus.app.ui.components.DateField
import com.thenummus.app.ui.components.SurfaceCard
import com.thenummus.app.ui.lock.LocalAuthenticator
import com.thenummus.app.ui.theme.Nummus
import com.thenummus.app.ui.theme.NummusIcons
import com.thenummus.app.ui.theme.NummusType
import com.thenummus.app.work.ImportWorker
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject

private val longDate = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)

enum class DeleteKind { EVERYTHING, RANGE }

/** Where the user is in deleting data (IDEA §8.1). */
sealed interface DeleteStep {
    data object Idle : DeleteStep
    /** The phone's own unlock is up. */
    data class Authenticating(val kind: DeleteKind) : DeleteStep
    data class PickRange(val start: LocalDate?, val end: LocalDate?) : DeleteStep
    /** Delete everything only: a pause the user can cancel. */
    data class Countdown(val seconds: Int) : DeleteStep
    /** The warning and the DELETE box. [start] and [end] are set for a range. */
    data class Confirm(val kind: DeleteKind, val start: LocalDate? = null, val end: LocalDate? = null, val typed: String = "") : DeleteStep
    data object Working : DeleteStep
    data class Done(val message: String) : DeleteStep
    data class Failed(val message: String) : DeleteStep
}

@HiltViewModel
class DeleteDataViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val finance: FinanceRepository,
    private val sync: SyncManager,
    private val importer: SheetImporter,
    private val lock: AppLock,
) : ViewModel() {

    private val _step = MutableStateFlow<DeleteStep>(DeleteStep.Idle)
    val step: StateFlow<DeleteStep> = _step.asStateFlow()
    val authMessage = lock.message
    val data: StateFlow<FinanceData?> = finance.state.map { (it as? FinanceState.Ready)?.data }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private var countdown: Job? = null

    init {
        viewModelScope.launch {
            lock.confirmed.collect {
                (_step.value as? DeleteStep.Authenticating)?.let { authenticated(it.kind) }
            }
        }
    }

    /** True when the phone has a screen lock to check; otherwise the check is skipped. */
    fun begin(kind: DeleteKind, canAuthenticate: Boolean) {
        if (canAuthenticate) _step.value = DeleteStep.Authenticating(kind) else authenticated(kind)
    }

    private fun authenticated(kind: DeleteKind) {
        when (kind) {
            DeleteKind.RANGE -> _step.value = DeleteStep.PickRange(null, null)
            DeleteKind.EVERYTHING -> {
                countdown?.cancel()
                countdown = viewModelScope.launch {
                    for (s in COUNTDOWN_SECONDS downTo 1) {
                        _step.value = DeleteStep.Countdown(s)
                        delay(1_000)
                    }
                    _step.value = DeleteStep.Confirm(DeleteKind.EVERYTHING)
                }
            }
        }
    }

    fun setRange(start: LocalDate?, end: LocalDate?) {
        _step.value = DeleteStep.PickRange(start, end)
    }

    fun continueRange() {
        val s = _step.value as? DeleteStep.PickRange ?: return
        if (s.start == null || s.end == null || s.end.isBefore(s.start)) return
        _step.value = DeleteStep.Confirm(DeleteKind.RANGE, s.start, s.end)
    }

    fun type(text: String) = _step.update { (it as? DeleteStep.Confirm)?.copy(typed = text.take(12)) ?: it }

    fun delete() {
        val s = _step.value as? DeleteStep.Confirm ?: return
        if (s.typed != CONFIRM_WORD) return
        _step.value = DeleteStep.Working
        viewModelScope.launch {
            _step.value = try {
                when (s.kind) {
                    DeleteKind.EVERYTHING -> {
                        ImportWorker.cancel(context)
                        runCatching { importer.discard() }
                        sync.deleteEverything()
                        // The app is back at the start now; this screen is gone.
                        DeleteStep.Idle
                    }
                    DeleteKind.RANGE -> {
                        val n = finance.deleteRange(s.start!!, s.end!!)
                        DeleteStep.Done(if (n == 1) "1 entry deleted." else "$n entries deleted.")
                    }
                }
            } catch (e: Exception) {
                DeleteStep.Failed(
                    (e.message ?: "Something went wrong.") +
                        if (s.kind == DeleteKind.EVERYTHING) " Nothing was deleted." else "",
                )
            }
        }
    }

    fun close() {
        countdown?.cancel()
        if (_step.value != DeleteStep.Working) _step.value = DeleteStep.Idle
    }

    companion object {
        const val CONFIRM_WORD = "DELETE"
        const val COUNTDOWN_SECONDS = 10
    }
}

/** The "Delete data" section at the bottom of Profile. */
@Composable
fun DeleteDataSection(viewModel: DeleteDataViewModel = hiltViewModel()) {
    val c = Nummus.colors
    val authenticator = LocalAuthenticator.current
    val step by viewModel.step.collectAsStateWithLifecycle()
    val authMessage by viewModel.authMessage.collectAsStateWithLifecycle()

    fun start(kind: DeleteKind) {
        val can = authenticator?.canAuthenticate() == true
        viewModel.begin(kind, can)
        if (can) authenticator!!.authenticate(AuthPurpose.CONFIRM)
    }

    Text("Delete data", style = NummusType.title, color = c.ink, modifier = Modifier.padding(top = 6.dp))
    SurfaceCard(Modifier.fillMaxWidth(), padding = 0) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
            DeleteRow("Delete a date range", "Entries between two dates. Categories and settings stay.", c.ink) { start(DeleteKind.RANGE) }
            HorizontalDivider(color = c.divider)
            DeleteRow("Delete everything", "All your data, here and in your Google Drive backup.", c.debtText) { start(DeleteKind.EVERYTHING) }
        }
    }
    if (step is DeleteStep.Authenticating && authMessage != null) {
        Text(authMessage!!, style = NummusType.label, color = c.debtText)
    }

    DeleteDialogs(step, viewModel)
}

@Composable
private fun DeleteRow(title: String, detail: String, color: androidx.compose.ui.graphics.Color, onClick: () -> Unit) {
    val c = Nummus.colors
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = NummusType.bodyStrong, color = color)
            Text(detail, style = NummusType.label, color = c.muted)
        }
        Icon(NummusIcons.Chevron, null, tint = c.muted, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun DeleteDialogs(step: DeleteStep, viewModel: DeleteDataViewModel) {
    val c = Nummus.colors
    when (step) {
        DeleteStep.Idle, is DeleteStep.Authenticating -> {}

        is DeleteStep.PickRange -> {
            val data by viewModel.data.collectAsStateWithLifecycle()
            val d = data
            val today = LocalDate.now()
            val earliest = d?.entries?.minOfOrNull { it.date }?.coerceAtMost(today) ?: today.minusYears(1)
            val latest = d?.entries?.maxOfOrNull { it.date }?.coerceAtLeast(today) ?: today
            val count = if (step.start != null && step.end != null && d != null) {
                d.entries.count { !it.date.isBefore(step.start) && !it.date.isAfter(step.end) }
            } else null
            val badOrder = step.start != null && step.end != null && step.end.isBefore(step.start)
            AlertDialog(
                onDismissRequest = viewModel::close,
                title = { Text("Delete a date range") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            "Expenses, income, refunds, card bills and auto deductions dated in this range are deleted. " +
                                "Categories, payment methods, recurring items and salary stay. Savings and Debt are worked out again.",
                            style = NummusType.body, color = c.muted,
                        )
                        Text("From", style = NummusType.label, color = c.muted)
                        DateField(step.start, { viewModel.setRange(it, step.end) }, earliest, latest, placeholder = "Start date")
                        Text("To", style = NummusType.label, color = c.muted)
                        DateField(step.end, { viewModel.setRange(step.start, it) }, earliest, latest, placeholder = "End date")
                        when {
                            badOrder -> Text("The end date is before the start date.", style = NummusType.label, color = c.debtText)
                            count != null -> Text(
                                if (count == 1) "1 entry in this range." else "$count entries in this range.",
                                style = NummusType.bodyStrong, color = c.ink,
                            )
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = viewModel::continueRange, enabled = count != null && count > 0 && !badOrder) { Text("Continue") }
                },
                dismissButton = { TextButton(onClick = viewModel::close) { Text("Cancel") } },
            )
        }

        is DeleteStep.Countdown -> AlertDialog(
            onDismissRequest = {},
            title = { Text("Delete everything?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("${step.seconds}", style = NummusType.display, color = c.debtText)
                    Text(
                        "Take a moment. You can still cancel.",
                        style = NummusType.body, color = c.muted,
                    )
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = viewModel::close) { Text("Cancel") } },
        )

        is DeleteStep.Confirm -> {
            val everything = step.kind == DeleteKind.EVERYTHING
            val ready = step.typed == DeleteDataViewModel.CONFIRM_WORD
            AlertDialog(
                onDismissRequest = viewModel::close,
                title = { Text(if (everything) "This can't be undone" else "Delete these entries?") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            if (everything) {
                                "All your entries, cycles, Savings and Debt, categories, payment methods, recurring items and " +
                                    "settings will be deleted from this phone and from your Google Drive backup. " +
                                    "Once deleted, they can never be brought back. Your Gemini key and Google sign-in stay."
                            } else {
                                "Every entry from ${step.start!!.format(longDate)} to ${step.end!!.format(longDate)} will be deleted from this phone and your " +
                                    "Google Drive backup. Once deleted, they can never be brought back."
                            },
                            style = NummusType.body, color = c.ink,
                        )
                        Text(
                            "Type ${DeleteDataViewModel.CONFIRM_WORD} in capitals to confirm.",
                            style = NummusType.bodyStrong, color = c.ink,
                        )
                        Row(
                            Modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(14.dp))
                                .border(1.5.dp, if (ready) c.debtText else c.outline, RoundedCornerShape(14.dp))
                                .padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            BasicTextField(
                                value = step.typed,
                                onValueChange = viewModel::type,
                                textStyle = NummusType.bodyStrong.copy(color = c.ink),
                                cursorBrush = SolidColor(c.primary),
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(
                                    capitalization = KeyboardCapitalization.Characters,
                                    autoCorrectEnabled = false,
                                    keyboardType = KeyboardType.Ascii,
                                ),
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = viewModel::delete, enabled = ready) {
                        Text(
                            if (everything) "Delete everything" else "Delete entries",
                            color = if (ready) c.debtText else c.muted, fontWeight = FontWeight.Bold,
                        )
                    }
                },
                dismissButton = { TextButton(onClick = viewModel::close) { Text("Cancel") } },
            )
        }

        DeleteStep.Working -> AlertDialog(
            onDismissRequest = {},
            title = { Text("Deleting…") },
            text = { Text("This takes a moment.", style = NummusType.body, color = c.muted) },
            confirmButton = {},
        )

        is DeleteStep.Done -> AlertDialog(
            onDismissRequest = viewModel::close,
            title = { Text("Deleted") },
            text = { Text(step.message, style = NummusType.body, color = c.ink) },
            confirmButton = { TextButton(onClick = viewModel::close) { Text("OK") } },
        )

        is DeleteStep.Failed -> AlertDialog(
            onDismissRequest = viewModel::close,
            title = { Text("Couldn't delete") },
            text = { Text(step.message, style = NummusType.body, color = c.ink) },
            confirmButton = { TextButton(onClick = viewModel::close) { Text("OK") } },
        )
    }
}
