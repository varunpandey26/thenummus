package com.thenummus.app.ui.export

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.thenummus.app.data.FinanceData
import com.thenummus.app.data.FinanceRepository
import com.thenummus.app.data.FinanceState
import com.thenummus.app.ui.components.ChipGroup
import com.thenummus.app.ui.components.ChoiceChip
import com.thenummus.app.ui.components.NummusButton
import com.thenummus.app.ui.components.SurfaceCard
import com.thenummus.app.ui.components.TitleHeader
import com.thenummus.app.ui.history.CycleTab
import com.thenummus.app.ui.history.HistoryUi
import com.thenummus.app.ui.theme.Nummus
import com.thenummus.app.ui.theme.NummusIcons
import com.thenummus.app.ui.theme.NummusType
import com.thenummus.app.ui.theme.StatusBarIcons
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.time.Clock
import java.time.LocalDate
import javax.inject.Inject

/** The result line under the buttons. */
data class ExportStatus(val text: String, val failed: Boolean = false)

@HiltViewModel
class ExportViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    repository: FinanceRepository,
    private val clock: Clock,
) : ViewModel() {
    val data: StateFlow<FinanceData?> = repository.state
        .map { (it as? FinanceState.Ready)?.data }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), (repository.state.value as? FinanceState.Ready)?.data)

    private val _cycle = MutableStateFlow(0)
    /** The cycle picked for the PDF, as History numbers them: 0 is the current one. */
    val cycle: StateFlow<Int> = _cycle.asStateFlow()

    private val _status = MutableStateFlow<ExportStatus?>(null)
    val status: StateFlow<ExportStatus?> = _status.asStateFlow()

    fun today(): LocalDate = LocalDate.now(clock)

    fun pick(index: Int) {
        _cycle.value = index
    }

    fun saveCsv(uri: Uri) = save(uri, "CSV") { out, d -> out.write(EntriesCsv.build(d).toByteArray(Charsets.UTF_8)) }

    fun savePdf(uri: Uri) = save(uri, "PDF") { out, d -> ReportPdf.write(CycleReport.build(d, today(), _cycle.value), out) }

    private fun save(uri: Uri, kind: String, write: (java.io.OutputStream, FinanceData) -> Unit) {
        val d = data.value ?: return
        _status.value = ExportStatus("Saving $kind…")
        viewModelScope.launch {
            _status.value = try {
                withContext(Dispatchers.IO) {
                    val out = context.contentResolver.openOutputStream(uri, "wt") ?: throw IOException("Couldn't open the file.")
                    out.use { write(it, d) }
                }
                ExportStatus("$kind saved.")
            } catch (e: Exception) {
                ExportStatus("Couldn't save the $kind: ${e.message ?: "unknown error"}", failed = true)
            }
        }
    }
}

@Composable
fun ExportScreen(onBack: () -> Unit, viewModel: ExportViewModel = hiltViewModel()) {
    StatusBarIcons(lightIcons = true)
    val c = Nummus.colors
    val data by viewModel.data.collectAsStateWithLifecycle()
    val cycle by viewModel.cycle.collectAsStateWithLifecycle()
    val status by viewModel.status.collectAsStateWithLifecycle()
    val d = data ?: return
    val today = viewModel.today()
    val tabs: List<CycleTab> = HistoryUi.from(d, today, 0).tabs
    val picked = tabs[cycle.coerceIn(tabs.indices)]

    // The system file picker: the user chooses where the file goes (Downloads, Drive, …).
    val csvPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri -> uri?.let(viewModel::saveCsv) }
    val pdfPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri -> uri?.let(viewModel::savePdf) }

    Column(Modifier.fillMaxSize()) {
        TitleHeader("Export", onBack = onBack)
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            SurfaceCard(Modifier.fillMaxWidth()) {
                Text("All entries · CSV", style = NummusType.title, color = c.ink)
                Text(
                    "${d.entries.size} ${if (d.entries.size == 1) "entry" else "entries"} from every cycle, for a spreadsheet: date, type, amount, category, payment method and note.",
                    style = NummusType.body, color = c.muted, modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
                )
                NummusButton("Save CSV", { csvPicker.launch(EntriesCsv.fileName(today)) }, Modifier.fillMaxWidth(), icon = NummusIcons.Export)
            }

            SurfaceCard(Modifier.fillMaxWidth()) {
                Text("Cycle summary · PDF", style = NummusType.title, color = c.ink)
                Text(
                    "Totals, spends by category and every entry for one cycle.",
                    style = NummusType.body, color = c.muted, modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
                )
                ChipGroup {
                    tabs.forEachIndexed { i, tab ->
                        ChoiceChip(tab.label, selected = tab == picked, onClick = { viewModel.pick(i) })
                    }
                }
                NummusButton(
                    "Save PDF", { pdfPicker.launch(CycleReport.fileName(picked.start)) },
                    Modifier.fillMaxWidth().padding(top = 12.dp), icon = NummusIcons.Export,
                )
            }

            status?.let {
                Text(it.text, style = NummusType.label, color = if (it.failed) c.debtText else c.muted, modifier = Modifier.padding(horizontal = 4.dp))
            }
        }
    }
}
