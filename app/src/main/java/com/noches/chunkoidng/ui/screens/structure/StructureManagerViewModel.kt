package com.noches.chunkoidng.ui.screens.structure

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.noches.chunkoidng.R
import com.noches.chunkoidng.core.world.ArchiveManager
import com.noches.chunkoidng.core.world.Edition
import com.noches.chunkoidng.core.world.HistoryManager
import com.noches.chunkoidng.core.world.TaskKind
import com.noches.chunkoidng.core.world.WorldHandoff
import com.noches.chunkoidng.core.world.WorldHandoffTicket
import com.noches.chunkoidng.core.world.WorldIntakeException
import com.noches.chunkoidng.core.world.WorldIntakeReceiver
import com.noches.chunkoidng.core.world.WorldSource
import com.noches.chunkoidng.core.leveldb.BedrockBlockState
import com.noches.chunkoidng.core.structure.exporter.BedrockWorldStructureExtractor
import com.noches.chunkoidng.core.structure.mapper.BlockStateMapper
import com.noches.chunkoidng.core.structure.mapper.FallbackPolicy
import com.noches.chunkoidng.core.structure.mapper.MappingDataLoader
import com.noches.chunkoidng.core.structure.mapper.ModFilterMode
import com.noches.chunkoidng.core.structure.mapper.ModFilterPolicy
import com.noches.chunkoidng.core.structure.model.*
import com.noches.chunkoidng.core.structure.parser.StructureParserFactory
import com.noches.chunkoidng.core.structure.preview.PreviewMode
import com.noches.chunkoidng.core.structure.preview.RenderStats
import com.noches.chunkoidng.core.structure.preview.VoxelPreviewRenderer
import com.noches.chunkoidng.core.structure.writer.McStructureWriter
import com.noches.chunkoidng.core.structure.writer.McworldStructureWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

enum class StructureTab {
    SCHEMATIC_CONVERT,
    BEDROCK_EXPORT
}

enum class StructureOperationMode {
    CREATE_NEW,
    INJECT_EXISTING
}

data class ExtraSchematicEntry(
    val id: String = UUID.randomUUID().toString(),
    val uri: Uri,
    val fileName: String,
    val fileSize: Long = 0L,
    val position: Vector3i = Vector3i.ZERO,
    val alignment: AlignmentMode = AlignmentMode.GROUND_ALIGNED,
    val pasteAir: Boolean = false,
    val parsedData: SchematicData? = null
)

data class StructureManagerUiState(
    val activeTab: StructureTab = StructureTab.SCHEMATIC_CONVERT,

    val operationMode: StructureOperationMode = StructureOperationMode.CREATE_NEW,
    val sourceUri: Uri? = null,
    val sourceFileName: String = "",
    val sourceFileSize: Long = 0L,
    val extraSchematics: List<ExtraSchematicEntry> = emptyList(),
    val baseWorldUri: Uri? = null,
    val baseWorldFileName: String = "",
    val baseWorldFileSize: Long = 0L,

    val worldName: String = "",
    val terrainType: WorldTerrainType = WorldTerrainType.SUPERFLAT,
    val customLayers: List<WorldLayer> = listOf(
        WorldLayer(BedrockBlockState.BEDROCK, 1),
        WorldLayer(BedrockBlockState.DIRT, 2),
        WorldLayer(BedrockBlockState.GRASS_BLOCK, 1)
    ),
    val targetVersion: BedrockStructureVersion = BedrockStructureVersion.LATEST,
    val alignment: AlignmentMode = AlignmentMode.GROUND_ALIGNED,
    val targetX: Int = 0,
    val targetY: Int = 0,
    val targetZ: Int = 0,
    val pasteAir: Boolean = false,
    val modFilterMode: ModFilterMode = ModFilterMode.REPLACE_WITH_FALLBACK,
    val fallbackBlockId: String = "minecraft:stone",
    val customMappingsPathOrUrl: String = "",

    val selectedPreviewIndex: Int = 0,
    val previewMode: PreviewMode = PreviewMode.ISOMETRIC_3D,
    val previewRotation: Int = 0,
    val previewMaxRenderY: Int = 0,
    val previewSchematic: SchematicData? = null,
    val previewBitmap: Bitmap? = null,
    val previewStats: RenderStats? = null,
    val isPreviewLoading: Boolean = false,

    val isConverting: Boolean = false,
    val progressFraction: Float = 0f,
    val progressMessage: String = "",
    /** 正在把交接来的存档目录打包成基底 .mcworld。 */
    val isPreparingBaseWorld: Boolean = false,
    val lastResult: StructureConversionResult? = null,
    val lastOutputFile: File? = null,
    val showResultDialog: Boolean = false,
    val errorMessage: String? = null,
    val infoMessage: String? = null,

    val scanWorldName: String = "",
    val isScanningWorld: Boolean = false,
    val scannedStructures: List<BedrockStructureInfo> = emptyList(),
    val selectedStructureKeys: Set<String> = emptySet(),
    val searchQuery: String = "",
    val activeExportPreviewKey: String? = null,
    val exportPreviewSchematic: SchematicData? = null,
    val exportPreviewBitmap: Bitmap? = null,
    val exportPreviewStats: RenderStats? = null,
    val exportPreviewMode: PreviewMode = PreviewMode.ISOMETRIC_3D,
    val exportPreviewRotation: Int = 0,
    val exportPreviewMaxRenderY: Int = 0,
    val isExportPreviewLoading: Boolean = false,
    val isExportingStructure: Boolean = false
)

class StructureManagerViewModel(application: Application) : AndroidViewModel(application), WorldIntakeReceiver {

    private val _uiState = MutableStateFlow(StructureManagerUiState())
    val uiState: StateFlow<StructureManagerUiState> = _uiState.asStateFlow()

    private val archiveManager by lazy { ArchiveManager(application) }
    /** 存档交接的落地目录；打包完成后即删除。 */
    private val handoffInputDir = File(application.filesDir, "workspace/structure_base_input")

    private var primaryParsedSchematic: SchematicData? = null
    private var previewJob: Job? = null
    private var conversionJob: Job? = null
    private var exportPreviewJob: Job? = null
    private var activeScanSession: BedrockWorldStructureExtractor.ExtractedWorldSession? = null

    /** 注入基底必须是未加密的基岩版存档；Java 版请先转换，网易版请先解密。 */
    override val acceptedEditions: Set<Edition> = setOf(Edition.BEDROCK)

    /**
     * 接收存档交接：落地 → 打成临时 .mcworld → 切到 INJECT_EXISTING 并预填 baseWorld。
     * 现有 [McworldStructureWriter] 以 .mcworld 压缩包为输入，因此这里不直接注入目录。
     */
    override fun acceptHandoff(ticket: WorldHandoffTicket) {
        val state = _uiState.value
        if (state.isConverting || state.isPreparingBaseWorld) return
        val app = getApplication<Application>()
        // 外部传入的 .mcworld（无提示）沿用旧行为：进入"导出结构"页扫描，而不是当作注入基底
        val archiveUri = (ticket.source as? WorldSource.ArchiveUri)?.uri
        if (archiveUri != null && ticket.hint == null) {
            setActiveTab(StructureTab.BEDROCK_EXPORT)
            scanBedrockWorldArchive(app, archiveUri)
            return
        }
        _uiState.update {
            it.copy(
                isPreparingBaseWorld = true,
                progressFraction = 0f,
                progressMessage = app.getString(R.string.struct_handoff_preparing),
                errorMessage = null
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            val staged = WorldHandoff.stage(archiveManager, ticket, destDir = handoffInputDir) { p, status ->
                _uiState.update {
                    if (it.isPreparingBaseWorld) it.copy(progressFraction = p / 200f, progressMessage = status) else it
                }
            }.getOrElse { err ->
                onBaseWorldPrepared(null, null, err)
                return@launch
            }
            try {
                if (staged.info.edition !in acceptedEditions) {
                    throw WorldIntakeException(
                        app.getString(R.string.handoff_edition_unsupported, app.getString(staged.info.edition.nameRes))
                    )
                }
                _uiState.update {
                    it.copy(progressFraction = 0.55f, progressMessage = app.getString(R.string.struct_handoff_packing))
                }
                val zipFile = File(app.cacheDir, "struct_base_handoff_${System.currentTimeMillis()}.mcworld")
                archiveManager.zipDirectoryToFile(staged.worldDir, zipFile)
                onBaseWorldPrepared(zipFile, ticket.displayName ?: staged.info.name, null)
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                onBaseWorldPrepared(null, null, e)
            } finally {
                staged.worldDir.deleteRecursively()
            }
        }
    }

    private fun onBaseWorldPrepared(zipFile: File?, displayName: String?, error: Throwable?) {
        if (zipFile == null) {
            _uiState.update {
                it.copy(
                    isPreparingBaseWorld = false,
                    progressFraction = 0f,
                    progressMessage = "",
                    errorMessage = error?.message ?: error?.javaClass?.simpleName
                )
            }
            return
        }
        val app = getApplication<Application>()
        val worldNameBefore = _uiState.value.worldName
        selectBaseWorldUri(app, Uri.fromFile(zipFile))
        val shownName = displayName ?: "base.mcworld"
        _uiState.update {
            it.copy(
                operationMode = StructureOperationMode.INJECT_EXISTING,
                baseWorldFileName = shownName,
                // 保留用户已输入的世界名；为空时用存档名
                worldName = worldNameBefore.ifBlank { shownName.substringBeforeLast(".") },
                isPreparingBaseWorld = false,
                progressFraction = 0f,
                progressMessage = "",
                infoMessage = app.getString(R.string.struct_handoff_ready, shownName)
            )
        }
    }

    fun setActiveTab(tab: StructureTab) {
        _uiState.update { it.copy(activeTab = tab, errorMessage = null, infoMessage = null) }
    }

    fun clearMessages() {
        _uiState.update { it.copy(errorMessage = null, infoMessage = null) }
    }

    fun setOperationMode(mode: StructureOperationMode) {
        _uiState.update { it.copy(operationMode = mode, errorMessage = null) }
    }

    fun selectSourceUri(context: Context, uri: Uri, displayNameOverride: String? = null) {
        val (resolvedName, size) = queryFileMeta(context, uri)
        val name = displayNameOverride?.takeIf { it.isNotBlank() } ?: resolvedName
        val defaultWorldName = name.substringBeforeLast(".")
        _uiState.update {
            it.copy(
                sourceUri = uri,
                sourceFileName = name,
                sourceFileSize = size,
                worldName = if (it.worldName.isBlank()) defaultWorldName else it.worldName,
                selectedPreviewIndex = if (it.extraSchematics.isEmpty()) 0 else it.selectedPreviewIndex,
                errorMessage = null,
                isPreviewLoading = true
            )
        }
        loadPrimarySchematicAndRender(context, uri, name)
    }

    fun selectBaseWorldUri(context: Context, uri: Uri) {
        val (name, size) = queryFileMeta(context, uri)
        val defaultWorldName = name.substringBeforeLast(".")
        _uiState.update {
            it.copy(
                baseWorldUri = uri,
                baseWorldFileName = name,
                baseWorldFileSize = size,
                worldName = if (it.worldName.isBlank()) defaultWorldName else it.worldName,
                errorMessage = null
            )
        }
    }

    fun addExtraSchematic(context: Context, uri: Uri) {
        val (name, size) = queryFileMeta(context, uri)
        _uiState.update { it.copy(isPreviewLoading = true, errorMessage = null) }

        viewModelScope.launch(Dispatchers.IO) {
            try {
                val format = SchematicFormat.fromFileName(name)
                val parsed = context.contentResolver.openInputStream(uri)?.use {
                    StructureParserFactory.parse(it, format)
                } ?: throw IllegalArgumentException("Cannot open schematic stream")

                val entry = ExtraSchematicEntry(
                    uri = uri,
                    fileName = name,
                    fileSize = size,
                    position = Vector3i(_uiState.value.targetX, _uiState.value.targetY, _uiState.value.targetZ),
                    alignment = _uiState.value.alignment,
                    pasteAir = _uiState.value.pasteAir,
                    parsedData = parsed
                )

                _uiState.update {
                    it.copy(
                        extraSchematics = it.extraSchematics + entry,
                        selectedPreviewIndex = -1
                    )
                }
                triggerRender()
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isPreviewLoading = false,
                        errorMessage = e.localizedMessage ?: e.message
                    )
                }
            }
        }
    }

    fun removeExtraSchematic(id: String) {
        _uiState.update { state ->
            val updated = state.extraSchematics.filter { it.id != id }
            val nextPreviewIndex = when {
                updated.isEmpty() -> 0
                state.selectedPreviewIndex > updated.size -> -1
                else -> state.selectedPreviewIndex
            }
            state.copy(extraSchematics = updated, selectedPreviewIndex = nextPreviewIndex)
        }
        triggerRender()
    }

    fun updateExtraSchematic(id: String, position: Vector3i, alignment: AlignmentMode, pasteAir: Boolean) {
        _uiState.update { state ->
            state.copy(
                extraSchematics = state.extraSchematics.map {
                    if (it.id == id) it.copy(position = position, alignment = alignment, pasteAir = pasteAir) else it
                }
            )
        }
        triggerRender()
    }

    fun selectPreviewTarget(targetIndex: Int) {
        _uiState.update { it.copy(selectedPreviewIndex = targetIndex, isPreviewLoading = true) }
        triggerRender(resetMaxY = true)
    }

    fun setPreviewMode(mode: PreviewMode) {
        _uiState.update { it.copy(previewMode = mode, isPreviewLoading = true) }
        triggerRender()
    }

    fun rotatePreview() {
        _uiState.update { it.copy(previewRotation = (it.previewRotation + 1) % 4, isPreviewLoading = true) }
        triggerRender()
    }

    fun setPreviewMaxRenderY(y: Int) {
        _uiState.update { it.copy(previewMaxRenderY = y, isPreviewLoading = true) }
        triggerRender()
    }

    fun setWorldName(name: String) = _uiState.update { it.copy(worldName = name) }
    fun setTerrainType(type: WorldTerrainType) = _uiState.update { it.copy(terrainType = type) }
    fun setCustomLayers(layers: List<WorldLayer>) = _uiState.update { it.copy(customLayers = layers) }
    fun setTargetVersion(version: BedrockStructureVersion) = _uiState.update { it.copy(targetVersion = version) }
    fun setAlignment(alignment: AlignmentMode) = _uiState.update { it.copy(alignment = alignment) }
    fun setPasteAir(pasteAir: Boolean) = _uiState.update { it.copy(pasteAir = pasteAir) }
    fun setModFilterMode(mode: ModFilterMode) = _uiState.update { it.copy(modFilterMode = mode) }
    fun setFallbackBlockId(id: String) = _uiState.update { it.copy(fallbackBlockId = id) }
    fun setCustomMappingsPathOrUrl(value: String) = _uiState.update { it.copy(customMappingsPathOrUrl = value) }

    fun setTargetX(x: Int) {
        _uiState.update { it.copy(targetX = x) }
        if (_uiState.value.selectedPreviewIndex == -1 && _uiState.value.extraSchematics.isNotEmpty()) triggerRender()
    }

    fun setTargetY(y: Int) {
        _uiState.update { it.copy(targetY = y) }
        if (_uiState.value.selectedPreviewIndex == -1 && _uiState.value.extraSchematics.isNotEmpty()) triggerRender()
    }

    fun setTargetZ(z: Int) {
        _uiState.update { it.copy(targetZ = z) }
        if (_uiState.value.selectedPreviewIndex == -1 && _uiState.value.extraSchematics.isNotEmpty()) triggerRender()
    }

    fun dismissResultDialog() = _uiState.update { it.copy(showResultDialog = false) }

    private fun loadPrimarySchematicAndRender(context: Context, uri: Uri, fileName: String) {
        previewJob?.cancel()
        previewJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                val format = SchematicFormat.fromFileName(fileName)
                val schematic = context.contentResolver.openInputStream(uri)?.use {
                    StructureParserFactory.parse(it, format)
                } ?: throw IllegalArgumentException("Cannot open file")
                primaryParsedSchematic = schematic
                triggerRenderInternal(resetMaxY = true)
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isPreviewLoading = false,
                        errorMessage = e.localizedMessage ?: e.message
                    )
                }
            }
        }
    }

    private fun triggerRender(resetMaxY: Boolean = false) {
        previewJob?.cancel()
        previewJob = viewModelScope.launch(Dispatchers.IO) {
            triggerRenderInternal(resetMaxY)
        }
    }

    private fun triggerRenderInternal(resetMaxY: Boolean) {
        val targetSchematic = resolveActivePreviewSchematic() ?: run {
            _uiState.update { it.copy(isPreviewLoading = false, previewSchematic = null, previewBitmap = null, previewStats = null) }
            return
        }
        val maxH = (targetSchematic.height - 1).coerceAtLeast(0)
        val currentMaxY = if (resetMaxY) maxH else _uiState.value.previewMaxRenderY.coerceIn(0, maxH)

        val (bitmap, stats) = if (_uiState.value.previewMode == PreviewMode.TOP_DOWN_MAP) {
            VoxelPreviewRenderer.renderTopDown(targetSchematic, currentMaxY)
        } else {
            VoxelPreviewRenderer.renderIsometric(targetSchematic, _uiState.value.previewRotation, currentMaxY)
        }

        _uiState.update {
            it.copy(
                previewSchematic = targetSchematic,
                previewBitmap = bitmap,
                previewStats = stats,
                previewMaxRenderY = currentMaxY,
                isPreviewLoading = false
            )
        }
    }

    private fun resolveActivePreviewSchematic(): SchematicData? {
        val state = _uiState.value
        val primary = primaryParsedSchematic
        val extras = state.extraSchematics.mapNotNull { it.parsedData }

        return when {
            state.selectedPreviewIndex > 0 -> {
                state.extraSchematics.getOrNull(state.selectedPreviewIndex - 1)?.parsedData ?: primary
            }
            state.selectedPreviewIndex == 0 -> primary ?: extras.firstOrNull()
            else -> {
                if (extras.isEmpty()) primary
                else combineSchematicsForPreview(primary, state.extraSchematics)
            }
        }
    }

    private fun combineSchematicsForPreview(
        primary: SchematicData?,
        extras: List<ExtraSchematicEntry>
    ): SchematicData? {
        val all = mutableListOf<Pair<SchematicData, Vector3i>>()
        if (primary != null) {
            all.add(Pair(primary, Vector3i(_uiState.value.targetX, _uiState.value.targetY, _uiState.value.targetZ)))
        }
        for (e in extras) {
            e.parsedData?.let { all.add(Pair(it, e.position)) }
        }
        if (all.isEmpty()) return null
        if (all.size == 1) return all[0].first

        val minX = all.minOf { it.second.x }
        val minY = all.minOf { it.second.y }
        val minZ = all.minOf { it.second.z }
        val maxX = all.maxOf { it.second.x + it.first.width - 1 }
        val maxY = all.maxOf { it.second.y + it.first.height - 1 }
        val maxZ = all.maxOf { it.second.z + it.first.length - 1 }

        val spanX = (maxX - minX + 1).coerceAtLeast(1)
        val spanY = (maxY - minY + 1).coerceAtLeast(1)
        val spanZ = (maxZ - minZ + 1).coerceAtLeast(1)
        val totalLong = spanX.toLong() * spanY.toLong() * spanZ.toLong()

        val maxMergedVoxels = 12_000_000L
        val scaleDown = if (totalLong > maxMergedVoxels) {
            Math.cbrt(totalLong.toDouble() / maxMergedVoxels.toDouble()).toInt().coerceAtLeast(2)
        } else 1

        val totalWidth = ((spanX + scaleDown - 1) / scaleDown).coerceAtLeast(1)
        val totalHeight = ((spanY + scaleDown - 1) / scaleDown).coerceAtLeast(1)
        val totalLength = ((spanZ + scaleDown - 1) / scaleDown).coerceAtLeast(1)

        val blocks = Array(totalWidth * totalHeight * totalLength) { UniversalBlock.AIR }
        for ((schem, pos) in all) {
            val startX = pos.x - minX
            val startY = pos.y - minY
            val startZ = pos.z - minZ
            var y = 0
            while (y < schem.height) {
                val gy = (startY + y) / scaleDown
                if (gy in 0 until totalHeight) {
                    var z = 0
                    while (z < schem.length) {
                        val gz = (startZ + z) / scaleDown
                        if (gz in 0 until totalLength) {
                            var x = 0
                            while (x < schem.width) {
                                val gx = (startX + x) / scaleDown
                                if (gx in 0 until totalWidth) {
                                    val b = schem.getBlock(x, y, z)
                                    if (!b.isAir) {
                                        blocks[(gy * totalLength + gz) * totalWidth + gx] = b
                                    }
                                }
                                x += scaleDown
                            }
                        }
                        z += scaleDown
                    }
                }
                y += scaleDown
            }
        }
        return SchematicData(totalWidth, totalHeight, totalLength, blocks, emptyList(), Vector3i(minX, minY, minZ))
    }

    fun startConversion(context: Context) {
        val state = _uiState.value
        if (state.sourceUri == null && state.extraSchematics.isEmpty()) {
            _uiState.update { it.copy(errorMessage = "No schematic selected") }
            return
        }
        if (state.operationMode == StructureOperationMode.INJECT_EXISTING && state.baseWorldUri == null) {
            _uiState.update { it.copy(errorMessage = "Please select an existing .mcworld archive") }
            return
        }

        val worldName = state.worldName.ifBlank { "Chunkoid_Structure_World" }
        val outDir = File(context.cacheDir, "structure_exports").apply { mkdirs() }
        val safeName = BedrockWorldStructureExtractor.sanitizeFileName(worldName)
        val outputFile = File(outDir, "${safeName}_${System.currentTimeMillis()}.mcworld")

        _uiState.update {
            it.copy(
                isConverting = true,
                progressFraction = 0.08f,
                progressMessage = "Preparing...",
                errorMessage = null
            )
        }

        val conversionStartedAt = System.currentTimeMillis()
        conversionJob?.cancel()
        conversionJob = viewModelScope.launch(Dispatchers.IO) {
            var tempBaseWorld: File? = null
            try {
                if (state.operationMode == StructureOperationMode.INJECT_EXISTING && state.baseWorldUri != null) {
                    _uiState.update { it.copy(progressFraction = 0.15f, progressMessage = "Loading base .mcworld...") }
                    tempBaseWorld = File(context.cacheDir, "struct_base_${System.currentTimeMillis()}.mcworld")
                    context.contentResolver.openInputStream(state.baseWorldUri)?.use { input ->
                        FileOutputStream(tempBaseWorld).buffered().use { output -> input.copyTo(output) }
                    } ?: throw IllegalArgumentException("Failed to read base world")
                }

                _uiState.update { it.copy(progressFraction = 0.25f, progressMessage = "Loading block mappings...") }
                val mapper = buildMapper(state)

                val placements = mutableListOf<SchematicPlacement>()
                if (state.sourceUri != null) {
                    val primaryData = primaryParsedSchematic ?: context.contentResolver.openInputStream(state.sourceUri)?.use {
                        StructureParserFactory.parse(it, SchematicFormat.fromFileName(state.sourceFileName))
                    } ?: throw IllegalArgumentException("Failed to parse primary schematic")
                    placements.add(
                        SchematicPlacement(
                            source = primaryData,
                            position = Vector3i(state.targetX, state.targetY, state.targetZ),
                            alignment = state.alignment,
                            pasteAir = state.pasteAir
                        )
                    )
                }

                for (extra in state.extraSchematics) {
                    val data = extra.parsedData ?: context.contentResolver.openInputStream(extra.uri)?.use {
                        StructureParserFactory.parse(it, SchematicFormat.fromFileName(extra.fileName))
                    } ?: continue
                    placements.add(SchematicPlacement(data, extra.position, extra.alignment, extra.pasteAir))
                }

                val options = StructureConversionOptions(
                    worldName = worldName,
                    targetPosition = Vector3i(state.targetX, state.targetY, state.targetZ),
                    alignment = state.alignment,
                    terrainType = state.terrainType,
                    customLayers = state.customLayers,
                    baseWorld = tempBaseWorld,
                    placements = placements,
                    targetVersion = state.targetVersion,
                    pasteAir = state.pasteAir,
                    modFilterMode = state.modFilterMode,
                    modFilterPolicy = ModFilterPolicy(state.modFilterMode),
                    fallbackBlock = BedrockBlockState(state.fallbackBlockId.ifBlank { "minecraft:stone" }),
                    customMapper = mapper
                )

                val writer = McworldStructureWriter()
                val result = writer.write(null, options, outputFile) { frac, msg ->
                    _uiState.update { it.copy(progressFraction = frac, progressMessage = msg) }
                }

                _uiState.update {
                    it.copy(
                        isConverting = false,
                        progressFraction = 1f,
                        progressMessage = "",
                        lastResult = result,
                        lastOutputFile = outputFile,
                        showResultDialog = true
                    )
                }
                // 产出的 .mcworld 存档写入转换记录（其他非存档产物不入记录）
                runCatching {
                    HistoryManager.addArchiveRecord(
                        worldName = worldName,
                        kind = TaskKind.STRUCTURE,
                        durationMs = result.durationMs.takeIf { it > 0 }
                            ?: (System.currentTimeMillis() - conversionStartedAt),
                        archiveFile = outputFile,
                        targetVersion = null,
                        createdAt = conversionStartedAt
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isConverting = false,
                        errorMessage = e.localizedMessage ?: e.message
                    )
                }
            } finally {
                tempBaseWorld?.delete()
            }
        }
    }

    fun exportCurrentSchematicAsMcStructure(context: Context, destinationUri: Uri, onComplete: (Boolean) -> Unit) {
        val schematic = primaryParsedSchematic ?: resolveActivePreviewSchematic() ?: run {
            onComplete(false)
            return
        }
        val state = _uiState.value
        _uiState.update { it.copy(isExportingStructure = true, errorMessage = null) }

        viewModelScope.launch(Dispatchers.IO) {
            val tempFile = File(context.cacheDir, "export_tmp_${System.currentTimeMillis()}.mcstructure")
            try {
                val mapper = buildMapper(state)
                McStructureWriter.write(schematic, tempFile, mapper, state.targetVersion)
                context.contentResolver.openOutputStream(destinationUri)?.use { out ->
                    tempFile.inputStream().buffered().use { it.copyTo(out) }
                } ?: throw IllegalStateException("Cannot open output stream")

                withContext(Dispatchers.Main) {
                    _uiState.update { it.copy(isExportingStructure = false) }
                    onComplete(true)
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    _uiState.update { it.copy(isExportingStructure = false, errorMessage = e.localizedMessage ?: e.message) }
                    onComplete(false)
                }
            } finally {
                tempFile.delete()
            }
        }
    }

    fun saveLastOutputToUri(context: Context, destinationUri: Uri, onComplete: (Boolean) -> Unit) {
        val file = _uiState.value.lastOutputFile ?: run {
            onComplete(false)
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                context.contentResolver.openOutputStream(destinationUri)?.use { out ->
                    file.inputStream().buffered().use { it.copyTo(out) }
                } ?: throw IllegalStateException("Cannot open destination URI")
                withContext(Dispatchers.Main) { onComplete(true) }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    _uiState.update { it.copy(errorMessage = e.localizedMessage ?: e.message) }
                    onComplete(false)
                }
            }
        }
    }

    fun scanBedrockWorldArchive(context: Context, uri: Uri) {
        val (name, _) = queryFileMeta(context, uri)
        _uiState.update {
            it.copy(
                isScanningWorld = true,
                scanWorldName = name,
                scannedStructures = emptyList(),
                selectedStructureKeys = emptySet(),
                activeExportPreviewKey = null,
                exportPreviewSchematic = null,
                exportPreviewBitmap = null,
                exportPreviewStats = null,
                errorMessage = null,
                infoMessage = null
            )
        }

        viewModelScope.launch(Dispatchers.IO) {
            val tempArchive = File(context.cacheDir, "scan_world_${System.currentTimeMillis()}.mcworld")
            try {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(tempArchive).buffered().use { output -> input.copyTo(output) }
                } ?: throw IllegalArgumentException("Cannot open world archive")

                activeScanSession?.cleanup()
                val session = BedrockWorldStructureExtractor.scanWorld(tempArchive, context.cacheDir)
                activeScanSession = session

                _uiState.update {
                    it.copy(
                        isScanningWorld = false,
                        scanWorldName = session.worldName,
                        scannedStructures = session.structures
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isScanningWorld = false,
                        errorMessage = e.localizedMessage ?: e.message
                    )
                }
            } finally {
                tempArchive.delete()
            }
        }
    }

    fun setSearchQuery(query: String) = _uiState.update { it.copy(searchQuery = query) }

    fun toggleStructureSelection(keyName: String) {
        _uiState.update { state ->
            val next = if (keyName in state.selectedStructureKeys) {
                state.selectedStructureKeys - keyName
            } else {
                state.selectedStructureKeys + keyName
            }
            state.copy(selectedStructureKeys = next)
        }
    }

    fun selectAllFilteredStructures(keys: List<String>) {
        _uiState.update { state ->
            val allSelected = keys.isNotEmpty() && keys.all { it in state.selectedStructureKeys }
            state.copy(selectedStructureKeys = if (allSelected) emptySet() else keys.toSet())
        }
    }

    fun previewBedrockStructure(info: BedrockStructureInfo) {
        val session = activeScanSession ?: return
        exportPreviewJob?.cancel()
        _uiState.update {
            it.copy(
                activeExportPreviewKey = info.keyName,
                isExportPreviewLoading = true,
                errorMessage = null
            )
        }

        exportPreviewJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                val schematic = BedrockWorldStructureExtractor.loadSchematicData(session.worldDir, info.keyName)
                val maxY = (schematic.height - 1).coerceAtLeast(0)
                val (bitmap, stats) = if (_uiState.value.exportPreviewMode == PreviewMode.TOP_DOWN_MAP) {
                    VoxelPreviewRenderer.renderTopDown(schematic, maxY)
                } else {
                    VoxelPreviewRenderer.renderIsometric(schematic, _uiState.value.exportPreviewRotation, maxY)
                }
                _uiState.update {
                    it.copy(
                        exportPreviewSchematic = schematic,
                        exportPreviewBitmap = bitmap,
                        exportPreviewStats = stats,
                        exportPreviewMaxRenderY = maxY,
                        isExportPreviewLoading = false
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isExportPreviewLoading = false,
                        errorMessage = e.localizedMessage ?: e.message
                    )
                }
            }
        }
    }

    fun setExportPreviewMode(mode: PreviewMode) {
        _uiState.update { it.copy(exportPreviewMode = mode, isExportPreviewLoading = true) }
        rerenderExportPreview()
    }

    fun rotateExportPreview() {
        _uiState.update { it.copy(exportPreviewRotation = (it.exportPreviewRotation + 1) % 4, isExportPreviewLoading = true) }
        rerenderExportPreview()
    }

    fun setExportPreviewMaxRenderY(y: Int) {
        _uiState.update { it.copy(exportPreviewMaxRenderY = y, isExportPreviewLoading = true) }
        rerenderExportPreview()
    }

    private fun rerenderExportPreview() {
        val schematic = _uiState.value.exportPreviewSchematic ?: run {
            _uiState.update { it.copy(isExportPreviewLoading = false) }
            return
        }
        exportPreviewJob?.cancel()
        exportPreviewJob = viewModelScope.launch(Dispatchers.IO) {
            val maxY = _uiState.value.exportPreviewMaxRenderY.coerceIn(0, (schematic.height - 1).coerceAtLeast(0))
            val (bitmap, stats) = if (_uiState.value.exportPreviewMode == PreviewMode.TOP_DOWN_MAP) {
                VoxelPreviewRenderer.renderTopDown(schematic, maxY)
            } else {
                VoxelPreviewRenderer.renderIsometric(schematic, _uiState.value.exportPreviewRotation, maxY)
            }
            _uiState.update {
                it.copy(
                    exportPreviewBitmap = bitmap,
                    exportPreviewStats = stats,
                    exportPreviewMaxRenderY = maxY,
                    isExportPreviewLoading = false
                )
            }
        }
    }

    fun exportSingleBedrockStructure(
        context: Context,
        info: BedrockStructureInfo,
        destinationUri: Uri,
        onComplete: (Boolean) -> Unit
    ) {
        val session = activeScanSession ?: run {
            onComplete(false)
            return
        }
        _uiState.update { it.copy(isExportingStructure = true, errorMessage = null) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val rawBytes = BedrockWorldStructureExtractor.readRawStructureBytes(session.worldDir, info.keyName)
                context.contentResolver.openOutputStream(destinationUri)?.use { out ->
                    out.write(rawBytes)
                    out.flush()
                } ?: throw IllegalStateException("Cannot write output stream")
                withContext(Dispatchers.Main) {
                    _uiState.update { it.copy(isExportingStructure = false) }
                    onComplete(true)
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    _uiState.update { it.copy(isExportingStructure = false, errorMessage = e.localizedMessage ?: e.message) }
                    onComplete(false)
                }
            }
        }
    }

    fun exportBatchBedrockStructures(
        context: Context,
        destinationZipUri: Uri,
        onComplete: (Int) -> Unit
    ) {
        val session = activeScanSession ?: run {
            onComplete(0)
            return
        }
        val state = _uiState.value
        val targets = if (state.selectedStructureKeys.isEmpty()) {
            state.scannedStructures
        } else {
            state.scannedStructures.filter { it.keyName in state.selectedStructureKeys }
        }
        if (targets.isEmpty()) {
            onComplete(0)
            return
        }

        _uiState.update { it.copy(isExportingStructure = true, errorMessage = null) }
        viewModelScope.launch(Dispatchers.IO) {
            val tempZip = File(context.cacheDir, "structures_batch_${System.currentTimeMillis()}.zip")
            try {
                val count = BedrockWorldStructureExtractor.exportBatchToZip(session.worldDir, targets, tempZip)
                context.contentResolver.openOutputStream(destinationZipUri)?.use { out ->
                    tempZip.inputStream().buffered().use { it.copyTo(out) }
                } ?: throw IllegalStateException("Cannot write zip stream")
                withContext(Dispatchers.Main) {
                    _uiState.update { it.copy(isExportingStructure = false) }
                    onComplete(count)
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    _uiState.update { it.copy(isExportingStructure = false, errorMessage = e.localizedMessage ?: e.message) }
                    onComplete(0)
                }
            } finally {
                tempZip.delete()
            }
        }
    }

    fun sendBedrockStructureToConverter(info: BedrockStructureInfo) {
        val session = activeScanSession ?: return
        _uiState.update { it.copy(activeTab = StructureTab.SCHEMATIC_CONVERT, isPreviewLoading = true, errorMessage = null) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val schematic = BedrockWorldStructureExtractor.loadSchematicData(session.worldDir, info.keyName)
                primaryParsedSchematic = schematic
                val cleanName = "${BedrockWorldStructureExtractor.sanitizeFileName(info.displayName)}.mcstructure"
                _uiState.update {
                    it.copy(
                        sourceUri = Uri.parse("chunkoid-memory://${info.keyName}"),
                        sourceFileName = cleanName,
                        sourceFileSize = info.rawBytesSize.toLong(),
                        worldName = if (it.worldName.isBlank()) info.displayName else it.worldName,
                        selectedPreviewIndex = 0
                    )
                }
                triggerRenderInternal(resetMaxY = true)
            } catch (e: Exception) {
                _uiState.update { it.copy(isPreviewLoading = false, errorMessage = e.localizedMessage ?: e.message) }
            }
        }
    }

    private fun buildMapper(state: StructureManagerUiState): BlockStateMapper {
        val baseRules = MappingDataLoader.loadDefaultJavaToBedrock()
        val finalRules = if (state.customMappingsPathOrUrl.isNotBlank()) {
            val inputStr = state.customMappingsPathOrUrl.trim()
            val extra = try {
                if (inputStr.startsWith("http://") || inputStr.startsWith("https://")) {
                    MappingDataLoader.loadJavaToBedrockFromUrl(inputStr)
                } else {
                    val f = File(inputStr)
                    if (f.exists()) MappingDataLoader.loadJavaToBedrock(f) else emptyMap()
                }
            } catch (_: Exception) {
                emptyMap()
            }
            if (extra.isNotEmpty()) MappingDataLoader.mergeMappings(baseRules, extra) else baseRules
        } else {
            baseRules
        }

        val fallback = if (state.fallbackBlockId.isNotBlank() && state.fallbackBlockId != "minecraft:stone") {
            FallbackPolicy.of(BedrockBlockState(state.fallbackBlockId.trim()))
        } else {
            FallbackPolicy.SMART
        }
        return BlockStateMapper(
            rules = finalRules,
            fallbackPolicy = fallback,
            modFilterPolicy = ModFilterPolicy(state.modFilterMode)
        )
    }

    private fun queryFileMeta(context: Context, uri: Uri): Pair<String, Long> {
        var name = "structure_file"
        var size = 0L
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (nameIdx != -1) name = cursor.getString(nameIdx) ?: name
                if (sizeIdx != -1) size = cursor.getLong(sizeIdx)
            }
        }
        return Pair(name, size)
    }

    override fun onCleared() {
        super.onCleared()
        activeScanSession?.cleanup()
        activeScanSession = null
    }
}
