package com.thenummus.app.ui.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.thenummus.app.data.FinanceRepository
import com.thenummus.app.data.location.CountryDetector
import com.thenummus.app.domain.Currencies
import com.thenummus.app.domain.CurrencyInfo
import com.thenummus.app.domain.Cycle
import com.thenummus.app.ui.format.parseAmount
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate
import javax.inject.Inject

data class SetupUi(
    val salaryText: String = "",
    val salaryDay: Int? = null,
    val saving: Boolean = false,
    val error: String? = null,
    val preview: Cycle? = null,
    /** The home currency: the country the phone is in, unless the user picks another. */
    val currency: CurrencyInfo = Currencies.INR,
) {
    val canSubmit: Boolean get() = preview != null
}

@HiltViewModel
class SetupViewModel @Inject constructor(
    private val repository: FinanceRepository,
    private val clock: Clock,
    countries: CountryDetector,
) : ViewModel() {

    private val _ui = MutableStateFlow(
        SetupUi(currency = countries.bestGuess()?.let(Currencies::forCountry) ?: Currencies.INR),
    )
    val ui: StateFlow<SetupUi> = _ui.asStateFlow()

    fun onSalaryChange(text: String) = update { it.copy(salaryText = text.filter { ch -> ch.isDigit() || ch == '.' || ch == ',' }) }

    fun onDayChange(day: Int) = update { it.copy(salaryDay = day) }

    fun onCurrencyChange(code: String) = update { it.copy(currency = Currencies.of(code) ?: it.currency) }

    private fun update(change: (SetupUi) -> SetupUi) = _ui.update { old ->
        val next = change(old).copy(error = null)
        next.copy(preview = preview(next))
    }

    private fun preview(ui: SetupUi): Cycle? {
        val salary = parseAmount(ui.salaryText) ?: return null
        val day = ui.salaryDay ?: return null
        return Cycle.containing(LocalDate.now(clock), day, salary)
    }

    /** Tracking mode: nothing to fill in. */
    fun startTracking() {
        if (_ui.value.saving) return
        _ui.update { it.copy(saving = true, error = null) }
        viewModelScope.launch {
            runCatching { repository.setUpTracking(_ui.value.currency.code) }
                .onFailure { e -> _ui.update { it.copy(saving = false, error = e.message ?: "Couldn't save. Try again.") } }
        }
    }

    fun submit() {
        val ui = _ui.value
        val cycle = ui.preview ?: return
        val day = ui.salaryDay ?: return
        _ui.update { it.copy(saving = true) }
        viewModelScope.launch {
            runCatching { repository.setUp(day, cycle.salary, ui.currency.code) }
                .onFailure { e -> _ui.update { it.copy(saving = false, error = e.message ?: "Couldn't save. Try again.") } }
        }
    }
}
