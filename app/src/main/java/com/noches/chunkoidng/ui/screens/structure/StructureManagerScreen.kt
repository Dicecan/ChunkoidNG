package com.noches.chunkoidng.ui.screens.structure

import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.automirrored.outlined.Input
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.noches.chunkoidng.R
import com.noches.chunkoidng.core.leveldb.BedrockBlockState
import com.noches.chunkoidng.core.structure.exporter.BedrockWorldStructureExtractor
import com.noches.chunkoidng.core.structure.mapper.ModFilterMode
import com.noches.chunkoidng.core.structure.model.*
import com.noches.chunkoidng.core.structure.preview.PreviewMode
import com.noches.chunkoidng.core.structure.preview.RenderStats
import com.noches.chunkoidng.ui.components.ChunkoidResponsiveContainer
import com.noches.chunkoidng.ui.components.ChunkoidSubPageTopBar
import com.noches.chunkoidng.ui.components.Md3eCardHeader
import com.noches.chunkoidng.ui.components.Md3eSectionCard
import com.noches.chunkoidng.ui.components.Md3eSegmentOption
import com.noches.chunkoidng.ui.components.Md3eSegmentedSwitch
import com.noches.chunkoidng.ui.navigation.AppNavigationRequests
import com.noches.chunkoidng.ui.theme.ChipBadgeShape
import com.noches.chunkoidng.ui.theme.ExpressiveShapes
import com.noches.chunkoidng.ui.theme.PillShape
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun StructureManagerScreen(
    onNavigateBack: () -> Unit,
    viewModel: StructureManagerViewModel = viewModel()
) {
    val state by viewModel.uiState.collectAsState()
    val context = LocalContext.current

    val stagedFiles by AppNavigationRequests.stagedFilesByRoute.collectAsState()
    LaunchedEffect(stagedFiles["structure_manager"]?.requestId) {
        AppNavigationRequests.consumeIncomingFile("structure_manager")?.let { payload ->
            val lower = payload.displayName.lowercase()
            if (lower.endsWith(".mcworld")) {
                viewModel.setActiveTab(StructureTab.BEDROCK_EXPORT)
                viewModel.scanBedrockWorldArchive(context, payload.uri)
            } else {
                viewModel.setActiveTab(StructureTab.SCHEMATIC_CONVERT)
                viewModel.selectSourceUri(context, payload.uri, payload.displayName)
            }
        }
    }
    // 历史记录 / 外部 Intent 投递的存档：默认作为"注入已有存档"的基底；外部 .mcworld 仍走扫描
    com.noches.chunkoidng.ui.navigation.CollectWorldHandoffs("structure_manager", viewModel)
 
     var editingExtra by remember { mutableStateOf<ExtraSchematicEntry?>(null) }
    var showCustomLayerDialog by remember { mutableStateOf(false) }
    var showAdvancedOptions by remember { mutableStateOf(false) }
    var pendingSingleExportInfo by remember { mutableStateOf<BedrockStructureInfo?>(null) }

    val primaryPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) viewModel.selectSourceUri(context, uri)
    }

    val extraPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) viewModel.addExtraSchematic(context, uri)
    }

    val baseWorldPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) viewModel.selectBaseWorldUri(context, uri)
    }

    val scanWorldPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) viewModel.scanBedrockWorldArchive(context, uri)
    }

    val saveMcworldLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri: Uri? ->
        if (uri != null) {
            viewModel.saveLastOutputToUri(context, uri) { ok ->
                val msgRes = if (ok) R.string.struct_save_success else R.string.struct_save_failed
                Toast.makeText(context, msgRes, Toast.LENGTH_SHORT).show()
            }
        }
    }

    val exportSchematicAsMcStructureLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri: Uri? ->
        if (uri != null) {
            viewModel.exportCurrentSchematicAsMcStructure(context, uri) { ok ->
                val msgRes = if (ok) R.string.struct_export_mcstructure_success else R.string.struct_save_failed
                Toast.makeText(context, msgRes, Toast.LENGTH_SHORT).show()
            }
        }
    }

    val exportSingleBedrockStructureLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri: Uri? ->
        val info = pendingSingleExportInfo
        pendingSingleExportInfo = null
        if (uri != null && info != null) {
            viewModel.exportSingleBedrockStructure(context, info, uri) { ok ->
                val msgRes = if (ok) R.string.struct_export_mcstructure_success else R.string.struct_save_failed
                Toast.makeText(context, msgRes, Toast.LENGTH_SHORT).show()
            }
        }
    }

    val exportBatchZipLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri: Uri? ->
        if (uri != null) {
            viewModel.exportBatchBedrockStructures(context, uri) { count ->
                if (count > 0) {
                    Toast.makeText(context, context.getString(R.string.struct_batch_export_success, count), Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(context, R.string.struct_save_failed, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    Scaffold(
        topBar = {
            ChunkoidSubPageTopBar(
                title = stringResource(R.string.feature_struct_title),
                onNavigateBack = onNavigateBack
            )
        }
    ) { innerPadding ->
        ChunkoidResponsiveContainer(modifier = Modifier.padding(innerPadding)) { hPadding ->
            Column(modifier = Modifier.fillMaxSize()) {
                Md3eSegmentedSwitch(
                    options = listOf(
                        Md3eSegmentOption(StructureTab.SCHEMATIC_CONVERT, stringResource(R.string.struct_tab_convert), Icons.Outlined.ViewInAr),
                        Md3eSegmentOption(StructureTab.BEDROCK_EXPORT, stringResource(R.string.struct_tab_bedrock_export), Icons.Outlined.Archive)
                    ),
                    selectedValue = state.activeTab,
                    onSelect = { viewModel.setActiveTab(it) },
                    modifier = Modifier.padding(horizontal = hPadding, vertical = 8.dp)
                )

            AnimatedVisibility(visible = !state.errorMessage.isNullOrBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Error, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = state.errorMessage.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { viewModel.clearMessages() }) {
                            Text(stringResource(R.string.common_close))
                        }
                    }
                }
            }

            AnimatedVisibility(visible = !state.infoMessage.isNullOrBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Outlined.Info, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = state.infoMessage.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { viewModel.clearMessages() }) {
                            Text(stringResource(R.string.common_close))
                        }
                    }
                }
            }

            when (state.activeTab) {
                StructureTab.SCHEMATIC_CONVERT -> {
                    SchematicConvertTabContent(
                        state = state,
                        viewModel = viewModel,
                        showAdvancedOptions = showAdvancedOptions,
                        onToggleAdvanced = { showAdvancedOptions = !showAdvancedOptions },
                        onPickPrimary = { primaryPicker.launch(arrayOf("*/*")) },
                        onAddExtra = { extraPicker.launch(arrayOf("*/*")) },
                        onEditExtra = { editingExtra = it },
                        onPickBaseWorld = { baseWorldPicker.launch(arrayOf("*/*")) },
                        onOpenCustomLayers = { showCustomLayerDialog = true },
                        onExportMcStructure = {
                            val baseName = state.sourceFileName.substringBeforeLast(".").ifBlank { "structure" }
                            exportSchematicAsMcStructureLauncher.launch("${BedrockWorldStructureExtractor.sanitizeFileName(baseName)}.mcstructure")
                        },
                        onStartConvert = { viewModel.startConversion(context) }
                    )
                }

                StructureTab.BEDROCK_EXPORT -> {
                    BedrockWorldExportTabContent(
                        state = state,
                        viewModel = viewModel,
                        onPickWorld = { scanWorldPicker.launch(arrayOf("*/*")) },
                        onExportSingle = { info ->
                            pendingSingleExportInfo = info
                            val safe = BedrockWorldStructureExtractor.sanitizeFileName(info.displayName)
                            exportSingleBedrockStructureLauncher.launch("$safe.mcstructure")
                        },
                        onExportBatch = {
                            val safeWorld = BedrockWorldStructureExtractor.sanitizeFileName(state.scanWorldName.ifBlank { "bedrock_structures" })
                            exportBatchZipLauncher.launch("${safeWorld}_structures.zip")
                        }
                    )
                }
            }
            }
        }
    }

    editingExtra?.let { entry ->
        ChildSchematicConfigDialog(
            entry = entry,
            onDismiss = { editingExtra = null },
            onConfirm = { pos, align, pasteAir ->
                viewModel.updateExtraSchematic(entry.id, pos, align, pasteAir)
                editingExtra = null
            }
        )
    }

    if (showCustomLayerDialog) {
        CustomLayerEditorDialog(
            initialLayers = state.customLayers,
            onDismiss = { showCustomLayerDialog = false },
            onConfirm = { layers ->
                viewModel.setCustomLayers(layers)
                showCustomLayerDialog = false
            }
        )
    }

    if (state.showResultDialog && state.lastResult != null) {
        val res = state.lastResult!!
        AlertDialog(
            onDismissRequest = { viewModel.dismissResultDialog() },
            icon = { Icon(Icons.Default.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
            title = { Text(stringResource(R.string.struct_result_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.struct_result_world_name, res.worldName),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = stringResource(
                            R.string.struct_result_stats,
                            String.format(Locale.US, "%,d", res.totalBlocksConverted),
                            res.chunksGenerated,
                            res.subChunksWritten,
                            res.durationMs
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (res.unmappedBlocks.isNotEmpty()) {
                        Text(
                            text = stringResource(R.string.struct_result_unmapped_count, res.unmappedBlocks.size),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.tertiary
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.dismissResultDialog()
                        val safe = BedrockWorldStructureExtractor.sanitizeFileName(res.worldName.ifBlank { "world" })
                        saveMcworldLauncher.launch("$safe.mcworld")
                    }
                ) {
                    Icon(Icons.Outlined.SaveAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.struct_save_mcworld))
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissResultDialog() }) {
                    Text(stringResource(R.string.common_close))
                }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SchematicConvertTabContent(
    state: StructureManagerUiState,
    viewModel: StructureManagerViewModel,
    showAdvancedOptions: Boolean,
    onToggleAdvanced: () -> Unit,
    onPickPrimary: () -> Unit,
    onAddExtra: () -> Unit,
    onEditExtra: (ExtraSchematicEntry) -> Unit,
    onPickBaseWorld: () -> Unit,
    onOpenCustomLayers: () -> Unit,
    onExportMcStructure: () -> Unit,
    onStartConvert: () -> Unit
) {
    val scrollState = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = ExpressiveShapes.large,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.struct_source_section_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = stringResource(R.string.struct_source_section_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (state.sourceUri != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.AutoMirrored.Outlined.InsertDriveFile, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = state.sourceFileName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = formatBytes(state.sourceFileSize),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            TextButton(onClick = onPickPrimary) {
                                Text(stringResource(R.string.struct_replace_file))
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FilledTonalButton(
                        onClick = onPickPrimary,
                        modifier = Modifier.weight(1f),
                        shape = PillShape,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        Icon(Icons.Outlined.FileOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.struct_pick_primary),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    OutlinedButton(
                        onClick = onAddExtra,
                        enabled = state.sourceUri != null,
                        modifier = Modifier.weight(1f),
                        shape = PillShape,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.struct_add_extra),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (state.extraSchematics.isNotEmpty()) {
                    HorizontalDivider()
                    Text(
                        text = stringResource(R.string.struct_extra_list_title, state.extraSchematics.size),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    state.extraSchematics.forEach { entry ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = entry.fileName,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "(${entry.position.x}, ${entry.position.y}, ${entry.position.z}) · ${entry.alignment.name}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = { onEditExtra(entry) }) {
                                    Icon(Icons.Default.Edit, contentDescription = stringResource(R.string.struct_edit_entry), modifier = Modifier.size(18.dp))
                                }
                                IconButton(onClick = { viewModel.removeExtraSchematic(entry.id) }) {
                                    Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.common_delete), tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }
        }

        if (state.sourceUri != null && (state.previewSchematic != null || state.isPreviewLoading)) {
            UnlimitedVoxelPreviewCard(
                title = stringResource(R.string.struct_preview_title),
                subtitle = stringResource(R.string.struct_preview_subtitle),
                schematic = state.previewSchematic,
                bitmap = state.previewBitmap,
                stats = state.previewStats,
                previewMode = state.previewMode,
                rotation = state.previewRotation,
                maxRenderY = state.previewMaxRenderY,
                isLoading = state.isPreviewLoading,
                onModeChange = viewModel::setPreviewMode,
                onRotate = viewModel::rotatePreview,
                onMaxRenderYChange = viewModel::setPreviewMaxRenderY,
                extraSwitcher = if (state.extraSchematics.isNotEmpty()) {
                    {
                        val chipScroll = rememberScrollState()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(chipScroll),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            FilterChip(
                                selected = state.selectedPreviewIndex == -1,
                                onClick = { viewModel.selectPreviewTarget(-1) },
                                label = { Text(stringResource(R.string.struct_preview_combined, state.extraSchematics.size + 1)) },
                                shape = PillShape
                            )
                            FilterChip(
                                selected = state.selectedPreviewIndex == 0,
                                onClick = { viewModel.selectPreviewTarget(0) },
                                label = { Text(state.sourceFileName, maxLines = 1) },
                                shape = PillShape
                            )
                            state.extraSchematics.forEachIndexed { idx, extra ->
                                FilterChip(
                                    selected = state.selectedPreviewIndex == idx + 1,
                                    onClick = { viewModel.selectPreviewTarget(idx + 1) },
                                    label = { Text(extra.fileName, maxLines = 1) },
                                    shape = PillShape
                                )
                            }
                        }
                    }
                } else null
            )
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = ExpressiveShapes.large,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = stringResource(R.string.struct_output_section_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )

                Surface(
                    shape = PillShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        val modes = listOf(
                            Triple(StructureOperationMode.CREATE_NEW, R.string.struct_mode_create_world, Icons.Outlined.AddBox),
                            Triple(StructureOperationMode.INJECT_EXISTING, R.string.struct_mode_inject_world, Icons.AutoMirrored.Outlined.Input)
                        )
                        modes.forEach { (mode, labelRes, icon) ->
                            val selected = state.operationMode == mode
                            Surface(
                                shape = PillShape,
                                color = if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(PillShape)
                                    .clickable { viewModel.setOperationMode(mode) }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = icon,
                                        contentDescription = null,
                                        tint = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = stringResource(labelRes),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                if (state.operationMode == StructureOperationMode.INJECT_EXISTING) {
                    OutlinedButton(
                        onClick = onPickBaseWorld,
                        modifier = Modifier.fillMaxWidth(),
                        shape = PillShape
                    ) {
                        Icon(Icons.Outlined.FolderZip, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (state.baseWorldFileName.isBlank()) {
                                stringResource(R.string.struct_pick_base_world)
                            } else {
                                state.baseWorldFileName
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                } else {
                    OutlinedTextField(
                        value = state.worldName,
                        onValueChange = viewModel::setWorldName,
                        label = { Text(stringResource(R.string.struct_world_name_label)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Text(
                        text = stringResource(R.string.struct_terrain_label),
                        style = MaterialTheme.typography.labelLarge
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        WorldTerrainType.entries.forEach { t ->
                            FilterChip(
                                selected = state.terrainType == t,
                                onClick = { viewModel.setTerrainType(t) },
                                label = { Text(terrainLabel(t)) },
                                shape = PillShape
                            )
                        }
                    }

                    if (state.terrainType == WorldTerrainType.CUSTOM) {
                        OutlinedButton(onClick = onOpenCustomLayers, shape = PillShape) {
                            Icon(Icons.Default.Layers, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.struct_edit_custom_layers, state.customLayers.size))
                        }
                    }
                }

                Text(
                    text = stringResource(R.string.struct_target_version_label),
                    style = MaterialTheme.typography.labelLarge
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    BedrockStructureVersion.entries.forEach { ver ->
                        FilterChip(
                            selected = state.targetVersion == ver,
                            onClick = { viewModel.setTargetVersion(ver) },
                            label = { Text(ver.displayName) },
                            shape = PillShape
                        )
                    }
                }

                Text(
                    text = stringResource(R.string.struct_alignment_label),
                    style = MaterialTheme.typography.labelLarge
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    AlignmentMode.entries.forEach { align ->
                        FilterChip(
                            selected = state.alignment == align,
                            onClick = { viewModel.setAlignment(align) },
                            label = { Text(alignmentLabel(align)) },
                            shape = PillShape
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CoordinateInputField("X", state.targetX, viewModel::setTargetX, Modifier.weight(1f))
                    CoordinateInputField("Y", state.targetY, viewModel::setTargetY, Modifier.weight(1f))
                    CoordinateInputField("Z", state.targetZ, viewModel::setTargetZ, Modifier.weight(1f))
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = stringResource(R.string.struct_paste_air_label),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Switch(checked = state.pasteAir, onCheckedChange = viewModel::setPasteAir)
                }

                TextButton(onClick = onToggleAdvanced) {
                    Icon(
                        imageVector = if (showAdvancedOptions) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                        contentDescription = null
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(R.string.struct_advanced_options))
                }

                AnimatedVisibility(visible = showAdvancedOptions) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = stringResource(R.string.struct_mod_filter_label),
                            style = MaterialTheme.typography.labelLarge
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            ModFilterMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = state.modFilterMode == mode,
                                    onClick = { viewModel.setModFilterMode(mode) },
                                    label = { Text(modFilterLabel(mode)) },
                                    shape = PillShape
                                )
                            }
                        }

                        OutlinedTextField(
                            value = state.fallbackBlockId,
                            onValueChange = viewModel::setFallbackBlockId,
                            label = { Text(stringResource(R.string.struct_fallback_block_label)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        OutlinedTextField(
                            value = state.customMappingsPathOrUrl,
                            onValueChange = viewModel::setCustomMappingsPathOrUrl,
                            label = { Text(stringResource(R.string.struct_custom_mappings_label)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }

        if (state.isConverting || state.isPreparingBaseWorld) {
            ElevatedCard(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.extraLarge
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = state.progressMessage.ifBlank {
                            stringResource(if (state.isPreparingBaseWorld) R.string.struct_handoff_preparing else R.string.struct_converting)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                    LinearProgressIndicator(
                        progress = { state.progressFraction.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(
                onClick = onStartConvert,
                enabled = !state.isConverting && !state.isPreparingBaseWorld && (state.sourceUri != null || state.extraSchematics.isNotEmpty()),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp),
                shape = PillShape
            ) {
                Icon(Icons.Outlined.PlayArrow, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (state.operationMode == StructureOperationMode.INJECT_EXISTING) {
                        stringResource(R.string.struct_action_inject_world)
                    } else {
                        stringResource(R.string.struct_action_generate_world)
                    },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            FilledTonalButton(
                onClick = onExportMcStructure,
                enabled = !state.isConverting && !state.isExportingStructure && state.sourceUri != null,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                shape = PillShape
            ) {
                Icon(Icons.Outlined.SaveAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.struct_export_single),
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
    }
}

@Composable
private fun BedrockWorldExportTabContent(
    state: StructureManagerUiState,
    viewModel: StructureManagerViewModel,
    onPickWorld: () -> Unit,
    onExportSingle: (BedrockStructureInfo) -> Unit,
    onExportBatch: () -> Unit
) {
    val scrollState = rememberScrollState()
    val filtered = remember(state.scannedStructures, state.searchQuery) {
        if (state.searchQuery.isBlank()) {
            state.scannedStructures
        } else {
            val q = state.searchQuery.trim().lowercase()
            state.scannedStructures.filter { it.displayName.lowercase().contains(q) }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = ExpressiveShapes.large,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = stringResource(R.string.struct_bedrock_scan_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = stringResource(R.string.struct_bedrock_scan_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Button(
                    onClick = onPickWorld,
                    enabled = !state.isScanningWorld,
                    modifier = Modifier.fillMaxWidth(),
                    shape = PillShape
                ) {
                    if (state.isScanningWorld) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.struct_scanning_world))
                    } else {
                        Icon(Icons.Outlined.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.struct_pick_bedrock_world))
                    }
                }

                if (state.scanWorldName.isNotBlank() && !state.isScanningWorld) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = state.scanWorldName,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Surface(
                                shape = ChipBadgeShape,
                                color = MaterialTheme.colorScheme.primaryContainer
                            ) {
                                Text(
                                    text = stringResource(R.string.struct_found_count, state.scannedStructures.size),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        if (state.activeExportPreviewKey != null && (state.exportPreviewSchematic != null || state.isExportPreviewLoading)) {
            val activeInfo = state.scannedStructures.find { it.keyName == state.activeExportPreviewKey }
            UnlimitedVoxelPreviewCard(
                title = activeInfo?.displayName ?: stringResource(R.string.struct_preview_title),
                subtitle = stringResource(R.string.struct_preview_subtitle),
                schematic = state.exportPreviewSchematic,
                bitmap = state.exportPreviewBitmap,
                stats = state.exportPreviewStats,
                previewMode = state.exportPreviewMode,
                rotation = state.exportPreviewRotation,
                maxRenderY = state.exportPreviewMaxRenderY,
                isLoading = state.isExportPreviewLoading,
                onModeChange = viewModel::setExportPreviewMode,
                onRotate = viewModel::rotateExportPreview,
                onMaxRenderYChange = viewModel::setExportPreviewMaxRenderY
            )
        }

        if (state.scannedStructures.isNotEmpty()) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = ExpressiveShapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = state.searchQuery,
                        onValueChange = viewModel::setSearchQuery,
                        placeholder = { Text(stringResource(R.string.struct_search_placeholder)) },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(onClick = { viewModel.selectAllFilteredStructures(filtered.map { it.keyName }) }) {
                            val allSelected = filtered.isNotEmpty() && filtered.all { it.keyName in state.selectedStructureKeys }
                            Text(
                                text = if (allSelected) stringResource(R.string.struct_deselect_all) else stringResource(R.string.struct_select_all)
                            )
                        }

                        FilledTonalButton(
                            onClick = onExportBatch,
                            enabled = !state.isExportingStructure,
                            shape = PillShape
                        ) {
                            Icon(Icons.Outlined.FolderZip, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (state.selectedStructureKeys.isEmpty()) {
                                    stringResource(R.string.struct_export_all_zip)
                                } else {
                                    stringResource(R.string.struct_export_selected_zip, state.selectedStructureKeys.size)
                                }
                            )
                        }
                    }

                    HorizontalDivider()

                    filtered.forEach { info ->
                        val isSelected = info.keyName in state.selectedStructureKeys
                        val isPreviewing = info.keyName == state.activeExportPreviewKey
                        Surface(
                            color = if (isPreviewing) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHigh
                            },
                            shape = RoundedCornerShape(14.dp),
                            border = if (isPreviewing) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { viewModel.previewBedrockStructure(info) }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = isSelected,
                                    onCheckedChange = { viewModel.toggleStructureSelection(info.keyName) }
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = info.displayName,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${info.width}×${info.height}×${info.length} · ${String.format(Locale.US, "%,d", info.totalBlocks)} blocks · ${formatBytes(info.rawBytesSize.toLong())}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = { viewModel.sendBedrockStructureToConverter(info) }) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Outlined.Send,
                                        contentDescription = stringResource(R.string.struct_send_to_converter),
                                        tint = MaterialTheme.colorScheme.secondary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                IconButton(onClick = { onExportSingle(info) }) {
                                    Icon(
                                        imageVector = Icons.Outlined.SaveAlt,
                                        contentDescription = stringResource(R.string.struct_export_single),
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        } else if (state.scanWorldName.isNotBlank() && !state.isScanningWorld) {
            ElevatedCard(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.extraLarge
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Inventory2,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(36.dp)
                    )
                    Text(
                        text = stringResource(R.string.struct_empty_in_world),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun UnlimitedVoxelPreviewCard(
    title: String,
    subtitle: String,
    schematic: SchematicData?,
    bitmap: Bitmap?,
    stats: RenderStats?,
    previewMode: PreviewMode,
    rotation: Int,
    maxRenderY: Int,
    isLoading: Boolean,
    onModeChange: (PreviewMode) -> Unit,
    onRotate: () -> Unit,
    onMaxRenderYChange: (Int) -> Unit,
    extraSwitcher: (@Composable () -> Unit)? = null
) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    val transformState = rememberTransformableState { zoomChange, offsetChange, _ ->
        scale = (scale * zoomChange).coerceIn(0.5f, 6f)
        offset += offsetChange
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = ExpressiveShapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = {
                        scale = 1f
                        offset = Offset.Zero
                    }
                ) {
                    Icon(
                        imageVector = Icons.Default.CenterFocusStrong,
                        contentDescription = stringResource(R.string.struct_preview_reset),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }

            extraSwitcher?.invoke()

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = PillShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    Row(modifier = Modifier.padding(3.dp)) {
                        PreviewMode.entries.forEach { mode ->
                            val selected = previewMode == mode
                            Surface(
                                shape = PillShape,
                                color = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                                modifier = Modifier
                                    .clip(PillShape)
                                    .clickable { onModeChange(mode) }
                            ) {
                                Text(
                                    text = if (mode == PreviewMode.ISOMETRIC_3D) {
                                        stringResource(R.string.struct_preview_3d)
                                    } else {
                                        stringResource(R.string.struct_preview_2d)
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                    color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }

                if (previewMode == PreviewMode.ISOMETRIC_3D) {
                    FilledTonalButton(
                        onClick = onRotate,
                        shape = PillShape,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.RotateRight, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("${rotation * 90}°", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(18.dp),
                color = Color(0xFF14171A),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(270.dp)
                    .clip(RoundedCornerShape(18.dp))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .transformable(state = transformState),
                    contentAlignment = Alignment.Center
                ) {
                    if (bitmap != null) {
                        Image(
                            bitmap = bitmap.asImageBitmap(),
                            contentDescription = title,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer(
                                    scaleX = scale,
                                    scaleY = scale,
                                    translationX = offset.x,
                                    translationY = offset.y
                                )
                        )
                    }

                    if (isLoading) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.4f)),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(34.dp)
                            )
                        }
                    }

                    Text(
                        text = stringResource(R.string.struct_preview_gesture_hint),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.45f),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(8.dp)
                    )
                }
            }

            if (schematic != null && schematic.height > 1) {
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.struct_preview_y_slice),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Y = ${maxRenderY + 1} / ${schematic.height}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Slider(
                        value = maxRenderY.coerceIn(0, schematic.height - 1).toFloat(),
                        onValueChange = { onMaxRenderYChange(it.toInt()) },
                        valueRange = 0f..(schematic.height - 1).toFloat(),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            if (stats != null) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    PreviewStatChip("${stats.width}×${stats.height}×${stats.length}")
                    PreviewStatChip("${String.format(Locale.US, "%,d", stats.totalBlocks)} blocks")
                    PreviewStatChip("${stats.renderDurationMs}ms")
                    if (stats.sampleStep > 1) {
                        PreviewStatChip("LOD 1:${stats.sampleStep}")
                    }
                }
            }
        }
    }
}

@Composable
private fun PreviewStatChip(text: String) {
    Surface(
        shape = ChipBadgeShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun CoordinateInputField(
    label: String,
    value: Int,
    onValueChange: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    var text by remember(value) { mutableStateOf(value.toString()) }
    OutlinedTextField(
        value = text,
        onValueChange = { input ->
            text = input
            input.toIntOrNull()?.let(onValueChange)
        },
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = modifier
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChildSchematicConfigDialog(
    entry: ExtraSchematicEntry,
    onDismiss: () -> Unit,
    onConfirm: (Vector3i, AlignmentMode, Boolean) -> Unit
) {
    var xText by remember { mutableStateOf(entry.position.x.toString()) }
    var yText by remember { mutableStateOf(entry.position.y.toString()) }
    var zText by remember { mutableStateOf(entry.position.z.toString()) }
    var alignment by remember { mutableStateOf(entry.alignment) }
    var pasteAir by remember { mutableStateOf(entry.pasteAir) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(entry.fileName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = xText,
                        onValueChange = { xText = it },
                        label = { Text("X") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = yText,
                        onValueChange = { yText = it },
                        label = { Text("Y") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = zText,
                        onValueChange = { zText = it },
                        label = { Text("Z") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    AlignmentMode.entries.forEach { mode ->
                        FilterChip(
                            selected = alignment == mode,
                            onClick = { alignment = mode },
                            label = { Text(alignmentLabel(mode)) },
                            shape = PillShape
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(stringResource(R.string.struct_paste_air_label), style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = pasteAir, onCheckedChange = { pasteAir = it })
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val pos = Vector3i(
                        xText.toIntOrNull() ?: entry.position.x,
                        yText.toIntOrNull() ?: entry.position.y,
                        zText.toIntOrNull() ?: entry.position.z
                    )
                    onConfirm(pos, alignment, pasteAir)
                }
            ) {
                Text(stringResource(R.string.common_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.common_cancel))
            }
        }
    )
}

@Composable
private fun CustomLayerEditorDialog(
    initialLayers: List<WorldLayer>,
    onDismiss: () -> Unit,
    onConfirm: (List<WorldLayer>) -> Unit
) {
    val layers = remember { mutableStateListOf<WorldLayer>().apply { addAll(initialLayers) } }
    var newBlockId by remember { mutableStateOf("minecraft:stone") }
    var newCountText by remember { mutableStateOf("4") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.struct_custom_layers_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                layers.forEachIndexed { idx, layer ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "${layer.block.name} × ${layer.count}",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { layers.removeAt(idx) }) {
                            Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                    }
                }
                HorizontalDivider()
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = newBlockId,
                        onValueChange = { newBlockId = it },
                        label = { Text("Block ID") },
                        singleLine = true,
                        modifier = Modifier.weight(2f)
                    )
                    OutlinedTextField(
                        value = newCountText,
                        onValueChange = { newCountText = it },
                        label = { Text("H") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                }
                FilledTonalButton(
                    onClick = {
                        val cnt = newCountText.toIntOrNull()?.coerceIn(1, 256) ?: 1
                        val id = newBlockId.trim().ifBlank { "minecraft:stone" }
                        layers.add(WorldLayer(BedrockBlockState(id), cnt))
                    },
                    shape = PillShape
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(R.string.struct_add_layer))
                }
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(layers.toList()) }) {
                Text(stringResource(R.string.common_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.common_cancel))
            }
        }
    )
}

@Composable
private fun terrainLabel(type: WorldTerrainType): String = when (type) {
    WorldTerrainType.SUPERFLAT -> stringResource(R.string.struct_terrain_superflat)
    WorldTerrainType.VOID -> stringResource(R.string.struct_terrain_void)
    WorldTerrainType.SUPERFLAT_OCEAN -> stringResource(R.string.struct_terrain_ocean)
    WorldTerrainType.CUSTOM -> stringResource(R.string.struct_terrain_custom)
    WorldTerrainType.INFINITE -> stringResource(R.string.struct_terrain_infinite)
    WorldTerrainType.OLD_LIMITED -> stringResource(R.string.struct_terrain_old)
}

@Composable
private fun alignmentLabel(mode: AlignmentMode): String = when (mode) {
    AlignmentMode.GROUND_ALIGNED -> stringResource(R.string.struct_align_ground)
    AlignmentMode.ABSOLUTE -> stringResource(R.string.struct_align_absolute)
    AlignmentMode.CENTERED -> stringResource(R.string.struct_align_centered)
}

@Composable
private fun modFilterLabel(mode: ModFilterMode): String = when (mode) {
    ModFilterMode.REPLACE_WITH_FALLBACK -> stringResource(R.string.struct_mod_replace)
    ModFilterMode.REMOVE_TO_AIR -> stringResource(R.string.struct_mod_remove)
    ModFilterMode.STRICT_VANILLA_ONLY -> stringResource(R.string.struct_mod_strict)
}

private fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    return String.format(Locale.US, "%.2f MB", mb)
}
