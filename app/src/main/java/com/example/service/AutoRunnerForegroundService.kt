package com.example.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.BitmapFactory
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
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
    private var wakeLockRenewAtMs: Long = 0L
    private var wifiLock: WifiManager.WifiLock? = null
    private var overlayController: SystemOverlayBubbleController? = null
    private var stateCollectJob: Job? = null
    private var runnerActive = false
    private var overlayRequested = false
    private var isForegrounded = false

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
                if (snapshot.isAppInForeground) {
                    overlayController?.hide()
                } else {
                    if (overlayRequested && Settings.canDrawOverlays(this@AutoRunnerForegroundService) &&
                        overlayController?.isShowing() != true
                    ) {
                        overlayController?.show()
                    }
                    overlayController?.update(snapshot)
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP_FROM_NOTIF -> {
                val wasActive = runnerActive
                runnerActive = false
                overlayRequested = false
                _stopRequests.tryEmit(Unit)
                overlayController?.hide()
                releaseWakeLock()
                stopForegroundCompat()
                if (wasActive) {
                    showCreatorSupportNotification(this)
                }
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
                isForegrounded = true
                val inFg = BubbleOverlayStateHub.state.value.isAppInForeground
                if (!inFg && Settings.canDrawOverlays(this)) {
                    overlayController?.show()
                } else {
                    overlayController?.hide()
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
            ACTION_STOP_RUNNER -> {
                runnerActive = false
                releaseWakeLock()
                val inFg = BubbleOverlayStateHub.state.value.isAppInForeground
                if (overlayRequested && Settings.canDrawOverlays(this)) {
                    startForegroundCompat(buildNotification("PR SRY · Bulle active", "En veille"))
                    isForegrounded = true
                    if (!inFg) {
                        overlayController?.show()
                    } else {
                        overlayController?.hide()
                    }
                } else {
                    overlayController?.hide()
                    stopForegroundCompat()
                    stopSelf()
                }
                return START_NOT_STICKY
            }
            else -> {
                runnerActive = true
                val showOverlay = intent?.getBooleanExtra(EXTRA_SHOW_OVERLAY, overlayRequested) ?: overlayRequested
                overlayRequested = showOverlay
                val title = intent?.getStringExtra(EXTRA_TITLE) ?: "PR SRY"
                val content = intent?.getStringExtra(EXTRA_CONTENT) ?: "Exécution active en arrière-plan"
                acquireWakeLockIfNeeded()
                val notif = buildNotification(title, content)
                if (!isForegrounded) {
                    startForegroundCompat(notif)
                    isForegrounded = true
                } else {
                    val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                    nm?.notify(NOTIFICATION_ID, notif)
                }
                val inFg = BubbleOverlayStateHub.state.value.isAppInForeground
                if (!inFg && overlayRequested && Settings.canDrawOverlays(this)) {
                    overlayController?.show()
                } else {
                    overlayController?.hide()
                }
                return START_REDELIVER_INTENT
            }
        }
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        // Android 15+ enforces a 6-hour dataSync foreground service limit.
        // Stop cleanly instead of crashing with RemoteServiceException and inform the user.
        runnerActive = false
        _stopRequests.tryEmit(Unit)
        releaseWakeLock()
        stopForegroundCompat()
        stopSelf(startId)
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
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (_: SecurityException) {
            isForegrounded = false
        } catch (_: IllegalStateException) {
            isForegrounded = false
        }
    }

    private fun stopForegroundCompat() {
        isForegrounded = false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
    }

    private fun acquireWakeLockIfNeeded() {
        val now = android.os.SystemClock.elapsedRealtime()
        val shouldRenew = wakeLock?.isHeld != true || now >= wakeLockRenewAtMs
        if (shouldRenew) {
            try {
                if (wakeLock == null) {
                    val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
                    wakeLock = pm?.newWakeLock(
                        PowerManager.PARTIAL_WAKE_LOCK,
                        "PRSRY::RunnerWakeLock",
                    )?.apply {
                        setReferenceCounted(false)
                    }
                }
                // Rolling 4-hour acquisition renewed well before expiration so long screen-off runs stay alive
                wakeLock?.acquire(4 * 60 * 60 * 1000L)
                wakeLockRenewAtMs = now + (3 * 60 * 60 * 1000L)
            } catch (_: Exception) {
                // Safe fallback if WakeLock is unavailable
            }
        }
        try {
            if (wifiLock?.isHeld != true) {
                val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                @Suppress("DEPRECATION")
                val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                } else {
                    WifiManager.WIFI_MODE_FULL_HIGH_PERF
                }
                wifiLock = wm?.createWifiLock(mode, "PRSRY::RunnerWifiLock")?.apply {
                    setReferenceCounted(false)
                    acquire()
                }
            }
        } catch (_: Exception) {
            // Safe fallback if WifiLock is unavailable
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
        wakeLockRenewAtMs = 0L
        try {
            if (wifiLock?.isHeld == true) {
                wifiLock?.release()
            }
        } catch (_: Exception) {
            // Safe cleanup
        }
        wifiLock = null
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
        private const val CREATOR_CHANNEL_ID = "pr_creator_support_channel"
        private const val CREATOR_NOTIF_ID = 4103

        private const val ACTION_START_OR_UPDATE = "com.example.action.RUNNER_UPDATE"
        private const val ACTION_STOP_RUNNER = "com.example.action.RUNNER_STOP_ONLY"
        private const val ACTION_SHOW_OVERLAY = "com.example.action.SHOW_OVERLAY"
        private const val ACTION_HIDE_OVERLAY = "com.example.action.HIDE_OVERLAY"
        private const val ACTION_STOP_SERVICE = "com.example.action.RUNNER_STOP_SERVICE"
        private const val ACTION_STOP_FROM_NOTIF = "com.example.action.RUNNER_STOP_FROM_NOTIF"
        private const val EXTRA_TITLE = "extra_title"
        private const val EXTRA_CONTENT = "extra_content"
        private const val EXTRA_SHOW_OVERLAY = "extra_show_overlay"

        fun showCreatorSupportNotification(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                return
            }
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                nm.getNotificationChannel(CREATOR_CHANNEL_ID) == null
            ) {
                val channel = NotificationChannel(
                    CREATOR_CHANNEL_ID,
                    "Soutien du créateur",
                    NotificationManager.IMPORTANCE_DEFAULT,
                ).apply {
                    description = "Petite notification pour suivre et soutenir le créateur après l'arrêt."
                }
                nm.createNotificationChannel(channel)
            }

            val fbIntent = Intent(Intent.ACTION_VIEW, Uri.parse(CreatorLinks.FACEBOOK_URL)).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            val fbPending = PendingIntent.getActivity(
                context,
                4104,
                fbIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

            val avatarBitmap = try {
                BitmapFactory.decodeResource(context.resources, R.drawable.creator_profile_avatar)
            } catch (_: Exception) {
                null
            }

            val notification = NotificationCompat.Builder(context, CREATOR_CHANNEL_ID)
                .setSmallIcon(R.mipmap.ic_launcher)
                .apply {
                    if (avatarBitmap != null) setLargeIcon(avatarBitmap)
                }
                .setContentTitle(context.getString(R.string.creator_support_notif_title))
                .setContentText(context.getString(R.string.creator_support_notif_body))
                .setStyle(
                    NotificationCompat.BigTextStyle()
                        .bigText(context.getString(R.string.creator_support_dialog_body))
                )
                .setAutoCancel(true)
                .setContentIntent(fbPending)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .addAction(
                    android.R.drawable.ic_menu_share,
                    context.getString(R.string.creator_support_follow_cta),
                    fbPending,
                )
                .build()

            try {
                nm.notify(CREATOR_NOTIF_ID, notification)
            } catch (_: Exception) {
                // Ignore if notification posting is restricted by system
            }
        }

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

