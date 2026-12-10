package com.noches.chunkoidng.ui.navigation

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** One-shot navigation requests coming from notifications or other app entry points. */
object AppNavigationRequests {

    // 打开转换器（Emit 侧：ConversionForegroundService；Collect 侧：AppNavHost）
    private val _openConverter = MutableSharedFlow<Unit>(replay = 1, extraBufferCapacity = 1)
    val openConverter = _openConverter.asSharedFlow()

    fun requestOpenConverter() {
        _openConverter.tryEmit(Unit)
    }

    // 外部入口（分享 / 打开方式 / Intent）带来的启动请求，由 MainActivity 投递，
    // AppNavHost 收集后负责路由与是否需要弹出工具选择器。
    private val _externalLaunch = MutableSharedFlow<PendingExternalLaunch>(replay = 1, extraBufferCapacity = 8)
    val externalLaunch = _externalLaunch.asSharedFlow()

    fun publishExternalLaunch(launch: PendingExternalLaunch) {
        _externalLaunch.tryEmit(launch)
    }

    // 外部文件 → 目标工具页的暂存区，按路由分桶，避免并发导入时互相覆盖。
    private val _stagedFiles = MutableStateFlow<Map<String, IncomingFilePayload>>(emptyMap())
    val stagedFilesByRoute = _stagedFiles.asStateFlow()

    fun stageIncomingFile(route: String, payload: IncomingFilePayload) {
        _stagedFiles.update { it + (route to payload) }
    }

    /** 取出并清除某路由暂存的文件，重复收集不会重复导入。 */
    fun consumeIncomingFile(route: String): IncomingFilePayload? {
        val payload = _stagedFiles.value[route] ?: return null
        _stagedFiles.update { it - route }
        return payload
    }
}
