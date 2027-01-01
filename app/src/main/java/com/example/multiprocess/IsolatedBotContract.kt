package com.example.multiprocess

import android.app.Activity
import android.app.Service
import android.content.Context
import android.content.Intent
import com.example.service.WebBot1
import com.example.service.WebBot2
import com.example.service.WebBot3
import com.example.service.WebBot4

/**
 * Overlay rendering modes for keeping background WebViews alive without being frozen by Chromium.
 */
enum class IsolatedOverlayMode(val key: String, val label: String) {
    INVISIBLE_FULL("full", "Invisible · taille réelle"),
    MINI_1PX("mini", "Mini · 1 px (éco RAM)");

    companion object {
        fun fromKey(raw: String?): IsolatedOverlayMode =
            entries.firstOrNull { it.key == raw } ?: INVISIBLE_FULL
    }
}

enum class IsolatedBotRunState(val label: String) {
    STOPPED("Arrêté"),
    RUNNING("Actif"),
    PAUSED("En pause"),
    MANUAL("Manuel"),
    MEM_YIELD("RAM basse"),
    ERROR("Erreur");

    companion object {
        fun fromName(raw: String?): IsolatedBotRunState =
            entries.firstOrNull { it.name == raw } ?: STOPPED
    }
}

data class IsolatedSlotSnapshot(
    val slotIndex: Int,
    val label: String = IsolatedBotContract.defaultLabelFor(slotIndex),
    val processSuffix: String = IsolatedBotContract.processSuffixFor(slotIndex),
    val dataDirSuffix: String = IsolatedBotContract.dataDirSuffixFor(slotIndex),
    val pid: Int = 0,
    val isolated: Boolean = false,
    val runState: IsolatedBotRunState = IsolatedBotRunState.STOPPED,
    val tasksDone: Int = 0,
    val tasksTarget: Int = 45,
    val prConnected: Boolean = false,
    val igConnected: Boolean = false,
    val manualActive: Boolean = false,
    val memFreeMb: Int = 0,
    val memGovState: MemGovState = MemGovState.NONE,
    val overlayMode: IsolatedOverlayMode = IsolatedOverlayMode.INVISIBLE_FULL,
    val overlayAttached: Boolean = false,
    val statusMessage: String = "Prêt (isolé)",
    val lastHeartbeatMs: Long = 0L,
    val recentLogs: List<String> = emptyList(),
) {
    val isPrincipal: Boolean get() = slotIndex == 1
    val isActive: Boolean get() = runState == IsolatedBotRunState.RUNNING || runState == IsolatedBotRunState.MEM_YIELD
    val isReady: Boolean get() = prConnected && igConnected
}

/**
 * Shared Intent / Broadcast IPC contract between MainActivity (main UI process)
 * and the 4 isolated bot processes (:wb1, :wb2, :wb3, :wb4).
 */
object IsolatedBotContract {
    const val MIN_SLOT_INDEX = 1
    const val MAX_SLOT_INDEX = 4
    val ALL_SLOTS: List<Int> = listOf(1, 2, 3, 4)

    const val SUFFIX_MAIN_UI = "main_ui"
    const val BRAIN_HOST = "webbrain.local"
    const val BRAIN_URL = "https://webbrain.local/brain.html"

    // Commands (UI -> :wbX Service)
    const val ACTION_START = "com.example.multiprocess.ACTION_START"
    const val ACTION_STOP = "com.example.multiprocess.ACTION_STOP"
    const val ACTION_PAUSE = "com.example.multiprocess.ACTION_PAUSE"
    const val ACTION_RESUME = "com.example.multiprocess.ACTION_RESUME"
    const val ACTION_UPDATE = "com.example.multiprocess.ACTION_UPDATE"
    const val ACTION_CLEAR_ALL = "com.example.multiprocess.ACTION_CLEAR_ALL"
    const val ACTION_PING = "com.example.multiprocess.ACTION_PING"

    // State broadcast (:wbX Service -> UI)
    const val ACTION_STATE = "com.example.multiprocess.STATE_ACTION"

    // Extras
    const val EXTRA_SLOT_INDEX = "slot_index"
    const val EXTRA_LABEL = "label"
    const val EXTRA_RUN_STATE = "run_state"
    const val EXTRA_PROCESS_SUFFIX = "process_suffix"
    const val EXTRA_DATA_DIR_SUFFIX = "data_dir_suffix"
    const val EXTRA_PID = "pid"
    const val EXTRA_ISOLATED = "isolated"
    const val EXTRA_TASKS_DONE = "tasks_done"
    const val EXTRA_TASKS_TARGET = "tasks_target"
    const val EXTRA_PR_CONNECTED = "pr_connected"
    const val EXTRA_IG_CONNECTED = "ig_connected"
    const val EXTRA_MANUAL_ACTIVE = "manual_active"
    const val EXTRA_MEM_FREE_MB = "mem_free_mb"
    const val EXTRA_MEM_STATE = "mem_state"
    const val EXTRA_OVERLAY_MODE = "overlay_mode"
    const val EXTRA_OVERLAY_ATTACHED = "overlay_attached"
    const val EXTRA_STATUS_MESSAGE = "status_message"
    const val EXTRA_HEARTBEAT_MS = "heartbeat_ms"
    const val EXTRA_RECENT_LOGS = "recent_logs"
    const val EXTRA_ACTIVE_BOTS_COUNT = "active_bots_count"
    const val EXTRA_INITIAL_SITE = "initial_site"
    const val EXTRA_ALLOW_FOLLOW = "allow_follow"
    const val EXTRA_ALLOW_LIKE = "allow_like"
    const val EXTRA_DATA_SAVER = "data_saver"

    fun clampSlot(index: Int): Int = index.coerceIn(MIN_SLOT_INDEX, MAX_SLOT_INDEX)

    fun processSuffixFor(index: Int): String = ":wb${clampSlot(index)}"

    fun dataDirSuffixFor(index: Int): String = "wb${clampSlot(index)}"

    fun defaultLabelFor(index: Int): String = when (clampSlot(index)) {
        1 -> "Compte 1 (Principal)"
        else -> "Compte ${clampSlot(index)}"
    }

    /**
     * Maps the Linux process name to its strictly isolated Chromium data directory suffix.
     */
    fun dataDirectorySuffixForProcess(processName: String?): String {
        val slot = parseSlotFromProcessName(processName)
        return if (slot != null) dataDirSuffixFor(slot) else SUFFIX_MAIN_UI
    }

    fun parseSlotFromProcessName(processName: String?): Int? {
        if (processName.isNullOrBlank()) return null
        val suffix = processName.substringAfterLast(':', missingDelimiterValue = "")
        return when (suffix) {
            "wb1" -> 1
            "wb2" -> 2
            "wb3" -> 3
            "wb4" -> 4
            else -> null
        }
    }

    fun serviceClassFor(index: Int): Class<out Service> = when (clampSlot(index)) {
        1 -> WebBot1::class.java
        2 -> WebBot2::class.java
        3 -> WebBot3::class.java
        else -> WebBot4::class.java
    }

    fun activityClassFor(index: Int): Class<out Activity> = when (clampSlot(index)) {
        1 -> WebBrowser1::class.java
        2 -> WebBrowser2::class.java
        3 -> WebBrowser3::class.java
        else -> WebBrowser4::class.java
    }

    fun buildStateBroadcast(context: Context, snapshot: IsolatedSlotSnapshot): Intent =
        Intent(ACTION_STATE).apply {
            setPackage(context.packageName)
            putExtra(EXTRA_SLOT_INDEX, snapshot.slotIndex)
            putExtra(EXTRA_LABEL, snapshot.label)
            putExtra(EXTRA_PROCESS_SUFFIX, snapshot.processSuffix)
            putExtra(EXTRA_DATA_DIR_SUFFIX, snapshot.dataDirSuffix)
            putExtra(EXTRA_PID, snapshot.pid)
            putExtra(EXTRA_ISOLATED, snapshot.isolated)
            putExtra(EXTRA_RUN_STATE, snapshot.runState.name)
            putExtra(EXTRA_TASKS_DONE, snapshot.tasksDone)
            putExtra(EXTRA_TASKS_TARGET, snapshot.tasksTarget)
            putExtra(EXTRA_PR_CONNECTED, snapshot.prConnected)
            putExtra(EXTRA_IG_CONNECTED, snapshot.igConnected)
            putExtra(EXTRA_MANUAL_ACTIVE, snapshot.manualActive)
            putExtra(EXTRA_MEM_FREE_MB, snapshot.memFreeMb)
            putExtra(EXTRA_MEM_STATE, snapshot.memGovState.name)
            putExtra(EXTRA_OVERLAY_MODE, snapshot.overlayMode.key)
            putExtra(EXTRA_OVERLAY_ATTACHED, snapshot.overlayAttached)
            putExtra(EXTRA_STATUS_MESSAGE, snapshot.statusMessage)
            putExtra(EXTRA_HEARTBEAT_MS, snapshot.lastHeartbeatMs)
            putStringArrayListExtra(EXTRA_RECENT_LOGS, ArrayList(snapshot.recentLogs.takeLast(8)))
        }

    fun parseStateBroadcast(intent: Intent?): IsolatedSlotSnapshot? {
        if (intent == null || intent.action != ACTION_STATE) return null
        val slot = intent.getIntExtra(EXTRA_SLOT_INDEX, -1)
        if (slot !in MIN_SLOT_INDEX..MAX_SLOT_INDEX) return null
        return IsolatedSlotSnapshot(
            slotIndex = slot,
            label = intent.getStringExtra(EXTRA_LABEL)?.takeIf { it.isNotBlank() }
                ?: defaultLabelFor(slot),
            processSuffix = intent.getStringExtra(EXTRA_PROCESS_SUFFIX)
                ?: processSuffixFor(slot),
            dataDirSuffix = intent.getStringExtra(EXTRA_DATA_DIR_SUFFIX)
                ?: dataDirSuffixFor(slot),
            pid = intent.getIntExtra(EXTRA_PID, 0),
            isolated = intent.getBooleanExtra(EXTRA_ISOLATED, false),
            runState = IsolatedBotRunState.fromName(intent.getStringExtra(EXTRA_RUN_STATE)),
            tasksDone = intent.getIntExtra(EXTRA_TASKS_DONE, 0),
            tasksTarget = intent.getIntExtra(EXTRA_TASKS_TARGET, 45),
            prConnected = intent.getBooleanExtra(EXTRA_PR_CONNECTED, false),
            igConnected = intent.getBooleanExtra(EXTRA_IG_CONNECTED, false),
            manualActive = intent.getBooleanExtra(EXTRA_MANUAL_ACTIVE, false),
            memFreeMb = intent.getIntExtra(EXTRA_MEM_FREE_MB, 0),
            memGovState = MemGovState.fromName(intent.getStringExtra(EXTRA_MEM_STATE)),
            overlayMode = IsolatedOverlayMode.fromKey(intent.getStringExtra(EXTRA_OVERLAY_MODE)),
            overlayAttached = intent.getBooleanExtra(EXTRA_OVERLAY_ATTACHED, false),
            statusMessage = intent.getStringExtra(EXTRA_STATUS_MESSAGE) ?: "Prêt",
            lastHeartbeatMs = intent.getLongExtra(EXTRA_HEARTBEAT_MS, 0L),
            recentLogs = intent.getStringArrayListExtra(EXTRA_RECENT_LOGS)?.toList().orEmpty(),
        )
    }

    fun buildSlotPrefsName(slotIndex: Int): String = "pr_sry_wb_state_${clampSlot(slotIndex)}"
}
