package com.thenummus.app.ui.importer

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.thenummus.app.data.FinanceData
import com.thenummus.app.data.FinanceRepository
import com.thenummus.app.data.FinanceState
import com.thenummus.app.data.importer.ImportPlan
import com.thenummus.app.data.importer.ImportStatus
import com.thenummus.app.data.importer.SheetImporter
import com.thenummus.app.data.importer.Target
import com.thenummus.app.domain.model.ImportRecord
import com.thenummus.app.work.ImportWorker
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.IOException
import javax.inject.Inject

sealed interface ImportUi {
    data object Start : ImportUi
    /** [partsTotal] 0: still opening the file on the phone. */
    data class Working(val fileName: String, val partsDone: Int = 0, val partsTotal: Int = 0, val waitingSeconds: Int? = null) : ImportUi
    /** [canResume]: what was read so far is kept, and the import can carry on. */
    data class Failed(val message: String, val canResume: Boolean = false) : ImportUi
    data class Review(val plan: ImportPlan, val saving: Boolean = false, val error: String? = null) : ImportUi
    data class Done(val record: ImportRecord, val currentCount: Int, val earlierCount: Int) : ImportUi
}

@HiltViewModel
class ImportViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val importer: SheetImporter,
    repository: FinanceRepository,
) : ViewModel() {
    val data: StateFlow<FinanceData?> = repository.state
        .map { (it as? FinanceState.Ready)?.data }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), (repository.state.value as? FinanceState.Ready)?.data)

    private val _ui = MutableStateFlow<ImportUi>(ImportUi.Start)
    val ui: StateFlow<ImportUi> = _ui.asStateFlow()

    private val _undoError = MutableStateFlow<String?>(null)
    val undoError: StateFlow<String?> = _undoError.asStateFlow()

    init {
        viewModelScope.launch {
            importer.refresh()
            // The reading happens in ImportWorker; this screen follows it, even after being closed and reopened.
            importer.status.collect(::follow)
        }
    }

    private suspend fun follow(status: ImportStatus) {
        val current = _ui.value
        // Review and Done are this screen's own steps; the background job has nothing more to say then.
        if (current is ImportUi.Review || current is ImportUi.Done) return
        _ui.value = when (status) {
            ImportStatus.None -> if (current is ImportUi.Working && current.partsTotal > 0) ImportUi.Start else current
            is ImportStatus.Working -> ImportUi.Working(status.fileName, status.partsDone, status.partsTotal, status.waitingSeconds)
            is ImportStatus.Failed -> ImportUi.Failed(status.message, canResume = true)
            is ImportStatus.Ready -> importer.plan()?.let { ImportUi.Review(it) } ?: current
        }
    }

    fun pick(uri: Uri) {
        val name = SheetImporter.displayName(displayName(uri))
        if (!SheetImporter.isXlsx(name)) {
            _ui.value = ImportUi.Failed("\"$name\" isn't an Excel (.xlsx) file. In Excel or Google Sheets, save or download it as .xlsx first.")
            return
        }
        _ui.value = ImportUi.Working(name)
        viewModelScope.launch {
            try {
                importer.start(name) { context.contentResolver.openInputStream(uri) ?: throw IOException("Couldn't open the file.") }
                ImportWorker.enqueue(context)
            } catch (e: Exception) {
                _ui.value = ImportUi.Failed(e.message ?: "Couldn't read this file.")
            }
        }
    }

    /** Carries on a stopped import from where it got to. */
    fun resume() {
        viewModelScope.launch {
            importer.resume()
            ImportWorker.enqueue(context)
        }
    }

    /** Stops the import and forgets what was read. */
    fun cancel() {
        ImportWorker.cancel(context)
        viewModelScope.launch { importer.discard() }
        _ui.value = ImportUi.Start
    }

    fun setCategory(key: String, target: Target) = editPlan { plan ->
        plan.copy(categories = plan.categories.map { if (it.key == key) it.copy(target = target) else it })
    }

    fun setMethod(key: String, target: Target) = editPlan { plan ->
        plan.copy(methods = plan.methods.map { if (it.key == key) it.copy(target = target) else it })
    }

    private fun editPlan(change: (ImportPlan) -> ImportPlan) {
        val review = _ui.value as? ImportUi.Review ?: return
        if (!review.saving) _ui.value = review.copy(plan = change(review.plan))
    }

    fun confirm() {
        val review = _ui.value as? ImportUi.Review ?: return
        if (review.saving || review.plan.entries.isEmpty()) return
        _ui.value = review.copy(saving = true, error = null)
        viewModelScope.launch {
            _ui.value = try {
                val record = importer.save(review.plan)
                ImportUi.Done(record, review.plan.currentCount, review.plan.earlierCount)
            } catch (e: Exception) {
                review.copy(saving = false, error = e.message ?: "Couldn't save the import. Try again.")
            }
        }
    }

    fun undo(id: String) {
        _undoError.value = null
        viewModelScope.launch {
            runCatching { importer.undo(id) }
                .onSuccess { if ((_ui.value as? ImportUi.Done)?.record?.id == id) _ui.value = ImportUi.Start }
                .onFailure { _undoError.value = it.message ?: "Couldn't undo the import." }
        }
    }

    fun startOver() {
        cancel()
    }

    private fun displayName(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()
}
