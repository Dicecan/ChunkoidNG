package com.noches.chunkoidng.core.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log

/**
 * 所有外链跳转的统一入口。
 *
 * 背景：MainActivity 在 CompositionLocalProvider 里把 LocalContext 换成了
 * LanguageManager 的 createConfigurationContext() 结果。它是 ContextWrapper，
 * 不是 Activity，因此 startActivity() 必须带 FLAG_ACTIVITY_NEW_TASK，
 * 否则抛 AndroidRuntimeException（"Calling startActivity() from outside of an
 * Activity context requires the FLAG_ACTIVITY_NEW_TASK flag"）。
 *
 * 旧实现是 `catch (_: Exception) {}`，异常被吞掉，表现为“点了没反应”。
 * 这里显式加 flag 并记录日志（adb logcat -s ExternalLinks）。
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
            Log.e(TAG, "Unable to open link: $url", e)
        }
    }
}
