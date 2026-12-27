package com.noches.chunkoidng.core.io

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.documentfile.provider.DocumentFile
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/**
 * 把转换完成的 Java 版存档送进手机上的 Java 启动器。
 * 没有「导入世界」的 intent 可用，且 ZL2 / Pojav 的游戏目录在 Android/data 里：
 * - FCL（DIRECT）：SAF 授权后直写 saves/<世界>，重复导入自动改名不覆盖；
 * - ZL2 / Pojav（ZIP）：Shizuku 可用时，zip 导出到 Download 后由 shell `unzip` 直落
 *   Android/data 的 .minecraft；否则降级为导出 zip + 应用内引导。
 * 所有函数都是挂起函数，在 IO 调度器上执行；结果与失败由调用方呈现在 UI 上。
 */
object JavaWorldImport {

    private const val BUFFER = 64 * 1024
    private const val DOWNLOAD_SUBDIR = "ChunkoidNG"

    // ---------------------------------------------------------------------------------------------
    // 导出 zip 到 Download（免权限）
    // ---------------------------------------------------------------------------------------------

    /**
     * 把 [zip] 以 [name] 写入 `Download/ChunkoidNG`，返回磁盘上真实的相对路径
     * （MediaStore 碰撞时会自动改名 `name (1).zip`，引导文案必须指向真实文件名）。
     * 同名旧文件先删后写：引导文案只指一个文件，堆一排 `(1)(2)` 副本会让用户无所适从。
     */
    @Throws(IOException::class)
    suspend fun exportToDownloads(context: Context, zip: File, name: String): String {
        val relative = Environment.DIRECTORY_DOWNLOADS + "/" + DOWNLOAD_SUBDIR
        removePrevious(context, name, relative)
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "application/zip")
            put(MediaStore.MediaColumns.RELATIVE_PATH, relative)
        }
        val target = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: throw IOException("MediaStore rejected the export")
        try {
            context.contentResolver.openOutputStream(target)?.use { out ->
                zip.inputStream().use { input -> copy(input, out) }
            } ?: throw IOException("cannot open the export stream")
        } catch (failure: IOException) {
            context.contentResolver.delete(target, null, null)
            throw failure
        }
        return relative + "/" + displayName(context, target, name)
    }

    /**
     * 把 zip 放到 shell 可读的位置（本应用 external files 目录），返回文件本体；
     * 调用方在 `unzip` 完成后负责删除。
     */
    @Throws(IOException::class)
    fun exportForShell(context: Context, zip: File): File {
        val dir = context.getExternalFilesDir(null) ?: throw IOException("external storage unavailable")
        val target = File(dir, "java_import_" + System.currentTimeMillis() + ".zip")
        zip.copyTo(target, overwrite = true)
        return target
    }

    /** 删除上一个同名导出，保证引导文案里的名字就是磁盘上的名字。 */
    private fun removePrevious(context: Context, name: String, relative: String) {        val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
        // RELATIVE_PATH 有 provider 存尾斜杠、有的不存；两种形态都试一遍。
        for (path in arrayOf("$relative/", relative)) {
            try {
                context.contentResolver.delete(
                    collection,
                    MediaStore.MediaColumns.DISPLAY_NAME + "=? AND " + MediaStore.MediaColumns.RELATIVE_PATH + "=?",
                    arrayOf(name, path)
                )
            } catch (_: RuntimeException) {
                // 拒绝删除的 provider 只是留下旧文件；insert 时仍会自动改名。
            }
        }
    }

    private fun displayName(context: Context, document: Uri, fallback: String): String {
        try {
            context.contentResolver.query(
                document, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val index = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
                    if (index >= 0) {
                        val name = cursor.getString(index)
                        if (!name.isNullOrBlank()) return name
                    }
                }
            }
        } catch (_: RuntimeException) {
        }
        return fallback
    }

    // ---------------------------------------------------------------------------------------------
    // Shizuku 直写 Android/data
    // ---------------------------------------------------------------------------------------------

    /** shell 视角下某启动器的 .minecraft 根目录。 */
    fun minecraftBase(launcher: Launchers.Launcher): String =
        "/storage/emulated/0/Android/data/" + launcher.packageName + "/files/.minecraft"

    /**
     * 列出 `<base>/versions`（版本隔离）。没有 versions 目录（或为空）视为无隔离，返回空表；
     * 任何 shell 错误都视作无隔离——共享 saves 目录就是唯一目标。
     */
    fun detectVersions(base: String): List<String> = try {
        val listing = ShizukuShell.exec("ls -1 " + ShizukuShell.quote(base + "/versions") + " 2>/dev/null")
        listing.split("\n").mapNotNull { line -> line.trim().takeIf { it.isNotEmpty() } }
    } catch (_: IOException) {
        emptyList()
    }

    /**
     * 让 shell `mkdir -p + unzip -o -q` 一步把 zip 落进启动器目录。
     * [zipPath] 是 shell 可读的绝对路径（Download 下的导出文件），[version] 为 null 写共享 saves。
     *
     * @return 最终落地的相对描述（展示给用户）
     */
    @Throws(IOException::class)
    fun unzipViaShizuku(launcher: Launchers.Launcher, zipPath: String, world: String, base: String, version: String?): String {
        val saves = if (version == null) base + "/saves" else base + "/versions/" + version + "/saves"
        val finalWorld = uniqueWorldNameViaShizuku(saves, world)
        val target = saves + "/" + finalWorld
        ShizukuShell.exec(
            "mkdir -p " + ShizukuShell.quote(target) +
                " && unzip -o -q " + ShizukuShell.quote(zipPath) + " -d " + ShizukuShell.quote(target)
        )
        return "Android/data/" + launcher.packageName + "/files/.minecraft/" +
            (if (version == null) "saves" else "versions/$version/saves") + "/" + finalWorld
    }

    private fun uniqueWorldNameViaShizuku(savesDir: String, baseName: String): String {
        val existing = try {
            ShizukuShell.exec("ls -1 " + ShizukuShell.quote(savesDir) + " 2>/dev/null || true")
                .split("\r?\n".toRegex())
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .toSet()
        } catch (_: IOException) {
            emptySet()
        }
        return resolveUniqueName(baseName, existing)
    }

    internal fun resolveUniqueName(baseName: String, existingNames: Set<String>): String {
        if (baseName !in existingNames) return baseName
        for (index in 2..999) {
            val candidate = "$baseName ($index)"
            if (candidate !in existingNames) return candidate
        }
        return "$baseName-${System.currentTimeMillis()}"
    }

    // ---------------------------------------------------------------------------------------------
    // SAF 直写（FCL）
    // ---------------------------------------------------------------------------------------------

    /** 选择器应直接定位到 FCL 的数据目录，省得用户自己翻文件系统。 */
    fun fclTreeHint(): Uri =
        Uri.parse("content://com.android.externalstorage.documents/document/primary%3AFCL%2F.minecraft")

    /** 遍历已持久化的树授权，找到 FCL 的 .minecraft 就不再弹选择器。 */
    fun rememberedFclTree(context: Context): Uri? {
        for (permission in context.contentResolver.persistedUriPermissions) {
            val path = permission.uri.path ?: continue
            if (permission.isWritePermission && path.endsWith("primary:FCL/.minecraft")) {
                return permission.uri
            }
        }
        return null
    }

    /**
     * 解压到缓存校验后，把世界写进 `<tree>/saves/<world>`；启动器开启版本隔离时
     * 写 `<tree>/versions/<version>/saves/<world>`。
     *
     * @param worldRoot 已定位的世界根目录（含 level.dat）
     * @return 实际写入的世界目录名
     */
    @Throws(IOException::class)
    fun writeIntoTree(context: Context, tree: Uri, worldRoot: File, worldName: String, version: String?): String {
        val root = DocumentFile.fromTreeUri(context, tree) ?: throw IOException("SAF tree grant is no longer valid")
        if (!root.canWrite()) throw IOException("SAF tree grant is no longer valid")
        val versions = versions(context, root)
        val saves = savesDirectory(root, if (versions.isEmpty()) null else version)
            ?: throw IOException("cannot create the saves directory")
        val name = uniqueName(saves, worldName)
        val target = saves.createDirectory(name) ?: throw IOException("cannot create the world directory")
        copyRecursively(context, worldRoot, target)
        return name
    }

    /** 根下 `versions/` 的所有子目录；没有就返回空表。 */
    fun versions(context: Context, root: DocumentFile): List<String> {
        val dir = root.findFile("versions") ?: return emptyList()
        if (!dir.isDirectory) return emptyList()
        return dir.listFiles().filter { it.isDirectory }.mapNotNull { it.name }.sorted()
    }

    private fun savesDirectory(root: DocumentFile, version: String?): DocumentFile? {
        val base = if (version == null) root else {
            root.findFile("versions")?.findFile(version) ?: return null
        }
        val existing = base.findFile("saves")
        if (existing != null && existing.isDirectory) return existing
        return base.createDirectory("saves")
    }

    /** `world`、`world (2)`、……：同一世界转换两次不该覆盖第一份。 */
    private fun uniqueName(parent: DocumentFile, name: String): String {
        if (parent.findFile(name) == null) return name
        for (index in 2..999) {
            val candidate = "$name ($index)"
            if (parent.findFile(candidate) == null) return candidate
        }
        return name + "-" + System.currentTimeMillis()
    }

    /** SAF 没有批量拷贝 API，只能逐项 DocumentFile 操作。 */
    private fun copyRecursively(context: Context, source: File, target: DocumentFile) {
        for (child in source.listFiles().orEmpty()) {
            if (child.isDirectory) {
                val name = child.name ?: continue
                val sub = target.findFile(name) ?: target.createDirectory(name) ?: continue
                copyRecursively(context, child, sub)
            } else {
                val name = child.name ?: continue
                // 统一用 octet-stream：按扩展名猜 MIME 会被部分 provider 拒绝。
                val file = target.createFile("application/octet-stream", name) ?: continue
                try {
                    context.contentResolver.openOutputStream(file.uri, "wt")?.use { out ->
                        child.inputStream().use { input -> copy(input, out) }
                    }
                } catch (_: IOException) {
                    // 单个文件失败不阻断整体迁移；终检在调用方（世界不完整时游戏会拒载并提示）。
                }
            }
        }
    }

    private fun copy(input: InputStream, output: OutputStream) {
        val buffer = ByteArray(BUFFER)
        while (true) {
            val read = input.read(buffer)
            if (read <= 0) break
            output.write(buffer, 0, read)
        }
    }
}
