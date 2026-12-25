package com.noches.chunkoidng.core.world

import android.content.ContentResolver
import android.content.Context
import com.noches.chunkoidng.R
import android.net.Uri
import android.provider.OpenableColumns
import androidx.documentfile.provider.DocumentFile
import com.noches.chunkoidng.core.io.SafeFileIO
import com.noches.chunkoidng.core.settings.LocaleHelper
import com.noches.chunkoidng.maid.Maid
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.FileOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.coroutines.coroutineContext

class ArchiveManager(private val context: Context) {
    private val contentResolver: ContentResolver get() = context.contentResolver
    private val prefs by lazy { com.noches.chunkoidng.core.settings.AppPreferences(context) }
    private val l10n get() = LocaleHelper.localizedContext(context)

    val workspaceDir: File get() = File(context.filesDir, "workspace").apply { mkdirs() }
    val inputDir: File get() = File(workspaceDir, "input")
    val outputDir: File get() = File(workspaceDir, "output")

    fun cleanWorkspace() {
        if (inputDir.exists()) inputDir.deleteRecursively()
        if (outputDir.exists()) outputDir.deleteRecursively()
    }

    fun getUriDisplayName(uri: Uri): String {
        try {
            if (uri.scheme == "content") {
                contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (nameIndex != -1) {
                            val name = cursor.getString(nameIndex)
                            if (!name.isNullOrBlank()) return name
                        }
                    }
                }
            }
        } catch (_: Exception) {}
        return uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { "Minecraft_World" } ?: "Minecraft_World"
    }

    fun isArchiveUri(uri: Uri): Boolean {
        val name = getUriDisplayName(uri).lowercase()
        return name.endsWith(".zip") || name.endsWith(".mcworld") ||
                uri.path?.lowercase()?.endsWith(".zip") == true ||
                uri.path?.lowercase()?.endsWith(".mcworld") == true
    }

    suspend fun extractArchive(
        archiveUri: Uri,
        onProgress: (progress: Int, status: String) -> Unit
    ): Result<WorldInfo> = extractArchiveToDir(archiveUri, inputDir, onProgress)

    suspend fun extractArchiveToDir(
        archiveUri: Uri,
        destDir: File,
        onProgress: (progress: Int, status: String) -> Unit = { _, _ -> }
    ): Result<WorldInfo> = withContext(Dispatchers.IO) {
        try {
            if (destDir.exists()) destDir.deleteRecursively()
            destDir.mkdirs()

            onProgress(5, l10n.getString(R.string.archive_staging_extracting))

            val inputStream = contentResolver.openInputStream(archiveUri)
                ?: return@withContext Result.failure(Exception(l10n.getString(R.string.archive_error_open_input)))

            val limits = prefs.getEffectiveLimits()
            var lastReported = 0

            inputStream.use { rawIn ->
                Maid.defense.archiveShield.extractZipSecurely(
                    inputStream = rawIn,
                    destDir = destDir,
                    limits = limits,
                    module = "ArchiveManager",
                    shouldContinue = { coroutineContext.isActive },
                    onProgress = { count, _ ->
                        if (count % 15 == 0) {
                            val pct = (5 + (count / 5)).coerceIn(5, 75)
                            if (pct != lastReported) {
                                lastReported = pct
                                onProgress(pct, l10n.getString(R.string.archive_staging_extracting_progress, count))
                            }
                        }
                    }
                )
            }

            onProgress(80, l10n.getString(R.string.archive_staging_searching_structure))
            val actualWorldDir = findShallowestWorldRoot(destDir)
                ?: return@withContext Result.failure(Exception(l10n.getString(R.string.archive_error_no_level_dat)))

            if (actualWorldDir.canonicalPath != destDir.canonicalPath) {
                onProgress(85, l10n.getString(R.string.archive_staging_organizing))
                moveDirectoryContents(actualWorldDir, destDir)
            }

            onProgress(95, l10n.getString(R.string.archive_staging_parsing_metadata))
            val rawName = getUriDisplayName(archiveUri).removeSuffix(".mcworld").removeSuffix(".zip")
            val worldInfo = WorldMetadataReader.inspectWorld(destDir, fallbackName = rawName).copy(
                sourceUri = archiveUri,
                isArchive = true
            )

            onProgress(100, l10n.getString(R.string.archive_staging_ready))
            Result.success(worldInfo)
        } catch (e: Exception) {
            if (destDir.exists()) destDir.deleteRecursively()
            Result.failure(e)
        }
    }

    suspend fun stageTreeUri(
        treeUri: Uri,
        onProgress: (progress: Int, status: String) -> Unit
    ): Result<WorldInfo> = stageTreeUriToDir(treeUri, inputDir, onProgress)

    suspend fun stageTreeUriToDir(
        treeUri: Uri,
        destDir: File,
        onProgress: (progress: Int, status: String) -> Unit = { _, _ -> }
    ): Result<WorldInfo> = withContext(Dispatchers.IO) {
        try {
            if (destDir.exists()) destDir.deleteRecursively()
            destDir.mkdirs()

            onProgress(5, l10n.getString(R.string.archive_staging_reading_dir))
            val treeDoc = DocumentFile.fromTreeUri(context, treeUri)
                ?: return@withContext Result.failure(Exception(l10n.getString(R.string.archive_error_access_dir)))

            if (!treeDoc.isDirectory) {
                return@withContext Result.failure(Exception(l10n.getString(R.string.archive_error_not_a_dir)))
            }

            var copiedCount = 0
            val copyResult = copyDocumentDirectory(treeDoc, destDir) { count ->
                copiedCount = count
                val pct = (10 + count / 2).coerceIn(10, 85)
                onProgress(pct, l10n.getString(R.string.archive_staging_copying, copiedCount))
            }
            if (copyResult.failedFiles.isNotEmpty()) {
                return@withContext Result.failure(Exception(l10n.getString(R.string.archive_error_export_files, copyResult.failedFiles.take(3).joinToString())))
            }

            onProgress(90, l10n.getString(R.string.archive_staging_verifying))
            val actualWorldDir = findShallowestWorldRoot(destDir)
                ?: return@withContext Result.failure(Exception(l10n.getString(R.string.archive_error_no_level_dat_dir)))

            if (actualWorldDir.canonicalPath != destDir.canonicalPath) {
                onProgress(93, l10n.getString(R.string.archive_staging_organizing))
                moveDirectoryContents(actualWorldDir, destDir)
            }

            onProgress(97, l10n.getString(R.string.archive_staging_parsing_metadata))
            val folderName = treeDoc.name ?: "Minecraft_World"
            val worldInfo = WorldMetadataReader.inspectWorld(destDir, fallbackName = folderName).copy(
                sourceUri = treeUri,
                isArchive = false
            )

            onProgress(100, l10n.getString(R.string.archive_staging_ready))
            Result.success(worldInfo)
        } catch (e: Exception) {
            if (destDir.exists()) destDir.deleteRecursively()
            Result.failure(e)
        }
    }

    /**
     * 把本地目录中的存档落地到 [destDir]（历史记录缓存、deep link 路径、应用内交接）。
     * 源目录已经是 [destDir] 时只做展平与解析，不复制。
     */
    suspend fun stageDirectoryToDir(
        sourceDir: File,
        destDir: File,
        fallbackName: String = sourceDir.name,
        onProgress: (progress: Int, status: String) -> Unit = { _, _ -> }
    ): Result<WorldInfo> = withContext(Dispatchers.IO) {
        try {
            if (!sourceDir.isDirectory || sourceDir.listFiles().isNullOrEmpty()) {
                return@withContext Result.failure(
                    Exception(l10n.getString(R.string.archive_error_no_level_dat_dir))
                )
            }

            if (sourceDir.canonicalPath != destDir.canonicalPath) {
                onProgress(10, l10n.getString(R.string.archive_staging_reading_dir))
                if (destDir.exists()) destDir.deleteRecursively()
                destDir.mkdirs()
                val total = sourceDir.walkTopDown().count { it.isFile }.coerceAtLeast(1)
                var copied = 0
                sourceDir.walkTopDown().forEach { entry ->
                    val target = File(destDir, entry.relativeTo(sourceDir).path)
                    if (entry.isDirectory) {
                        target.mkdirs()
                    } else {
                        target.parentFile?.mkdirs()
                        entry.copyTo(target, overwrite = true)
                        copied++
                        if (copied % 25 == 0) {
                            onProgress((10 + copied * 70 / total).coerceIn(10, 80), l10n.getString(R.string.archive_staging_copying, copied))
                        }
                    }
                }
            }

            onProgress(90, l10n.getString(R.string.archive_staging_verifying))
            val actualWorldDir = findShallowestWorldRoot(destDir)
                ?: return@withContext Result.failure(Exception(l10n.getString(R.string.archive_error_no_level_dat_dir)))

            if (actualWorldDir.canonicalPath != destDir.canonicalPath) {
                onProgress(93, l10n.getString(R.string.archive_staging_organizing))
                moveDirectoryContents(actualWorldDir, destDir)
            }

            onProgress(97, l10n.getString(R.string.archive_staging_parsing_metadata))
            val worldInfo = WorldMetadataReader.inspectWorld(destDir, fallbackName = fallbackName)

            onProgress(100, l10n.getString(R.string.archive_staging_ready))
            Result.success(worldInfo)
        } catch (e: Exception) {
            if (destDir.exists() && destDir.canonicalPath != sourceDir.canonicalPath) destDir.deleteRecursively()
            Result.failure(e)
        }
    }

    suspend fun zipDirectoryToFile(sourceDir: File, zipFile: File) = withContext(Dispatchers.IO) {
        SafeFileIO.writeAtomically(zipFile) { out ->
            ZipOutputStream(out).use { zos ->
                zipDirectory(sourceDir, sourceDir, zos)
            }
        }
    }

    private data class CopyStats(val copiedFiles: Int, val failedFiles: List<String>)

    private suspend fun copyDocumentDirectory(
        source: DocumentFile,
        destDir: File,
        fileCounter: (Int) -> Unit
    ): CopyStats {
        var totalCopied = 0
        val failures = mutableListOf<String>()
        suspend fun recursiveCopy(currSource: DocumentFile, currDest: File) {
            currDest.mkdirs()
            for (child in currSource.listFiles()) {
                if (!coroutineContext.isActive) throw java.util.concurrent.CancellationException(l10n.getString(R.string.archive_error_cancelled))
                val rawName = child.name ?: "unnamed"
                val safeChildName = Maid.defense.pathSanitizer.sanitizeFileName(rawName)
                val destChild = Maid.defense.pathSanitizer.resolveUnderBase(currDest, safeChildName, "ArchiveManager")
                if (child.isDirectory) {
                    recursiveCopy(child, destChild)
                } else if (child.isFile) {
                    try {
                        val input = contentResolver.openInputStream(child.uri)
                            ?: throw java.io.IOException(l10n.getString(R.string.archive_error_open_stream))
                        input.use { inStream ->
                            FileOutputStream(destChild).buffered(64 * 1024).use { outStream ->
                                inStream.copyTo(outStream, 64 * 1024)
                            }
                        }
                        totalCopied++
                        if (totalCopied % 10 == 0) fileCounter(totalCopied)
                    } catch (e: Exception) {
                        destChild.delete()
                        failures += child.uri.toString()
                    }
                }
            }
        }
        recursiveCopy(source, destDir)
        fileCounter(totalCopied)
        return CopyStats(totalCopied, failures)
    }

    private fun moveDirectoryContents(sourceDir: File, destDir: File) {
        moveDirectoryContentsSafely(sourceDir, destDir)
    }

    companion object {
        private val IGNORED_WRAPPER_DIRS = setOf("__MACOSX", ".git", ".Spotlight-V100", ".Trashes")

        /**
         * Breadth-first search for the shallowest `level.dat` directory so nested backup/datapack
         * copies never shadow the true world root. Prefers directories containing `db` or `region`.
         */
        fun findShallowestWorldRoot(dir: File): File? {
            if (!dir.isDirectory) return null
            val queue = ArrayDeque<File>()
            queue.add(dir)

            while (queue.isNotEmpty()) {
                val levelSize = queue.size
                val candidates = mutableListOf<File>()
                repeat(levelSize) {
                    val current = queue.removeFirst()
                    val children = current.listFiles() ?: return@repeat
                    var hasLevelDat = false
                    for (child in children) {
                        if (child.isFile && child.name.equals("level.dat", ignoreCase = true)) {
                            hasLevelDat = true
                        } else if (child.isDirectory &&
                            !java.nio.file.Files.isSymbolicLink(child.toPath()) &&
                            child.name !in IGNORED_WRAPPER_DIRS &&
                            !child.name.startsWith(".stage_flatten_")
                        ) {
                            queue.add(child)
                        }
                    }
                    if (hasLevelDat) {
                        candidates.add(current)
                    }
                }
                if (candidates.isNotEmpty()) {
                    return candidates.firstOrNull { cand ->
                        File(cand, "db").isDirectory || File(cand, "region").isDirectory
                    } ?: candidates.first()
                }
            }
            return null
        }

        fun flattenWorldDirectory(dir: File): Boolean {
            val worldRoot = findShallowestWorldRoot(dir) ?: return false
            if (worldRoot.canonicalPath != dir.canonicalPath) {
                moveDirectoryContentsSafely(worldRoot, dir)
                return true
            }
            return false
        }

        internal fun moveDirectoryContentsSafely(sourceDir: File, destDir: File) {
            val canonicalSource = sourceDir.canonicalFile
            val canonicalDest = destDir.canonicalFile
            if (canonicalSource == canonicalDest) return

            val stagingParent = canonicalDest.parentFile ?: canonicalDest
            val stagingDir = File(stagingParent, ".stage_flatten_${java.util.UUID.randomUUID()}")
            try {
                if (!stagingDir.mkdirs()) {
                    throw java.io.IOException("Failed to create staging directory ${stagingDir.absolutePath}")
                }
                val sourceFiles = canonicalSource.listFiles() ?: return
                for (file in sourceFiles) {
                    val stagedTarget = File(stagingDir, file.name)
                    moveOrCopy(file, stagedTarget)
                }

                // Clear any remaining wrapper folders / macOS metadata inside canonicalDest
                // so Chunker and export packers see only the flattened world root.
                val leftoverEntries = canonicalDest.listFiles() ?: emptyArray()
                for (leftover in leftoverEntries) {
                    if (leftover.canonicalFile != stagingDir.canonicalFile) {
                        leftover.deleteRecursively()
                    }
                }

                val stagedFiles = stagingDir.listFiles() ?: emptyArray()
                for (file in stagedFiles) {
                    val target = File(canonicalDest, file.name)
                    if (target.exists() && !target.deleteRecursively()) {
                        throw java.io.IOException("Failed to clear existing target ${target.absolutePath}")
                    }
                    moveOrCopy(file, target)
                }
            } finally {
                if (stagingDir.exists()) {
                    stagingDir.deleteRecursively()
                }
            }
        }

        private fun moveOrCopy(source: File, target: File) {
            if (source.renameTo(target)) return
            if (source.isDirectory) {
                if (!source.copyRecursively(target, overwrite = true)) {
                    throw java.io.IOException("Failed to copy directory ${source.absolutePath} to ${target.absolutePath}")
                }
                source.deleteRecursively()
            } else {
                source.copyTo(target, overwrite = true)
                source.delete()
            }
        }
    }

    suspend fun exportToUri(
        targetTreeUri: Uri,
        worldName: String,
        packAsArchive: Boolean = false,
        isBedrock: Boolean = false
    ): Result<Uri> = exportToUri(targetTreeUri, worldName, outputDir, packAsArchive, isBedrock)

    suspend fun exportToUri(
        targetTreeUri: Uri,
        worldName: String,
        sourceDir: File,
        packAsArchive: Boolean,
        isBedrock: Boolean
    ): Result<Uri> = withContext(Dispatchers.IO) {
        try {
            if (!sourceDir.exists() || sourceDir.listFiles()?.isEmpty() == true) {
                return@withContext Result.failure(Exception(l10n.getString(R.string.archive_error_output_empty)))
            }
            val effectiveSourceDir = if (File(sourceDir, "level.dat").isFile) {
                sourceDir
            } else {
                findShallowestWorldRoot(sourceDir) ?: sourceDir
            }

            val treeDoc = DocumentFile.fromTreeUri(context, targetTreeUri)
                ?: return@withContext Result.failure(Exception(l10n.getString(R.string.archive_error_access_dir)))

            val safeName = worldName.replace(Regex("[^\\p{L}\\p{N}_\\- ]"), "_").trim().ifBlank { "ConvertedWorld" }

            if (packAsArchive) {
                val extension = if (isBedrock) ".mcworld" else ".zip"
                val mimeType = if (isBedrock) "application/octet-stream" else "application/zip"
                val docFile = treeDoc.createFile(mimeType, "$safeName$extension")
                    ?: return@withContext Result.failure(Exception(l10n.getString(R.string.archive_error_create_archive)))

                try {
                    val streamSuccess = SafeFileIO.openTruncatingOutputStream(context.contentResolver, docFile.uri)?.use { out ->
                        ZipOutputStream(BufferedOutputStream(out, 64 * 1024)).use { zos ->
                            zipDirectory(effectiveSourceDir, effectiveSourceDir, zos)
                        }
                        true
                    } ?: false

                    if (!streamSuccess) {
                        docFile.delete()
                        return@withContext Result.failure(Exception(l10n.getString(R.string.archive_error_open_stream)))
                    }
                    Result.success(docFile.uri)
                } catch (e: Exception) {
                    docFile.delete()
                    throw e
                }
            } else {
                val destDirDoc = treeDoc.createDirectory(safeName)
                    ?: return@withContext Result.failure(Exception(l10n.getString(R.string.archive_error_create_folder)))

                val failures = copyDirToDocumentFile(effectiveSourceDir, destDirDoc)
                if (failures.isNotEmpty()) {
                    destDirDoc.delete()
                    return@withContext Result.failure(Exception(l10n.getString(R.string.archive_error_export_files, failures.take(3).joinToString())))
                }
                Result.success(destDirDoc.uri)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun copyDirToDocumentFile(sourceDir: File, destDirDoc: DocumentFile): List<String> {
        val failures = mutableListOf<String>()
        val files = sourceDir.listFiles() ?: return listOf(sourceDir.absolutePath)
        files.forEach { file ->
            if (file.isDirectory) {
                val newDir = destDirDoc.createDirectory(file.name)
                if (newDir != null) {
                    failures += copyDirToDocumentFile(file, newDir)
                } else failures += file.absolutePath
            } else {
                val newFile = destDirDoc.createFile("application/octet-stream", file.name)
                try {
                    if (newFile == null) throw java.io.IOException(l10n.getString(R.string.archive_error_create_target))
                    val out = SafeFileIO.openTruncatingOutputStream(context.contentResolver, newFile.uri)
                        ?: throw java.io.IOException(l10n.getString(R.string.archive_error_open_output))
                    out.buffered(64 * 1024).use { buffered ->
                        file.inputStream().use { input -> input.copyTo(buffered, 64 * 1024) }
                    }
                } catch (e: Exception) {
                    newFile?.delete()
                    failures += file.absolutePath
                }
            }
        }
        return failures
    }

    private fun zipDirectory(rootDir: File, currentDir: File, zos: ZipOutputStream) {
        val files = currentDir.listFiles() ?: return
        val buffer = ByteArray(64 * 1024)
        for (file in files) {
            if (java.nio.file.Files.isSymbolicLink(file.toPath())) continue
            if (file.name.startsWith(".stage_flatten_")) continue
            if (file.isDirectory) {
                val relPath = file.relativeTo(rootDir).path.replace('\\', '/') + "/"
                zos.putNextEntry(ZipEntry(relPath))
                zos.closeEntry()
                zipDirectory(rootDir, file, zos)
            } else {
                val relPath = file.relativeTo(rootDir).path.replace('\\', '/')
                zos.putNextEntry(ZipEntry(relPath))
                file.inputStream().use { input ->
                    var len: Int
                    while (input.read(buffer).also { len = it } != -1) {
                        zos.write(buffer, 0, len)
                    }
                }
                zos.closeEntry()
            }
        }
    }
}
