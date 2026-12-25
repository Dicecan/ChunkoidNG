package com.noches.chunkoidng.core.world

import android.content.Context
import android.graphics.Bitmap
import androidx.annotation.VisibleForTesting
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID
import java.util.concurrent.locks.ReentrantLock
import java.util.zip.ZipInputStream
import kotlin.concurrent.withLock

/** 产生记录的任务类型。只有产出"存档"（.mcworld / 世界目录）的任务才写记录。 */
enum class TaskKind {
    CONVERT,
    PRUNE,
    DECRYPT,
    ENCRYPT,
    /** 投影/结构管理生成的基底世界 (.mcworld)。 */
    STRUCTURE,
    /** MIDI 转红石音乐导出的超平坦世界 (.mcworld)。 */
    MIDI;

    val isCrypt: Boolean get() = this == DECRYPT || this == ENCRYPT

    /** 产出的是基岩版 .mcworld 存档（结构管理 / MIDI 导出的也是基岩版世界）。 */
    val producesBedrockWorld: Boolean get() = this == STRUCTURE || this == MIDI
}

/**
 * 一条转换记录。展示文案由 [kind] + [sourceEdition] + [targetEdition] + [targetVersion] 在 UI 层生成，
 * 不再回退到字符串匹配。
 */
data class ConversionHistoryRecord(
    val id: String,
    /** 任务开始时间（epoch ms）。 */
    val createdAt: Long,
    /** 任务结束时间（epoch ms）。 */
    val finishedAt: Long,
    val worldName: String,
    val kind: TaskKind,
    val sourceEdition: Edition,
    val targetEdition: Edition,
    /** 转换目标版本，如 "1.21.4"；裁剪/加解密沿用源版本，未知时为 null。 */
    val targetVersion: String?,
    val durationMs: Long,
    /** 输出目录体积，写入时计算一次。 */
    val sizeBytes: Long,
    val iconPath: String?,
    val exportedUri: String? = null,
    /** `history_worlds/<id>` 缓存目录；被 LRU 清理后为 null。 */
    val worldDir: String? = null
) {
    /** 缓存目录仍然存在且非空。 */
    val hasCachedWorld: Boolean
        get() = cachedWorldDir != null

    /** 缓存目录（不存在或为空时返回 null）。 */
    val cachedWorldDir: File?
        get() = worldDir?.let { path ->
            File(path).takeIf { it.isDirectory && it.list()?.isNotEmpty() == true }
        }
}

/**
 * 转换记录管理器（进程内单例）。
 *
 * 所有公开方法内部持 [ReentrantLock]，可在任意线程调用；涉及磁盘 IO（[addRecord]、[deleteRecords]、[clearHistory]）
 * 的调用方应放在 `Dispatchers.IO`。[records] 是记录列表的响应式快照，增删改后自动刷新。
 *
 * 初始化：[ChunkoidApp.onCreate] 调用 [init]；旧格式记录在首次读取时迁移并写回。
 *
 * @see WorldHandoff 把记录中的缓存存档投递到功能页
 */
object HistoryManager {
    private const val MAX_RECORDS = 100
    private const val MAX_CACHED_WORLDS = 5

    private val lock = ReentrantLock()
    private val _records = MutableStateFlow<List<ConversionHistoryRecord>>(emptyList())
    private var filesDir: File? = null

    val records: StateFlow<List<ConversionHistoryRecord>> = _records.asStateFlow()

    private val historyFile: File get() = File(requireDir(), "history.json")
    private val iconDir: File get() = File(requireDir(), "history_icons")
    private val historyWorldsDir: File get() = File(requireDir(), "history_worlds")

    fun init(context: Context) {
        init(context.filesDir)
    }

    @VisibleForTesting
    fun init(directory: File) {
        lock.withLock {
            if (filesDir?.absolutePath == directory.absolutePath) return
            filesDir = directory
            iconDir.mkdirs()
            historyWorldsDir.mkdirs()
            _records.value = readRecordsFromDisk()
        }
    }

    private fun requireDir(): File =
        filesDir ?: throw IllegalStateException("HistoryManager.init() has not been called")

    /** 兼容旧调用方的同步读取。 */
    fun getRecords(): List<ConversionHistoryRecord> = _records.value

    /** 按 id 查记录。 */
    fun findRecord(id: String): ConversionHistoryRecord? = _records.value.firstOrNull { it.id == id }

    /** 记录的缓存目录；记录不存在或缓存已被清理时返回 null。 */
    fun cachedWorldDir(id: String): File? = findRecord(id)?.cachedWorldDir

    /**
     * 新增一条记录，并把输出目录纳入缓存。
     *
     * @param outputWorldDir 任务的输出目录；非空时优先 `renameTo` 到 `history_worlds/<id>`（同分区 O(1)），
     *   失败回退到递归复制。rename 成功后原目录不再存在，调用方应改用 [getRecords] 中该记录的 [ConversionHistoryRecord.cachedWorldDir]。
     * @param sizeBytes 输出体积；≤0 时在复制前按目录重新计算。
     * @return 新记录 id
     */
    fun addRecord(
        worldName: String,
        kind: TaskKind,
        sourceEdition: Edition,
        targetEdition: Edition,
        targetVersion: String?,
        durationMs: Long,
        sizeBytes: Long,
        icon: Bitmap?,
        outputWorldDir: File? = null,
        createdAt: Long = System.currentTimeMillis()
    ): String = lock.withLock {
        val id = UUID.randomUUID().toString()
        val finishedAt = System.currentTimeMillis()

        val iconPath = icon?.let { bmp ->
            val iconFile = File(iconDir, "$id.png")
            try {
                FileOutputStream(iconFile).use { out -> bmp.compress(Bitmap.CompressFormat.PNG, 100, out) }
                iconFile.absolutePath
            } catch (_: Exception) {
                iconFile.delete()
                null
            }
        }

        var cachedWorldDir: String? = null
        var resolvedSize = sizeBytes
        if (outputWorldDir != null && outputWorldDir.exists()) {
            val target = File(historyWorldsDir, id)
            if (resolvedSize <= 0) resolvedSize = WorldMetadataReader.calculateDirectorySize(outputWorldDir)
            if (moveIntoCache(outputWorldDir, target)) {
                cachedWorldDir = target.absolutePath
            }
        }

        val record = ConversionHistoryRecord(
            id = id,
            createdAt = createdAt,
            finishedAt = finishedAt,
            worldName = worldName,
            kind = kind,
            sourceEdition = sourceEdition,
            targetEdition = targetEdition,
            targetVersion = targetVersion,
            durationMs = durationMs,
            sizeBytes = resolvedSize,
            iconPath = iconPath,
            worldDir = cachedWorldDir
        )

        val updated = ArrayList<ConversionHistoryRecord>(_records.value.size + 1)
        updated.add(record)
        updated.addAll(_records.value)
        commit(pruneOldCachedWorlds(updated.take(MAX_RECORDS)))
        return id
    }

    /**
     * 把刚生成的 `.mcworld` 存档解包进历史缓存并新增一条记录（投影/结构管理、MIDI 导出的存档产物）。
     * 源文件不会被移动或修改；解包失败时不写记录并返回 null。
     */
    fun addArchiveRecord(
        worldName: String,
        kind: TaskKind,
        durationMs: Long,
        archiveFile: File,
        targetVersion: String? = null,
        icon: Bitmap? = null,
        createdAt: Long = System.currentTimeMillis()
    ): String? = lock.withLock {
        if (!archiveFile.isFile || archiveFile.length() == 0L) return@withLock null
        val tempDir = File(requireDir(), "history_import_${UUID.randomUUID()}")
        try {
            extractZipToDirectory(archiveFile, tempDir)
            addRecord(
                worldName = worldName,
                kind = kind,
                sourceEdition = Edition.BEDROCK,
                targetEdition = Edition.BEDROCK,
                targetVersion = targetVersion,
                durationMs = durationMs,
                sizeBytes = 0L,
                icon = icon,
                outputWorldDir = tempDir,
                createdAt = createdAt
            )
        } catch (_: Exception) {
            tempDir.deleteRecursively()
            null
        }
    }

    /** 安全解压到目录（拒绝越界路径）。 */
    private fun extractZipToDirectory(archive: File, destDir: File) {
        if (destDir.exists()) destDir.deleteRecursively()
        destDir.mkdirs()
        val base = destDir.canonicalFile
        ZipInputStream(archive.inputStream().buffered()).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                val target = File(base, entry.name.replace('\\', '/'))
                val canonical = target.canonicalFile
                if (canonical.path != base.path && !canonical.path.startsWith(base.path + File.separator)) {
                    throw SecurityException("Archive entry escapes destination: ${entry.name}")
                }
                if (entry.isDirectory) {
                    canonical.mkdirs()
                } else {
                    canonical.parentFile?.mkdirs()
                    canonical.outputStream().use { out -> zis.copyTo(out) }
                }
                zis.closeEntry()
            }
        }
    }

    private fun moveIntoCache(source: File, target: File): Boolean {
        try {
            if (target.exists()) target.deleteRecursively()
            if (source.renameTo(target)) return true
            if (source.copyRecursively(target, overwrite = true)) return true
        } catch (_: Exception) {
        }
        target.deleteRecursively()
        return false
    }

    private fun pruneOldCachedWorlds(records: List<ConversionHistoryRecord>): List<ConversionHistoryRecord> {
        val basePrefix = historyWorldsDir.canonicalPath + File.separator
        var kept = 0
        return records.map { rec ->
            val dir = rec.cachedWorldDir ?: return@map rec.copy(worldDir = null)
            if (kept < MAX_CACHED_WORLDS) {
                kept++
                rec
            } else {
                if (dir.canonicalPath.startsWith(basePrefix)) {
                    dir.deleteRecursively()
                }
                rec.copy(worldDir = null)
            }
        }
    }

    fun updateExportLocation(id: String, uri: String) = lock.withLock {
        val index = _records.value.indexOfFirst { it.id == id }
        if (index != -1) {
            commit(_records.value.toMutableList().also { it[index] = it[index].copy(exportedUri = uri) })
        }
    }

    fun deleteRecord(id: String) = deleteRecords(setOf(id))

    fun deleteRecords(ids: Set<String>) = lock.withLock {
        if (ids.isEmpty()) return@withLock
        val targets = _records.value.filter { it.id in ids }
        if (targets.isEmpty()) return@withLock
        commit(_records.value.filterNot { it.id in ids })
        targets.forEach { purgeRecordFiles(it) }
    }

    fun clearHistory() = lock.withLock {
        if (historyFile.exists()) historyFile.delete()
        iconDir.listFiles()?.forEach { it.delete() }
        historyWorldsDir.listFiles()?.forEach { it.deleteRecursively() }
        _records.value = emptyList()
    }

    private fun purgeRecordFiles(record: ConversionHistoryRecord) {
        record.iconPath?.let { File(it).delete() }
        val dir = record.worldDir?.let(::File) ?: return
        if (dir.canonicalPath.startsWith(historyWorldsDir.canonicalPath + File.separator)) {
            dir.deleteRecursively()
        }
    }

    // ---------- 持久化 ----------

    private fun commit(records: List<ConversionHistoryRecord>) {
        saveRecords(records)
        _records.value = records
    }

    private fun readRecordsFromDisk(): List<ConversionHistoryRecord> {
        val file = historyFile
        if (!file.exists()) return emptyList()
        val text = try {
            file.readText()
        } catch (_: Exception) {
            return emptyList()
        }
        val parsed = try {
            parseRecords(text)
        } catch (e: Exception) {
            // 损坏文件改名备份，避免下次继续解析失败
            val backup = File(requireDir(), "history.json.corrupt-${System.currentTimeMillis()}")
            file.renameTo(backup)
            return emptyList()
        }
        if (parsed.migrated) {
            try {
                saveRecords(parsed.records)
            } catch (_: Exception) {
            }
        }
        return parsed.records
    }

    private class ParsedRecords(val records: List<ConversionHistoryRecord>, val migrated: Boolean)

    private fun parseRecords(jsonText: String): ParsedRecords {
        val array = JSONArray(jsonText)
        val list = ArrayList<ConversionHistoryRecord>(array.length())
        var migrated = false
        for (i in 0 until array.length()) {
            val obj = array.getJSONObject(i)
            if (obj.has("kind") && obj.has("sourceEdition")) {
                list.add(recordFromJson(obj))
            } else {
                list.add(migrateLegacyRecord(obj))
                migrated = true
            }
        }
        return ParsedRecords(list, migrated)
    }

    private fun recordFromJson(obj: JSONObject): ConversionHistoryRecord {
        val createdAt = obj.optLong("createdAt", obj.optLong("timestamp", 0L))
        return ConversionHistoryRecord(
            id = obj.getString("id"),
            createdAt = createdAt,
            finishedAt = obj.optLong("finishedAt", createdAt + obj.optLong("durationMs", 0L)),
            worldName = obj.getString("worldName"),
            kind = parseKind(obj.optString("kind")),
            sourceEdition = parseEdition(obj.optString("sourceEdition")),
            targetEdition = parseEdition(obj.optString("targetEdition")),
            targetVersion = obj.nullableString("targetVersion"),
            durationMs = obj.optLong("durationMs", 0L),
            sizeBytes = obj.optLong("sizeBytes", 0L),
            iconPath = obj.nullableString("iconPath"),
            exportedUri = obj.nullableString("exportedUri"),
            worldDir = obj.nullableString("worldDir")
        )
    }

    /**
     * 旧格式（`sourcePlatform`/`targetPlatform` 为本地化字符串）→ 新格式。
     * 沿用旧历史页的 contains 规则推断 kind 与 edition；无法判定的置 UNKNOWN，版本信息旧格式没有，一律 null。
     */
    private fun migrateLegacyRecord(obj: JSONObject): ConversionHistoryRecord {
        val source = obj.optString("sourcePlatform")
        val target = obj.optString("targetPlatform")
        val timestamp = obj.optLong("timestamp", 0L)
        val durationMs = obj.optLong("durationMs", 0L)

        val sourceNetease = source.contains("netease", ignoreCase = true) || source.contains("网易") || source.contains("網易")
        val targetDecrypted = target.contains("decrypt", ignoreCase = true) || target.contains("解密") || target.contains("復号")
        val targetEncrypted = target.contains("encrypt", ignoreCase = true) || target.contains("加密") || target.contains("暗号化")
        val targetPruned = target.contains("pruned", ignoreCase = true) || target.contains("瘦身") || target.contains("軽量化")
        val sourceJava = source.contains("java", ignoreCase = true) || source.contains("je", ignoreCase = true)
        val targetJava = target.contains("java", ignoreCase = true) || target.contains("je", ignoreCase = true)

        val kind: TaskKind
        val sourceEdition: Edition
        val targetEdition: Edition
        when {
            sourceNetease || targetDecrypted -> {
                kind = TaskKind.DECRYPT
                sourceEdition = Edition.NETEASE
                targetEdition = Edition.BEDROCK
            }
            targetEncrypted -> {
                kind = TaskKind.ENCRYPT
                sourceEdition = Edition.BEDROCK
                targetEdition = Edition.NETEASE
            }
            targetPruned -> {
                kind = TaskKind.PRUNE
                sourceEdition = if (sourceJava) Edition.JAVA else Edition.BEDROCK
                targetEdition = sourceEdition
            }
            else -> {
                kind = TaskKind.CONVERT
                sourceEdition = if (sourceJava) Edition.JAVA else Edition.BEDROCK
                targetEdition = if (targetJava) Edition.JAVA else Edition.BEDROCK
            }
        }

        val worldDir = obj.nullableString("worldDir")
        return ConversionHistoryRecord(
            id = obj.getString("id"),
            createdAt = timestamp,
            finishedAt = timestamp + durationMs,
            worldName = obj.getString("worldName"),
            kind = kind,
            sourceEdition = sourceEdition,
            targetEdition = targetEdition,
            targetVersion = null,
            durationMs = durationMs,
            sizeBytes = worldDir?.let { WorldMetadataReader.calculateDirectorySize(File(it)) } ?: 0L,
            iconPath = obj.nullableString("iconPath"),
            exportedUri = obj.nullableString("exportedUri"),
            worldDir = worldDir
        )
    }

    private fun parseKind(value: String): TaskKind =
        TaskKind.entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: TaskKind.CONVERT

    private fun parseEdition(value: String): Edition =
        Edition.entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: Edition.UNKNOWN

    private fun JSONObject.nullableString(key: String): String? =
        if (!has(key) || isNull(key)) null else optString(key).takeIf { it.isNotEmpty() }

    private fun saveRecords(records: List<ConversionHistoryRecord>) {
        val array = JSONArray()
        records.forEach { record ->
            array.put(
                JSONObject().apply {
                    put("id", record.id)
                    put("createdAt", record.createdAt)
                    put("finishedAt", record.finishedAt)
                    put("worldName", record.worldName)
                    put("kind", record.kind.name)
                    put("sourceEdition", record.sourceEdition.name)
                    put("targetEdition", record.targetEdition.name)
                    put("targetVersion", record.targetVersion ?: JSONObject.NULL)
                    put("durationMs", record.durationMs)
                    put("sizeBytes", record.sizeBytes)
                    put("iconPath", record.iconPath ?: JSONObject.NULL)
                    put("exportedUri", record.exportedUri ?: JSONObject.NULL)
                    put("worldDir", record.worldDir ?: JSONObject.NULL)
                }
            )
        }
        val tempFile = File(requireDir(), "history.json.tmp")
        tempFile.bufferedWriter().use { writer -> writer.write(array.toString()) }
        try {
            Files.move(
                tempFile.toPath(),
                historyFile.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE
            )
        } catch (_: Exception) {
            if (!tempFile.renameTo(historyFile)) {
                tempFile.delete()
                throw IllegalStateException("Failed to save conversion history")
            }
        }
    }
}
