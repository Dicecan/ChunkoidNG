package com.noches.chunkoidng.core.io

import android.content.Context
import android.os.Environment
import com.noches.chunkoidng.core.world.ArchiveManager
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 通过 Shizuku 把一个已是普通中国版 XOR 加密（0x80）的世界目录替换进网易中国版
 * Minecraft（com.netease.x19）的 `Android/data/com.netease.x19/files/minecraftWorlds/<世界目录>`。
 *
 * 核心约束（与 ChunkBridge 的实现一致）：
 * - 中国版把存档放在自己的 Android/data 里，SAF 与 MANAGE_EXTERNAL_STORAGE 都够不到，
 *   只有 shell 用户（Shizuku / adb）被豁免——这是引入 Shizuku 的根本原因。
 * - 写入采用「替换宿主世界」而非「新建目录」：用户从中国版现有世界列表中挑一个作宿主，
 *   只重写该目录的 db、level.dat、levelname.txt 三个条目，旧内容整体保留为 .bak-<时间戳>。
 * - 游戏创建的目录属主是游戏 uid；shell 直接往里塞文件游戏不认，必须把目标目录重建为
 *   shell:ext_data_rw(2000:1078)、目录 2770、文件 0770。
 * 所有函数都是挂起函数，在 IO 调度器上执行；失败以 IOException 抛出，消息可直接展示。
 */
object ChineseWorldImport {

    const val CHINESE_PACKAGE = "com.netease.x19"
    private const val LEVEL_NAME = "levelname.txt"
    private const val SHELL_UID = 2000L
    private const val EXT_DATA_RW_GID = 1078L

    /** minecraftWorlds 里的一个宿主候选。 */
    data class ChineseWorld(
        val folder: String,
        val name: String,
        val modified: Long
    )

    /** 迁移结果：描述发生了什么、游戏目录里留下了什么。 */
    data class Migration(
        val displayName: String,
        /** 目标世界目录原本是游戏属主、被重建时非空：`.bak-<ts>` 路径。 */
        val worldBackup: String?,
        /** minecraftWorlds 本身被重建（激活）时非空：`.bak-<ts>` 路径。 */
        val worldsBackup: String?
    )

    private fun chineseWorldsDirectory(): File =
        File(Environment.getExternalStorageDirectory(), "Android/data/$CHINESE_PACKAGE/files/minecraftWorlds")

    private fun chineseFilesDirectory(): File =
        File(Environment.getExternalStorageDirectory(), "Android/data/$CHINESE_PACKAGE/files")

    // ---------------------------------------------------------------------------------------------
    // 读取中国版的世界列表
    // ---------------------------------------------------------------------------------------------

    /**
     * 列出 minecraftWorlds 的宿主候选。App 自己读不到该目录，列目录本身就是一条 shell 脚本；
     * 显示名从 levelname.txt 读（中国版列表靠它显示名字）。
     */
    @Throws(IOException::class)
    fun listWorlds(): List<ChineseWorld> {
        val directory = chineseWorldsDirectory()
        val script = "d=" + ShizukuShell.quote(directory.absolutePath) +
            "; [ -d \"\$d\" ] || exit 0" +
            "; for w in \"\$d\"/*; do" +
            " [ -d \"\$w\" ] || continue" +
            "; n=\${w##*/}" +
            "; case \"\$n\" in .*|*.bak|*.bak-*) continue;; esac" +
            "; [ -f \"\$w/level.dat\" ] || continue" +
            "; m=\$(stat -c %Y \"\$w/level.dat\" 2>/dev/null || echo 0)" +
            "; printf '%s\\t%s\\n' \"\$n\" \"\$m\"" +
            "; done"
        val listing = shellStep("list worlds", script)
        val worlds = mutableListOf<ChineseWorld>()
        for (line in listing.split("\r?\n".toRegex())) {
            if (line.isEmpty()) continue
            val tab = line.lastIndexOf('\t')
            if (tab <= 0) continue
            val folder = line.substring(0, tab)
            if (!validFolder(folder)) continue
            val modified = line.substring(tab + 1).trim().toLongOrNull() ?: 0L
            val name = readLevelNameText(directory, folder)
            worlds.add(ChineseWorld(folder, name.ifEmpty { folder }, modified))
        }
        worlds.sortWith(compareByDescending<ChineseWorld> { it.modified }.thenComparator { l, r ->
            l.name.compareTo(r.name, ignoreCase = true)
        })
        return worlds
    }

    private fun validFolder(folder: String): Boolean = folder.isNotEmpty() &&
        !folder.startsWith(".") &&
        !folder.contains(".bak") &&
        !folder.contains("/") &&
        !folder.contains("\\") &&
        !folder.contains("\u0000")

    /**
     * 一个世界的显示名。游戏允许 level 名里出现制表符等；列表协议按行走，返回前折叠成空格。
     */
    @Throws(IOException::class)
    private fun readLevelNameText(worlds: File, folder: String): String {
        val file = File(File(worlds, folder), LEVEL_NAME).absolutePath
        val raw = shellStep("read levelname", 
            "f=" + ShizukuShell.quote(file) + "; [ -s \"\$f\" ] && head -c 2048 \"\$f\" || true"
        )
        return cleanDisplayName(raw)
    }

    private fun cleanDisplayName(raw: String?): String {
        if (raw == null) return ""
        val clean = raw.replace("\uFEFF", "").replace(Regex("\\s+"), " ").trim()
        return if (clean.length > 80) clean.substring(0, 80) else clean
    }

    // ---------------------------------------------------------------------------------------------
    // 迁移
    // ---------------------------------------------------------------------------------------------

    /**
     * 迁移第 0 步（游戏侧任何改动之前，全部本地可校验）：
     * 校验世界根（level.dat + db/）、统一 levelname.txt、force-stop 游戏、宿主复核，
     * 并判断 minecraftWorlds 是否需要「激活」（重建属主）。
     *
     * @param worldDir 本应用缓存里的世界目录（目标Edition为NETEASE的记录，db 已是 0x80 加密）
     * @param displayName 记录里的世界名；空时用宿主名
     * @return needsActivation——true 时必须先经用户确认结构性变更再调 [performMigration]
     */
    @Throws(IOException::class)
    fun inspectHost(worldDir: File, hostFolder: String): Boolean {
        if (!File(worldDir, "level.dat").isFile || !File(worldDir, "db").isDirectory) {
            throw IOException("not a valid bedrock world directory (missing level.dat or db/)")
        }
        val target = File(chineseWorldsDirectory(), hostFolder).absolutePath
        shellStep(
            "verify host world",
            "test -d " + ShizukuShell.quote(target) +
                " && test -f " + ShizukuShell.quote(target + "/level.dat")
        )
        val identity = statIdentity(chineseWorldsDirectory().absolutePath)
        return identity[0] != SHELL_UID && identity[1] != EXT_DATA_RW_GID
    }

    @Throws(IOException::class)
    fun prepare(worldDir: File, displayName: String, hostFolder: String): Boolean {
        if (!File(worldDir, "level.dat").isFile || !File(worldDir, "db").isDirectory) {
            throw IOException("not a valid bedrock world directory (missing level.dat or db/)")
        }
        val name = cleanDisplayName(displayName).ifEmpty { cleanDisplayName(hostFolder) }
        if (name.isNotEmpty()) {
            File(worldDir, LEVEL_NAME).writeText(name, Charsets.UTF_8)
        }
        shellStep("force-stop game", "am force-stop $CHINESE_PACKAGE")
        val target = File(chineseWorldsDirectory(), hostFolder).absolutePath
        shellStep(
            "verify host world",
            "test -d " + ShizukuShell.quote(target) +
                " && test -f " + ShizukuShell.quote(target + "/level.dat")
        )
        val identity = statIdentity(chineseWorldsDirectory().absolutePath)
        return identity[0] != SHELL_UID && identity[1] != EXT_DATA_RW_GID
    }

    /**
     * 迁移主体（激活确认之后调用）。步骤顺序不能乱：激活（可选）→ 宿主目录属主重建 →
     * 清空宿主第一层 → 只写三个条目 → normalizeModes → ls -A 终检。
     * 激活与重建的任何失败都会回滚——游戏侧保持迁移前状态。
     */
    @Throws(IOException::class)
    fun performMigration(worldDir: File, displayName: String, hostFolder: String, hostName: String, activate: Boolean): Migration {
        val ts = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val worldsDir = chineseWorldsDirectory()
        val worlds = worldsDir.absolutePath
        val target = File(worldsDir, hostFolder).absolutePath
        val name = cleanDisplayName(displayName).ifEmpty { cleanDisplayName(hostName) }
        var worldsBak: String? = null
        var worldBak: String? = null
        try {
            // Step 2：把 minecraftWorlds 重建为 shell:ext_data_rw 2770，旧条目原样拷回。
            if (activate) {
                worldsBak = chineseFilesDirectory().absolutePath + "/minecraftWorlds.bak-$ts"
                try {
                    shellStep("activate: swap minecraftWorlds", 
                        "mv " + q(worlds) + " " + q(worldsBak) +
                            " && mkdir " + q(worlds) +
                            " && chown $SHELL_UID:$EXT_DATA_RW_GID " + q(worlds) +
                            " && chmod 2770 " + q(worlds)
                    )
                    shellStep("activate: copy back", "cd " + q(worldsBak) + " && cp -a . " + q(worlds) + "/")
                    normalizeModes(worlds)
                    val before = shellStep("activate: list old", "cd " + q(worldsBak) + " && ls -A | sort")
                    val after = shellStep("activate: list new", "cd " + q(worlds) + " && ls -A | sort")
                    if (before != after) throw IOException("activation copy is incomplete")
                } catch (activationFailure: Throwable) {
                    // 用户可见的任何东西都还没变：先把交换撤销再报错。
                    try {
                        shellStep("activate: rollback", "rm -rf " + q(worlds) + " && mv " + q(worldsBak) + " " + q(worlds))
                    } catch (undo: Throwable) {
                        activationFailure.addSuppressed(undo)
                    }
                    worldsBak = null
                    throw activationFailure
                }
            }

            // Step 3/4：游戏属主的宿主目录 shell 填不了；重建为 shell 属主的兄弟目录，
            // 原目录保留为 .bak-<ts> 兜底。
            val identity = statIdentity(target)
            if (identity[0] != SHELL_UID) {
                val bak = "$target.bak-$ts"
                try {
                    shellStep("rebind host dir", 
                        "mv " + q(target) + " " + q(bak) +
                            " && mkdir " + q(target) +
                            " && chown $SHELL_UID:$EXT_DATA_RW_GID " + q(target) +
                            " && chmod 2770 " + q(target)
                    )
                    worldBak = bak
                } catch (rebindFailure: Throwable) {
                    try {
                        shellStep("rebind: rollback", "rm -rf " + q(target) + " && mv " + q(bak) + " " + q(target))
                    } catch (undo: Throwable) {
                        rebindFailure.addSuppressed(undo)
                    }
                    throw rebindFailure
                }
            }

            // Step 5：宿主第一层必须先清空。
            shellStep("clear host dir", "find " + q(target) + " -mindepth 1 -maxdepth 1 -exec rm -rf {} +")

            // Step 6：只写 db、level.dat、levelname.txt 三个条目。
            if (name.isNotEmpty()) {
                File(worldDir, LEVEL_NAME).writeText(name, Charsets.UTF_8)
            }
            shellStep("copy world content", 
                "cp -a " + q(File(worldDir, "db").absolutePath) + " " + q("$target/db") +
                    " && cp -f " + q(File(worldDir, "level.dat").absolutePath) + " " + q("$target/level.dat") +
                    " && cp -f " + q(File(worldDir, LEVEL_NAME).absolutePath) + " " + q("$target/$LEVEL_NAME")
            )
            normalizeModes(target)

            // Step 7：内容终检——ls -A 必须恰好等于 [db, level.dat, levelname.txt]。
            val found = shellStep("final check", "cd " + q(target) + " && ls -A").trim()
                .split("\r?\n".toRegex()).filter { it.isNotEmpty() }.sorted()
            val expected = listOf("db", "level.dat", LEVEL_NAME).sorted()
            if (found != expected) throw IOException("target content check failed: $found")
        } catch (failure: Throwable) {
            // 失败时游戏侧已回滚；.bak 指针不再对外承诺。
            throw failure
        }
        return Migration(cleanDisplayName(name), worldBak, worldsBak)
    }

    /** 把 .bak 拷到本应用 cache（变成 shell 可读的稳定位置）再打包为 zip。 */
    @Throws(IOException::class)
    suspend fun zipWorldBackup(context: Context, worldBak: String, displayName: String, zipTarget: File) {
        val baseDir = context.externalCacheDir ?: context.getExternalFilesDir(null)
            ?: throw IOException("external storage unavailable for backup staging")
        val staging = File(baseDir, "backup_stage_" + System.nanoTime())
        try {
            if (!staging.mkdirs()) throw IOException("cannot create backup staging directory")
            val copied = File(staging, "world")
            shellStep("copy backup", "cp -a " + q(worldBak) + " " + q(copied.absolutePath))
            ArchiveManager(context).zipDirectoryToFile(copied, zipTarget)
            verifyBackup(zipTarget)
        } finally {
            staging.deleteRecursively()
        }
    }

    /** shell 建的目录树必须读作目录 2770 / 文件 0770，属主 shell:ext_data_rw。 */
    private fun normalizeModes(path: String) {
        shellStep("normalize modes", 
            "find " + q(path) + " -type d -exec chmod 2770 {} +" +
                " && find " + q(path) + " -type f -exec chmod 0770 {} +" +
                " && chown -R $SHELL_UID:$EXT_DATA_RW_GID " + q(path)
        )
    }

    /** 一条路径的 `stat -c '%u %g'`。 */
    private fun statIdentity(path: String): LongArray {
        val out = shellStep("stat identity", "stat -c '%u %g' " + q(path)).trim()
        val parts = out.split(Regex("\\s+"))
        if (parts.size < 2) throw IOException("stat failed for $path")
        return longArrayOf(parts[0].toLong(), parts[1].toLong())
    }

    private fun q(value: String): String = ShizukuShell.quote(value)

    /** 带步骤标签执行 shell；失败时错误消息前缀标明是哪一步，方便真机上定位。 */
    private fun shellStep(step: String, command: String): String = try {
        ShizukuShell.exec(command)
    } catch (e: IOException) {
        throw IOException("$step: ${e.message ?: "exit nonzero"}")
    }

    /** 用 shell `monkey` 把中国版拉到前台。失败静默——这只是收尾的便利动作。 */
    fun launchChineseGame() {
        try {
            shellStep("launch game", "monkey -p $CHINESE_PACKAGE -c android.intent.category.LAUNCHER 1")
        } catch (_: Throwable) {
        }
    }

    /** 备份 zip 里必须有 level.dat 与 db/，否则视为不完整。 */
    private fun verifyBackup(zip: File) {
        var level = false
        var db = false
        java.util.zip.ZipFile(zip).use { file ->
            val entries = file.entries()
            while (entries.hasMoreElements()) {
                val name = entries.nextElement().name
                if (name == "level.dat") level = true
                else if (name.startsWith("db/")) db = true
            }
        }
        if (!level || !db) throw IOException("backup zip is incomplete")
    }
}
