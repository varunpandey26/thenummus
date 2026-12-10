package com.thenummus.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.thenummus.app.data.FinanceRepository
import com.thenummus.app.data.FinanceState
import com.thenummus.app.data.device.DeviceSettings
import com.thenummus.app.data.sync.SyncManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Loads the data once; whenever the app comes back to the screen, syncs with Drive and brings cycles up to date. */
@HiltViewModel
class AppViewModel @Inject constructor(
    private val repository: FinanceRepository,
    private val sync: SyncManager,
    private val device: DeviceSettings,
) : ViewModel() {

    val state: StateFlow<FinanceState> = repository.state

    /** The "Lock The Nummus?" screen comes before Home until it has been answered on this phone. */
    val offerLock: StateFlow<Boolean> = device.state.map(::needsLockOffer)
        .stateIn(viewModelScope, SharingStarted.Eagerly, needsLockOffer(device.state.value))

    private fun needsLockOffer(d: com.thenummus.app.data.json.DeviceFile) = !d.appLock && !d.lockOffered

    /** The welcome slides come next, once per phone. */
    val showWelcome: StateFlow<Boolean> = device.state.map { !it.welcomeSeen }
        .stateIn(viewModelScope, SharingStarted.Eagerly, !device.state.value.welcomeSeen)

    fun welcomeDone() = device.update { it.copy(welcomeSeen = true) }

    init {
        // The daily worker may have loaded the data already in this process.
        viewModelScope.launch { repository.loadIfNeeded() }
    }

    fun onAppVisible() {
        if (state.value !is FinanceState.Ready) return
        viewModelScope.launch {
            // Pull what another phone changed first, then bring cycles up to date.
            runCatching { sync.sync() }
            runCatching { repository.refresh() }
        }
    }

    fun retry() {
        viewModelScope.launch { repository.load() }
    }
}
