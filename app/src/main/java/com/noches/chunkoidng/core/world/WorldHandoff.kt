package com.noches.chunkoidng.core.world

import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicLong

/** 存档来源：历史缓存/应用内交接/deep link 路径、`content://` 压缩包、SAF 目录。 */
sealed class WorldSource {
    data class Directory(val dir: File) : WorldSource()
    data class ArchiveUri(val uri: Uri) : WorldSource()
    data class TreeUri(val uri: Uri) : WorldSource()
}

/** 交接来源，仅用于日志与 UI 提示。 */
enum class HandoffOrigin { HISTORY, EXTERNAL_INTENT, IN_APP }

/**
 * 一张"把某个存档交给某个功能页"的票据。由 `AppNavigationRequests.deliverHandoff` 投递到目标路由，
 * 目标页通过 `CollectWorldHandoffs` 取出并交给 [WorldIntakeReceiver.acceptHandoff]。
 */
data class WorldHandoffTicket(
    val requestId: Long,
    val source: WorldSource,
    val origin: HandoffOrigin,
    val displayName: String? = null,
    /** 可选的附加模式提示（加解密页用）。 */
    val hint: Hint? = null
) {
    enum class Hint { CRYPT_ENCRYPT, CRYPT_DECRYPT }
}

/** 已落地到功能页工作区的存档。 */
data class StagedWorld(
    val worldDir: File,
    val info: WorldInfo,
    val origin: HandoffOrigin,
    val ticket: WorldHandoffTicket
)

/** 接收方给出的、已经本地化好可直接展示给用户的拒绝/失败原因。 */
class WorldIntakeException(message: String) : Exception(message)

/**
 * 功能页接收存档的统一接口。各页 ViewModel 实现，并声明能接收的存档版本类型；
 * 调用方在投递前按 [acceptedEditions] 校验，不匹配时不跳转。
 */
interface WorldIntakeReceiver {
    val acceptedEditions: Set<Edition>
    /** 落地并接收这张票据。实现方负责把进度与结果写回自己的 UI 状态。 */
    fun acceptHandoff(ticket: WorldHandoffTicket)
}

/**
 * 统一存档入口：历史记录、外部 Intent / Deep Link / 分享、应用内跳转都经由这里把存档交给功能页。
 *
 * 投递本身只登记票据（`AppNavigationRequests.deliverHandoff`），真正的落地（[stage]）由目标页在收到票据后执行，
 * 这样进度可以显示在目标页上。
 */
object WorldHandoff {
    private val requestCounter = AtomicLong(System.currentTimeMillis())

    fun newRequestId(): Long = requestCounter.incrementAndGet()

    /** 判断目标功能能否接收给定版本类型的存档。 */
    fun accepts(target: WorldIntakeReceiver, edition: Edition): Boolean = edition in target.acceptedEditions

    /**
     * 把任意来源落地到 [destDir]（默认 [ArchiveManager.inputDir]）并解析元数据。进度 0–100。
     * 目录来源若已经是目标目录则不复制。
     */
    suspend fun stage(
        archiveManager: ArchiveManager,
        ticket: WorldHandoffTicket,
        destDir: File = archiveManager.inputDir,
        onProgress: (progress: Int, status: String) -> Unit = { _, _ -> }
    ): Result<StagedWorld> = withContext(Dispatchers.IO) {
        val fallbackName = ticket.displayName ?: "Minecraft_World"
        val result = when (val source = ticket.source) {
            is WorldSource.Directory -> archiveManager.stageDirectoryToDir(source.dir, destDir, fallbackName, onProgress)
            is WorldSource.ArchiveUri -> archiveManager.extractArchiveToDir(source.uri, destDir, onProgress)
            is WorldSource.TreeUri -> archiveManager.stageTreeUriToDir(source.uri, destDir, onProgress)
        }
        result.map { info -> StagedWorld(info.worldDir, info, ticket.origin, ticket) }
    }
}
