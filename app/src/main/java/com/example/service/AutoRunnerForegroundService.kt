package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch

/**
 * Keeps PR SRY active in the background when the user locks the screen or switches apps,
 * and hosts the optional system-wide floating overlay bubble outside the app.
 *
 * Compatible with Android 7.0+ (API 24+).
 * Note: Android cannot execute any app when the device is completely powered off.
 */
class AutoRunnerForegroundService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var wakeLock: PowerManager.WakeLock? = null
    private var overlayController: SystemOverlayBubbleController? = null
    private var stateCollectJob: Job? = null
    private var runnerActive = false
    private var overlayRequested = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel()
        overlayController = SystemOverlayBubbleController(
            context = this,
            onHideRequested = {
                overlayRequested = false
                if (!runnerActive) {
                    stopForegroundCompat()
                    stopSelf()
                }
            },
        )
        stateCollectJob = serviceScope.launch {
            BubbleOverlayStateHub.state.collect { snapshot ->
                overlayController?.update(snapshot)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP_FROM_NOTIF -> {
                runnerActive = false
                overlayRequested = false
                _stopRequests.tryEmit(Unit)
                overlayController?.hide()
                releaseWakeLock()
                stopForegroundCompat()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_HIDE_OVERLAY -> {
                overlayRequested = false
                overlayController?.hide()
                if (!runnerActive) {
                    releaseWakeLock()
                    stopForegroundCompat()
                    stopSelf()
                }
                return START_NOT_STICKY
            }
            ACTION_SHOW_OVERLAY -> {
                overlayRequested = true
                val title = intent.getStringExtra(EXTRA_TITLE) ?: "PR SRY · Bulle active"
                val content = intent.getStringExtra(EXTRA_CONTENT) ?: "Appuyez pour ouvrir le tableau de bord"
                startForegroundCompat(buildNotification(title, content))
                if (Settings.canDrawOverlays(this)) {
                    overlayController?.show()
                }
                return START_NOT_STICKY
            }
            ACTION_STOP_RUNNER -> {
                runnerActive = false
                releaseWakeLock()
                if (overlayRequested && Settings.canDrawOverlays(this)) {
                    startForegroundCompat(buildNotification("PR SRY · Bulle active", "En veille"))
                    overlayController?.show()
                } else {
                    overlayController?.hide()
                    stopForegroundCompat()
                    stopSelf()
                }
                return START_NOT_STICKY
            }
            ACTION_STOP_SERVICE -> {
                runnerActive = false
                overlayRequested = false
                overlayController?.hide()
                releaseWakeLock()
                stopForegroundCompat()
                stopSelf()
                return START_NOT_STICKY
            }
            else -> {
                runnerActive = true
                val showOverlay = intent?.getBooleanExtra(EXTRA_SHOW_OVERLAY, overlayRequested) ?: overlayRequested
                overlayRequested = showOverlay
                val title = intent?.getStringExtra(EXTRA_TITLE) ?: "PR SRY"
                val content = intent?.getStringExtra(EXTRA_CONTENT) ?: "Exécution active en arrière-plan"
                acquireWakeLockIfNeeded()
                startForegroundCompat(buildNotification(title, content))
                if (overlayRequested && Settings.canDrawOverlays(this)) {
                    overlayController?.show()
                } else {
                    overlayController?.hide()
                }
                return START_NOT_STICKY
            }
        }
    }

    override fun onDestroy() {
        stateCollectJob?.cancel()
        serviceScope.cancel()
        overlayController?.hide()
        overlayController = null
        releaseWakeLock()
        super.onDestroy()
    }

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun stopForegroundCompat() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
    }

    private fun acquireWakeLockIfNeeded() {
        if (wakeLock?.isHeld == true) return
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
        wakeLock = pm.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "PRSRY::RunnerWakeLock",
        ).apply {
            setReferenceCounted(false)
            acquire(60 * 60 * 1000L)
        }
    }

    private fun releaseWakeLock() {
        try {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
        } catch (_: Exception) {
            // Safe cleanup
        }
        wakeLock = null
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "PR SRY arrière-plan",
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = "Maintient PR SRY et la bulle flottante actifs en arrière-plan."
                    setShowBadge(false)
                }
                nm.createNotificationChannel(channel)
            }
        }
    }

    private fun buildNotification(title: String, content: String): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val stopIntent = Intent(this, AutoRunnerForegroundService::class.java).apply {
            action = ACTION_STOP_FROM_NOTIF
        }
        val stopPending = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(content)
            .setContentIntent(openPending)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(
                android.R.drawable.ic_media_pause,
                "Arrêter",
                stopPending,
            )
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "pr_browser_runner_channel"
        private const val NOTIFICATION_ID = 4102

        private const val ACTION_START_OR_UPDATE = "com.example.action.RUNNER_UPDATE"
        private const val ACTION_STOP_RUNNER = "com.example.action.RUNNER_STOP_ONLY"
        private const val ACTION_SHOW_OVERLAY = "com.example.action.SHOW_OVERLAY"
        private const val ACTION_HIDE_OVERLAY = "com.example.action.HIDE_OVERLAY"
        private const val ACTION_STOP_SERVICE = "com.example.action.RUNNER_STOP_SERVICE"
        private const val ACTION_STOP_FROM_NOTIF = "com.example.action.RUNNER_STOP_FROM_NOTIF"
        private const val EXTRA_TITLE = "extra_title"
        private const val EXTRA_CONTENT = "extra_content"
        private const val EXTRA_SHOW_OVERLAY = "extra_show_overlay"

        private val _stopRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
        val stopRequests: SharedFlow<Unit> = _stopRequests.asSharedFlow()

        private fun dispatch(context: Context, intent: Intent) {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            } catch (_: Exception) {
                // Gracefully ignore background start restrictions
            }
        }

        fun startOrUpdate(
            context: Context,
            title: String,
            content: String,
            showOverlay: Boolean,
        ) {
            dispatch(
                context,
                Intent(context, AutoRunnerForegroundService::class.java).apply {
                    action = ACTION_START_OR_UPDATE
                    putExtra(EXTRA_TITLE, title)
                    putExtra(EXTRA_CONTENT, content)
                    putExtra(EXTRA_SHOW_OVERLAY, showOverlay)
                },
            )
        }

        fun showOverlay(context: Context) {
            if (!Settings.canDrawOverlays(context)) return
            dispatch(
                context,
                Intent(context, AutoRunnerForegroundService::class.java).apply {
                    action = ACTION_SHOW_OVERLAY
                },
            )
        }

        fun hideOverlay(context: Context) {
            try {
                context.startService(
                    Intent(context, AutoRunnerForegroundService::class.java).apply {
                        action = ACTION_HIDE_OVERLAY
                    },
                )
            } catch (_: Exception) {
                // Safe no-op
            }
        }

        fun stopRunnerKeepOverlayIfNeeded(context: Context) {
            try {
                context.startService(
                    Intent(context, AutoRunnerForegroundService::class.java).apply {
                        action = ACTION_STOP_RUNNER
                    },
                )
            } catch (_: Exception) {
                // Safe no-op
            }
        }

        fun stop(context: Context) {
            try {
                context.stopService(Intent(context, AutoRunnerForegroundService::class.java))
            } catch (_: Exception) {
                // Safe no-op
            }
        }
    }
}

