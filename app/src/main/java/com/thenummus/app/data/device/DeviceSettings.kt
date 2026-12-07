package com.thenummus.app.data.device

import com.thenummus.app.data.json.DeviceFile
import com.thenummus.app.data.json.FileNames
import com.thenummus.app.data.json.JsonFileStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Settings that belong to this phone rather than to the user's data: app lock and reminders.
 * Kept in device.json, which is not backed up.
 */
class DeviceSettings(private val store: JsonFileStore) {

    // Read up front, so the first frame already knows whether the app is locked. The file is tiny.
    private val _state = MutableStateFlow(
        runCatching { store.read(FileNames.DEVICE, DeviceFile.serializer()) }.getOrNull() ?: DeviceFile(),
    )
    val state: StateFlow<DeviceFile> = _state.asStateFlow()

    @Synchronized
    fun update(change: (DeviceFile) -> DeviceFile) {
        val next = change(_state.value)
        store.write(FileNames.DEVICE, DeviceFile.serializer(), next)
        _state.value = next
    }
}
