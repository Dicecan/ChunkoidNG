package com.noches.chunkoidng.ui.navigation

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.IntentCompat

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

data class PendingExternalLaunch(
    val requestId: Long = System.nanoTime(),
    val route: String? = null,
    val handoffPath: String? = null,
    val sourceMode: String? = null,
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
                handoffPath = pathParam,
                sourceMode = modeParam,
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
                handoffPath = explicitPath,
                sourceMode = explicitMode,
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
