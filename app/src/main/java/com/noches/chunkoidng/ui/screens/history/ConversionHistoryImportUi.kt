package com.noches.chunkoidng.ui.screens.history

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.noches.chunkoidng.R
import com.noches.chunkoidng.core.io.ChineseWorldImport
import com.noches.chunkoidng.core.io.JavaWorldImport
import com.noches.chunkoidng.core.io.Launchers
import com.noches.chunkoidng.core.io.ShizukuShell
import com.noches.chunkoidng.core.world.ArchiveManager
import com.noches.chunkoidng.core.world.ConversionHistoryRecord
import com.noches.chunkoidng.ui.theme.ExpressiveShapes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** 找到承载当前 Compose 视图的 Activity（Shizuku 授权回调需要它）。 */
private fun Context.findActivity(): Activity? {
    var current: Context = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}

/** 存档世界名 → 文件系统/压缩包安全名。 */
internal fun safeWorldFileName(name: String): String =
    name.replace(Regex("[\\\\/:*?\"<>|]"), "_").ifBlank { "Converted_World" }

/** 中国版导入流程的内部阶段。 */
private enum class ChinesePhase {
    LOADING, RUNNING, NEED_SHIZUKU, PICK, CONFIRM, RESULT, ERROR
}

/**
 * 中国版一键导入流程：Shizuku 检查 → 选择宿主世界 → 确认（含激活提示）→ 迁移 → 结果。
 * 失败一律带出底层消息；宿主原内容始终保留为 .bak 备份。
 */
@Composable
fun ChineseImportDialog(record: ConversionHistoryRecord, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var phase by remember { mutableStateOf(ChinesePhase.LOADING) }
    var worlds by remember { mutableStateOf<List<ChineseWorldImport.ChineseWorld>>(emptyList()) }
    var host by remember { mutableStateOf<ChineseWorldImport.ChineseWorld?>(null) }
    var needsActivation by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<ChineseWorldImport.Migration?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    fun fail(message: String) {
        error = message
        phase = ChinesePhase.ERROR
    }

    fun loadWorlds() {
        phase = ChinesePhase.LOADING
        scope.launch {
            try {
                val found = withContext(Dispatchers.IO) { ChineseWorldImport.listWorlds() }
                if (found.isEmpty()) {
                    fail(context.getString(R.string.chinese_import_no_worlds))
                } else {
                    worlds = found
                    host = found.firstOrNull()
                    phase = ChinesePhase.PICK
                }
            } catch (e: Exception) {
                fail(context.getString(R.string.chinese_import_failed, e.message ?: ""))
            }
        }
    }

    LaunchedEffect(Unit) {
        if (ShizukuShell.running() && ShizukuShell.ready()) {
            loadWorlds()
        } else {
            phase = ChinesePhase.NEED_SHIZUKU
        }
    }

    fun runMigration() {
        val worldDir = record.cachedWorldDir ?: run {
            fail(context.getString(R.string.history_cache_missing))
            return
        }
        val chosen = host ?: return
        phase = ChinesePhase.RUNNING
        scope.launch {
            try {
                val migration = withContext(Dispatchers.IO) {
                    // shell（uid 2000）读不了 app 私有目录，先把缓存世界复制到
                    // 外部 files 目录（shell 经 FUSE 可读），迁移完再清理。
                    val stage = File(context.getExternalFilesDir(null), "chinese_stage")
                    stage.listFiles()?.forEach { it.deleteRecursively() }
                    stage.mkdirs()
                    val staged = File(stage, "world")
                    worldDir.copyRecursively(staged, overwrite = true)
                    try {
                        val activate = ChineseWorldImport.prepare(staged, record.worldName, chosen.folder)
                        ChineseWorldImport.performMigration(staged, record.worldName, chosen.folder, chosen.name, activate)
                    } finally {
                        staged.deleteRecursively()
                    }
                }
                result = migration
                phase = ChinesePhase.RESULT
            } catch (e: Exception) {
                fail(context.getString(R.string.chinese_import_failed, e.message ?: ""))
            }
        }
    }

    when (phase) {
        ChinesePhase.LOADING, ChinesePhase.RUNNING -> AlertDialog(
            onDismissRequest = if (phase == ChinesePhase.RUNNING) ({}) else onDismiss,
            shape = ExpressiveShapes.large,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text(stringResource(R.string.chinese_import_title), fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    CircularProgressIndicator()
                    Text(
                        text = stringResource(
                            if (phase == ChinesePhase.RUNNING) R.string.chinese_import_running
                            else R.string.chinese_import_listing
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(top = 12.dp)
                    )
                }
            },
            confirmButton = {},
            dismissButton = {
                if (phase != ChinesePhase.RUNNING) {
                    TextButton(onClick = onDismiss) { Text(stringResource(R.string.history_close)) }
                }
            }
        )

        ChinesePhase.NEED_SHIZUKU -> AlertDialog(
            onDismissRequest = onDismiss,
            shape = ExpressiveShapes.large,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text(stringResource(R.string.chinese_import_title), fontWeight = FontWeight.Bold) },
            text = { Text(stringResource(R.string.chinese_import_need_shizuku)) },
            confirmButton = {
                TextButton(onClick = {
                    val activity = context.findActivity()
                    if (activity != null && ShizukuShell.running()) {
                        ShizukuShell.request(activity) { granted ->
                            if (granted) loadWorlds()
                            else fail(context.getString(R.string.chinese_import_need_shizuku))
                        }
                    } else {
                        fail(context.getString(R.string.chinese_import_shizuku_missing))
                    }
                }) { Text(stringResource(R.string.chinese_import_request_shizuku)) }
            },
            dismissButton = {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.history_close)) }
            }
        )

        ChinesePhase.PICK -> AlertDialog(
            onDismissRequest = onDismiss,
            shape = ExpressiveShapes.large,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text(stringResource(R.string.chinese_import_pick_host), fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        stringResource(R.string.chinese_import_host_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    worlds.forEach { world ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { host = world }
                                .padding(horizontal = 4.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = host?.folder == world.folder,
                                onClick = null
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(world.name, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    world.folder,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = host != null,
                    onClick = {
                        val worldDir = record.cachedWorldDir
                        val chosen = host
                        if (worldDir != null && chosen != null) {
                            phase = ChinesePhase.RUNNING
                            scope.launch {
                                try {
                                    needsActivation = withContext(Dispatchers.IO) {
                                        ChineseWorldImport.inspectHost(worldDir, chosen.folder)
                                    }
                                    phase = ChinesePhase.CONFIRM
                                } catch (e: Exception) {
                                    fail(context.getString(R.string.chinese_import_failed, e.message ?: ""))
                                }
                            }
                        }
                    }
                ) { Text(stringResource(R.string.history_detail_next)) }
            },
            dismissButton = {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.history_close)) }
            }
        )

        ChinesePhase.CONFIRM -> AlertDialog(
            onDismissRequest = onDismiss,
            shape = ExpressiveShapes.large,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text(stringResource(R.string.chinese_import_title), fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.chinese_import_confirm, host?.name ?: ""))
                    if (needsActivation) {
                        Text(
                            stringResource(R.string.chinese_import_confirm_activate),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { runMigration() }) {
                    Text(stringResource(R.string.chinese_import_start))
                }
            },
            dismissButton = {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.history_close)) }
            }
        )

        ChinesePhase.RESULT -> {
            val migration = result
            AlertDialog(
                onDismissRequest = onDismiss,
                shape = ExpressiveShapes.large,
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                title = { Text(stringResource(R.string.chinese_import_title), fontWeight = FontWeight.Bold) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.chinese_import_done, migration?.displayName ?: ""))
                        Text(
                            stringResource(R.string.chinese_import_done_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        ChineseWorldImport.launchChineseGame()
                        onDismiss()
                    }) { Text(stringResource(R.string.chinese_import_launch_game)) }
                },
                dismissButton = {
                    TextButton(onClick = onDismiss) { Text(stringResource(R.string.history_close)) }
                }
            )
        }

        ChinesePhase.ERROR -> error?.let { message ->
            ImportErrorDialog(message = message, onDismiss = onDismiss)
        }
    }
}

@Composable
internal fun ImportErrorDialog(message: String, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = ExpressiveShapes.large,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = { Text(stringResource(R.string.chinese_import_failed_title), fontWeight = FontWeight.Bold) },
        text = { Text(message) },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.history_close)) }
        }
    )
}

/** Java 启动器导入流程的内部阶段。 */
private enum class JavaPhase { PICK_LAUNCHER, RUNNING, PICK_VERSION, MESSAGE, ERROR }

/**
 * Java 启动器一键导入流程：选启动器 →
 * - FCL（DIRECT）：SAF 树授权（预填 FCL/.minecraft）直写 saves；
 * - ZL2 / Pojav（ZIP）：Shizuku `unzip` 直落 .minecraft（版本隔离时让用户选 versions 子目录）；
 *   无 Shizuku 时降级为导出 zip 到 Download + 引导。
 */
@Composable
fun JavaImportDialog(record: ConversionHistoryRecord, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var phase by remember { mutableStateOf(JavaPhase.PICK_LAUNCHER) }
    var launchers by remember { mutableStateOf<List<Launchers.Launcher>>(emptyList()) }
    var chosen by remember { mutableStateOf<Launchers.Launcher?>(null) }
    var versions by remember { mutableStateOf<List<String>>(emptyList()) }
    var shellZip by remember { mutableStateOf<File?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            shellZip?.let { if (it.exists()) it.delete() }
        }
    }

    fun fail(e: Exception) {
        error = context.getString(R.string.java_import_failed, e.message ?: "")
        phase = JavaPhase.ERROR
    }

    LaunchedEffect(Unit) {
        launchers = Launchers.detect(context)
        if (launchers.isEmpty()) {
            error = context.getString(R.string.java_import_no_launcher)
        }
    }

    /** 压缩缓存世界 → 执行 [work]；期间显示进度。 */
    fun withZip(work: suspend (File) -> Unit) {
        val worldDir = record.cachedWorldDir ?: return
        phase = JavaPhase.RUNNING
        scope.launch {
            try {
                val zip = withContext(Dispatchers.IO) {
                    val dir = File(context.cacheDir, "java_import").apply { mkdirs() }
                    dir.listFiles()?.forEach { it.deleteRecursively() }
                    File(dir, safeWorldFileName(record.worldName) + ".zip").also {
                        ArchiveManager(context).zipDirectoryToFile(worldDir, it)
                    }
                }
                withContext(Dispatchers.IO) { work(zip) }
            } catch (e: Exception) {
                fail(e)
            }
        }
    }

    /** Shizuku 路径：zip 放 shell 可读位置，检测版本隔离后直落或让用户选版本。 */
    fun importViaShizuku(launcher: Launchers.Launcher) {
        withZip { zip ->
            val base = JavaWorldImport.minecraftBase(launcher)
            val found = JavaWorldImport.detectVersions(base)
            val staged = JavaWorldImport.exportForShell(context, zip)
            shellZip = staged
            if (found.isNotEmpty()) {
                versions = found
                phase = JavaPhase.PICK_VERSION
            } else {
                val target = JavaWorldImport.unzipViaShizuku(
                    launcher, staged.absolutePath, safeWorldFileName(record.worldName), base, null
                )
                staged.delete()
                shellZip = null
                message = context.getString(R.string.java_import_done_shizuku, target)
                phase = JavaPhase.MESSAGE
            }
        }
    }

    /** 无 Shizuku 时的降级：导出 zip 到 Download + 引导文案。 */
    fun exportFallback() {
        withZip { zip ->
            val relative = JavaWorldImport.exportToDownloads(
                context, zip, safeWorldFileName(record.worldName) + ".zip"
            )
            message = context.getString(R.string.java_import_done_fallback, relative)
            phase = JavaPhase.MESSAGE
        }
    }

    /** 无 Shizuku 时的 Shizuku 授权：成功后走直落，拒绝/不可用则降级。 */
    fun requestShizukuThen(launcher: Launchers.Launcher) {
        val activity = context.findActivity()
        if (activity != null && ShizukuShell.running()) {
            ShizukuShell.request(activity) { granted ->
                if (granted) importViaShizuku(launcher) else exportFallback()
            }
        } else {
            exportFallback()
        }
    }

    val treeLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        val launcher = chosen
        val worldDir = record.cachedWorldDir
        if (uri == null || launcher == null || worldDir == null) return@rememberLauncherForActivityResult
        phase = JavaPhase.RUNNING
        scope.launch {
            try {
                val written = withContext(Dispatchers.IO) {
                    JavaWorldImport.writeIntoTree(
                        context, uri, worldDir, safeWorldFileName(record.worldName), null
                    )
                }
                message = context.getString(R.string.java_import_done_shizuku, "FCL/saves/$written")
                phase = JavaPhase.MESSAGE
            } catch (e: Exception) {
                fail(e)
            }
        }
    }

    when (phase) {
        JavaPhase.RUNNING -> AlertDialog(
            onDismissRequest = {},
            shape = ExpressiveShapes.large,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text(stringResource(R.string.java_import_title), fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    CircularProgressIndicator()
                    Text(
                        stringResource(R.string.java_import_running),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(top = 12.dp)
                    )
                }
            },
            confirmButton = {},
            dismissButton = {}
        )

        JavaPhase.PICK_LAUNCHER -> AlertDialog(
            onDismissRequest = onDismiss,
            shape = ExpressiveShapes.large,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text(stringResource(R.string.java_import_pick_launcher), fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (launchers.isEmpty()) {
                        Text(stringResource(R.string.java_import_no_launcher))
                    }
                    launchers.forEach { launcher ->
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(ExpressiveShapes.medium)
                                .clickable {
                                    chosen = launcher
                                    if (launcher.mode == Launchers.Mode.DIRECT) {
                                        val remembered = JavaWorldImport.rememberedFclTree(context)
                                        treeLauncher.launch(remembered ?: JavaWorldImport.fclTreeHint())
                                    } else if (ShizukuShell.running() && ShizukuShell.ready()) {
                                        importViaShizuku(launcher)
                                    } else {
                                        requestShizukuThen(launcher)
                                    }
                                },
                            shape = ExpressiveShapes.medium,
                            color = MaterialTheme.colorScheme.surfaceContainer
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                                Text(
                                    launcher.label,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    launcher.packageName,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.history_close)) }
            }
        )

        JavaPhase.PICK_VERSION -> AlertDialog(
            onDismissRequest = onDismiss,
            shape = ExpressiveShapes.large,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text(stringResource(R.string.java_import_pick_version), fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val launcher = chosen
                    versions.forEach { version ->
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(ExpressiveShapes.medium)
                                .clickable {
                                    val staged = shellZip
                                    if (launcher != null && staged != null) {
                                        phase = JavaPhase.RUNNING
                                        scope.launch {
                                            try {
                                                val target = withContext(Dispatchers.IO) {
                                                    JavaWorldImport.unzipViaShizuku(
                                                        launcher, staged.absolutePath,
                                                        safeWorldFileName(record.worldName),
                                                        JavaWorldImport.minecraftBase(launcher), version
                                                    )
                                                }
                                                staged.delete()
                                                shellZip = null
                                                message = context.getString(R.string.java_import_done_shizuku, target)
                                                phase = JavaPhase.MESSAGE
                                            } catch (e: Exception) {
                                                fail(e)
                                            }
                                        }
                                    }
                                },
                            shape = ExpressiveShapes.medium,
                            color = MaterialTheme.colorScheme.surfaceContainer
                        ) {
                            Text(
                                text = version,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                            )
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.history_close)) }
            }
        )

        JavaPhase.MESSAGE -> message?.let { text ->
            AlertDialog(
                onDismissRequest = onDismiss,
                shape = ExpressiveShapes.large,
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                title = { Text(stringResource(R.string.java_import_title), fontWeight = FontWeight.Bold) },
                text = { Text(text) },
                confirmButton = {
                    TextButton(onClick = onDismiss) { Text(stringResource(R.string.history_close)) }
                }
            )
        }

        JavaPhase.ERROR -> error?.let { text ->
            ImportErrorDialog(message = text, onDismiss = onDismiss)
        }
    }
}
