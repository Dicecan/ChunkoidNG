package com.noches.chunkoidng.ui.navigation

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.core.content.IntentCompat
import com.noches.chunkoidng.core.world.HandoffOrigin
import com.noches.chunkoidng.core.world.WorldHandoff
import com.noches.chunkoidng.core.world.WorldHandoffTicket
import com.noches.chunkoidng.core.world.WorldSource
import java.io.File

sealed interface FileRouteDecision {
    data class Direct(val route: String) : FileRouteDecision
    data object Chooser : FileRouteDecision
}

data class IncomingFilePayload(
    val requestId: Long,
    val uri: Uri,
    val displayName: String,
    val sizeBytes: Long
)

/**
 * 外部入口带来的启动请求。
 *
 * - [route] 为空且 [needsToolChooser] 为 true：需要先让用户选择工具（未识别的 zip / 匿名分享）。
 * - [worldSource] 非空：这是一次存档交接（deep link 的 path 参数 / extra 中的目录），投递到目标页的 [WorldIntakeReceiver]。
 * - [fileUri] 非空：一个外部文件。目标页是存档类工具（或文件是 .mcworld/.zip/目录）时同样转为存档交接，否则作为单文件暂存。
 */
data class PendingExternalLaunch(
    val requestId: Long = WorldHandoff.newRequestId(),
    val route: String? = null,
    val worldSource: WorldSource? = null,
    val hint: WorldHandoffTicket.Hint? = null,
    val fileUri: Uri? = null,
    val fileName: String? = null,
    val fileSizeBytes: Long = 0L,
    val needsToolChooser: Boolean = false
)

object ExternalIntentRouter {
    const val ACTION_OPEN_TOOL = "com.noches.chunkoidng.action.OPEN_TOOL"
    const val SCHEME_CHUNKOIDNG = "chunkoidng"

    const val EXTRA_ROUTE = "route"
    const val EXTRA_TOOL = "tool"
    const val EXTRA_TARGET_ROUTE = "com.noches.chunkoidng.extra.TARGET_ROUTE"
    const val EXTRA_WORLD_PATH = "world_path"
    const val EXTRA_HANDOFF_DIR = "handoff_dir"
    const val EXTRA_FILE_URI = "uri"
    const val EXTRA_MODE = "mode"

    /** 接收"存档"（而非单个文件）的功能页路由；投递到这些路由的压缩包 / 目录会转成存档票据。 */
    val WORLD_INTAKE_ROUTES = setOf("world_converter", "netease_crypt", "dimension_pruner", "nbt_editor", "structure_manager")

    /** 只接收存档、不接收单文件的功能页：任何外来文件都按存档尝试。 */
    private val WORLD_ONLY_ROUTES = setOf("world_converter", "netease_crypt", "dimension_pruner")

    private val WORLD_ARCHIVE_EXTENSIONS = listOf(".mcworld", ".mctemplate", ".zip")

    private val ROUTE_ALIASES = mapOf(
        "converter" to "world_converter",
        "world" to "world_converter",
        "world_converter" to "world_converter",
        "pruner" to "dimension_pruner",
        "dimension_pruner" to "dimension_pruner",
        "crypt" to "netease_crypt",
        "decrypt" to "netease_crypt",
        "decryptor" to "netease_crypt",
        "netease_crypt" to "netease_crypt",
        "nbt" to "nbt_editor",
        "nbt_editor" to "nbt_editor",
        "pack" to "pack_converter",
        "pack_converter" to "pack_converter",
        "midi" to "midi_converter",
        "midi_converter" to "midi_converter",
        "structure" to "structure_manager",
        "schematic" to "structure_manager",
        "structure_manager" to "structure_manager",
        "console" to "console",
        "terminal" to "console",
        "history" to "conversion_history",
        "conversion_history" to "conversion_history",
        "features" to Screen.Features.route,
        "tutorial" to Screen.Tutorial.route,
        "settings" to Screen.Settings.route,
        "about" to Screen.About.route
    )

    fun resolveRouteAlias(raw: String?): String? {
        val normalized = raw?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
        return ROUTE_ALIASES[normalized]
    }

    fun hintFromMode(mode: String?): WorldHandoffTicket.Hint? = when (mode?.trim()?.lowercase()) {
        "encrypt" -> WorldHandoffTicket.Hint.CRYPT_ENCRYPT
        "decrypt" -> WorldHandoffTicket.Hint.CRYPT_DECRYPT
        else -> null
    }

    /**
     * 判断这次启动请求对目标页 [targetRoute] 而言是不是一次存档交接；是则返回对应的来源，否则返回 null（走单文件暂存）。
     */
    fun resolveWorldSource(launch: PendingExternalLaunch, targetRoute: String?): WorldSource? {
        if (targetRoute !in WORLD_INTAKE_ROUTES) return null
        launch.worldSource?.let { return it }
        val uri = launch.fileUri ?: return null
        val isTree = DocumentsContract.isTreeUri(uri)
        val looksLikeArchive = WORLD_ARCHIVE_EXTENSIONS.any { launch.fileName?.lowercase()?.endsWith(it) == true }
        return when {
            isTree -> WorldSource.TreeUri(uri)
            looksLikeArchive || targetRoute in WORLD_ONLY_ROUTES -> WorldSource.ArchiveUri(uri)
            else -> null
        }
    }

    /** 把启动请求转换为投递给 [targetRoute] 的存档票据；不是存档交接时返回 null。 */
    fun toHandoffTicket(launch: PendingExternalLaunch, targetRoute: String?): WorldHandoffTicket? {
        val source = resolveWorldSource(launch, targetRoute) ?: return null
        return WorldHandoffTicket(
            requestId = launch.requestId,
            source = source,
            origin = HandoffOrigin.EXTERNAL_INTENT,
            displayName = launch.fileName,
            hint = launch.hint
        )
    }

    fun resolveToolForFile(fileName: String?, mimeType: String?): FileRouteDecision {
        val lowerName = fileName?.trim()?.lowercase().orEmpty()
        val lowerMime = mimeType?.trim()?.lowercase().orEmpty()

        return when {
            lowerName.endsWith(".mid") ||
                lowerName.endsWith(".midi") ||
                lowerMime == "audio/midi" ||
                lowerMime == "audio/x-midi" ||
                lowerMime == "application/x-midi" -> FileRouteDecision.Direct("midi_converter")

            lowerName.endsWith(".litematic") ||
                lowerName.endsWith(".schem") ||
                lowerName.endsWith(".schematic") -> FileRouteDecision.Direct("structure_manager")

            lowerName.endsWith(".mcpack") ||
                lowerName.endsWith(".mcaddon") -> FileRouteDecision.Direct("pack_converter")

            lowerName.endsWith(".dat") ||
                lowerName.endsWith(".dat_old") ||
                lowerName.endsWith(".nbt") ||
                lowerName.endsWith(".mca") ||
                lowerName.endsWith(".mcstructure") -> FileRouteDecision.Direct("nbt_editor")

            lowerName.endsWith(".mcworld") ||
                lowerName.endsWith(".mctemplate") -> FileRouteDecision.Direct("world_converter")

            else -> FileRouteDecision.Chooser
        }
    }

    fun parseIntent(context: Context, intent: Intent?): PendingExternalLaunch? {
        if (intent == null) return null
        val action = intent.action
        val data = intent.data

        // 1. Custom deep link: chunkoidng://<tool>?uri=...&path=...&mode=...
        if (data?.scheme.equals(SCHEME_CHUNKOIDNG, ignoreCase = true)) {
            val hostOrPath = data?.host?.takeIf { it.isNotBlank() }
                ?: data?.pathSegments?.firstOrNull()
            val route = resolveRouteAlias(hostOrPath) ?: Screen.Features.route
            val uriParam = data?.getQueryParameter("uri")?.let { runCatching { Uri.parse(it) }.getOrNull() }
            val pathParam = data?.getQueryParameter("path")?.takeIf { it.isNotBlank() }
            val modeParam = data?.getQueryParameter("mode")?.takeIf { it.isNotBlank() }
            val meta = uriParam?.let { queryFileMeta(context, it) }
            return PendingExternalLaunch(
                route = route,
                worldSource = pathParam?.let { WorldSource.Directory(File(it)) },
                hint = hintFromMode(modeParam),
                fileUri = uriParam,
                fileName = meta?.first,
                fileSizeBytes = meta?.second ?: 0L,
                needsToolChooser = false
            )
        }

        val explicitRoute = resolveRouteAlias(
            intent.getStringExtra(EXTRA_TARGET_ROUTE)
                ?: intent.getStringExtra(EXTRA_ROUTE)
                ?: intent.getStringExtra(EXTRA_TOOL)
        )
        val explicitPath = (intent.getStringExtra(EXTRA_HANDOFF_DIR)
            ?: intent.getStringExtra(EXTRA_WORLD_PATH))
            ?.takeIf { it.isNotBlank() }
        val explicitMode = intent.getStringExtra(EXTRA_MODE)?.takeIf { it.isNotBlank() }

        val incomingUri = extractIncomingUri(intent)

        // 2. Explicit custom action or explicit route extra
        if (action == ACTION_OPEN_TOOL || explicitRoute != null || explicitPath != null) {
            val meta = incomingUri?.let { queryFileMeta(context, it) }
            val resolvedRoute = explicitRoute
                ?: if (explicitPath != null) "world_converter" else Screen.Features.route
            return PendingExternalLaunch(
                route = resolvedRoute,
                worldSource = explicitPath?.let { WorldSource.Directory(File(it)) },
                hint = hintFromMode(explicitMode),
                fileUri = incomingUri,
                fileName = meta?.first,
                fileSizeBytes = meta?.second ?: 0L,
                needsToolChooser = false
            )
        }

        // 3. Standard Android "Open with" (ACTION_VIEW) or "Share" (ACTION_SEND)
        if ((action == Intent.ACTION_VIEW || action == Intent.ACTION_SEND) && incomingUri != null) {
            val (displayName, sizeBytes) = queryFileMeta(context, incomingUri)
            return when (val decision = resolveToolForFile(displayName, intent.type)) {
                is FileRouteDecision.Direct -> PendingExternalLaunch(
                    route = decision.route,
                    fileUri = incomingUri,
                    fileName = displayName,
                    fileSizeBytes = sizeBytes,
                    needsToolChooser = false
                )
                FileRouteDecision.Chooser -> PendingExternalLaunch(
                    route = null,
                    fileUri = incomingUri,
                    fileName = displayName,
                    fileSizeBytes = sizeBytes,
                    needsToolChooser = true
                )
            }
        }

        return null
    }

    private fun extractIncomingUri(intent: Intent): Uri? {
        intent.data?.let { return it }
        IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)?.let { return it }
        IntentCompat.getParcelableExtra(intent, EXTRA_FILE_URI, Uri::class.java)?.let { return it }
        intent.getStringExtra(EXTRA_FILE_URI)?.let { raw ->
            runCatching { Uri.parse(raw) }.getOrNull()?.let { return it }
        }
        val clip = intent.clipData
        if (clip != null && clip.itemCount > 0) {
            clip.getItemAt(0)?.uri?.let { return it }
        }
        return null
    }

    private fun queryFileMeta(context: Context, uri: Uri): Pair<String, Long> {
        var displayName: String? = null
        var sizeBytes = 0L
        runCatching {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIdx != -1) {
                        displayName = cursor.getString(nameIdx)
                    }
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (sizeIdx != -1) {
                        sizeBytes = cursor.getLong(sizeIdx)
                    }
                }
            }
        }
        val resolvedName = displayName?.takeIf { it.isNotBlank() }
            ?: uri.lastPathSegment?.substringAfterLast('/')
            ?: "shared_file"
        return resolvedName to sizeBytes
    }
}
