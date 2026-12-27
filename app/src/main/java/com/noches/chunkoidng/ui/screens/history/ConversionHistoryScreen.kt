package com.noches.chunkoidng.ui.screens.history

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Intent
import android.graphics.BitmapFactory
import android.os.Build
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.content.FileProvider
import androidx.core.view.WindowCompat
import com.noches.chunkoidng.R
import com.noches.chunkoidng.core.world.ArchiveManager
import com.noches.chunkoidng.core.world.ConversionHistoryRecord
import com.noches.chunkoidng.core.world.Edition
import com.noches.chunkoidng.core.world.HandoffOrigin
import com.noches.chunkoidng.core.world.HistoryManager
import com.noches.chunkoidng.core.world.TaskKind
import com.noches.chunkoidng.core.world.WorldHandoff
import com.noches.chunkoidng.core.world.WorldHandoffTicket
import com.noches.chunkoidng.core.world.WorldSource
import com.noches.chunkoidng.ui.components.ChunkoidTopBarActionButton
import com.noches.chunkoidng.ui.components.Md3eStatusBadge
import com.noches.chunkoidng.ui.theme.ExpressiveShapes
import com.noches.chunkoidng.ui.theme.PillShape
import com.noches.chunkoidng.ui.theme.SquircleIconShape
import com.noches.chunkoidng.ui.theme.rememberAdaptiveMetrics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 从历史记录把缓存存档投递到功能页时的目标路由。 */
object HistoryTargetRoute {
    const val CONVERTER = "world_converter"
    const val PRUNER = "dimension_pruner"
    const val STRUCTURE = "structure_manager"
    const val CRYPT = "netease_crypt"
}

/** 长路径中间省略：保留开头与结尾（文件名）。 */
internal fun middleEllipsis(text: String, keepStart: Int = 28, keepEnd: Int = 22): String =
    if (text.length <= keepStart + keepEnd + 1) {
        text
    } else {
        text.take(keepStart) + "…" + text.takeLast(keepEnd)
    }

/** 字节数格式化为可读体积。 */
internal fun formatSize(bytes: Long): String = when {
    bytes >= 1024L * 1024 * 1024 -> String.format(Locale.US, "%.1f GB", bytes / 1024.0 / 1024 / 1024)
    bytes >= 1024L * 1024 -> String.format(Locale.US, "%.0f MB", bytes / 1024.0 / 1024)
    bytes >= 1024L -> String.format(Locale.US, "%.0f KB", bytes / 1024.0)
    else -> "$bytes B"
}

/**
 * 转换记录底部弹层。由顶部应用栏的历史按钮打开；点击记录查看详情，可导出、删除或把缓存存档发给其他功能页。
 *
 * 固定占屏高 80%，只能点击遮罩或返回键关闭（列表滚动不会被下拉手势劫持）。
 *
 * @param onSendToTool 用户选择"发送到某功能"后回调；实现方负责 [onDismiss] 之后的路由跳转与票据投递。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConversionHistorySheet(
    onDismiss: () -> Unit,
    onSendToTool: (route: String, ticket: WorldHandoffTicket) -> Unit
) {
    val context = LocalContext.current
    val archiveManager = remember { ArchiveManager(context) }
    val records by HistoryManager.records.collectAsState()
    val scope = rememberCoroutineScope()
    val metrics = rememberAdaptiveMetrics()
    var detailRecord by remember { mutableStateOf<ConversionHistoryRecord?>(null) }
    var exportRecord by remember { mutableStateOf<ConversionHistoryRecord?>(null) }
    var exportAction by remember { mutableStateOf<HistoryExportAction?>(null) }
    var exportingRecordId by remember { mutableStateOf<String?>(null) }
    var selectionMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var deleteIds by remember { mutableStateOf<Set<String>?>(null) }
    var clearConfirm by remember { mutableStateOf(false) }
    var chineseImportRecord by remember { mutableStateOf<ConversionHistoryRecord?>(null) }
    var javaImportRecord by remember { mutableStateOf<ConversionHistoryRecord?>(null) }

    var sheetVisible by remember { mutableStateOf(false) }
    var isDismissing by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        sheetVisible = true
    }

    fun requestAnimatedDismiss() {
        if (isDismissing) return
        isDismissing = true
        sheetVisible = false
        scope.launch {
            delay(210L)
            onDismiss()
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        val record = exportRecord
        val action = exportAction
        if (uri != null && record != null && action != null) {
            val worldDir = record.cachedWorldDir
            if (worldDir == null) {
                Toast.makeText(context, context.getString(R.string.history_cache_missing), Toast.LENGTH_SHORT).show()
            } else {
                exportingRecordId = record.id
                scope.launch {
                    val result = withContext(Dispatchers.IO) {
                        archiveManager.exportToUri(
                            targetTreeUri = uri,
                            worldName = record.worldName,
                            sourceDir = worldDir,
                            packAsArchive = action == HistoryExportAction.ARCHIVE,
                            isBedrock = HistoryActions.exportAsMcworld(record)
                        )
                    }
                    exportingRecordId = null
                    result.onSuccess {
                        withContext(Dispatchers.IO) { HistoryManager.updateExportLocation(record.id, uri.toString()) }
                        Toast.makeText(context, context.getString(R.string.history_export_success), Toast.LENGTH_SHORT).show()
                    }.onFailure { err ->
                        Toast.makeText(
                            context,
                            context.getString(R.string.history_export_fail, err.message),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }
        }
        exportRecord = null
        exportAction = null
    }

    fun importToGame(record: ConversionHistoryRecord) {
        val worldDir = record.cachedWorldDir
        if (worldDir == null) {
            Toast.makeText(context, context.getString(R.string.history_cache_missing), Toast.LENGTH_SHORT).show()
            return
        }
        if (exportingRecordId != null) return
        exportingRecordId = record.id
        scope.launch {
            try {
                val safeName = record.worldName.replace(Regex("[\\\\/:*?\"<>|]"), "_").ifBlank { "Converted_World" }
                val zipFile = withContext(Dispatchers.IO) {
                    val importDir = File(context.cacheDir, "import").apply { mkdirs() }
                    importDir.listFiles()?.forEach { it.deleteRecursively() }
                    File(importDir, "$safeName.mcworld").also { archiveManager.zipDirectoryToFile(worldDir, it) }
                }
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", zipFile)
                val intent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, "application/octet-stream")
                    setPackage("com.mojang.minecraftpe")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                    clipData = ClipData.newRawUri("", uri)
                }
                context.startActivity(intent)
            } catch (_: ActivityNotFoundException) {
                Toast.makeText(context, context.getString(R.string.converter_import_missing_app), Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(
                    context,
                    context.getString(R.string.converter_import_failed, e.message ?: ""),
                    Toast.LENGTH_SHORT
                ).show()
            } finally {
                exportingRecordId = null
            }
        }
    }

    fun requestDelete(ids: Set<String>) {
        if (ids.isNotEmpty()) deleteIds = ids
    }

    fun sendTo(route: String, record: ConversionHistoryRecord, hint: WorldHandoffTicket.Hint? = null) {
        val worldDir = record.cachedWorldDir ?: run {
            Toast.makeText(context, context.getString(R.string.history_cache_missing), Toast.LENGTH_SHORT).show()
            return
        }
        detailRecord = null
        onSendToTool(
            route,
            WorldHandoffTicket(
                requestId = WorldHandoff.newRequestId(),
                source = WorldSource.Directory(worldDir),
                origin = HandoffOrigin.HISTORY,
                displayName = record.worldName,
                hint = hint
            )
        )
        onDismiss()
    }

    Dialog(
        onDismissRequest = { requestAnimatedDismiss() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        val dialogView = LocalView.current
        val isDarkSurface = MaterialTheme.colorScheme.surface.luminance() < 0.5f
        SideEffect {
            (dialogView.parent as? DialogWindowProvider)?.window?.let { window ->
                window.setDimAmount(0f)
                window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
                window.setLayout(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT
                )
                WindowCompat.setDecorFitsSystemWindows(window, false)
                window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
                @Suppress("DEPRECATION")
                window.statusBarColor = Color.Transparent.toArgb()
                @Suppress("DEPRECATION")
                window.navigationBarColor = Color.Transparent.toArgb()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    window.isNavigationBarContrastEnforced = false
                }
                val controller = WindowCompat.getInsetsController(window, dialogView)
                controller.isAppearanceLightStatusBars = !isDarkSurface
                controller.isAppearanceLightNavigationBars = !isDarkSurface
            }
        }

        val scrimAlpha by animateFloatAsState(
            targetValue = if (sheetVisible) 0.38f else 0f,
            animationSpec = tween(
                durationMillis = if (sheetVisible) 240 else 190,
                easing = FastOutSlowInEasing
            ),
            label = "history_sheet_scrim"
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = scrimAlpha))
        ) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .pointerInput(Unit) {
                        detectTapGestures { requestAnimatedDismiss() }
                    }
            )

            AnimatedVisibility(
                visible = sheetVisible,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .widthIn(max = metrics.maxContentWidth)
                    .fillMaxHeight(0.82f),
                enter = slideInVertically(
                    initialOffsetY = { (it * 0.45f).toInt() + 80 },
                    animationSpec = spring(dampingRatio = 0.86f, stiffness = 420f)
                ) + fadeIn(tween(180)),
                exit = slideOutVertically(
                    targetOffsetY = { it },
                    animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing)
                ) + fadeOut(tween(150))
            ) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .navigationBarsPadding()
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 12.dp, bottom = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(width = 36.dp, height = 4.dp)
                                    .clip(PillShape)
                                    .background(
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.36f)
                                    )
                            )
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 22.dp, end = 16.dp, top = 4.dp, bottom = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AnimatedContent(
                                targetState = selectionMode to selectedIds.size,
                                modifier = Modifier.weight(1f),
                                transitionSpec = {
                                    fadeIn(tween(180)) togetherWith fadeOut(tween(120))
                                },
                                label = "history_header_title"
                            ) { (inSelection, count) ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(
                                        text = if (inSelection) {
                                            stringResource(R.string.history_selected_count, count)
                                        } else {
                                            stringResource(R.string.history_title)
                                        },
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = (-0.3).sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (!inSelection && records.isNotEmpty()) {
                                        Md3eStatusBadge(
                                            text = records.size.toString(),
                                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }

                            AnimatedContent(
                                targetState = selectionMode,
                                transitionSpec = {
                                    fadeIn(tween(180)) togetherWith fadeOut(tween(120))
                                },
                                label = "history_header_actions"
                            ) { inSelection ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    if (inSelection) {
                                        val canDelete = selectedIds.isNotEmpty()
                                        ChunkoidTopBarActionButton(
                                            icon = Icons.Outlined.Delete,
                                            contentDescription = stringResource(R.string.history_delete_selected),
                                            onClick = { requestDelete(selectedIds) },
                                            enabled = canDelete,
                                            tint = if (canDelete) {
                                                MaterialTheme.colorScheme.onErrorContainer
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            containerColor = if (canDelete) {
                                                MaterialTheme.colorScheme.errorContainer
                                            } else {
                                                MaterialTheme.colorScheme.surfaceContainerHigh
                                            }
                                        )
                                        ChunkoidTopBarActionButton(
                                            icon = Icons.Outlined.Close,
                                            contentDescription = stringResource(R.string.history_close),
                                            onClick = {
                                                selectionMode = false
                                                selectedIds = emptySet()
                                            }
                                        )
                                    } else if (records.isNotEmpty()) {
                                        ChunkoidTopBarActionButton(
                                            icon = Icons.Outlined.Check,
                                            contentDescription = stringResource(R.string.history_select_mode),
                                            onClick = { selectionMode = true }
                                        )
                                        ChunkoidTopBarActionButton(
                                            icon = Icons.Outlined.Delete,
                                            contentDescription = stringResource(R.string.history_clear_desc),
                                            onClick = { clearConfirm = true }
                                        )
                                    }
                                }
                            }
                        }

                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                        )

                        if (records.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                                    .padding(horizontal = 32.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(14.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(64.dp)
                                            .clip(SquircleIconShape)
                                            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.History,
                                            contentDescription = null,
                                            modifier = Modifier.size(30.dp),
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    Text(
                                        text = stringResource(R.string.history_empty),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                items(records, key = { it.id }) { record ->
                                    HistoryItemCard(
                                        record = record,
                                        isExporting = exportingRecordId == record.id,
                                        selectionMode = selectionMode,
                                        selected = record.id in selectedIds,
                                        modifier = Modifier.animateItem(
                                            fadeInSpec = tween(220),
                                            fadeOutSpec = tween(180),
                                            placementSpec = spring(
                                                dampingRatio = 0.84f,
                                                stiffness = 420f
                                            )
                                        ),
                                        onClick = {
                                            if (selectionMode) {
                                                selectedIds = if (record.id in selectedIds) {
                                                    selectedIds - record.id
                                                } else {
                                                    selectedIds + record.id
                                                }
                                            } else {
                                                detailRecord = record
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    detailRecord?.let { record ->
        val hasWorld = record.cachedWorldDir != null
        val busy = exportingRecordId != null
        val clipboard = LocalClipboardManager.current
        HistoryDetailDialog(
            record = record,
            hasWorld = hasWorld,
            busy = busy,
            onDismiss = { detailRecord = null },
            onExport = { action ->
                when (action) {
                    HistoryExportAction.ARCHIVE, HistoryExportAction.FOLDER -> {
                        exportRecord = record
                        exportAction = action
                        exportLauncher.launch(null)
                    }
                    HistoryExportAction.IMPORT_GAME -> {
                        importToGame(record)
                    }
                    HistoryExportAction.IMPORT_CHINESE -> {
                        chineseImportRecord = record
                    }
                    HistoryExportAction.IMPORT_JAVA -> {
                        javaImportRecord = record
                    }
                    HistoryExportAction.COPY_EXPORT_URI -> {
                        record.exportedUri?.let {
                            clipboard.setText(AnnotatedString(it))
                            Toast.makeText(
                                context,
                                context.getString(R.string.history_export_copied),
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                }
            },
            onSend = { action -> sendTo(action.route, record, action.hint) },
            onDelete = {
                requestDelete(setOf(record.id))
            }
        )
    }

    chineseImportRecord?.let { record ->
        ChineseImportDialog(record = record, onDismiss = { chineseImportRecord = null })
    }

    javaImportRecord?.let { record ->
        JavaImportDialog(record = record, onDismiss = { javaImportRecord = null })
    }

    if (clearConfirm) {
        AlertDialog(
            onDismissRequest = { clearConfirm = false },
            shape = ExpressiveShapes.large,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = {
                Text(
                    stringResource(R.string.history_delete_confirm),
                    fontWeight = FontWeight.Bold
                )
            },
            text = { Text(stringResource(R.string.history_delete_message, records.size)) },
            confirmButton = {
                TextButton(onClick = {
                    clearConfirm = false
                    selectionMode = false
                    selectedIds = emptySet()
                    scope.launch(Dispatchers.IO) { HistoryManager.clearHistory() }
                }) {
                    Text(
                        stringResource(R.string.history_delete_action),
                        color = MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { clearConfirm = false }) {
                    Text(stringResource(R.string.history_close))
                }
            }
        )
    }

    deleteIds?.let { ids ->
        AlertDialog(
            onDismissRequest = { deleteIds = null },
            shape = ExpressiveShapes.large,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = {
                Text(
                    stringResource(R.string.history_delete_confirm),
                    fontWeight = FontWeight.Bold
                )
            },
            text = { Text(stringResource(R.string.history_delete_message, ids.size)) },
            confirmButton = {
                TextButton(onClick = {
                    deleteIds = null
                    detailRecord = null
                    scope.launch {
                        withContext(Dispatchers.IO) { HistoryManager.deleteRecords(ids) }
                        selectedIds = emptySet()
                        if (HistoryManager.records.value.isEmpty()) selectionMode = false
                    }
                }) {
                    Text(
                        stringResource(R.string.history_delete_action),
                        color = MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteIds = null }) {
                    Text(stringResource(R.string.history_close))
                }
            }
        )
    }
}

/** 功能页名称（转换 / 裁剪 / 解密 / 加密 / 投影转换 / MIDI 音乐）。 */
internal val TaskKind.titleRes: Int
    get() = when (this) {
        TaskKind.CONVERT -> R.string.feature_conv_title
        TaskKind.PRUNE -> R.string.feature_prune_title
        TaskKind.DECRYPT -> R.string.decryptor_mode_decrypt
        TaskKind.ENCRYPT -> R.string.decryptor_mode_encrypt
        TaskKind.STRUCTURE -> R.string.feature_struct_title
        TaskKind.MIDI -> R.string.feature_midi_title
    }

@Composable
internal fun editionText(edition: Edition): String = stringResource(edition.nameRes)

/** 目标文案：加解密用"已解密/已加密"，其余附上目标版本。 */
@Composable
internal fun targetText(record: ConversionHistoryRecord): String {
    val base = when (record.kind) {
        TaskKind.DECRYPT -> stringResource(R.string.decrypt_platform_decrypted)
        TaskKind.ENCRYPT -> stringResource(R.string.decrypt_platform_encrypted)
        TaskKind.CONVERT, TaskKind.PRUNE, TaskKind.STRUCTURE, TaskKind.MIDI -> editionText(record.targetEdition)
    }
    return if (record.targetVersion.isNullOrBlank() || record.kind.isCrypt) base else "$base ${record.targetVersion}"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryItemCard(
    record: ConversionHistoryRecord,
    isExporting: Boolean,
    selectionMode: Boolean = false,
    selected: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val containerColor by animateColorAsState(
        targetValue = if (selectionMode && selected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        } else {
            MaterialTheme.colorScheme.surfaceContainer
        },
        animationSpec = tween(180),
        label = "history_card_container"
    )
    val borderColor by animateColorAsState(
        targetValue = if (selectionMode && selected) {
            MaterialTheme.colorScheme.primary
        } else {
            Color.Transparent
        },
        animationSpec = tween(180),
        label = "history_card_border"
    )

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = ExpressiveShapes.large,
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = if (selectionMode && selected) BorderStroke(1.5.dp, borderColor) else null,
        onClick = onClick
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AnimatedVisibility(
                    visible = selectionMode,
                    enter = expandHorizontally(spring(dampingRatio = 0.85f, stiffness = 480f)) + fadeIn(tween(150)),
                    exit = shrinkHorizontally(tween(160)) + fadeOut(tween(120))
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = selected, onCheckedChange = { onClick() })
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                }

                val bitmap = remember(record.iconPath) {
                    if (record.iconPath != null) BitmapFactory.decodeFile(record.iconPath) else null
                }

                if (bitmap != null) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(56.dp)
                            .clip(SquircleIconShape)
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(SquircleIconShape)
                            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Public,
                            contentDescription = null,
                            modifier = Modifier.size(26.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                Spacer(modifier = Modifier.width(14.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = record.worldName,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Md3eStatusBadge(
                            text = stringResource(record.kind.titleRes),
                            containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.85f),
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    Text(
                        text = "${editionText(record.sourceEdition)} → ${targetText(record)}",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    val sdf = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()) }
                    val timeLabel = stringResource(
                        R.string.history_item_time,
                        sdf.format(Date(record.createdAt)),
                        record.durationMs / 1000
                    )
                    val metaText = if (record.sizeBytes > 0L) {
                        "$timeLabel · ${formatSize(record.sizeBytes)}"
                    } else {
                        timeLabel
                    }
                    Text(
                        text = metaText,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }

            AnimatedVisibility(
                visible = isExporting,
                enter = expandVertically(tween(180)) + fadeIn(tween(180)),
                exit = shrinkVertically(tween(160)) + fadeOut(tween(140))
            ) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 12.dp)
                        .height(4.dp)
                        .clip(PillShape),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                )
            }
        }
    }
}
