package com.noches.chunkoidng.core.runtime

import android.content.Context
import android.os.Build
import android.util.Log
import com.noches.chunkoidng.maid.Maid
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.util.zip.ZipInputStream

class JavaRuntimeEnvironment(private val context: Context) {
    private val TAG = "JavaRuntimeEnvironment"
    private val ROOTFS_ZIP = "rootfs.zip"

    val rootfsDir: File
        get() = File(context.filesDir.parentFile, "files/rootfs")

    private val javaBinaryPaths = arrayOf(
        "bin/java",
        "usr/lib/jvm/java-17-openjdk/bin/java",
        "usr/lib/jvm/openjdk-17/bin/java",
        "usr/bin/java"
    )

    private val javaHomePaths = arrayOf(
        "lib/jvm/java-17-openjdk",
        "usr/lib/jvm/java-17-openjdk",
        "usr/lib/jvm/openjdk-17"
    )

    fun extractRootFS(): Flow<Int> = flow {
        emit(0)
        Log.d(TAG, "Starting RootFS extraction...")

        if (isRootfsReady()) {
            Log.d(TAG, "RootFS is already extracted and valid.")
            emit(100)
            return@flow
        }

        if (rootfsDir.exists()) {
            rootfsDir.deleteRecursively()
        }
        rootfsDir.mkdirs()

        try {
            val assetManager = context.assets
            assetManager.open(ROOTFS_ZIP).use { inputStream ->
                ZipInputStream(inputStream).use { zis ->
                    val buffer = ByteArray(65536)
                    var extractedEntries = 0
                    val estimatedTotal = 57
                    var lastReportedProgress = 0

                    while (true) {
                        val entry = zis.nextEntry ?: break
                        val destFile = Maid.defense.pathSanitizer.resolveUnderBase(
                            baseDir = rootfsDir,
                            entryPath = entry.name,
                            module = TAG
                        )

                        if (entry.isDirectory) {
                            destFile.mkdirs()
                        } else {
                            destFile.parentFile?.mkdirs()
                            FileOutputStream(destFile).use { fos ->
                                var len: Int
                                while (zis.read(buffer).also { len = it } > 0) {
                                    fos.write(buffer, 0, len)
                                }
                            }

                            val name = entry.name.lowercase()
                            if (name.contains("bin/") || name.contains("lib/") ||
                                name.endsWith(".so") || name.endsWith(".elf") || name.endsWith(".sh")) {
                                destFile.setExecutable(true, false)
                                destFile.setReadable(true, false)
                            }
                        }
                        zis.closeEntry()
                        extractedEntries++

                        val progress = ((extractedEntries.toFloat() / estimatedTotal) * 100).toInt().coerceIn(1, 99)
                        if (progress > lastReportedProgress) {
                            lastReportedProgress = progress
                            emit(progress)
                        }
                    }
                }
            }
            ensureCliJar()
            emit(100)
            Log.d(TAG, "Extraction completed successfully.")
        } catch (e: Exception) {
            Log.e(TAG, "Extraction failed", e)
            rootfsDir.deleteRecursively()
            throw e
        }
    }.flowOn(Dispatchers.IO)

    fun isRootfsReady(): Boolean {
        if (!rootfsDir.exists()) return false
        val javaBin = findJavaBinary()
        val cliJar = File(context.filesDir, "cli.jar")
        return javaBin != null && javaBin.exists() && javaBin.length() > 0 && javaBin.canExecute() && cliJar.exists() && cliJar.length() > 1024 * 1024
    }

    fun findJavaBinary(): File? {
        for (path in javaBinaryPaths) {
            val file = File(rootfsDir, path)
            if (file.exists() && file.length() > 0) {
                return file
            }
        }
        return null
    }

    fun getJavaHome(): String {
        for (path in javaHomePaths) {
            val file = File(rootfsDir, path)
            if (file.exists()) {
                return file.absolutePath
            }
        }
        return rootfsDir.absolutePath
    }

    fun ensureCliJar(): Boolean {
        val targetFile = File(context.filesDir, "cli.jar")
        if (targetFile.exists() && targetFile.length() > 1024 * 1024 && !isRuntimeJarStale()) {
            return true
        }

        val tempFile = File(context.filesDir, "cli.jar.tmp")
        return try {
            if (tempFile.exists()) tempFile.delete()
            context.assets.open("cli.jar").use { input ->
                FileOutputStream(tempFile).use { output ->
                    val buffer = ByteArray(65536)
                    var bytesRead: Int
                    while (input.read(buffer).also { bytesRead = it } != -1) {
                        output.write(buffer, 0, bytesRead)
                    }
                    output.flush()
                }
            }
            if (targetFile.exists()) targetFile.delete()
            tempFile.renameTo(targetFile)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to copy cli.jar from assets", e)
            false
        }
    }

    /**
     * True when the runtime cli.jar was installed by an engine older than the
     * one bundled in this APK (e.g. app updated with a new bundled Chunker).
     * A manually downloaded version >= bundled version is never stale.
     */
    private fun isRuntimeJarStale(): Boolean {
        return try {
            val prefs = context.getSharedPreferences("chunker_engine_prefs", Context.MODE_PRIVATE)
            val installed = prefs.getString("installed_chunker_version", null) ?: return false
            val bundled = prefs.getString("bundled_chunker_version", null) ?: return false
            compareVersions(installed, bundled) < 0
        } catch (e: Exception) {
            false
        }
    }

    private fun compareVersions(a: String, b: String): Int {
        val pa = a.split('.').map { it.toIntOrNull() ?: 0 }
        val pb = b.split('.').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(pa.size, pb.size)) {
            val va = pa.getOrElse(i) { 0 }
            val vb = pb.getOrElse(i) { 0 }
            if (va != vb) return va - vb
        }
        return 0
    }
}
