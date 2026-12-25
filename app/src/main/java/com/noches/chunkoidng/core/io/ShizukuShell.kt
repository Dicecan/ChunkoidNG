package com.noches.chunkoidng.core.io

import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import rikka.shizuku.Shizuku
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream

/**
 * 以 Shizuku 用户（uid 2000，即 shell/adb）身份执行一条 shell 命令。
 *
 * 启动器与中国版把游戏目录放在各自的 Android/data/<包名> 下：平台把第三方应用隔离在
 * Android/data 之外，SAF 选择器也会隐藏它，只有 shell 用户被豁免——因此不经 Shizuku
 * 就无法直写。整条链路都是可选的：未安装、未运行或拒绝授权都会回退到「导出压缩包手动导入」。
 */
object ShizukuShell {

    private const val PACKAGE = "moe.shizuku.privileged.api"
    private const val REQUEST = 0x5A17

    /** 结果回调，保证在 UI 线程被调用且恰好一次。 */
    fun interface Then {
        fun run(granted: Boolean)
    }

    @Volatile
    private var pending: Then? = null

    private val listener: Shizuku.OnRequestPermissionResultListener =
        Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
            if (requestCode != REQUEST) return@OnRequestPermissionResultListener
            Shizuku.removeRequestPermissionResultListener(listener)
            val callback = pending
            pending = null
            callback?.run(grantResult == PackageManager.PERMISSION_GRANTED)
        }

    /** Shizuku 管理器已安装（无论服务是否在运行）。 */
    fun installed(context: Context): Boolean = try {
        context.packageManager.getPackageInfo(PACKAGE, 0)
        true
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }

    /** Shizuku 服务正在运行。 */
    fun running(): Boolean = try {
        Shizuku.pingBinder()
    } catch (_: Throwable) {
        false
    }

    /** 服务在运行且本应用已获授权。 */
    fun ready(): Boolean = try {
        Shizuku.pingBinder() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    } catch (_: Throwable) {
        false
    }

    /** 需要时请求权限；[then] 总是恰好被调用一次。 */
    fun request(activity: Activity, then: Then) {
        if (ready()) {
            then.run(true)
            return
        }
        if (!running()) {
            then.run(false)
            return
        }
        pending = then
        Shizuku.addRequestPermissionResultListener(listener)
        try {
            Shizuku.requestPermission(REQUEST)
        } catch (_: Throwable) {
            Shizuku.removeRequestPermissionResultListener(listener)
            pending = null
            then.run(false)
        }
    }

    /**
     * 运行 `sh -c command` 并返回 stdout。
     *
     * @throws IOException 消息里带 stderr（或启动失败的描述）
     */
    @Throws(IOException::class)
    fun exec(command: String): String {
        val process: Process = try {
            launch(command)
        } catch (failure: Throwable) {
            throw IOException(failure.message ?: failure.toString(), failure)
        }
        val stderr = ByteArrayOutputStream()
        val drain = Thread { copyQuietly(process.errorStream, stderr) }
        drain.start()
        val stdout = ByteArrayOutputStream()
        copyQuietly(process.inputStream, stdout)
        val code: Int
        try {
            code = process.waitFor()
            drain.join(2000)
        } catch (interrupted: InterruptedException) {
            Thread.currentThread().interrupt()
            process.destroy()
            throw IOException("interrupted", interrupted)
        }
        val error = stderr.toString("UTF-8")
        if (code != 0) {
            throw IOException(error.ifEmpty { "exit $code" }.trim())
        }
        return stdout.toString("UTF-8")
    }

    /** POSIX 单引号转义，世界目录名带空格/引号也安全。 */
    fun quote(value: String): String = "'" + value.replace("'", "'\\''") + "'"

    /**
     * `Shizuku.newProcess` 是以 shell 用户启动进程的唯一入口，但官方 artifact 里它是私有的；
     * 反射是文档认可的进入方式。未来版本若挪走它，失败会以普通 IOException 浮出，调用方照常降级。
     */
    @Throws(ReflectiveOperationException::class)
    private fun launch(command: String): Process {
        val method = Shizuku::class.java.getDeclaredMethod(
            "newProcess", Array<String>::class.java, Array<String>::class.java, String::class.java
        )
        method.isAccessible = true
        return method.invoke(null, arrayOf("sh", "-c", command), null, null) as Process
    }

    private fun copyQuietly(input: InputStream, output: ByteArrayOutputStream) {
        val buffer = ByteArray(8192)
        try {
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                output.write(buffer, 0, read)
            }
        } catch (_: IOException) {
            // 退出码与已收到的字节就是诊断信息；读一半不值得抛异常。
        } finally {
            try {
                input.close()
            } catch (_: IOException) {
            }
        }
    }
}
