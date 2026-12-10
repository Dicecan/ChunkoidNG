package com.noches.chunkoidng.ui.navigation

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * One-shot navigation requests coming from notifications or other app entry points,
 * plus a per-route staging area for files handed to us by external intents.
 */
object AppNavigationRequests {
    private val _openConverter = MutableSharedFlow<Unit>(replay = 1, extraBufferCapacity = 1)
    val openConverter = _openConverter.asSharedFlow()

    fun requestOpenConverter() {
        _openConverter.tryEmit(Unit)
    }

    private val _externalLaunch = MutableSharedFlow<PendingExternalLaunch>(
        replay = 1,
        extraBufferCapacity = 8
    )
    val externalLaunch = _externalLaunch.asSharedFlow()

    /** Publish an intent parsed by [ExternalIntentRouter] so the nav host can route it. */
    fun publishExternalLaunch(launch: PendingExternalLaunch) {
        _externalLaunch.tryEmit(launch)
    }

    private val _stagedFiles = MutableStateFlow<Map<String, IncomingFilePayload>>(emptyMap())
    val stagedFilesByRoute = _stagedFiles.asStateFlow()

    /** Hand a file to the screen owning [route]; it picks the payload up when it resumes. */
    fun stageIncomingFile(route: String, payload: IncomingFilePayload) {
        _stagedFiles.update { it + (route to payload) }
    }

    /** Take (and clear) the pending file for [route], if any. */
    fun consumeIncomingFile(route: String): IncomingFilePayload? {
        val payload = _stagedFiles.value[route] ?: return null
        _stagedFiles.update { it - route }
        return payload
    }
}
