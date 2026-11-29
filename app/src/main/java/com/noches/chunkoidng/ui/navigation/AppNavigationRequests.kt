package com.noches.chunkoidng.ui.navigation

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/** One-shot navigation requests coming from notifications or other app entry points. */
object AppNavigationRequests {
    private val _openConverter = MutableSharedFlow<Unit>(replay = 1, extraBufferCapacity = 1)
    val openConverter = _openConverter.asSharedFlow()

    fun requestOpenConverter() {
        _openConverter.tryEmit(Unit)
    }
}
