package com.noches.chunkoidng.core.world

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.nio.file.Files
import java.nio.file.StandardCopyOption

data class ConversionHistoryRecord(
    val id: String,
    val timestamp: Long,
    val worldName: String,
    val sourcePlatform: String,
    val targetPlatform: String,
    val durationMs: Long,
    val iconPath: String?,
    val exportedUri: String? = null,
    val worldDir: String? = null
)

class HistoryManager(private val context: Context) {
    private val maxRecords = 100
    private val maxCachedWorlds = 5
    private val historyFile = File(context.filesDir, "history.json")
    private val iconDir = File(context.filesDir, "history_icons").apply { mkdirs() }
    private val historyWorldsDir = File(context.filesDir, "history_worlds").apply { mkdirs() }

    @Synchronized
    fun addRecord(
        worldName: String,
        sourcePlatform: String,
        targetPlatform: String,
        durationMs: Long,
        icon: Bitmap?,
        sourceWorldDir: File? = null
    ): String {
        val id = UUID.randomUUID().toString()
        var iconPath: String? = null
        if (icon != null) {
            val iconFile = File(iconDir, "$id.png")
            FileOutputStream(iconFile).use { out ->
                icon.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            iconPath = iconFile.absolutePath
        }

        var cachedWorldDir: String? = null
        if (sourceWorldDir != null && sourceWorldDir.exists()) {
            val target = File(historyWorldsDir, id)
            try {
                if (target.exists()) target.deleteRecursively()
                if (sourceWorldDir.copyRecursively(target, overwrite = true)) {
                    cachedWorldDir = target.absolutePath
                }
            } catch (_: Exception) {
                target.deleteRecursively()
            }
        }

        val record = ConversionHistoryRecord(
            id = id,
            timestamp = System.currentTimeMillis(),
            worldName = worldName,
            sourcePlatform = sourcePlatform,
            targetPlatform = targetPlatform,
            durationMs = durationMs,
            iconPath = iconPath,
            worldDir = cachedWorldDir
        )

        val records = getRecords().toMutableList()
        records.add(0, record)
        val trimmed = pruneOldCachedWorlds(records.take(maxRecords))
        saveRecords(trimmed)
        return id
    }

    private fun pruneOldCachedWorlds(records: List<ConversionHistoryRecord>): List<ConversionHistoryRecord> {
        val basePrefix = historyWorldsDir.canonicalPath + File.separator
        var kept = 0
        return records.map { rec ->
            val path = rec.worldDir ?: return@map rec
            val dir = File(path)
            val exists = dir.isDirectory && !dir.listFiles().isNullOrEmpty()
            if (!exists) {
                rec.copy(worldDir = null)
            } else if (kept < maxCachedWorlds) {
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

    @Synchronized
    fun updateExportLocation(id: String, uri: String) {
        val records = getRecords().toMutableList()
        val index = records.indexOfFirst { it.id == id }
        if (index != -1) {
            records[index] = records[index].copy(exportedUri = uri)
            saveRecords(records.take(maxRecords))
        }
    }

    fun getRecords(): List<ConversionHistoryRecord> {
        if (!historyFile.exists()) return emptyList()
        val list = mutableListOf<ConversionHistoryRecord>()
        try {
            val jsonText = historyFile.readText()
            val array = JSONArray(jsonText)
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                list.add(
                    ConversionHistoryRecord(
                        id = obj.getString("id"),
                        timestamp = obj.getLong("timestamp"),
                        worldName = obj.getString("worldName"),
                        sourcePlatform = obj.getString("sourcePlatform"),
                        targetPlatform = obj.getString("targetPlatform"),
                        durationMs = obj.getLong("durationMs"),
                        iconPath = if (!obj.isNull("iconPath")) obj.optString("iconPath") else null,
                        exportedUri = if (!obj.isNull("exportedUri")) obj.optString("exportedUri") else null,
                        worldDir = if (!obj.isNull("worldDir")) obj.optString("worldDir") else null
                    )
                )
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return list
    }

    private fun saveRecords(records: List<ConversionHistoryRecord>) {
        val array = JSONArray()
        records.forEach { record ->
            val obj = JSONObject().apply {
                put("id", record.id)
                put("timestamp", record.timestamp)
                put("worldName", record.worldName)
                put("sourcePlatform", record.sourcePlatform)
                put("targetPlatform", record.targetPlatform)
                put("durationMs", record.durationMs)
                if (record.iconPath != null) {
                    put("iconPath", record.iconPath)
                }
                if (record.exportedUri != null) {
                    put("exportedUri", record.exportedUri)
                }
                if (record.worldDir != null) {
                    put("worldDir", record.worldDir)
                }
            }
            array.put(obj)
        }
        val tempFile = File(context.filesDir, "history.json.tmp")
        tempFile.bufferedWriter().use { writer ->
            writer.write(array.toString())
        }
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

    @Synchronized
    fun deleteRecord(id: String) {
        val records = getRecords().toMutableList()
        val record = records.firstOrNull { it.id == id }
        records.removeAll { it.id == id }
        saveRecords(records)
        record?.iconPath?.let { File(it).delete() }
        record?.worldDir?.let { dir ->
            val file = File(dir)
            if (file.canonicalPath.startsWith(historyWorldsDir.canonicalPath + File.separator)) {
                file.deleteRecursively()
            }
        }
    }

    @Synchronized
    fun deleteRecords(ids: Set<String>) {
        val records = getRecords()
        val targets = records.filter { it.id in ids }
        saveRecords(records.filterNot { it.id in ids })
        targets.forEach { record ->
            record.iconPath?.let { File(it).delete() }
            record.worldDir?.let { dir ->
                val file = File(dir)
                if (file.canonicalPath.startsWith(historyWorldsDir.canonicalPath + File.separator)) {
                    file.deleteRecursively()
                }
            }
        }
    }

    @Synchronized
    fun clearHistory() {
        if (historyFile.exists()) historyFile.delete()
        if (iconDir.exists()) {
            iconDir.listFiles()?.forEach { it.delete() }
        }
        if (historyWorldsDir.exists()) {
            historyWorldsDir.listFiles()?.forEach { it.deleteRecursively() }
        }
    }
}

