package com.thenummus.app

import kotlinx.coroutines.flow.MutableStateFlow

/** Screens to open when the app is started from outside, such as a notification. The screen resets the flag once open. */
object AppLinks {
    val openImport = MutableStateFlow(false)
    val openUpdates = MutableStateFlow(false)
}
