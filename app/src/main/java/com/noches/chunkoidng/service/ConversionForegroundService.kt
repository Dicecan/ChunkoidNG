package com.noches.chunkoidng.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Binder
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import com.noches.chunkoidng.MainActivity
import com.noches.chunkoidng.R
import com.noches.chunkoidng.core.conversion.ConversionConfig
import com.noches.chunkoidng.core.conversion.ConversionEngine
import com.noches.chunkoidng.core.conversion.ConversionEvent
import com.noches.chunkoidng.core.runtime.JavaProcessManager
import com.noches.chunkoidng.core.runtime.JavaRuntimeEnvironment
import com.noches.chunkoidng.core.settings.LocaleHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class ConversionForegroundService : Service() {
    private val TAG = "ConversionService"
    private val binder = LocalBinder()
    private val serviceScope = CoroutineScope(Dispatchers.IO + Job())

    private var conversionJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var engine: ConversionEngine? = null
    private var lastNotificationAt = 0L
    private var lastNotificationPercent = -1

    private val _progressPercent = MutableStateFlow(0)
    val progressPercent: StateFlow<Int> = _progressPercent.asStateFlow()

    private val _statusMessage = MutableStateFlow("")
    val statusMessage: StateFlow<String> = _statusMessage.asStateFlow()

    private val _isRunning = MutableStateFlow(false)
    val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

    private val _activeTaskId = MutableStateFlow<String?>(null)
    val activeTaskId: StateFlow<String?> = _activeTaskId.asStateFlow()

    /** 清除已完成任务的残留 id，避免 VM 重建时 restoreTaskState 把旧成功页复活。 */
    fun clearActiveTask() {
        _activeTaskId.value = null
    }

    private val _activeConfig = MutableStateFlow<ConversionConfig?>(null)
    val activeConfig: StateFlow<ConversionConfig?> = _activeConfig.asStateFlow()

    private val _startedAt = MutableStateFlow(0L)
    val startedAt: StateFlow<Long> = _startedAt.asStateFlow()

    private val _recentLogs = MutableStateFlow<List<String>>(emptyList())
    val recentLogs: StateFlow<List<String>> = _recentLogs.asStateFlow()

    private val _events = MutableSharedFlow<ConversionEvent>(replay = 50)
    val events: SharedFlow<ConversionEvent> = _events.asSharedFlow()

    inner class LocalBinder : Binder() {
        fun getService(): ConversionForegroundService = this@ConversionForegroundService
    }

    override fun onCreate() {
        super.onCreate()
        _statusMessage.value = getString(R.string.service_ready)
        val runtimeEnv = JavaRuntimeEnvironment(this)
        val processManager = JavaProcessManager(this, runtimeEnv)
        engine = ConversionEngine(this, runtimeEnv, processManager)
        createNotificationChannel()
    }

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_CANCEL_CONVERSION) {
            cancelConversion()
        }
        return START_NOT_STICKY
    }

    fun startConversion(config: ConversionConfig) {
        if (_isRunning.value) {
            serviceScope.launch { _events.emit(ConversionEvent.Failure(config.taskId, getString(R.string.service_task_running))) }
            return
        }
        startConversionInternal(config)
    }

    private fun startConversionInternal(config: ConversionConfig) {
        val l10n = LocaleHelper.localizedContext(this)

        _activeTaskId.value = config.taskId
        _activeConfig.value = config
        _startedAt.value = System.currentTimeMillis()
        _isRunning.value = true
        _progressPercent.value = 0
        _statusMessage.value = l10n.getString(R.string.service_initializing)
        _recentLogs.value = emptyList()
        acquireWakeLock()

        val notification = buildNotification(l10n.getString(R.string.service_starting_engine), 0, indeterminate = true)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (e: Exception) {
            Log.e(TAG, "startForeground error", e)
        }

        conversionJob?.cancel()
        conversionJob = serviceScope.launch {
            try {
                engine?.execute(config)?.collect { event ->
                    _events.emit(event)
                    when (event) {
                        is ConversionEvent.Progress -> {
                            _progressPercent.value = event.percent
                            _statusMessage.value = event.stage
                            updateNotificationThrottled("${event.stage} (${event.percent}%)", event.percent)
                        }
                        is ConversionEvent.Success -> {
                            _progressPercent.value = 100
                            _statusMessage.value = l10n.getString(R.string.service_completed_status)
                            updateNotification(l10n.getString(R.string.service_completed_notif), 100, false, showCancel = false)
                            finishService(success = true)
                        }
                        is ConversionEvent.Failure -> {
                            _statusMessage.value = l10n.getString(R.string.service_failed_status, event.error)
                            updateNotification(l10n.getString(R.string.service_failed_notif), 0, false, showCancel = false)
                            finishService(success = false)
                        }
                        is ConversionEvent.LogOutput -> {
                            _recentLogs.value = (_recentLogs.value + event.line).takeLast(MAX_RECENT_LOGS)
                        }
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Conversion job threw exception", e)
                _events.emit(ConversionEvent.Failure(config.taskId, l10n.getString(R.string.service_exception, e.message ?: "")))
                finishService(success = false)
            }
        }
    }

    fun cancelConversion() {
        val l10n = LocaleHelper.localizedContext(this)
        engine?.cancel()
        conversionJob?.cancel()
        _statusMessage.value = l10n.getString(R.string.service_cancelled)
        _isRunning.value = false
        _activeTaskId.value = null
        _activeConfig.value = null
        _startedAt.value = 0L
        _recentLogs.value = emptyList()
        releaseWakeLock()
        stopForeground(STOP_FOREGROUND_REMOVE)
    }

    private fun finishService(success: Boolean) {
        _isRunning.value = false
        releaseWakeLock()
        if (success) {
            // Keep task information so the converter screen and notification can still show the result.
            stopForeground(STOP_FOREGROUND_DETACH)
        } else {
            _activeTaskId.value = null
            _activeConfig.value = null
            _startedAt.value = 0L
            stopForeground(STOP_FOREGROUND_REMOVE)
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.service_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.service_channel_desc)
                setShowBadge(false)
            }
            getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(
        statusText: String,
        progress: Int,
        indeterminate: Boolean,
        showCancel: Boolean = true
    ): Notification {
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_CONVERTER, true)
        }
        val pendingIntent = PendingIntent.getActivity(
            this, 0, launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0)
        )

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.service_notif_title))
            .setContentText(statusText)
            .setSmallIcon(R.drawable.ic_app_logo)
            .setContentIntent(pendingIntent)
            .setOnlyAlertOnce(true)
            .setProgress(100, progress, indeterminate)
            .setAutoCancel(!showCancel)
            .setOngoing(showCancel)

        if (showCancel) {
            val cancelIntent = Intent(this, ConversionForegroundService::class.java).setAction(ACTION_CANCEL_CONVERSION)
            val cancelPending = PendingIntent.getService(
                this, 1, cancelIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0)
            )
            builder.addAction(
                R.drawable.ic_app_logo,
                getString(R.string.service_cancel_action),
                cancelPending
            )
        }

        return builder.build()
    }

    private fun updateNotification(statusText: String, progress: Int, indeterminate: Boolean, showCancel: Boolean = true) {
        try {
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            manager?.notify(NOTIFICATION_ID, buildNotification(statusText, progress, indeterminate, showCancel))
        } catch (_: Exception) {}
    }

    private fun updateNotificationThrottled(statusText: String, progress: Int) {
        val now = System.currentTimeMillis()
        if (progress == lastNotificationPercent && now - lastNotificationAt < 500L) return
        if (now - lastNotificationAt < 250L && progress < 100) return
        lastNotificationAt = now
        lastNotificationPercent = progress
        updateNotification(statusText, progress, false, showCancel = true)
    }

    private fun acquireWakeLock() {
        if (wakeLock == null) {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ChunkoidNG::ConversionWakeLock")
        }
        wakeLock?.let {
            if (!it.isHeld) it.acquire(4 * 60 * 60 * 1000L)
        }
    }

    private fun releaseWakeLock() {
        wakeLock?.let {
            if (it.isHeld) it.release()
        }
    }

    override fun onDestroy() {
        cancelConversion()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_CANCEL_CONVERSION = "com.noches.chunkoidng.action.CANCEL_CONVERSION"
        const val EXTRA_OPEN_CONVERTER = "com.noches.chunkoidng.extra.OPEN_CONVERTER"
        private const val CHANNEL_ID = "chunkoid_conversion_channel"
        private const val NOTIFICATION_ID = 2001
        private const val MAX_RECENT_LOGS = 500
    }
}
