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
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * Keeps the PR.SOCIAL ↔ Instagram automation process active in the background
 * when the user locks the screen or switches apps.
 *
 * Compatible with Android 7.0+ (API 24+):
 * - API 26+: Creates NotificationChannel & uses startForegroundService.
 * - API 24-25: Uses standard startService & NotificationCompat channel fallback.
 * - API 29+: Declares FOREGROUND_SERVICE_TYPE_DATA_SYNC.
 *
 * Note: Android cannot execute any app when the device is completely powered off.
 */
class AutoRunnerForegroundService : Service() {

    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP_FROM_NOTIF -> {
                _stopRequests.tryEmit(Unit)
                releaseWakeLock()
                stopForegroundCompat()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_STOP_SERVICE -> {
                releaseWakeLock()
                stopForegroundCompat()
                stopSelf()
                return START_NOT_STICKY
            }
            else -> {
                val title = intent?.getStringExtra(EXTRA_TITLE) ?: "PR SRY"
                val content = intent?.getStringExtra(EXTRA_CONTENT) ?: "Exécution active en arrière-plan"
                acquireWakeLockIfNeeded()
                val notification = buildNotification(title, content)
                startForegroundCompat(notification)
                return START_NOT_STICKY
            }
        }
    }

    override fun onDestroy() {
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
            // Safe 60-minute max timeout so wake lock can never stay stuck indefinitely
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
                    description = "Maintient PR SRY actif lorsque l'écran est verrouillé."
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
        private const val ACTION_STOP_SERVICE = "com.example.action.RUNNER_STOP_SERVICE"
        private const val ACTION_STOP_FROM_NOTIF = "com.example.action.RUNNER_STOP_FROM_NOTIF"
        private const val EXTRA_TITLE = "extra_title"
        private const val EXTRA_CONTENT = "extra_content"

        private val _stopRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
        val stopRequests: SharedFlow<Unit> = _stopRequests.asSharedFlow()

        fun startOrUpdate(context: Context, title: String, content: String) {
            val intent = Intent(context, AutoRunnerForegroundService::class.java).apply {
                action = ACTION_START_OR_UPDATE
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_CONTENT, content)
            }
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            } catch (_: Exception) {
                // Gracefully ignore background start restrictions on newer OS versions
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
