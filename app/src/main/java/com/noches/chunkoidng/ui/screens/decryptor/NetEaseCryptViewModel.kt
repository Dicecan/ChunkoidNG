package com.noches.chunkoidng.ui.screens.decryptor

import com.noches.chunkoidng.R
import androidx.compose.ui.res.stringResource

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.noches.chunkoidng.core.decryptor.CryptEvent
import com.noches.chunkoidng.core.decryptor.CryptMode
import com.noches.chunkoidng.core.decryptor.WorldCryptManager
import com.noches.chunkoidng.core.world.Edition
import com.noches.chunkoidng.core.world.HandoffOrigin
import com.noches.chunkoidng.core.world.HistoryManager
import com.noches.chunkoidng.core.world.TaskKind
import com.noches.chunkoidng.core.world.WorldHandoff
import com.noches.chunkoidng.core.world.WorldHandoffTicket
import com.noches.chunkoidng.core.world.WorldIntakeException
import com.noches.chunkoidng.core.world.WorldIntakeReceiver
import com.noches.chunkoidng.core.world.WorldSource
import com.noches.chunkoidng.core.world.ArchiveManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

enum class CryptUiStage {
    SELECT_SOURCE,
    STAGING,
    PROCESSING,
    COMPLETED,
    ERROR
}

data class CryptUiState(
    val stage: CryptUiStage = CryptUiStage.SELECT_SOURCE,
    val mode: CryptMode = CryptMode.DECRYPT,
    val stagingProgress: Int = 0,
    val stagingMessage: String = "",
    val customKey: String = "",

    val processProgress: Int = 0,
    val currentFileText: String = "",
    val statusText: String = "",
    val logs: List<String> = emptyList(),

    val worldName: String = "",
    val outputWorldDir: String? = null,
    val durationMs: Long = 0,
    val keyHex: String = "",
    val filesProcessed: Int = 0,
    val ldbVerified: Boolean = true,
    val isExporting: Boolean = false,
    val isHandingOff: Boolean = false,
    val latestHistoryId: String? = null,
    val startTimestamp: Long = 0L,
    val errorMessage: String? = null
)

class NetEaseCryptViewModel(application: Application) : AndroidViewModel(application), WorldIntakeReceiver {

    private val cryptManager = WorldCryptManager(application)
    private val archiveManager = ArchiveManager(application)
    override val acceptedEditions = setOf(Edition.BEDROCK, Edition.NETEASE)

    private val stagingInputDir: File
        get() = File(getApplication<Application>().filesDir, "workspace/crypt_input").apply { mkdirs() }

    private val _uiState = MutableStateFlow(CryptUiState())
    val uiState: StateFlow<CryptUiState> = _uiState.asStateFlow()

    fun setMode(mode: CryptMode) {
        if (_uiState.value.stage == CryptUiStage.SELECT_SOURCE) {
            _uiState.update { it.copy(mode = mode) }
        }
    }

    fun setCustomKey(key: String) {
        _uiState.update { it.copy(customKey = key) }
    }

    fun handleFolderSelected(treeUri: Uri) = stageWorld(
        WorldHandoffTicket(WorldHandoff.newRequestId(), WorldSource.TreeUri(treeUri), HandoffOrigin.IN_APP),
        R.string.crypt_staging_reading_dir,
        R.string.crypt_error_dir_read
    )

    fun handleArchiveSelected(archiveUri: Uri) = stageWorld(
        WorldHandoffTicket(WorldHandoff.newRequestId(), WorldSource.ArchiveUri(archiveUri), HandoffOrigin.IN_APP),
        R.string.crypt_staging_extracting,
        R.string.crypt_error_archive_load
    )

    /** 历史记录 / 外部 Intent 投递来的存档票据。hint 指定加密还是解密；没有 hint 时按识别出的版本推断。 */
    override fun acceptHandoff(ticket: WorldHandoffTicket) {
        if (_uiState.value.stage == CryptUiStage.PROCESSING || _uiState.value.stage == CryptUiStage.STAGING) return
        stageWorld(ticket, R.string.crypt_staging_reading_dir, R.string.crypt_error_dir_read)
    }

    private fun stageWorld(ticket: WorldHandoffTicket, stagingRes: Int, errorRes: Int) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    stage = CryptUiStage.STAGING,
                    stagingProgress = 0,
                    stagingMessage = getApplication<Application>().getString(stagingRes),
                    errorMessage = null
                )
            }

            val result = WorldHandoff.stage(
                archiveManager,
                ticket,
                destDir = stagingInputDir
            ) { progress, status ->
                _uiState.update { it.copy(stagingProgress = progress, stagingMessage = status) }
            }

            result.fold(
                onSuccess = { staged ->
                    val edition = staged.info.edition
                    if (edition !in acceptedEditions) {
                        showStageError(
                            WorldIntakeException(
                            getApplication<Application>().getString(
                                R.string.handoff_edition_unsupported,
                                getApplication<Application>().getString(edition.nameRes)
                            )
                            )
                        )
                        return@fold
                    }
                    if (_uiState.value.stage != CryptUiStage.STAGING) return@fold
                    val mode = when (ticket.hint) {
                        WorldHandoffTicket.Hint.CRYPT_ENCRYPT -> CryptMode.PASSIVE_ENCRYPT
                        WorldHandoffTicket.Hint.CRYPT_DECRYPT -> CryptMode.DECRYPT
                        // 没有显式 hint：识别为中国版存档就解密，否则沿用用户当前选择的模式
                        null -> if (edition == Edition.NETEASE) CryptMode.DECRYPT else _uiState.value.mode
                    }
                    _uiState.update { it.copy(mode = mode) }
                    startProcessing()
                },
                onFailure = { err ->
                    showStageError(err, errorRes)
                }
            )
        }
    }

    private fun showStageError(error: Throwable, errorRes: Int? = null) {
        val message = if (error is WorldIntakeException) {
            error.message ?: ""
        } else {
            getApplication<Application>().getString(errorRes ?: R.string.crypt_error_failed, error.message ?: "")
        }
        _uiState.update { it.copy(stage = CryptUiStage.ERROR, errorMessage = message) }
    }
    private fun startProcessing() {
        val s = _uiState.value
        val modeTitle = getApplication<Application>().getString(s.mode.nameRes)
        _uiState.update {
            it.copy(
                stage = CryptUiStage.PROCESSING,
                processProgress = 0,
                startTimestamp = System.currentTimeMillis(),
                currentFileText = "",
                statusText = getApplication<Application>().getString(R.string.crypt_status_init_engine),
                logs = listOf(getApplication<Application>().getString(R.string.crypt_log_init_task, modeTitle))
            )
        }

        viewModelScope.launch {
            try {
                cryptManager.processWorldDirectory(
                    sourceDir = stagingInputDir,
                    mode = s.mode,
                    customKey = s.customKey.ifBlank { null }
                ).collect { event ->
                when (event) {
                    is CryptEvent.Progress -> {
                        _uiState.update {
                            it.copy(
                                processProgress = event.percent,
                                currentFileText = event.currentFile,
                                statusText = event.message
                            )
                        }
                    }
                    is CryptEvent.LogOutput -> {
                        _uiState.update {
                            it.copy(logs = (it.logs + event.line).takeLast(600))
                        }
                    }
                    is CryptEvent.Success -> {
                        val completedState = _uiState.value.copy(
                            stage = CryptUiStage.COMPLETED,
                            processProgress = 100,
                            worldName = event.worldName,
                            outputWorldDir = event.outputDir.absolutePath,
                            durationMs = event.durationMs,
                            keyHex = "",
                            filesProcessed = event.filesProcessed,
                            ldbVerified = event.ldbVerified,
                            statusText = getApplication<Application>().getString(R.string.crypt_status_success, modeTitle)
                        )
                        val historyId = withContext(Dispatchers.IO) { recordHistory(completedState) }
                        _uiState.update { it.copy(stage = CryptUiStage.COMPLETED, processProgress = 100, worldName = completedState.worldName, outputWorldDir = completedState.outputWorldDir, durationMs = completedState.durationMs, keyHex = "", filesProcessed = completedState.filesProcessed, ldbVerified = completedState.ldbVerified, statusText = completedState.statusText, latestHistoryId = historyId) }
                    }
                    is CryptEvent.Failure -> {
                        _uiState.update {
                            it.copy(
                                stage = CryptUiStage.ERROR,
                                errorMessage = event.error
                            )
                        }
                    }
                }
                }
            } catch (e: Exception) {
                _uiState.update { it.copy(stage = CryptUiStage.ERROR, errorMessage = getApplication<Application>().getString(R.string.crypt_error_failed, e.message ?: "")) }
            }
        }
    }

    /** 验证解密/加密产物仍然存在，然后把目录路径交给调用方去做存档交接。 */
    fun prepareHandoffToConverter(
        onReady: (String) -> Unit,
        onError: (String) -> Unit = {}
    ) {
        if (_uiState.value.isHandingOff) return
        _uiState.update { it.copy(isHandingOff = true) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val outputDir = (_uiState.value.latestHistoryId?.let { HistoryManager.cachedWorldDir(it) }
                        ?: _uiState.value.outputWorldDir?.let(::File)
                        ?: cryptManager.workspaceCryptDir)
                    require(outputDir.isDirectory && !outputDir.listFiles().isNullOrEmpty()) {
                        getApplication<Application>().getString(R.string.crypt_handoff_missing)
                    }
                    outputDir.absolutePath
                }
            }
            _uiState.update { it.copy(isHandingOff = false) }
            result.fold(
                onSuccess = { path -> onReady(path) },
                onFailure = { e ->
                    onError(e.message ?: getApplication<Application>().getString(R.string.crypt_handoff_failed))
                }
            )
        }
    }

    fun exportResultWorld(
        targetTreeUri: Uri,
        packAsArchive: Boolean,
        onDone: (Uri) -> Unit
    ) {
        _uiState.update { it.copy(isExporting = true, errorMessage = null) }
        viewModelScope.launch {
            val s = _uiState.value
            val suffix = if (s.mode == CryptMode.DECRYPT) "_Decrypted" else "_Encrypted"
            val safeName = s.worldName.ifBlank { "Minecraft_World" } + suffix
            // 解密产物是基岩版 .mcworld；被动加密产物以 .zip 导出
            val asBedrockArchive = s.mode == CryptMode.DECRYPT

            val historyId = s.latestHistoryId
            val sourceDir = historyId?.let { HistoryManager.cachedWorldDir(it) }
                ?: s.outputWorldDir?.let(::File)
                ?: cryptManager.workspaceCryptDir

            val result = archiveManager.exportToUri(targetTreeUri, safeName, sourceDir, packAsArchive, asBedrockArchive)

            _uiState.update { it.copy(isExporting = false) }
            result.fold(
                onSuccess = { uri ->
                    val finalHistoryId = historyId ?: withContext(Dispatchers.IO) { recordHistory(_uiState.value) }
                    withContext(Dispatchers.IO) { HistoryManager.updateExportLocation(finalHistoryId, uri.toString()) }
                    _uiState.update { it.copy(latestHistoryId = finalHistoryId) }
                    onDone(uri)
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(errorMessage = getApplication<Application>().getString(R.string.decrypt_err_export_failed, err.message ?: ""))
                    }
                }
            )
        }
    }

    private fun recordHistory(state: CryptUiState): String {
        val decrypt = state.mode == CryptMode.DECRYPT
        return HistoryManager.addRecord(
            worldName = state.worldName.ifBlank { "Minecraft_World" },
            kind = if (decrypt) TaskKind.DECRYPT else TaskKind.ENCRYPT,
            sourceEdition = if (decrypt) Edition.NETEASE else Edition.BEDROCK,
            targetEdition = if (decrypt) Edition.BEDROCK else Edition.NETEASE,
            targetVersion = null,
            durationMs = state.durationMs,
            sizeBytes = 0L,
            icon = null,
            outputWorldDir = state.outputWorldDir?.let(::File) ?: cryptManager.workspaceCryptDir,
            createdAt = state.startTimestamp
        )
    }

    fun resetState() {
        _uiState.update {
            CryptUiState(mode = it.mode)
        }
    }
}
