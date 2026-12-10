package com.noches.chunkoidng.core.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log

/**
 * 统一的外部链接打开入口。
 *
 * 注意：MainActivity 通过 CompositionLocalProvider 把 LocalContext 换成了
 * createConfigurationContext(...) 生成的 ContextWrapper，它不是 Activity。
 * 从这种 Context 调用 startActivity 必须带 FLAG_ACTIVITY_NEW_TASK，
 * 否则 Android 会抛 AndroidRuntimeException，表现为「点了没反应」。
 */
object ExternalLinks {
    private const val TAG = "ExternalLinks"

    fun open(context: Context, url: String) {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(intent)
        } catch (e: Exception) {
            // 没有可用浏览器或没有能处理该链接的应用：记录日志。
            Log.e(TAG, "Unable to open link: $url", e)
        }
    }
}
