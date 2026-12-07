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
import com.thenummus.app.data.importer.ImportProgress
import com.thenummus.app.data.importer.SheetImporter
import com.thenummus.app.data.importer.Target
import com.thenummus.app.domain.model.ImportRecord
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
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
    data class Working(val fileName: String, val progress: ImportProgress) : ImportUi
    data class Failed(val message: String) : ImportUi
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

    private var job: Job? = null

    fun pick(uri: Uri) {
        val name = SheetImporter.displayName(displayName(uri))
        if (!SheetImporter.isXlsx(name)) {
            _ui.value = ImportUi.Failed("\"$name\" isn't an Excel (.xlsx) file. In Excel or Google Sheets, save or download it as .xlsx first.")
            return
        }
        _ui.value = ImportUi.Working(name, ImportProgress.Reading)
        job = viewModelScope.launch {
            _ui.value = try {
                val plan = importer.read(name, {
                    context.contentResolver.openInputStream(uri) ?: throw IOException("Couldn't open the file.")
                }) { progress -> _ui.value = ImportUi.Working(name, progress) }
                ImportUi.Review(plan)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ImportUi.Failed(e.message ?: "Couldn't read this file.")
            }
        }
    }

    fun cancel() {
        job?.cancel()
        job = null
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
        _ui.value = ImportUi.Start
    }

    private fun displayName(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()
}
