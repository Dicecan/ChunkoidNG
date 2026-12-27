package com.noches.chunkoidng.ui.screens.pruner

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.net.Uri
import android.os.IBinder
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.noches.chunkoidng.R
import com.noches.chunkoidng.core.conversion.ChunkerFormat
import com.noches.chunkoidng.core.conversion.ConversionConfig
import com.noches.chunkoidng.core.conversion.ConversionEvent
import com.noches.chunkoidng.core.conversion.PruningProfile
import com.noches.chunkoidng.core.world.ArchiveManager
import com.noches.chunkoidng.core.world.Edition
import com.noches.chunkoidng.core.world.HandoffOrigin
import com.noches.chunkoidng.core.world.HistoryManager
import com.noches.chunkoidng.core.world.TaskKind
import com.noches.chunkoidng.core.world.WorldHandoff
import com.noches.chunkoidng.core.world.WorldHandoffTicket
import com.noches.chunkoidng.core.world.WorldIntakeException
import com.noches.chunkoidng.core.world.WorldIntakeReceiver
import com.noches.chunkoidng.core.world.WorldSource
import com.noches.chunkoidng.core.world.WorldInfo
import com.noches.chunkoidng.service.ConversionForegroundService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

enum class PrunerStage {
    SELECT_SOURCE,
    STAGING,
    CONFIGURE,
    PRUNING,
    COMPLETED,
    ERROR
}

data class PrunerUiState(
    val stage: PrunerStage = PrunerStage.SELECT_SOURCE,
    val stagingProgress: Int = 0,
    val stagingMessage: String = "",
    val worldInfo: WorldInfo? = null,
    val originalSizeBytes: Long = 0L,
    val prunedSizeBytes: Long = 0L,

    val pruningProfile: PruningProfile = PruningProfile.OVERWORLD_ONLY,
    val includeOverworld: Boolean = true,
    val includeNether: Boolean = false,
    val includeTheEnd: Boolean = false,
    val keepOriginalNbt: Boolean = true,
    val overrideWorldName: String = "",

    val pruningProgress: Int = 0,
    val pruningStageText: String = "",
    val pruningLogs: List<String> = emptyList(),
    val isExporting: Boolean = false,
    val errorMessage: String? = null,
    val latestHistoryId: String? = null,
    val startTimestamp: Long = 0L
)

class DimensionPrunerViewModel(application: Application) : AndroidViewModel(application), WorldIntakeReceiver {

    private val archiveManager = ArchiveManager(application)
    override val acceptedEditions = setOf(Edition.JAVA, Edition.BEDROCK)

    private val _uiState = MutableStateFlow(PrunerUiState())
    val uiState: StateFlow<PrunerUiState> = _uiState.asStateFlow()

    private var boundService: ConversionForegroundService? = null
    private var isServiceBound = false
    private var serviceJob: Job? = null
    private var pendingConfig: ConversionConfig? = null
    private var activeTaskId: String? = null

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            val binder = service as ConversionForegroundService.LocalBinder
            boundService = binder.getService()
            isServiceBound = true
            observeServiceEvents()

            pendingConfig?.let {
                boundService?.startConversion(it)
                pendingConfig = null
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            boundService = null
            isServiceBound = false
        }
    }

    init {
        val intent = Intent(application, ConversionForegroundService::class.java)
        application.bindService(intent, serviceConnection, Context.BIND_AUTO_CREATE)
    }

    override fun onCleared() {
        serviceJob?.cancel()
        if (isServiceBound) {
            try {
                getApplication<Application>().unbindService(serviceConnection)
            } catch (_: Exception) {}
            isServiceBound = false
        }
        super.onCleared()
    }

    private fun observeServiceEvents() {
        val service = boundService ?: return
        serviceJob?.cancel()
        serviceJob = viewModelScope.launch {
            service.events.collect { event ->
                if (event.taskId != activeTaskId) return@collect
                when (event) {
                    is ConversionEvent.Progress -> {
                        _uiState.update {
                            it.copy(
                                pruningProgress = event.percent,
                                pruningStageText = event.stage
                            )
                        }
                    }
                    is ConversionEvent.LogOutput -> {
                        _uiState.update {
                            it.copy(
                                pruningLogs = (it.pruningLogs + event.line).takeLast(400)
                            )
                        }
                    }
                    is ConversionEvent.Success -> {
                        val s = _uiState.value
                        val world = s.worldInfo

                        var historyId: String? = null
                        var prunedSize = 0L
                        withContext(Dispatchers.IO) {
                            val outputDir = event.outputDir
                            prunedSize = calculateDirectorySize(outputDir)
                            if (world != null) {
                                historyId = HistoryManager.addRecord(
                                    worldName = s.overrideWorldName.ifBlank { world.name },
                                    kind = TaskKind.PRUNE,
                                    sourceEdition = world.edition,
                                    targetEdition = world.edition,
                                    targetVersion = getApplication<Application>().getString(R.string.pruner_pruned_version_suffix, world.platform.name),
                                    durationMs = event.durationMs,
                                    sizeBytes = 0L,
                                    icon = world.iconBitmap,
                                    outputWorldDir = outputDir,
                                    createdAt = s.startTimestamp
                                )
                            }
                        }

                        _uiState.update {
                            it.copy(
                                stage = PrunerStage.COMPLETED,
                                pruningProgress = 100,
                                prunedSizeBytes = prunedSize,
                                latestHistoryId = historyId,
                                pruningLogs = it.pruningLogs + getApplication<Application>().getString(R.string.pruner_log_success, event.durationMs / 1000)
                            )
                        }
                    }
                    is ConversionEvent.Failure -> {
                        _uiState.update {
                            it.copy(
                                stage = PrunerStage.ERROR,
                                errorMessage = getApplication<Application>().getString(R.string.pruner_log_interrupted, event.error)
                            )
                        }
                    }
                }
            }
        }
    }

    fun handleArchiveSelected(uri: Uri) =
        stageWorld(WorldSource.ArchiveUri(uri), R.string.pruner_staging_unzipping, R.string.pruner_error_archive_load)

    fun handleFolderSelected(uri: Uri) =
        stageWorld(WorldSource.TreeUri(uri), R.string.pruner_staging_reading_world, R.string.pruner_error_dir_import)

    override fun acceptHandoff(ticket: WorldHandoffTicket) =
        stageWorld(ticket.source, R.string.pruner_staging_reading_world, R.string.pruner_error_dir_import)

    private fun stageWorld(source: WorldSource, stagingRes: Int, errorRes: Int) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    stage = PrunerStage.STAGING,
                    stagingProgress = 0,
                    stagingMessage = getApplication<Application>().getString(stagingRes)
                )
            }

            val result = WorldHandoff.stage(
                archiveManager,
                WorldHandoffTicket(WorldHandoff.newRequestId(), source, HandoffOrigin.IN_APP)
            ) { progress, status ->
                _uiState.update { it.copy(stagingProgress = progress, stagingMessage = status) }
            }

            result.fold(
                onSuccess = { staged ->
                    val world = staged.info
                    if (world.edition !in acceptedEditions) {
                        throw WorldIntakeException(
                            getApplication<Application>().getString(
                                R.string.handoff_edition_unsupported,
                                getApplication<Application>().getString(world.edition.nameRes)
                            )
                        )
                    }
                    _uiState.update {
                        it.copy(
                            stage = PrunerStage.CONFIGURE,
                            worldInfo = world,
                            originalSizeBytes = world.sizeBytes,
                            overrideWorldName = "${world.name}_slim"
                        )
                    }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            stage = PrunerStage.ERROR,
                            errorMessage = if (error is WorldIntakeException) {
                                error.message ?: ""
                            } else {
                                getApplication<Application>().getString(errorRes, error.message)
                            }
                        )
                    }
                }
            )
        }
    }

    fun selectPruningProfile(profile: PruningProfile) {
        _uiState.update { current ->
            when (profile) {
                PruningProfile.FULL -> current.copy(
                    pruningProfile = profile,
                    includeOverworld = true,
                    includeNether = true,
                    includeTheEnd = true
                )
                PruningProfile.OVERWORLD_ONLY -> current.copy(
                    pruningProfile = profile,
                    includeOverworld = true,
                    includeNether = false,
                    includeTheEnd = false
                )
                PruningProfile.SPEED -> current.copy(
                    pruningProfile = profile,
                    includeOverworld = true,
                    includeNether = false,
                    includeTheEnd = false,
                    keepOriginalNbt = true
                )
                PruningProfile.CUSTOM -> current.copy(
                    pruningProfile = profile
                )
            }
        }
    }

    fun toggleDimension(dimension: String, enabled: Boolean) {
        _uiState.update { current ->
            val updated = when (dimension) {
                "OVERWORLD" -> current.copy(includeOverworld = enabled)
                "NETHER" -> current.copy(includeNether = enabled)
                "THE_END" -> current.copy(includeTheEnd = enabled)
                else -> current
            }
            updated.copy(pruningProfile = PruningProfile.CUSTOM)
        }
    }

    fun setKeepOriginalNbt(keep: Boolean) {
        _uiState.update { it.copy(keepOriginalNbt = keep) }
    }

    fun setOverrideWorldName(name: String) {
        _uiState.update { it.copy(overrideWorldName = name) }
    }

    fun startPruning() {
        val currentState = _uiState.value
        val world = currentState.worldInfo ?: return

        _uiState.update {
            it.copy(
                stage = PrunerStage.PRUNING,
                pruningProgress = 0,
                startTimestamp = System.currentTimeMillis(),
                pruningStageText = getApplication<Application>().getString(R.string.pruner_stage_starting_engine),
                pruningLogs = listOf(getApplication<Application>().getString(R.string.pruner_log_starting))
            )
        }

        val config = ConversionConfig(
            inputDir = archiveManager.inputDir,
            outputDir = archiveManager.outputDir,
            targetFormat = ChunkerFormat.FORMAT_INPUT,
            keepOriginalNbt = currentState.keepOriginalNbt,
            pruningProfile = currentState.pruningProfile,
            includeOverworld = currentState.includeOverworld,
            includeNether = currentState.includeNether,
            includeTheEnd = currentState.includeTheEnd,
            overrideWorldName = currentState.overrideWorldName.ifBlank { null }
        )
        activeTaskId = config.taskId

        val serviceIntent = Intent(getApplication(), ConversionForegroundService::class.java)
        getApplication<Application>().startService(serviceIntent)
        val service = boundService
        if (service != null) {
            service.startConversion(config)
        } else {
            pendingConfig = config
        }
    }

    fun cancelPruning() {
        boundService?.cancelConversion()
        _uiState.update {
            it.copy(
                stage = PrunerStage.CONFIGURE,
                pruningLogs = it.pruningLogs + getApplication<Application>().getString(R.string.pruner_log_cancelled)
            )
        }
    }

    fun exportPrunedWorld(targetUri: Uri, packAsArchive: Boolean, onDone: (Boolean) -> Unit) {
        viewModelScope.launch {
            _uiState.update { it.copy(isExporting = true) }
            val worldName = _uiState.value.overrideWorldName.ifBlank {
                _uiState.value.worldInfo?.name ?: "Pruned_World"
            }
            val isBedrock = _uiState.value.worldInfo?.platform?.isBedrock ?: true

            val sourceDir = _uiState.value.latestHistoryId?.let { HistoryManager.cachedWorldDir(it) }
                ?: archiveManager.outputDir
            val result = archiveManager.exportToUri(targetUri, worldName, sourceDir, packAsArchive, isBedrock)
            _uiState.update { it.copy(isExporting = false) }
            result.onSuccess {
                val historyId = _uiState.value.latestHistoryId
                if (historyId != null) {
                    withContext(Dispatchers.IO) { HistoryManager.updateExportLocation(historyId, targetUri.toString()) }
                }
                onDone(true)
            }.onFailure {
                onDone(false)
            }
        }
    }

    fun reset() {
        viewModelScope.launch(Dispatchers.IO) {
            archiveManager.cleanWorkspace()
            withContext(Dispatchers.Main) {
                _uiState.value = PrunerUiState()
            }
        }
    }

    private fun calculateDirectorySize(dir: File): Long {
        if (!dir.exists()) return 0L
        return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }
}
