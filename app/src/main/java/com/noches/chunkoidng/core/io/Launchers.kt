package com.noches.chunkoidng.core.io

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager

/**
 * 值得认识的安卓端 Java 版启动器目录。
 *
 * 它们都不发布「导入世界」的 intent，且其中两个把游戏目录放在 Android/data/<包名> 里
 * （Android 11 起第三方应用无论如何都写不进去），因此存档真正能送达的地方只有：
 * - com.tungsten.fcl：数据目录可迁到 /sdcard/FCL，一次 SAF 授权即可直写；
 * - ZL2 / Pojav：Android/data 私有目录，只能导出 zip 或经 Shizuku 直写。
 * 本类只是目录：谁装了、叫什么名字、存档能用哪条路送达。
 */
object Launchers {

    const val FCL = "com.tungsten.fcl"
    const val ZL2 = "com.movtery.zalithlauncher.v2"
    const val POJAV = "net.kdt.pojavlaunch"
    const val POJAV_DEBUG = "net.kdt.pojavlaunch.debug"

    /** 存档交付给这个启动器的方式。 */
    enum class Mode {
        /** 游戏目录在共享存储：一次 SAF 授权后可直写 saves/<世界>。 */
        DIRECT,

        /** 游戏目录私有：只能导出 zip，或 Shizuku 可用时直写。 */
        ZIP
    }

    data class Launcher(
        val packageName: String,
        val label: String,
        val mode: Mode
    ) {
        /**
         * 去掉部分启动器追加的营销尾巴（"PojavLauncher (for Android's Minecraft: Java Edition)"）。
         * 菜单一行宽度有限，尾巴是用户已经认识的部分。
         */
        val shortName: String get() {
            var cut = label.length
            for (separator in arrayOf(" (", "（")) {
                val index = label.indexOf(separator)
                if (index > 0 && index < cut) cut = index
            }
            return label.substring(0, cut).trim()
        }
    }

    /** 当前已安装的启动器，FCL 排最前：它是唯一能直写的。 */
    fun detect(context: Context): List<Launcher> {
        val found = mutableListOf<Launcher>()
        add(context, found, FCL, "Fold Craft Launcher", Mode.DIRECT)
        add(context, found, ZL2, "Zalith Launcher 2", Mode.ZIP)
        add(context, found, POJAV, "PojavLauncher", Mode.ZIP)
        add(context, found, POJAV_DEBUG, "PojavLauncher", Mode.ZIP)
        return found
    }

    private fun add(context: Context, found: MutableList<Launcher>, packageName: String, fallback: String, mode: Mode) {
        val manager = context.packageManager
        val info = try {
            manager.getApplicationInfo(packageName, 0)
        } catch (_: PackageManager.NameNotFoundException) {
            return
        }
        val label = info.loadLabel(manager)
        val name = if (label.isNullOrBlank()) fallback else label.toString()
        // Pojav 的 debug 版会在部分设备上与正式版共存；菜单出现两行 "PojavLauncher" 只会让用户困惑，
        // 而两者行为一致，去重即可。
        if (found.any { it.label == name }) return
        found.add(Launcher(packageName, name, mode))
    }

    /** 把启动器拉到前台，让引导文案的下一步已经出现在屏幕上。 */
    fun open(context: Context, launcher: Launcher): Boolean {
        val intent = context.packageManager.getLaunchIntentForPackage(launcher.packageName) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(intent)
            true
        } catch (_: RuntimeException) {
            false
        }
    }
}
