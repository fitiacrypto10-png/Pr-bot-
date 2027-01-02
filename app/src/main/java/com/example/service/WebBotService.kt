package com.example.service

import android.app.ActivityManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.PrSryApplication
import com.example.R
import com.example.browser.AutoTaskEngine
import com.example.multiprocess.IsolatedBotContract
import com.example.multiprocess.IsolatedBotRunState
import com.example.multiprocess.IsolatedOverlayMode
import com.example.multiprocess.IsolatedSlotSnapshot
import com.example.multiprocess.MemGov
import com.example.multiprocess.MemGovState
import com.example.multiprocess.WebHost
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Isolated multi-process foreground service base class.
 *
 * Each concrete subclass (WebBot1..WebBot4) runs inside its own Linux process (:wb1..:wb4)
 * with its own JVM memory, WebView data directory (wb1..wb4), CookieManager, and WebStorage.
 */
abstract class WebBotService : Service() {

    abstract fun idx(): Int

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var host: WebHost
    private lateinit var engine: AutoTaskEngine
    private lateinit var memGov: MemGov
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private var watchdogJob: Job? = null
    private var stateCollectJob: Job? = null
    private var isForegrounded = false

    private var runState: IsolatedBotRunState = IsolatedBotRunState.STOPPED
    private var statusMessage: String = "Prêt (isolé)"
    private var activeBotsCountHint: Int = 1
    private var allowFollow: Boolean = true
    private var allowLike: Boolean = true
    private var customLabel: String = ""
    private var pausedBeforeManual: Boolean = false
    private var tasksDone: Int = 0
    private var tasksTarget: Int = AutoTaskEngine.CYCLE_TOTAL_TASKS

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val slot = idx()
        customLabel = IsolatedBotContract.defaultLabelFor(slot)
        ensureChannel()
        memGov = MemGov(slotIndex = slot)
        host = WebHost.get(this, slot)
        engine = AutoTaskEngine(
            context = this,
            scope = serviceScope,
            log = { _, source, _, message ->
                host.recordTick()
                host.appendLog("[$source] ${message.take(72)}")
            },
            onBlockedExternal = { _, url, _ ->
                host.appendLog("Bloqué : ${url.take(36)}")
            },
            onToast = { msg ->
                statusMessage = msg
                emitStateBroadcast()
            },
        )
        engine.isInstagramConnectedProvider = { host.isIgConnected }
        engine.isTikTokConnectedProvider = { false } // TikTok login disabled as requested
        engine.attachAccessor(host)

        host.onStateDirty = { emitStateBroadcast() }
        host.onSiteHttpAlert = { site, code, retry -> engine.reportSiteHttpAlert(site, code, retry) }
        host.onManualChanged = { manual ->
            if (manual) {
                pausedBeforeManual = (runState == IsolatedBotRunState.PAUSED)
                if (runState == IsolatedBotRunState.RUNNING) {
                    engine.pause()
                }
                runState = IsolatedBotRunState.MANUAL
                statusMessage = "Mode manuel (navigation ouverte)"
            } else {
                if (runState == IsolatedBotRunState.MANUAL) {
                    if (isSlotMarkedRunning() && !pausedBeforeManual) {
                        runState = IsolatedBotRunState.RUNNING
                        engine.resume()
                        statusMessage = "Reprise automatique"
                    } else {
                        runState = if (pausedBeforeManual) IsolatedBotRunState.PAUSED else IsolatedBotRunState.STOPPED
                        statusMessage = if (pausedBeforeManual) "En pause" else "Prêt (isolé)"
                    }
                }
            }
            emitStateBroadcast()
        }

        stateCollectJob = serviceScope.launch {
            engine.state.collect { runner ->
                tasksDone = runner.completedInSession
                tasksTarget = runner.maxTasksPerSession
                if (runState == IsolatedBotRunState.RUNNING && runner.lastDetail.isNotBlank()) {
                    statusMessage = runner.lastDetail
                }
                host.recordTick()
            }
        }

        startWatchdog()
        restoreAfterKillIfNeeded()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        intent?.getStringExtra(IsolatedBotContract.EXTRA_LABEL)?.takeIf { it.isNotBlank() }?.let {
            customLabel = it
        }
        if (intent?.hasExtra(IsolatedBotContract.EXTRA_ACTIVE_BOTS_COUNT) == true) {
            activeBotsCountHint = intent.getIntExtra(IsolatedBotContract.EXTRA_ACTIVE_BOTS_COUNT, 1).coerceIn(1, 4)
        }
        intent?.getStringExtra(IsolatedBotContract.EXTRA_OVERLAY_MODE)?.let { raw ->
            host.setOverlayMode(IsolatedOverlayMode.fromKey(raw))
        }
        if (intent?.hasExtra(IsolatedBotContract.EXTRA_DATA_SAVER) == true) {
            host.dataSaverEnabled = intent.getBooleanExtra(IsolatedBotContract.EXTRA_DATA_SAVER, true)
        }
        if (intent?.hasExtra(IsolatedBotContract.EXTRA_ALLOW_FOLLOW) == true) {
            allowFollow = intent.getBooleanExtra(IsolatedBotContract.EXTRA_ALLOW_FOLLOW, true)
        }
        if (intent?.hasExtra(IsolatedBotContract.EXTRA_ALLOW_LIKE) == true) {
            allowLike = intent.getBooleanExtra(IsolatedBotContract.EXTRA_ALLOW_LIKE, true)
        }

        when (intent?.action) {
            IsolatedBotContract.ACTION_PING -> {
                host.refreshCookieFlags()
                emitStateBroadcast()
                if (runState == IsolatedBotRunState.STOPPED && !host.manualActive) {
                    return START_NOT_STICKY
                }
                return START_STICKY
            }
            IsolatedBotContract.ACTION_UPDATE -> {
                if (runState == IsolatedBotRunState.RUNNING) {
                    host.ensureInitialized(attachOverlay = true)
                }
                host.refreshCookieFlags()
                emitStateBroadcast()
                return if (runState == IsolatedBotRunState.RUNNING) START_STICKY else START_NOT_STICKY
            }
            IsolatedBotContract.ACTION_CLEAR_ALL -> {
                engine.stop("Données effacées")
                saveRun(false)
                runState = IsolatedBotRunState.STOPPED
                host.ensureInitialized()
                host.clearAll()
                statusMessage = "Données du slot ${idx()} effacées"
                emitStateBroadcast()
                return START_NOT_STICKY
            }
            IsolatedBotContract.ACTION_PAUSE -> {
                engine.pause()
                runState = IsolatedBotRunState.PAUSED
                statusMessage = "En pause"
                saveRun(false)
                updateNotification()
                emitStateBroadcast()
                return START_STICKY
            }
            IsolatedBotContract.ACTION_RESUME -> {
                acquireWake()
                goForeground()
                host.ensureInitialized()
                host.refreshCookieFlags()
                runState = IsolatedBotRunState.RUNNING
                saveRun(true)
                engine.resume()
                statusMessage = "Actif"
                updateNotification()
                emitStateBroadcast()
                return START_STICKY
            }
            IsolatedBotContract.ACTION_STOP -> {
                stopBotCompletely()
                return START_NOT_STICKY
            }
            IsolatedBotContract.ACTION_START -> {
                startBot()
                return START_STICKY
            }
            else -> {
                if (isSlotMarkedRunning()) {
                    startBot()
                    return START_STICKY
                }
                emitStateBroadcast()
                return START_NOT_STICKY
            }
        }
    }

    private fun startBot() {
        acquireWake()
        goForeground()
        host.ensureInitialized()
        host.refreshCookieFlags()
        saveRun(true)
        memGov.reset()
        if (host.manualActive) {
            runState = IsolatedBotRunState.MANUAL
            statusMessage = "En attente (mode manuel ouvert)"
        } else {
            runState = IsolatedBotRunState.RUNNING
            statusMessage = "Démarrage isolé (:wb${idx()})…"
            engine.start()
        }
        updateNotification()
        emitStateBroadcast()
    }

    private fun stopBotCompletely() {
        saveRun(false)
        engine.stop("Arrêté")
        runState = IsolatedBotRunState.STOPPED
        statusMessage = "Arrêté"
        memGov.reset()
        host.memRestore()
        host.releaseOverlay()
        releaseWake()
        stopForegroundCompat()
        emitStateBroadcast()
        stopSelf()
    }

    private fun startWatchdog() {
        watchdogJob?.cancel()
        watchdogJob = serviceScope.launch {
            while (isActive) {
                delay(10_000L)
                heartbeatAndWatchdog()
            }
        }
    }

    private fun heartbeatAndWatchdog() {
        val now = System.currentTimeMillis()
        val memInfo = readMemoryInfo()
        val availMb = (memInfo.availMem / (1024L * 1024L)).toInt()

        if (runState == IsolatedBotRunState.RUNNING || runState == IsolatedBotRunState.MEM_YIELD) {
            val memState = memGov.sample(
                availRamMb = availMb,
                isLowMemory = memInfo.lowMemory,
                activeBotsCount = activeBotsCountHint,
                nowMs = SystemClock.elapsedRealtime(),
            )
            when (memState) {
                MemGovState.YIELD -> {
                    if (runState != IsolatedBotRunState.MEM_YIELD) {
                        runState = IsolatedBotRunState.MEM_YIELD
                        statusMessage = "Mémoire basse ($availMb Mo) — pause & décharge IG"
                        engine.pause()
                        host.memBlank()
                        updateNotification()
                    }
                }
                MemGovState.RELEASE -> {
                    if (runState == IsolatedBotRunState.MEM_YIELD) {
                        host.memRestore()
                        runState = IsolatedBotRunState.RUNNING
                        statusMessage = "Mémoire rétablie ($availMb Mo) — reprise"
                        engine.resume()
                        updateNotification()
                    }
                }
                MemGovState.NONE -> {}
            }

            // Watchdog freeze check (65s without any tick or brain heartbeat)
            if (runState == IsolatedBotRunState.RUNNING && !host.manualActive) {
                val sinceTick = now - maxOf(host.lastTickAtMs, host.brainAtMs)
                if (sinceTick > 65_000L) {
                    host.nudge()
                }
            }
            host.refreshCookieFlags()
        }
        emitStateBroadcast(availMb)
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (!::memGov.isInitialized) return
        val isCritical = level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL
        val state = memGov.notifyTrimMemory(isCritical, SystemClock.elapsedRealtime())
        if (state == MemGovState.YIELD && runState == IsolatedBotRunState.RUNNING) {
            runState = IsolatedBotRunState.MEM_YIELD
            statusMessage = "Alerte mémoire Android — mise en veille IG"
            engine.pause()
            host.memBlank()
            emitStateBroadcast()
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        if (!::memGov.isInitialized) return
        memGov.notifyTrimMemory(isCritical = true, nowMs = SystemClock.elapsedRealtime())
        if (runState == IsolatedBotRunState.RUNNING) {
            runState = IsolatedBotRunState.MEM_YIELD
            statusMessage = "Mémoire critique — mise en veille"
            engine.pause()
            host.memBlank()
            emitStateBroadcast()
        }
    }

    private fun readMemoryInfo(): ActivityManager.MemoryInfo {
        val info = ActivityManager.MemoryInfo()
        try {
            val am = getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            am?.getMemoryInfo(info)
        } catch (_: Throwable) {
        }
        return info
    }

    private fun saveRun(shouldRun: Boolean) {
        try {
            getSharedPreferences(IsolatedBotContract.buildSlotPrefsName(idx()), Context.MODE_PRIVATE)
                .edit()
                .putBoolean("running", shouldRun)
                .putString("label", customLabel)
                .apply()
        } catch (_: Throwable) {
        }
    }

    private fun isSlotMarkedRunning(): Boolean = try {
        getSharedPreferences(IsolatedBotContract.buildSlotPrefsName(idx()), Context.MODE_PRIVATE)
            .getBoolean("running", false)
    } catch (_: Throwable) {
        false
    }

    private fun restoreAfterKillIfNeeded() {
        if (isSlotMarkedRunning()) {
            host.appendLog("Reprise après arrêt système (:wb${idx()})")
            startBot()
        }
    }

    private fun emitStateBroadcast(availRamMb: Int = -1) {
        val memFree = if (availRamMb >= 0) {
            availRamMb
        } else {
            (readMemoryInfo().availMem / (1024L * 1024L)).toInt()
        }
        val snapshot = IsolatedSlotSnapshot(
            slotIndex = idx(),
            label = customLabel,
            processSuffix = IsolatedBotContract.processSuffixFor(idx()),
            dataDirSuffix = host.currentDataDirSuffix(),
            pid = Process.myPid(),
            isolated = PrSryApplication.isDataDirIsolated,
            runState = runState,
            tasksDone = tasksDone,
            tasksTarget = tasksTarget,
            prConnected = host.isPrConnected,
            igConnected = host.isIgConnected,
            manualActive = host.manualActive,
            memFreeMb = memFree,
            memGovState = memGov.currentState,
            overlayMode = host.overlayMode,
            overlayAttached = host.isOverlayAttached(),
            statusMessage = statusMessage,
            lastHeartbeatMs = System.currentTimeMillis(),
            recentLogs = host.recentLogsSnapshot(),
        )
        try {
            sendBroadcast(IsolatedBotContract.buildStateBroadcast(this, snapshot))
        } catch (_: Throwable) {
        }
    }

    private fun goForeground() {
        val notif = buildNotification()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    notifId(),
                    notif,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
                )
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(notifId(), notif)
            } else {
                startForeground(notifId(), notif)
            }
            isForegrounded = true
        } catch (_: Throwable) {
            isForegrounded = false
        }
    }

    private fun updateNotification() {
        if (!isForegrounded) return
        try {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            nm?.notify(notifId(), buildNotification())
        } catch (_: Throwable) {
        }
    }

    private fun stopForegroundCompat() {
        isForegrounded = false
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_REMOVE)
            } else {
                @Suppress("DEPRECATION")
                stopForeground(true)
            }
        } catch (_: Throwable) {
        }
    }

    private fun acquireWake() {
        try {
            if (wakeLock?.isHeld != true) {
                val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
                wakeLock = pm?.newWakeLock(
                    PowerManager.PARTIAL_WAKE_LOCK,
                    "PRSRY::WebBot${idx()}WakeLock",
                )?.apply {
                    setReferenceCounted(false)
                    acquire(4 * 60 * 60 * 1000L)
                }
            }
        } catch (_: Throwable) {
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
                wifiLock = wm?.createWifiLock(mode, "PRSRY::WebBot${idx()}WifiLock")?.apply {
                    setReferenceCounted(false)
                    acquire()
                }
            }
        } catch (_: Throwable) {
        }
    }

    private fun releaseWake() {
        try {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        } catch (_: Throwable) {
        }
        wakeLock = null
        try {
            if (wifiLock?.isHeld == true) wifiLock?.release()
        } catch (_: Throwable) {
        }
        wifiLock = null
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(
                        CHANNEL_ID,
                        "PR SRY multi-processus",
                        NotificationManager.IMPORTANCE_LOW,
                    ).apply {
                        description = "Maintient les comptes isolés (:wb1–:wb4) actifs en arrière-plan."
                        setShowBadge(false)
                    },
                )
            }
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            5100 + idx(),
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stopIntent = Intent(this, IsolatedBotContract.serviceClassFor(idx())).apply {
            action = IsolatedBotContract.ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            this,
            5200 + idx(),
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("$customLabel · :wb${idx()} (${runState.label})")
            .setContentText(statusMessage)
            .setContentIntent(openPending)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(android.R.drawable.ic_media_pause, "Arrêter", stopPending)
            .build()
    }

    private fun notifId(): Int = 5000 + idx()

    override fun onDestroy() {
        watchdogJob?.cancel()
        stateCollectJob?.cancel()
        serviceScope.cancel()
        engine.detachAccessor()
        host.releaseOverlay()
        releaseWake()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "pr_sry_multiprocess_run"
    }
}

class WebBot1 : WebBotService() { override fun idx(): Int = 1 }
class WebBot2 : WebBotService() { override fun idx(): Int = 2 }
class WebBot3 : WebBotService() { override fun idx(): Int = 3 }
class WebBot4 : WebBotService() { override fun idx(): Int = 4 }
