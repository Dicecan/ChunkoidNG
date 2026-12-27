package com.noches.chunkoidng.ui.screens.history

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Intent
import android.graphics.BitmapFactory
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.content.FileProvider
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
import kotlinx.coroutines.Dispatchers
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
                            // 仅国际基岩版用 .mcworld；Java 版与中国版导出 .zip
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

    // 自绘模态弹层：遮罩负责「点空白关闭」，面板不挂拖拽手势，所以下滑不会把弹层带走。
    // ModalBottomSheet 的遮罩关闭同样要走 confirmValueChange，会和「禁下滑」互相打架，因此不再使用。
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        val dialogView = LocalView.current
        val darkTheme = isSystemInDarkTheme()
        SideEffect {
            // 遮罩由本组件自绘；把 Dialog 窗口自带的调暗关掉，避免两层叠加。
            // 窗口铺满整个屏幕；状态栏不隐藏，涂上与遮罩等效的实测底色。
            (dialogView.parent as? DialogWindowProvider)?.window?.let { window ->
                window.setDimAmount(0f)
                window.setLayout(
                    android.view.WindowManager.LayoutParams.MATCH_PARENT,
                    android.view.WindowManager.LayoutParams.MATCH_PARENT
                )
                // Android 15+ 忽略 statusBarColor；用 NO_LIMITS 让窗口延伸到状态栏背后，
                // 自绘遮罩直接充当状态栏底色，视觉上状态栏与遮罩同色。
                @Suppress("DEPRECATION")
                window.addFlags(android.view.WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS)
                // 状态栏不隐藏：给它涂上与遮罩叠加后等效的实测底色（浅色 AAA8AD / 深色 0D0D0F）。
                @Suppress("DEPRECATION")
                window.statusBarColor = if (darkTheme) 0xFF0D0D0F.toInt() else 0xFFAAA8AD.toInt()
            }
        }
        val scrimColor = Color.Black.copy(alpha = 0.32f)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(scrimColor)
        ) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .pointerInput(onDismiss) { detectTapGestures { onDismiss() } }
            )
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .fillMaxHeight(0.8f),
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                color = MaterialTheme.colorScheme.surface
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .navigationBarsPadding()
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(width = 32.dp, height = 4.dp)
                                .background(
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                                    shape = RoundedCornerShape(2.dp)
                                )
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 24.dp, end = 16.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (selectionMode) {
                                stringResource(R.string.history_selected_count, selectedIds.size)
                            } else {
                                stringResource(R.string.history_title)
                            },
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (selectionMode) {
                                ChunkoidTopBarActionButton(
                                    icon = Icons.Outlined.Delete,
                                    contentDescription = stringResource(R.string.history_delete_selected),
                                    onClick = { requestDelete(selectedIds) },
                                    enabled = selectedIds.isNotEmpty()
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

                    if (records.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(stringResource(R.string.history_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(records, key = { it.id }) { record ->
                                HistoryItemCard(
                                    record = record,
                                    isExporting = exportingRecordId == record.id,
                                    selectionMode = selectionMode,
                                    selected = record.id in selectedIds,
                                    onClick = {
                                        if (selectionMode) {
                                            selectedIds = if (record.id in selectedIds) selectedIds - record.id else selectedIds + record.id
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
                        // 详情弹窗保持打开：关一层再开一层会造成遮罩闪烁。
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
                // 不先关详情对话框：直接在其上叠加确认框，避免两层 Dialog 交替造成遮罩闪烁。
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
            title = { Text(stringResource(R.string.history_delete_confirm)) },
            text = { Text(stringResource(R.string.history_delete_message, records.size)) },
            confirmButton = {
                TextButton(onClick = {
                    clearConfirm = false
                    selectionMode = false
                    selectedIds = emptySet()
                    scope.launch(Dispatchers.IO) { HistoryManager.clearHistory() }
                }) {
                    Text(stringResource(R.string.history_delete_action), color = MaterialTheme.colorScheme.error)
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
            title = { Text(stringResource(R.string.history_delete_confirm)) },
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
                    Text(stringResource(R.string.history_delete_action), color = MaterialTheme.colorScheme.error)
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
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        onClick = onClick
    ) {
        Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            if (selectionMode) {
                Checkbox(checked = selected, onCheckedChange = { onClick() })
                Spacer(modifier = Modifier.width(8.dp))
            }
            val bitmap = remember(record.iconPath) {
                if (record.iconPath != null) BitmapFactory.decodeFile(record.iconPath) else null
            }

            if (bitmap != null) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = null,
                    modifier = Modifier.size(56.dp).clip(RoundedCornerShape(8.dp))
                )
            } else {
                Box(
                    modifier = Modifier.size(56.dp).clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Outlined.Public,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }

            Spacer(modifier = Modifier.width(16.dp))

            Column {
                Text(record.worldName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "${editionText(record.sourceEdition)} → ${targetText(record)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
                val sdf = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()) }
                Text(
                    text = stringResource(
                        R.string.history_item_time,
                        sdf.format(Date(record.createdAt)),
                        record.durationMs / 1000
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
    }
}
