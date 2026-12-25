package com.noches.chunkoidng.ui.screens.converter

import android.app.Application
import com.noches.chunkoidng.R
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.net.Uri
import android.os.IBinder
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.noches.chunkoidng.core.conversion.ChunkerFormat
import com.noches.chunkoidng.core.conversion.ConversionConfig
import com.noches.chunkoidng.core.conversion.ConversionEvent
import com.noches.chunkoidng.core.conversion.PruningProfile
import com.noches.chunkoidng.core.settings.AppPreferences
import com.noches.chunkoidng.core.settings.LocaleHelper
import com.noches.chunkoidng.core.world.ArchiveManager
import com.noches.chunkoidng.core.world.Edition
import com.noches.chunkoidng.core.world.HandoffOrigin
import com.noches.chunkoidng.core.world.HistoryManager
import com.noches.chunkoidng.core.world.TaskKind
import com.noches.chunkoidng.core.world.StagedWorld
import com.noches.chunkoidng.core.world.WorldHandoff
import com.noches.chunkoidng.core.world.WorldHandoffTicket
import com.noches.chunkoidng.core.world.WorldIntakeException
import com.noches.chunkoidng.core.world.WorldIntakeReceiver
import com.noches.chunkoidng.core.world.WorldSource
import com.noches.chunkoidng.core.version.MinecraftVersion
import com.noches.chunkoidng.core.version.VersionMappingTable
import com.noches.chunkoidng.core.world.Platform
import com.noches.chunkoidng.core.world.WorldInfo
import com.noches.chunkoidng.core.world.WorldMetadataReader
import com.noches.chunkoidng.service.ConversionForegroundService
import kotlinx.coroutines.Job
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import java.io.File

enum class ConverterStage {
    SELECT_SOURCE,
    STAGING,
    CONFIGURE,
    CONVERTING,
    COMPLETED,
    ERROR
}

data class ConverterUiState(
    val stage: ConverterStage = ConverterStage.SELECT_SOURCE,
    val stagingProgress: Int = 0,
    val stagingMessage: String = "",
    val worldInfo: WorldInfo? = null,
    val targetFormat: ChunkerFormat = ChunkerFormat.BEDROCK_FORMATS.first { it.id == "BEDROCK_1_21_50" },

    val pruningProfile: PruningProfile = PruningProfile.FULL,
    val includeOverworld: Boolean = true,
    val includeNether: Boolean = true,
    val includeTheEnd: Boolean = true,
    val keepOriginalNbt: Boolean = false,
    val convertEntities: Boolean = true,
    val compactOutput: Boolean = true,
    val compactOutputUserSet: Boolean = false,
    val overrideWorldName: String = "",
    val overrideGameMode: String = "DEFAULT",
    val overrideDifficulty: String = "DEFAULT",

    val conversionProgress: Int = 0,
    val conversionStageText: String = "",
    val conversionLogs: List<String> = emptyList(),
    val startTimestamp: Long = 0,

    val exportedUri: Uri? = null,
    val isExporting: Boolean = false,
    val isImporting: Boolean = false,
    val errorMessage: String? = null,
    val latestHistoryId: String? = null
)

class WorldConverterViewModel(application: Application) : AndroidViewModel(application), WorldIntakeReceiver {

    private val archiveManager = ArchiveManager(application)
    private val prefs = AppPreferences(application)
    override val acceptedEditions = setOf(Edition.JAVA, Edition.BEDROCK)

    private val _uiState = MutableStateFlow(ConverterUiState())
    val uiState: StateFlow<ConverterUiState> = _uiState.asStateFlow()

    private val l10n get() = LocaleHelper.localizedContext(getApplication())

    private var boundService: ConversionForegroundService? = null
    private var serviceJob: Job? = null
    private var logsJob: Job? = null
    private var pendingConfig: ConversionConfig? = null
    private var activeTaskId: String? = null
    private var handoffSuppressed = false

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            val binder = service as? ConversionForegroundService.LocalBinder
            boundService = binder?.getService()
            restoreTaskState()
            observeService()
            pendingConfig?.let { config ->
                pendingConfig = null
                boundService?.startConversion(config)
            }
            if (!handoffSuppressed && activeTaskId == null && _uiState.value.stage == ConverterStage.SELECT_SOURCE) {
                loadPreStagedWorld()
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            boundService = null
        }
    }

    init {
        _uiState.update { it.copy(keepOriginalNbt = prefs.keepOriginalNbt) }
        val intent = Intent(application, ConversionForegroundService::class.java)
        application.bindService(intent, serviceConnection, Context.BIND_AUTO_CREATE)
    }

    private fun restoreTaskState() {
        if (handoffSuppressed) return
        val s = boundService ?: return
        val taskId = s.activeTaskId.value ?: return
        val config = s.activeConfig.value
        val running = s.isRunning.value
        val completed = !running && s.progressPercent.value >= 100
        if (!running && !completed) return
        activeTaskId = taskId
        _uiState.update {
            it.copy(
                stage = if (running) ConverterStage.CONVERTING else ConverterStage.COMPLETED,
                conversionProgress = s.progressPercent.value,
                conversionStageText = s.statusMessage.value,
                conversionLogs = s.recentLogs.value.takeLast(MAX_UI_LOG_LINES),
                startTimestamp = s.startedAt.value,
                targetFormat = config?.targetFormat ?: it.targetFormat,
                overrideWorldName = config?.overrideWorldName?.takeIf { name -> name.isNotBlank() } ?: it.overrideWorldName,
                latestHistoryId = null,
                exportedUri = null,
                errorMessage = null
            )
        }
        if (config != null) {
            viewModelScope.launch {
                val world = withContext(Dispatchers.IO) { WorldMetadataReader.inspectWorld(config.inputDir) }
                _uiState.update {
                    if (activeTaskId != taskId) return@update it
                    it.copy(
                        worldInfo = world,
                        overrideWorldName = it.overrideWorldName.ifBlank { world.name }
                    )
                }
            }
        }
    }

    private fun observeService() {
        val s = boundService ?: return
        serviceJob?.cancel()
        logsJob?.cancel()
        logsJob = viewModelScope.launch {
            s.recentLogs.collect { lines ->
                _uiState.update { state ->
                    if (state.stage == ConverterStage.CONVERTING ||
                        state.stage == ConverterStage.COMPLETED ||
                        state.stage == ConverterStage.ERROR
                    ) {
                        state.copy(conversionLogs = lines.takeLast(MAX_UI_LOG_LINES))
                    } else state
                }
            }
        }
        serviceJob = viewModelScope.launch {
            s.events.collect { event ->
                if (event.taskId != activeTaskId) return@collect
                when (event) {
                    is ConversionEvent.Progress -> {
                        _uiState.update {
                            it.copy(
                                conversionProgress = event.percent,
                                conversionStageText = event.stage
                            )
                        }
                    }
                    is ConversionEvent.LogOutput -> Unit
                    is ConversionEvent.Success -> {
                        val state = _uiState.value
                        if (state.stage != ConverterStage.CONVERTING) return@collect
                        viewModelScope.launch(Dispatchers.IO) {
                            val historyId = HistoryManager.addRecord(
                                worldName = state.overrideWorldName.ifBlank { state.worldInfo?.name ?: "Unknown" },
                                kind = TaskKind.CONVERT,
                                sourceEdition = state.worldInfo?.edition ?: Edition.UNKNOWN,
                                targetEdition = Edition.fromPlatform(state.targetFormat.platform),
                                targetVersion = state.targetFormat.displayName.substringAfter(' ', state.targetFormat.displayName),
                                durationMs = event.durationMs.takeIf { it > 0 }
                                    ?: (System.currentTimeMillis() - state.startTimestamp),
                                sizeBytes = 0L,
                                icon = state.worldInfo?.iconBitmap,
                                outputWorldDir = archiveManager.outputDir,
                                createdAt = state.startTimestamp
                            )
                            withContext(Dispatchers.Main) {
                                _uiState.update {
                                    it.copy(
                                        stage = ConverterStage.COMPLETED,
                                        conversionProgress = 100,
                                        conversionStageText = l10n.getString(R.string.converter_stage_completed),
                                        latestHistoryId = historyId
                                    )
                                }
                            }
                        }
                    }
                    is ConversionEvent.Failure -> {
                        val running = boundService?.isRunning?.value == true
                        _uiState.update {
                            it.copy(
                                stage = ConverterStage.ERROR,
                                errorMessage = event.error,
                                conversionLogs = s.recentLogs.value.takeLast(MAX_UI_LOG_LINES)
                            )
                        }
                    }
                }
            }
        }
    }

    private fun resolveSmartTargetFormat(world: WorldInfo): ChunkerFormat {
        val parsedVer = MinecraftVersion.parse(world.versionName, world.platform, world.versionId)
        val targetPlatform = if (world.platform == Platform.BEDROCK) Platform.JAVA else Platform.BEDROCK
        return VersionMappingTable.findEquivalentFormat(parsedVer, targetPlatform)
    }

    fun handleArchiveSelected(uri: Uri) =
        stageWorld(WorldSource.ArchiveUri(uri), R.string.converter_staging_archive, R.string.converter_error_archive_load)

    fun handleFolderSelected(uri: Uri) =
        stageWorld(WorldSource.TreeUri(uri), R.string.converter_staging_directory, R.string.converter_error_dir_import)

    /** 历史记录 / 外部 Intent / 其他功能页投递来的存档票据。 */
    override fun acceptHandoff(ticket: WorldHandoffTicket) =
        stageWorld(ticket.source, R.string.converter_staging_directory, R.string.converter_error_dir_import)

    private fun stageWorld(source: WorldSource, stagingMessageRes: Int, errorRes: Int) {
        if (boundService?.isRunning?.value == true) return
        // 新导入前清除上一任务的残留状态（如 COMPLETED 成功页）：
        // 残留的 activeTaskId 会让下方协程与 applyStagedWorld 误以为任务仍在进行而拒绝落地。
        activeTaskId = null
        handoffSuppressed = true
        // 清掉服务里已完成任务的残留 id，防止服务重连时 restoreTaskState 把旧成功页复活。
        boundService?.clearActiveTask()
        val stagingMessage = l10n.getString(stagingMessageRes)
        if (activeTaskId != null || _uiState.value.stage != ConverterStage.SELECT_SOURCE) {
            activeTaskId = null
            _uiState.value = ConverterUiState(
                stage = ConverterStage.STAGING,
                stagingProgress = 0,
                stagingMessage = stagingMessage
            )
        } else {
            _uiState.update {
                it.copy(stage = ConverterStage.STAGING, stagingProgress = 0, stagingMessage = stagingMessage)
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            withContext(Dispatchers.Main) {
                if (activeTaskId != null) return@withContext
                if (_uiState.value.stage != ConverterStage.STAGING) return@withContext
                stageWorldSafely(source, stagingMessageRes, errorRes)
            }
        }
    }

    /** 真正的落地：进度写回 UI，成功后进入 CONFIGURE，失败进入 ERROR。 */
    private suspend fun stageWorldSafely(source: WorldSource, stagingMessageRes: Int, errorRes: Int) {
        val ticket = WorldHandoffTicket(
            requestId = WorldHandoff.newRequestId(),
            source = source,
            origin = HandoffOrigin.IN_APP
        )
        val result = WorldHandoff.stage(archiveManager, ticket) { progress, status ->
            _uiState.update { it.copy(stagingProgress = progress, stagingMessage = status) }
        }
        result.fold(
            onSuccess = { staged -> applyStagedWorld(staged) },
            onFailure = { error -> applyStageError(error, errorRes) }
        )
    }

    private suspend fun applyStagedWorld(staged: StagedWorld) {
        val world = staged.info
        if (world.edition !in acceptedEditions) {
            throw WorldIntakeException(
                l10n.getString(R.string.handoff_edition_unsupported, l10n.getString(world.edition.nameRes))
            )
        }
        val defaultTarget = resolveSmartTargetFormat(world)
        _uiState.update {
            if (activeTaskId != null) it
            else it.copy(
                stage = ConverterStage.CONFIGURE,
                worldInfo = world,
                targetFormat = defaultTarget,
                overrideWorldName = world.name,
                errorMessage = null
            )
        }
        resolveDefaultCompactOutput()
    }

    private fun applyStageError(error: Throwable, errorRes: Int) {
        if (error is CancellationException) throw error
        val message = if (error is WorldIntakeException) {
            error.message ?: l10n.getString(errorRes, "")
        } else {
            l10n.getString(errorRes, error.message ?: "")
        }
        _uiState.update { it.copy(stage = ConverterStage.ERROR, errorMessage = message) }
    }

    fun loadPreStagedWorld() {
        if (_uiState.value.stage != ConverterStage.SELECT_SOURCE) return
        val stagedDir = archiveManager.inputDir
        if (stagedDir.exists() && stagedDir.listFiles()?.isNotEmpty() == true) {
            viewModelScope.launch(Dispatchers.IO) {
                val world = WorldMetadataReader.inspectWorld(stagedDir)
                val defaultTarget = resolveSmartTargetFormat(world)
                withContext(Dispatchers.Main) {
                    if (_uiState.value.stage != ConverterStage.SELECT_SOURCE) return@withContext
                    _uiState.update {
                        it.copy(
                            stage = ConverterStage.CONFIGURE,
                            worldInfo = world,
                            targetFormat = defaultTarget,
                            overrideWorldName = world.name
                        )
                    }
                    resolveDefaultCompactOutput()
                }
            }
        }
    }

    fun selectTargetFormat(format: ChunkerFormat) {
        _uiState.update { it.copy(targetFormat = format) }
    }

    fun setPruningProfile(profile: PruningProfile) {
        _uiState.update {
            when (profile) {
                PruningProfile.FULL ->
                    it.copy(pruningProfile = profile, includeOverworld = true, includeNether = true, includeTheEnd = true)
                PruningProfile.OVERWORLD_ONLY,
                PruningProfile.SPEED ->
                    it.copy(pruningProfile = profile, includeOverworld = true, includeNether = false, includeTheEnd = false)
                PruningProfile.CUSTOM ->
                    it.copy(pruningProfile = profile)
            }
        }
    }

    fun toggleDimension(dim: String, include: Boolean) {
        _uiState.update {
            val updated = when (dim.uppercase()) {
                "OVERWORLD" -> it.copy(includeOverworld = include)
                "NETHER" -> it.copy(includeNether = include)
                "THE_END", "END" -> it.copy(includeTheEnd = include)
                else -> it
            }
            val matchedProfile = when {
                updated.includeOverworld && updated.includeNether && updated.includeTheEnd -> PruningProfile.FULL
                updated.includeOverworld && !updated.includeNether && !updated.includeTheEnd -> PruningProfile.OVERWORLD_ONLY
                else -> PruningProfile.CUSTOM
            }
            updated.copy(pruningProfile = matchedProfile)
        }
    }

    fun setKeepOriginalNbt(keep: Boolean) {
        _uiState.update { it.copy(keepOriginalNbt = keep) }
    }

    fun setConvertEntities(convert: Boolean) {
        _uiState.update { it.copy(convertEntities = convert) }
    }

    fun setCompactOutput(compact: Boolean) {
        _uiState.update { it.copy(compactOutput = compact, compactOutputUserSet = true) }
    }

    /**
     * Chunker 1.22.1 默认启用 LevelDB 压缩整理（enableCompact=true）。
     * 对解压后体积较大的存档（>=512MB），压缩整理耗时长且收益有限，
     * 故默认按体积自动选择；用户手动设置过则尊重用户选择。
     */
    private fun resolveDefaultCompactOutput() {
        if (_uiState.value.compactOutputUserSet) return
        viewModelScope.launch(Dispatchers.IO) {
            val sizeBytes = archiveManager.inputDir.walkTopDown().filter { it.isFile }.map { it.length() }.sum()
            val shouldCompact = sizeBytes < COMPACT_AUTO_THRESHOLD_BYTES
            withContext(Dispatchers.Main) {
                if (!_uiState.value.compactOutputUserSet) {
                    _uiState.update { it.copy(compactOutput = shouldCompact) }
                }
            }
        }
    }

    fun setOverrideWorldName(name: String) {
        _uiState.update { it.copy(overrideWorldName = name) }
    }

    fun setOverrideGameMode(mode: String) {
        _uiState.update { it.copy(overrideGameMode = mode) }
    }

    fun setOverrideDifficulty(difficulty: String) {
        _uiState.update { it.copy(overrideDifficulty = difficulty) }
    }

    fun startConversion() {
        val s = _uiState.value
        if (boundService?.isRunning?.value == true) {
            restoreTaskState()
            return
        }
        val world = s.worldInfo ?: return

        val config = ConversionConfig(
            inputDir = archiveManager.inputDir,
            outputDir = archiveManager.outputDir,
            targetFormat = s.targetFormat,
            keepOriginalNbt = s.keepOriginalNbt,
            lowMemoryMode = (prefs.performanceMode == com.noches.chunkoidng.core.settings.PerformanceMode.STRICT.id || prefs.lowRamModeEnabled),
            parallelism = prefs.getEffectiveLimits().parallelism,
            useSerialGc = prefs.getEffectiveLimits().useSerialGc,
            maxMemoryMB = prefs.getEffectiveLimits().jvmMaxMemoryMb,
            pruningProfile = s.pruningProfile,
            includeOverworld = s.includeOverworld,
            includeNether = s.includeNether,
            includeTheEnd = s.includeTheEnd,
            overrideWorldName = s.overrideWorldName.ifBlank { null },
            overrideGameMode = s.overrideGameMode,
            overrideDifficulty = s.overrideDifficulty,
            convertEntities = s.convertEntities,
            compactOutput = s.compactOutput
        )
        activeTaskId = config.taskId
        handoffSuppressed = false

        _uiState.update {
            it.copy(
                stage = ConverterStage.CONVERTING,
                conversionProgress = 0,
                conversionStageText = l10n.getString(R.string.converter_stage_starting),
                conversionLogs = emptyList(),
                startTimestamp = System.currentTimeMillis(),
                latestHistoryId = null,
                exportedUri = null,
                errorMessage = null,
            )
        }

        val serviceIntent = Intent(getApplication(), ConversionForegroundService::class.java)
        getApplication<Application>().startService(serviceIntent)
        val service = boundService
        if (service != null) {
            service.startConversion(config)
        } else {
            pendingConfig = config
        }
    }

    fun cancelConversion() {
        boundService?.cancelConversion()
        activeTaskId = null
        _uiState.update {
            it.copy(
                stage = ConverterStage.CONFIGURE,
                conversionProgress = 0,
                conversionStageText = l10n.getString(R.string.converter_stage_cancelled),
            )
        }
    }

    fun exportConvertedWorld(targetUri: Uri, packAsArchive: Boolean, onDone: (Uri) -> Unit) {
        val s = _uiState.value
        val name = s.overrideWorldName.ifBlank { s.worldInfo?.name ?: "Converted_World" }
        val isBedrock = s.targetFormat.platform.isBedrock
        val sourceDir = s.latestHistoryId?.let { HistoryManager.cachedWorldDir(it) } ?: archiveManager.outputDir

        viewModelScope.launch {
            _uiState.update { it.copy(isExporting = true) }
            val result = archiveManager.exportToUri(targetUri, name, sourceDir, packAsArchive, isBedrock)
            _uiState.update { it.copy(isExporting = false) }
            result.onSuccess { exportedUri ->
                val historyId = s.latestHistoryId
                withContext(Dispatchers.IO) {
                    historyId?.let { HistoryManager.updateExportLocation(it, exportedUri.toString()) }
                }
                _uiState.update { it.copy(exportedUri = exportedUri) }
                onDone(exportedUri)
            }.onFailure { error ->
                _uiState.update { it.copy(errorMessage = l10n.getString(R.string.converter_error_export, error.message ?: "")) }
            }
        }
    }

    fun importToMinecraft(onError: (String) -> Unit) {
        val s = _uiState.value
        if (s.stage != ConverterStage.COMPLETED || !s.targetFormat.platform.isBedrock || s.isImporting) return
        viewModelScope.launch {
            _uiState.update { it.copy(isImporting = true) }
            try {
                val app = getApplication<Application>()
                val name = s.overrideWorldName.ifBlank { s.worldInfo?.name ?: "Converted_World" }
                val safeName = name.replace(Regex("[\\\\/:*?\"<>|]"), "_").ifBlank { "Converted_World" }
                val importDir = File(app.cacheDir, "import").apply { mkdirs() }
                importDir.listFiles()?.forEach { it.deleteRecursively() }
                val zipFile = File(importDir, "$safeName.mcworld")
                val sourceDir = s.latestHistoryId?.let { HistoryManager.cachedWorldDir(it) } ?: archiveManager.outputDir
                archiveManager.zipDirectoryToFile(sourceDir, zipFile)
                val uri = FileProvider.getUriForFile(app, "${app.packageName}.fileprovider", zipFile)
                val intent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, "application/octet-stream")
                    setPackage("com.mojang.minecraftpe")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                    clipData = ClipData.newRawUri("", uri)
                }
                app.startActivity(intent)
            } catch (e: ActivityNotFoundException) {
                onError(l10n.getString(R.string.converter_import_missing_app))
            } catch (e: Exception) {
                onError(l10n.getString(R.string.converter_import_failed, e.message ?: ""))
            } finally {
                _uiState.update { it.copy(isImporting = false) }
            }
        }
    }

    fun reset() {
        if (boundService?.isRunning?.value == true) return
        activeTaskId = null
        archiveManager.cleanWorkspace()
        _uiState.update {
            ConverterUiState(stage = ConverterStage.SELECT_SOURCE)
        }
    }

    override fun onCleared() {
        logsJob?.cancel()
        try {
            getApplication<Application>().unbindService(serviceConnection)
        } catch (_: Exception) {}
        super.onCleared()
    }

    private companion object {
        const val LOG_FLUSH_INTERVAL_MS = 100L
        const val MAX_UI_LOG_LINES = 500
        const val COMPACT_AUTO_THRESHOLD_BYTES = 512L * 1024 * 1024
    }
}
