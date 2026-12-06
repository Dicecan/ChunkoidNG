package com.noches.chunkoidng.core.structure.exporter

import br.com.gamemods.nbtmanipulator.NbtCompound
import br.com.gamemods.nbtmanipulator.NbtInt
import br.com.gamemods.nbtmanipulator.NbtList
import com.noches.chunkoidng.core.leveldb.SafeEnv
import com.noches.chunkoidng.core.structure.model.BedrockStructureInfo
import com.noches.chunkoidng.core.structure.model.SchematicData
import com.noches.chunkoidng.core.structure.parser.McStructureParser
import com.noches.chunkoidng.core.structure.parser.NbtReadHelper
import com.noches.chunkoidng.maid.Maid
import org.iq80.leveldb.CompressionType
import org.iq80.leveldb.Options
import org.iq80.leveldb.impl.DbImpl
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/**
 * 基岩版存档结构提取与导出引擎：
 * - 支持直接扫描 .mcworld / .zip 存档包或已解压的基岩版世界目录
 * - 从 LevelDB 中读取全部 `structuretemplate_*` 结构记录
 * - 支持解析为 SchematicData 进行 3D/2D 可视化预览
 * - 支持单个或批量无损导出为基岩版标准 `.mcstructure` 文件
 */
object BedrockWorldStructureExtractor {

    private const val STRUCTURE_PREFIX = "structuretemplate_"

    data class ExtractedWorldSession(
        val worldDir: File,
        val isTempDir: Boolean,
        val worldName: String,
        val structures: List<BedrockStructureInfo>
    ) {
        fun cleanup() {
            if (isTempDir && worldDir.exists()) {
                worldDir.deleteRecursively()
            }
        }
    }

    /**
     * 扫描基岩版存档（.mcworld / .zip 或目录）中的所有结构模板
     */
    fun scanWorld(worldFileOrDir: File, cacheRoot: File? = null): ExtractedWorldSession {
        require(worldFileOrDir.exists()) { "World path does not exist: ${worldFileOrDir.absolutePath}" }

        val workDir: File
        val isTemp: Boolean
        if (worldFileOrDir.isFile) {
            val parent = cacheRoot ?: File(System.getProperty("java.io.tmpdir") ?: ".")
            workDir = File(parent, "bedrock_struct_scan_${System.nanoTime()}")
            workDir.mkdirs()
            isTemp = true
            unzipSafely(worldFileOrDir, workDir)
        } else {
            workDir = worldFileOrDir
            isTemp = false
        }

        val rootDir = resolveWorldRoot(workDir)
        val dbDir = File(rootDir, "db")
        if (!dbDir.isDirectory) {
            if (isTemp) workDir.deleteRecursively()
            throw IllegalArgumentException("Not a valid Bedrock world: missing 'db' directory")
        }

        val levelNameFile = File(rootDir, "levelname.txt")
        val worldName = if (levelNameFile.isFile) {
            levelNameFile.readText(Charsets.UTF_8).trim().ifEmpty { worldFileOrDir.nameWithoutExtension }
        } else {
            worldFileOrDir.nameWithoutExtension
        }

        val structures = mutableListOf<BedrockStructureInfo>()
        val db = openReadOnlyDb(dbDir)
        try {
            val iterator = db.iterator()
            try {
                iterator.seekToFirst()
                while (iterator.hasNext()) {
                    val entry = iterator.next()
                    val keyBytes = entry.key
                    if (!startsWithPrefix(keyBytes, STRUCTURE_PREFIX)) continue

                    val keyStr = String(keyBytes, StandardCharsets.UTF_8)
                    val valueBytes = entry.value ?: continue
                    val displayName = keyStr.removePrefix(STRUCTURE_PREFIX).ifBlank { keyStr }

                    val info = parseStructureMetadata(keyStr, displayName, valueBytes)
                    if (info != null) {
                        structures.add(info)
                    }
                }
            } finally {
                iterator.close()
            }
        } finally {
            db.close()
        }

        structures.sortBy { it.displayName.lowercase() }
        return ExtractedWorldSession(
            worldDir = workDir,
            isTempDir = isTemp,
            worldName = worldName,
            structures = structures
        )
    }

    /**
     * 读取指定结构的原始 .mcstructure NBT 字节（无损保留所有数据）
     */
    fun readRawStructureBytes(worldDir: File, structureKeyName: String): ByteArray {
        val rootDir = resolveWorldRoot(worldDir)
        val dbDir = File(rootDir, "db")
        require(dbDir.isDirectory) { "Missing LevelDB 'db' directory" }

        val db = openReadOnlyDb(dbDir)
        try {
            return db.get(structureKeyName.toByteArray(StandardCharsets.UTF_8))
                ?: throw IllegalArgumentException("Structure not found in LevelDB: $structureKeyName")
        } finally {
            db.close()
        }
    }

    /**
     * 读取并解析为 SchematicData，供预览或进一步转换使用
     */
    fun loadSchematicData(worldDir: File, structureKeyName: String): SchematicData {
        val raw = readRawStructureBytes(worldDir, structureKeyName)
        val compound = NbtReadHelper.readLittleEndianCompound(raw)
        return McStructureParser().parseFromCompound(compound)
    }

    /**
     * 导出单个结构为 .mcstructure 文件
     */
    fun exportSingle(worldDir: File, structureKeyName: String, destinationFile: File): File {
        val raw = readRawStructureBytes(worldDir, structureKeyName)
        destinationFile.parentFile?.mkdirs()
        destinationFile.writeBytes(raw)
        return destinationFile
    }

    /**
     * 批量导出多个结构为 .zip 压缩包（内含各个 .mcstructure 文件）
     */
    fun exportBatchToZip(
        worldDir: File,
        structures: List<BedrockStructureInfo>,
        destinationZip: File
    ): Int {
        require(structures.isNotEmpty()) { "No structures selected for export" }
        destinationZip.parentFile?.mkdirs()

        val rootDir = resolveWorldRoot(worldDir)
        val dbDir = File(rootDir, "db")
        val db = openReadOnlyDb(dbDir)
        var exportedCount = 0
        try {
            ZipOutputStream(FileOutputStream(destinationZip).buffered()).use { zos ->
                val usedNames = HashSet<String>()
                for (info in structures) {
                    val raw = db.get(info.keyName.toByteArray(StandardCharsets.UTF_8)) ?: continue
                    val safeBase = sanitizeFileName(info.displayName)
                    var fileName = "$safeBase.mcstructure"
                    var suffix = 1
                    while (!usedNames.add(fileName)) {
                        fileName = "${safeBase}_$suffix.mcstructure"
                        suffix++
                    }
                    zos.putNextEntry(ZipEntry(fileName))
                    zos.write(raw)
                    zos.closeEntry()
                    exportedCount++
                }
            }
        } finally {
            db.close()
        }
        return exportedCount
    }

    fun sanitizeFileName(name: String): String {
        val cleaned = name.replace(":", "_")
            .replace(Regex("""[\\/*?"<>|\r\n]"""), "_")
            .trim()
        return cleaned.ifEmpty { "structure" }
    }

    private fun parseStructureMetadata(
        keyStr: String,
        displayName: String,
        valueBytes: ByteArray
    ): BedrockStructureInfo? {
        return try {
            val root = NbtReadHelper.readLittleEndianCompound(valueBytes)
            val sizeList = root["size"] as? NbtList<*> ?: return null
            if (sizeList.size < 3) return null
            val w = (sizeList[0] as? NbtInt)?.value ?: 0
            val h = (sizeList[1] as? NbtInt)?.value ?: 0
            val l = (sizeList[2] as? NbtInt)?.value ?: 0
            if (w <= 0 || h <= 0 || l <= 0) return null

            val structure = root["structure"] as? NbtCompound
            val entities = structure?.get("entities") as? NbtList<*>
            val paletteRoot = structure?.get("palette") as? NbtCompound
            val defaultPalette = (paletteRoot?.get("default") as? NbtCompound)
                ?: paletteRoot?.values?.firstOrNull { it is NbtCompound } as? NbtCompound
            val blockPalette = defaultPalette?.get("block_palette") as? NbtList<*>

            BedrockStructureInfo(
                keyName = keyStr,
                displayName = displayName,
                width = w,
                height = h,
                length = l,
                paletteSize = blockPalette?.size ?: 0,
                rawBytesSize = valueBytes.size,
                entityCount = entities?.size ?: 0
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun openReadOnlyDb(dbDir: File): DbImpl {
        val options = Options().apply {
            createIfMissing(false)
            compressionType(CompressionType.ZLIB_RAW)
        }
        return DbImpl(options, dbDir.absolutePath, SafeEnv())
    }

    private fun resolveWorldRoot(dir: File): File {
        if (File(dir, "db").isDirectory) return dir
        val subDirs = dir.listFiles()?.filter { it.isDirectory } ?: emptyList()
        for (sub in subDirs) {
            if (File(sub, "db").isDirectory) return sub
        }
        return dir
    }

    private fun startsWithPrefix(bytes: ByteArray, prefix: String): Boolean {
        val prefixBytes = prefix.toByteArray(StandardCharsets.UTF_8)
        if (bytes.size < prefixBytes.size) return false
        for (i in prefixBytes.indices) {
            if (bytes[i] != prefixBytes[i]) return false
        }
        return true
    }

    private fun unzipSafely(zipFile: File, destDir: File) {
        ZipFile(zipFile).use { zip ->
            val entries = zip.entries()
            while (entries.hasMoreElements()) {
                val entry = entries.nextElement()
                val entryDest = Maid.defense.pathSanitizer.resolveUnderBase(
                    baseDir = destDir,
                    entryPath = entry.name,
                    module = "BedrockWorldStructureExtractor"
                )
                if (entry.isDirectory) {
                    entryDest.mkdirs()
                } else {
                    entryDest.parentFile?.mkdirs()
                    zip.getInputStream(entry).use { input ->
                        entryDest.outputStream().buffered().use { output ->
                            input.copyTo(output)
                        }
                    }
                }
            }
        }
    }
}
