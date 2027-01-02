package com.example.multiprocess

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import androidx.core.content.ContextCompat
import com.example.domain.SiteTarget
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Main UI process IPC controller communicating with the 4 isolated bot processes
 * (:wb1, :wb2, :wb3, :wb4) exclusively via Intents and private Broadcasts.
 */
class MultiProcessBotController(context: Context) {

    private val appCtx = context.applicationContext
    private var receiverRegistered = false

    private val _slots = MutableStateFlow(
        IsolatedBotContract.ALL_SLOTS.associateWith { slot ->
            IsolatedSlotSnapshot(
                slotIndex = slot,
                label = IsolatedBotContract.defaultLabelFor(slot),
                isolated = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P,
            )
        },
    )
    val slots: StateFlow<Map<Int, IsolatedSlotSnapshot>> = _slots.asStateFlow()

    private val _overlayMode = MutableStateFlow(IsolatedOverlayMode.INVISIBLE_FULL)
    val overlayMode: StateFlow<IsolatedOverlayMode> = _overlayMode.asStateFlow()

    private val stateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val snapshot = IsolatedBotContract.parseStateBroadcast(intent) ?: return
            _slots.update { current ->
                current + (snapshot.slotIndex to snapshot)
            }
        }
    }

    fun register() {
        if (receiverRegistered) return
        try {
            val filter = IntentFilter(IsolatedBotContract.ACTION_STATE)
            ContextCompat.registerReceiver(
                appCtx,
                stateReceiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            receiverRegistered = true
        } catch (_: Throwable) {
            receiverRegistered = false
        }
        pingRunningSlotsOnly()
    }

    fun unregister() {
        if (!receiverRegistered) return
        try {
            appCtx.unregisterReceiver(stateReceiver)
        } catch (_: Throwable) {
        }
        receiverRegistered = false
    }

    fun setOverlayMode(mode: IsolatedOverlayMode) {
        _overlayMode.value = mode
        IsolatedBotContract.ALL_SLOTS.forEach { slot ->
            sendCommand(slot, IsolatedBotContract.ACTION_UPDATE, startForegroundIfNeeded = false)
        }
    }

    fun pingRunningSlotsOnly() {
        IsolatedBotContract.ALL_SLOTS.forEach { slot ->
            val wasRunning = try {
                appCtx.getSharedPreferences(IsolatedBotContract.buildSlotPrefsName(slot), Context.MODE_PRIVATE)
                    .getBoolean("running", false)
            } catch (_: Throwable) {
                false
            }
            if (wasRunning) {
                sendCommand(slot, IsolatedBotContract.ACTION_PING, startForegroundIfNeeded = false)
            }
        }
    }

    fun pingAll() {
        IsolatedBotContract.ALL_SLOTS.forEach { slot ->
            sendCommand(slot, IsolatedBotContract.ACTION_PING, startForegroundIfNeeded = false)
        }
    }

    fun startSlot(slotIndex: Int, dataSaver: Boolean = true) {
        val activeCount = (_slots.value.values.count { it.isActive } + 1).coerceIn(1, 4)
        sendCommand(
            slotIndex = slotIndex,
            action = IsolatedBotContract.ACTION_START,
            startForegroundIfNeeded = true,
            activeBotsCount = activeCount,
            dataSaver = dataSaver,
        )
    }

    fun pauseSlot(slotIndex: Int) {
        sendCommand(slotIndex, IsolatedBotContract.ACTION_PAUSE, startForegroundIfNeeded = false)
    }

    fun resumeSlot(slotIndex: Int) {
        val activeCount = (_slots.value.values.count { it.isActive } + 1).coerceIn(1, 4)
        sendCommand(
            slotIndex = slotIndex,
            action = IsolatedBotContract.ACTION_RESUME,
            startForegroundIfNeeded = true,
            activeBotsCount = activeCount,
        )
    }

    fun stopSlot(slotIndex: Int) {
        sendCommand(slotIndex, IsolatedBotContract.ACTION_STOP, startForegroundIfNeeded = false)
    }

    fun clearSlot(slotIndex: Int) {
        sendCommand(slotIndex, IsolatedBotContract.ACTION_CLEAR_ALL, startForegroundIfNeeded = false)
    }

    fun startAllSlots(dataSaver: Boolean = true) {
        val count = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) 4 else 1
        IsolatedBotContract.ALL_SLOTS.take(count).forEach { slot ->
            sendCommand(
                slotIndex = slot,
                action = IsolatedBotContract.ACTION_START,
                startForegroundIfNeeded = true,
                activeBotsCount = count,
                dataSaver = dataSaver,
            )
        }
    }

    fun stopAllSlots() {
        IsolatedBotContract.ALL_SLOTS.forEach { slot ->
            sendCommand(slot, IsolatedBotContract.ACTION_STOP, startForegroundIfNeeded = false)
        }
    }

    fun openBrowserForSlot(context: Context, slotIndex: Int, site: SiteTarget = SiteTarget.PR_SOCIAL) {
        val clamped = IsolatedBotContract.clampSlot(slotIndex)
        val label = _slots.value[clamped]?.label ?: IsolatedBotContract.defaultLabelFor(clamped)
        val intent = Intent(context, IsolatedBotContract.activityClassFor(clamped)).apply {
            putExtra(IsolatedBotContract.EXTRA_SLOT_INDEX, clamped)
            putExtra(IsolatedBotContract.EXTRA_LABEL, label)
            putExtra(IsolatedBotContract.EXTRA_INITIAL_SITE, site.name)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(intent)
        } catch (_: Throwable) {
        }
    }

    private fun sendCommand(
        slotIndex: Int,
        action: String,
        startForegroundIfNeeded: Boolean,
        activeBotsCount: Int = _slots.value.values.count { it.isActive }.coerceIn(1, 4),
        dataSaver: Boolean = true,
    ) {
        val clamped = IsolatedBotContract.clampSlot(slotIndex)
        val intent = Intent(appCtx, IsolatedBotContract.serviceClassFor(clamped)).apply {
            this.action = action
            putExtra(IsolatedBotContract.EXTRA_SLOT_INDEX, clamped)
            putExtra(IsolatedBotContract.EXTRA_LABEL, _slots.value[clamped]?.label ?: IsolatedBotContract.defaultLabelFor(clamped))
            putExtra(IsolatedBotContract.EXTRA_OVERLAY_MODE, _overlayMode.value.key)
            putExtra(IsolatedBotContract.EXTRA_ACTIVE_BOTS_COUNT, activeBotsCount)
            putExtra(IsolatedBotContract.EXTRA_DATA_SAVER, dataSaver)
        }
        try {
            if (startForegroundIfNeeded && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                appCtx.startForegroundService(intent)
            } else {
                appCtx.startService(intent)
            }
        } catch (_: Throwable) {
            // Safely ignore background restriction errors
        }
    }
}
