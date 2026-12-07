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
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.noches.chunkoidng.R
import com.noches.chunkoidng.ui.components.ChunkoidResponsiveContainer
import com.noches.chunkoidng.ui.components.ChunkoidSubPageTopBar
import com.noches.chunkoidng.ui.components.ChunkoidTopBarActionButton
import com.noches.chunkoidng.core.world.ArchiveManager
import com.noches.chunkoidng.core.world.ConversionHistoryRecord
import com.noches.chunkoidng.core.world.HistoryManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class HistoryExportAction { ARCHIVE, FOLDER }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConversionHistoryScreen(
    onNavigateBack: () -> Unit,
    onNavigateToCrypt: (String, String) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current
    val historyManager = remember { HistoryManager(context) }
    val archiveManager = remember { ArchiveManager(context) }
    var records by remember { mutableStateOf<List<ConversionHistoryRecord>>(emptyList()) }
    val scope = rememberCoroutineScope()
    var detailRecord by remember { mutableStateOf<ConversionHistoryRecord?>(null) }
    var exportRecord by remember { mutableStateOf<ConversionHistoryRecord?>(null) }
    var exportAction by remember { mutableStateOf<HistoryExportAction?>(null) }
    var exportingRecordId by remember { mutableStateOf<String?>(null) }
    var isExporting by remember { mutableStateOf(false) }
    var selectionMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var deleteIds by remember { mutableStateOf<Set<String>?>(null) }

    LaunchedEffect(historyManager) {
        records = withContext(Dispatchers.IO) { historyManager.getRecords() }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        val record = exportRecord
        val action = exportAction
        if (uri != null && record != null && action != null) {
            val worldDir = record.worldDir?.let(::File)
            if (worldDir == null || !worldDir.exists()) {
                Toast.makeText(context, context.getString(R.string.history_cache_missing), Toast.LENGTH_SHORT).show()
            } else {
                isExporting = true
                exportingRecordId = record.id
                scope.launch {
                    val result = archiveManager.exportToUri(
                        targetTreeUri = uri,
                        worldName = record.worldName,
                        sourceDir = worldDir,
                        packAsArchive = action == HistoryExportAction.ARCHIVE,
                        isBedrock = isBedrockRecord(record)
                    )
                    isExporting = false
                    exportingRecordId = null
                    result.onSuccess {
                        withContext(Dispatchers.IO) {
                            historyManager.updateExportLocation(record.id, uri.toString())
                        }
                        records = withContext(Dispatchers.IO) { historyManager.getRecords() }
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
        val worldDir = record.worldDir?.let(::File)
        if (worldDir == null || !worldDir.exists()) {
            Toast.makeText(context, context.getString(R.string.history_cache_missing), Toast.LENGTH_SHORT).show()
            return
        }
        if (isExporting) return
        isExporting = true
        scope.launch {
            try {
                val safeName = record.worldName.replace(Regex("[\\\\/:*?\"<>|]"), "_").ifBlank { "Converted_World" }
                val importDir = File(context.cacheDir, "import").apply { mkdirs() }
                importDir.listFiles()?.forEach { it.deleteRecursively() }
                val zipFile = File(importDir, "$safeName.mcworld")
                archiveManager.zipDirectoryToFile(worldDir, zipFile)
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
                isExporting = false
            }
        }
    }

    fun requestDelete(ids: Set<String>) {
        if (ids.isNotEmpty()) deleteIds = ids
    }

    Scaffold(
        topBar = {
            ChunkoidSubPageTopBar(
                title = if (selectionMode) {
                    stringResource(R.string.history_selected_count, selectedIds.size)
                } else {
                    stringResource(R.string.history_title)
                },
                onNavigateBack = onNavigateBack,
                backContentDescription = stringResource(R.string.history_back_desc),
                actions = {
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
                            onClick = {
                                historyManager.clearHistory()
                                records = emptyList()
                            }
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        ChunkoidResponsiveContainer(modifier = Modifier.padding(innerPadding)) { hPadding ->
            if (records.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.history_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = hPadding, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                items(records, key = { it.id }) { record ->
                    HistoryItemCard(
                        record = record,
                        isExporting = isExporting && exportingRecordId == record.id,
                        selectionMode = selectionMode,
                        selected = record.id in selectedIds,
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

    detailRecord?.let { record ->
        val worldDir = record.worldDir?.let(::File)
        val hasWorld = worldDir != null && worldDir.exists()
        val bedrock = isBedrockRecord(record)

        AlertDialog(
            onDismissRequest = { detailRecord = null },
            title = { Text(stringResource(R.string.history_detail_title), fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(stringResource(R.string.history_detail_name, record.worldName))
                    Text(stringResource(R.string.history_detail_source, resolvePlatformText(record.sourcePlatform)))
                    Text(stringResource(R.string.history_detail_target, resolvePlatformText(record.targetPlatform)))
                    Text(stringResource(R.string.history_detail_duration, record.durationMs / 1000.0))
                    if (record.exportedUri != null) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(stringResource(R.string.history_detail_export_uri_title), fontWeight = FontWeight.Bold)
                        Text(
                            record.exportedUri,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (!hasWorld) {
                        Text(stringResource(R.string.history_cache_missing), color = MaterialTheme.colorScheme.error)
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    if (hasWorld) {
                        OutlinedButton(
                            onClick = {
                                detailRecord = null
                                exportRecord = record
                                exportAction = HistoryExportAction.ARCHIVE
                                exportLauncher.launch(null)
                            },
                            enabled = !isExporting,
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(stringResource(R.string.history_detail_export_archive)) }
                        OutlinedButton(
                            onClick = {
                                detailRecord = null
                                exportRecord = record
                                exportAction = HistoryExportAction.FOLDER
                                exportLauncher.launch(null)
                            },
                            enabled = !isExporting,
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(stringResource(R.string.history_detail_export_folder)) }
                        if (bedrock) {
                            OutlinedButton(
                                onClick = {
                                    detailRecord = null
                                    importToGame(record)
                                },
                                enabled = !isExporting,
                                modifier = Modifier.fillMaxWidth()
                            ) { Text(stringResource(R.string.history_detail_import_game)) }
                            OutlinedButton(
                                onClick = {
                                    detailRecord = null
                                    onNavigateToCrypt(worldDir!!.absolutePath, "encrypt")
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) { Text(stringResource(R.string.history_detail_encrypt)) }
                        }
                        if (isEncryptedRecord(record)) {
                            OutlinedButton(
                                onClick = {
                                    detailRecord = null
                                    onNavigateToCrypt(worldDir!!.absolutePath, "decrypt")
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) { Text(stringResource(R.string.history_detail_decrypt)) }
                        }
                    }
                    TextButton(
                        onClick = {
                            detailRecord = null
                            requestDelete(setOf(record.id))
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(stringResource(R.string.history_detail_delete), color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { detailRecord = null }) {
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
                        withContext(Dispatchers.IO) { historyManager.deleteRecords(ids) }
                        records = withContext(Dispatchers.IO) { historyManager.getRecords() }
                        selectedIds = emptySet()
                        if (records.isEmpty()) selectionMode = false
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
                    text = "${resolvePlatformText(record.sourcePlatform)} → ${resolvePlatformText(record.targetPlatform)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
                val sdf = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()) }
                Text(
                    text = stringResource(
                        R.string.history_item_time,
                        sdf.format(Date(record.timestamp)),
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

private fun isBedrockRecord(record: ConversionHistoryRecord): Boolean {
    return record.targetPlatform.contains("Bedrock", ignoreCase = true) ||
            record.targetPlatform.contains("BE", ignoreCase = true) ||
            record.targetPlatform.contains("基岩") ||
            record.targetPlatform.contains("統合") ||
            isDecryptedRecord(record)
}

private fun isDecryptedRecord(record: ConversionHistoryRecord): Boolean {
    return record.targetPlatform.contains("Decrypted", ignoreCase = true) ||
            record.targetPlatform.contains("已解密") ||
            record.targetPlatform.contains("復号")
}

private fun isEncryptedRecord(record: ConversionHistoryRecord): Boolean {
    if (record.targetPlatform.contains("Encrypted", ignoreCase = true) ||
        record.targetPlatform.contains("已加密")
    ) return true
    return (record.sourcePlatform.contains("Netease", ignoreCase = true) ||
            record.sourcePlatform.contains("网易")) && !isDecryptedRecord(record)
}

@Composable
private fun resolvePlatformText(raw: String): String {
    return when {
        raw.contains("JAVA", ignoreCase = true) || raw.contains("JE", ignoreCase = true) -> stringResource(R.string.platform_java)
        raw.contains("BEDROCK", ignoreCase = true) || raw.contains("BE", ignoreCase = true) || raw.contains("基岩", ignoreCase = true) || raw.contains("統合", ignoreCase = true) -> stringResource(R.string.platform_bedrock)
        else -> raw
    }
}
