package com.thenummus.app.ui.importer

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.thenummus.app.data.FinanceData
import com.thenummus.app.data.importer.ImportPlan
import com.thenummus.app.data.importer.Mapping
import com.thenummus.app.data.importer.SkipReason
import com.thenummus.app.data.importer.SkippedRow
import com.thenummus.app.data.importer.Target
import com.thenummus.app.domain.model.ImportRecord
import com.thenummus.app.ui.components.ButtonStyle
import com.thenummus.app.ui.components.NummusButton
import com.thenummus.app.ui.components.SurfaceCard
import com.thenummus.app.ui.components.TitleHeader
import com.thenummus.app.ui.format.dayMonth
import com.thenummus.app.ui.settings.GroupLabel
import com.thenummus.app.ui.settings.SettingsGroup
import com.thenummus.app.ui.theme.Nummus
import com.thenummus.app.ui.theme.NummusIcons
import com.thenummus.app.ui.theme.NummusType
import com.thenummus.app.ui.theme.StatusBarIcons

private val XLSX_TYPES = arrayOf(
    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
    // Some file managers don't know the .xlsx type; the file name is checked after picking.
    "application/octet-stream",
)

@Composable
fun ImportScreen(onBack: () -> Unit, viewModel: ImportViewModel = hiltViewModel()) {
    StatusBarIcons(lightIcons = true)
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val data by viewModel.data.collectAsStateWithLifecycle()
    val undoError by viewModel.undoError.collectAsStateWithLifecycle()
    val d = data ?: return
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(viewModel::pick) }
    // Asked for so the "ready to review" notification can show; the import works either way.
    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { picker.launch(XLSX_TYPES) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val choose = {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU &&
            androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            notifications.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        } else {
            picker.launch(XLSX_TYPES)
        }
    }

    Column(Modifier.fillMaxSize()) {
        TitleHeader("Import", onBack = onBack)
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            when (val s = ui) {
                ImportUi.Start -> StartCard(choose, d.isTracking)
                is ImportUi.Working -> WorkingCard(s, viewModel::cancel)
                is ImportUi.Failed -> FailedCard(s, choose, viewModel::resume, viewModel::cancel)
                is ImportUi.Review -> ReviewContent(s, d, viewModel)
                is ImportUi.Done -> DoneCard(s, d.isTracking, onBack) { viewModel.undo(s.record.id) }
            }
            if (ui == ImportUi.Start || ui is ImportUi.Failed) {
                PastImports(d.profile.imports, undoError, viewModel::undo)
            }
        }
    }
}

@Composable
private fun StartCard(onChoose: () -> Unit, tracking: Boolean) {
    val c = Nummus.colors
    SurfaceCard(Modifier.fillMaxWidth()) {
        Text("From your own spreadsheet", style = NummusType.title, color = c.ink)
        Text(
            "Pick an Excel file (.xlsx). Gemini reads every tab and turns each row into an entry, matching your categories and payment methods. You'll check everything before it's saved.",
            style = NummusType.body, color = c.muted, modifier = Modifier.padding(top = 4.dp),
        )
        Notice("The file's contents are sent to Google's Gemini with your API key.")
        NummusButton("Choose .xlsx file", onChoose, Modifier.fillMaxWidth().padding(top = 14.dp), icon = NummusIcons.Import)
    }
    Text(
        if (tracking) "Every month counts as normal spending and stays editable. Salary rows are skipped."
        else "This cycle's entries count towards your %. Earlier months show in History for looking back, without changing Savings or Debt. Salary rows are skipped: your salary comes from Profile.",
        style = NummusType.label, color = c.muted, modifier = Modifier.padding(horizontal = 4.dp),
    )
}

@Composable
private fun Notice(text: String) {
    val c = Nummus.colors
    Row(
        Modifier.fillMaxWidth().padding(top = 12.dp).clip(RoundedCornerShape(12.dp)).background(c.goldSoft).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(NummusIcons.Alert, null, tint = c.goldText, modifier = Modifier.size(18.dp))
        Text(text, style = NummusType.label, color = c.goldText, modifier = Modifier.padding(start = 10.dp))
    }
}

@Composable
private fun WorkingCard(s: ImportUi.Working, onCancel: () -> Unit) {
    val c = Nummus.colors
    SurfaceCard(Modifier.fillMaxWidth()) {
        Text("Reading ${s.fileName}", style = NummusType.title, color = c.ink)
        val (line, fraction) = when {
            s.partsTotal == 0 -> "Opening the file…" to null
            s.waitingSeconds != null -> "Gemini's per-minute limit was reached. Carrying on in ${s.waitingSeconds} seconds…" to null
            s.partsTotal == 1 -> "Gemini is reading your sheet…" to null
            else -> "Gemini is reading part ${s.partsDone + 1} of ${s.partsTotal}…" to s.partsDone.toFloat() / s.partsTotal
        }
        Text(line, style = NummusType.body, color = c.muted, modifier = Modifier.padding(top = 4.dp, bottom = 12.dp))
        if (fraction == null) {
            LinearProgressIndicator(Modifier.fillMaxWidth(), color = c.primary, trackColor = c.primarySoft)
        } else {
            LinearProgressIndicator({ fraction }, Modifier.fillMaxWidth(), color = c.primary, trackColor = c.primarySoft)
        }
        Text(
            "You can leave the app. A notification tells you when it's ready to review.",
            style = NummusType.label, color = c.muted, modifier = Modifier.padding(top = 12.dp),
        )
        NummusButton("Cancel", onCancel, Modifier.fillMaxWidth().padding(top = 12.dp), style = ButtonStyle.Outline)
    }
}

@Composable
private fun FailedCard(s: ImportUi.Failed, onChoose: () -> Unit, onResume: () -> Unit, onDiscard: () -> Unit) {
    val c = Nummus.colors
    SurfaceCard(Modifier.fillMaxWidth()) {
        Text(if (s.canResume) "Import paused" else "Couldn't import", style = NummusType.title, color = c.ink)
        Text(s.message, style = NummusType.body, color = c.debtText, modifier = Modifier.padding(top = 4.dp))
        if (s.canResume) {
            Text("What's been read so far is kept.", style = NummusType.label, color = c.muted, modifier = Modifier.padding(top = 8.dp))
            NummusButton("Try again", onResume, Modifier.fillMaxWidth().padding(top = 14.dp))
            NummusButton("Discard", onDiscard, Modifier.fillMaxWidth().padding(top = 8.dp), style = ButtonStyle.Outline)
        } else {
            NummusButton("Choose a file", onChoose, Modifier.fillMaxWidth().padding(top = 14.dp), icon = NummusIcons.Import)
        }
    }
}

@Composable
private fun ReviewContent(s: ImportUi.Review, data: FinanceData, viewModel: ImportViewModel) {
    val c = Nummus.colors
    val plan = s.plan
    var editingCategory by rememberSaveable { mutableStateOf<String?>(null) }
    var editingMethod by rememberSaveable { mutableStateOf<String?>(null) }

    SurfaceCard(Modifier.fillMaxWidth()) {
        Text(plan.fileName, style = NummusType.label, color = c.muted)
        Text(
            if (plan.entries.isEmpty()) "Nothing to import" else "${"%,d".format(plan.entries.size)} ${plural(plan.entries.size, "entry", "entries")} found",
            style = NummusType.heading, color = c.ink, modifier = Modifier.padding(top = 2.dp, bottom = 8.dp),
        )
        if (data.isTracking) {
            if (plan.currentCount > 0) SummaryLine("${plan.currentCount} this month")
            if (plan.earlierCount > 0) SummaryLine("${plan.earlierCount} from earlier months")
        } else {
            if (plan.currentCount > 0) SummaryLine("${plan.currentCount} in this cycle, counted in your %")
            if (plan.earlierCount > 0) SummaryLine("${plan.earlierCount} from earlier months, shown in History only")
        }
        if (plan.newCategoryCount > 0) SummaryLine("${plan.newCategoryCount} new ${plural(plan.newCategoryCount, "category", "categories")}")
        if (plan.newMethodCount > 0) SummaryLine("${plan.newMethodCount} new payment ${plural(plan.newMethodCount, "method", "methods")}")
        if (plan.duplicates > 0) SummaryLine("${plan.duplicates} already in the app, left out")
        val skipped = plan.skipped.count { it.reason != SkipReason.NOT_ENTRY }
        if (skipped > 0) SummaryLine("$skipped ${plural(skipped, "row", "rows")} skipped (see below)")
    }

    if (plan.categories.isNotEmpty()) {
        MappingSection(
            title = "Categories",
            hint = "Tap one to change where its entries go.",
            mappings = plan.categories,
            nameOf = { t -> targetName(t, data, isCategory = true) },
            onTap = { editingCategory = it.key },
        )
    }
    if (plan.methods.isNotEmpty()) {
        MappingSection(
            title = "Payment methods",
            hint = null,
            mappings = plan.methods,
            nameOf = { t -> targetName(t, data, isCategory = false) },
            onTap = { editingMethod = it.key },
        )
    }

    SkippedSection(plan.skipped)

    s.error?.let { Text(it, style = NummusType.label, color = c.debtText, modifier = Modifier.padding(horizontal = 4.dp)) }
    NummusButton(
        when {
            s.saving -> "Importing…"
            plan.entries.isEmpty() -> "Nothing to import"
            else -> "Import ${"%,d".format(plan.entries.size)} ${plural(plan.entries.size, "entry", "entries")}"
        },
        viewModel::confirm,
        Modifier.fillMaxWidth(),
        enabled = !s.saving && plan.entries.isNotEmpty(),
    )
    NummusButton("Discard", viewModel::startOver, Modifier.fillMaxWidth(), style = ButtonStyle.Outline, enabled = !s.saving)

    editingCategory?.let { key ->
        plan.categories.firstOrNull { it.key == key }?.let { m ->
            MappingDialog(
                mapping = m,
                existing = data.profile.categories.filterNot { it.archived }.map { it.id to it.name },
                noneLabel = "Leave uncategorised",
                newLabel = "New category",
                withCardOption = false,
                onDone = { viewModel.setCategory(key, it); editingCategory = null },
                onDismiss = { editingCategory = null },
            )
        }
    }
    editingMethod?.let { key ->
        plan.methods.firstOrNull { it.key == key }?.let { m ->
            MappingDialog(
                mapping = m,
                existing = data.profile.paymentMethods.filterNot { it.archived }.map { it.id to it.name },
                noneLabel = "Leave without a payment method",
                newLabel = "New payment method",
                withCardOption = true,
                onDone = { viewModel.setMethod(key, it); editingMethod = null },
                onDismiss = { editingMethod = null },
            )
        }
    }
}

@Composable
private fun SummaryLine(text: String) {
    val c = Nummus.colors
    Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(NummusIcons.Check, null, tint = c.primary, modifier = Modifier.size(16.dp))
        Text(text, style = NummusType.body, color = c.ink, modifier = Modifier.padding(start = 8.dp))
    }
}

private fun plural(n: Int, one: String, many: String) = if (n == 1) one else many

private fun targetName(t: Target, data: FinanceData, isCategory: Boolean): Pair<String, Boolean> = when (t) {
    is Target.Existing -> (
        if (isCategory) data.profile.categories.firstOrNull { it.id == t.id }?.name
        else data.profile.paymentMethods.firstOrNull { it.id == t.id }?.name
        ).orEmpty() to false
    is Target.New -> t.name to true
    Target.None -> (if (isCategory) "Uncategorised" else "Not set") to false
}

@Composable
private fun MappingSection(
    title: String,
    hint: String?,
    mappings: List<Mapping>,
    nameOf: (Target) -> Pair<String, Boolean>,
    onTap: (Mapping) -> Unit,
) {
    val c = Nummus.colors
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        GroupLabel(title)
        SettingsGroup(
            mappings.map { m ->
                {
                    val (name, isNew) = nameOf(m.target)
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(role = Role.Button) { onTap(m) }.padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                m.sheetLabel.ifEmpty { "Not in the sheet · guessed" },
                                style = NummusType.bodyStrong, color = if (m.sheetLabel.isEmpty()) c.muted else c.ink,
                            )
                            Text("${m.count} ${plural(m.count, "entry", "entries")}", style = NummusType.label, color = c.muted)
                        }
                        Text(
                            if (isNew) "New · $name" else name,
                            style = NummusType.label.copy(fontWeight = FontWeight.Bold),
                            color = if (isNew) c.goldText else c.onPrimarySoft,
                            modifier = Modifier
                                .padding(start = 8.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isNew) c.goldSoft else c.primarySoft)
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                        Icon(NummusIcons.Chevron, null, tint = c.muted, modifier = Modifier.padding(start = 4.dp).size(16.dp))
                    }
                }
            },
        )
        hint?.let { Text(it, style = NummusType.label, color = c.muted, modifier = Modifier.padding(horizontal = 4.dp)) }
    }
}

@Composable
private fun MappingDialog(
    mapping: Mapping,
    existing: List<Pair<String, String>>,
    noneLabel: String,
    newLabel: String,
    withCardOption: Boolean,
    onDone: (Target) -> Unit,
    onDismiss: () -> Unit,
) {
    val c = Nummus.colors
    val current = mapping.target
    var choice by remember {
        mutableStateOf(
            when (current) {
                is Target.Existing -> current.id
                is Target.New -> NEW
                Target.None -> NONE
            },
        )
    }
    var newName by remember { mutableStateOf((current as? Target.New)?.name ?: mapping.sheetLabel.ifEmpty { mapping.suggested }) }
    var isCard by remember { mutableStateOf((current as? Target.New)?.isCard ?: false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(mapping.sheetLabel.ifEmpty { "Guessed: ${mapping.suggested}" }.let { "“$it”" }) },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                Text("${mapping.count} ${plural(mapping.count, "entry goes", "entries go")} to:", style = NummusType.label, color = c.muted)
                existing.forEach { (id, name) -> RadioRow(name, choice == id) { choice = id } }
                RadioRow(noneLabel, choice == NONE) { choice = NONE }
                RadioRow(newLabel, choice == NEW) { choice = NEW }
                if (choice == NEW) {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it.take(40) },
                        singleLine = true,
                        label = { Text("Name") },
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    )
                    if (withCardOption) {
                        Row(
                            Modifier.fillMaxWidth().toggleable(isCard, role = Role.Checkbox) { isCard = it }.padding(top = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(isCard, onCheckedChange = null)
                            Text("It's a credit card", style = NummusType.body, color = c.ink, modifier = Modifier.padding(start = 8.dp))
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = choice != NEW || newName.isNotBlank(),
                onClick = {
                    onDone(
                        when (choice) {
                            NEW -> Target.New(newName.trim(), isCard)
                            NONE -> Target.None
                            else -> Target.Existing(choice)
                        },
                    )
                },
            ) { Text("Done") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

private const val NEW = "\u0000new"
private const val NONE = "\u0000none"

@Composable
private fun RadioRow(text: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().selectable(selected, role = Role.RadioButton, onClick = onClick).padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected, onClick = null)
        Text(text, style = NummusType.body, color = Nummus.colors.ink, modifier = Modifier.padding(start = 8.dp))
    }
}

@Composable
private fun SkippedSection(skipped: List<SkippedRow>) {
    if (skipped.isEmpty()) return
    val c = Nummus.colors
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        GroupLabel("Skipped rows")
        SettingsGroup(
            skipped.groupBy { it.reason }.map { (reason, rows) ->
                {
                    Column {
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                .clickable(role = Role.Button) { open = if (open == reason.name) null else reason.name },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(reason.label, style = NummusType.bodyStrong, color = c.ink, modifier = Modifier.weight(1f))
                            Text(rows.size.toString(), style = NummusType.body, color = c.muted)
                            Icon(NummusIcons.Chevron, null, tint = c.muted, modifier = Modifier.padding(start = 6.dp).size(16.dp))
                        }
                        if (open == reason.name) {
                            rows.take(SHOWN_ROWS).forEach { r ->
                                HorizontalDivider(color = c.divider)
                                Text(
                                    "${r.tabName} · row ${r.row}: ${r.text}",
                                    style = NummusType.label, color = c.muted, maxLines = 2,
                                    modifier = Modifier.padding(vertical = 6.dp),
                                )
                            }
                            if (rows.size > SHOWN_ROWS) {
                                Text("…and ${rows.size - SHOWN_ROWS} more", style = NummusType.label, color = c.muted, modifier = Modifier.padding(bottom = 8.dp))
                            }
                        }
                    }
                }
            },
        )
    }
}

private const val SHOWN_ROWS = 30

@Composable
private fun DoneCard(s: ImportUi.Done, tracking: Boolean, onBack: () -> Unit, onUndo: () -> Unit) {
    val c = Nummus.colors
    var confirming by rememberSaveable { mutableStateOf(false) }
    SurfaceCard(Modifier.fillMaxWidth()) {
        Text(
            "Imported ${"%,d".format(s.record.entryCount)} ${plural(s.record.entryCount, "entry", "entries")}",
            style = NummusType.heading, color = c.ink,
        )
        Text(
            if (tracking) "They're in History, month by month, and in Trends." else buildList {
                if (s.currentCount > 0) add("This cycle's are on Home and in History.")
                if (s.earlierCount > 0) add("Earlier months are in History, marked with their year.")
            }.joinToString(" "),
            style = NummusType.body, color = c.muted, modifier = Modifier.padding(top = 4.dp),
        )
        NummusButton("Done", onBack, Modifier.fillMaxWidth().padding(top = 14.dp))
        NummusButton("Undo this import", { confirming = true }, Modifier.fillMaxWidth().padding(top = 8.dp), style = ButtonStyle.Outline)
    }
    if (confirming) UndoDialog(s.record, onConfirm = { confirming = false; onUndo() }, onDismiss = { confirming = false })
}

@Composable
private fun PastImports(imports: List<ImportRecord>, error: String?, onUndo: (String) -> Unit) {
    if (imports.isEmpty()) return
    val c = Nummus.colors
    var confirming by rememberSaveable { mutableStateOf<String?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        GroupLabel("Past imports")
        SettingsGroup(
            imports.reversed().map { r ->
                {
                    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(r.fileName, style = NummusType.bodyStrong, color = c.ink, maxLines = 1)
                            Text(
                                "${r.date.dayMonth()} ${r.date.year} · ${r.entryCount} ${plural(r.entryCount, "entry", "entries")}",
                                style = NummusType.label, color = c.muted,
                            )
                        }
                        Text(
                            "Undo",
                            style = NummusType.bodyStrong, color = c.debtText,
                            modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable(role = Role.Button) { confirming = r.id }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                        )
                    }
                }
            },
        )
        error?.let { Text(it, style = NummusType.label, color = c.debtText, modifier = Modifier.padding(horizontal = 4.dp)) }
    }
    confirming?.let { id ->
        imports.firstOrNull { it.id == id }?.let { r ->
            UndoDialog(r, onConfirm = { confirming = null; onUndo(id) }, onDismiss = { confirming = null })
        }
    }
}

@Composable
private fun UndoDialog(record: ImportRecord, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val c = Nummus.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Undo this import?") },
        text = {
            Text(
                "Removes the ${record.entryCount} ${plural(record.entryCount, "entry", "entries")} from ${record.fileName}, including any you've edited since, " +
                    "and the categories and payment methods it added unless something else uses them.",
            )
        },
        confirmButton = { TextButton(onClick = onConfirm) { Text("Undo import", color = c.debtText) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Keep") } },
    )
}
