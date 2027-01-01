package com.example.multiprocess

/**
 * Memory governor states emitted inside each isolated :wbX process.
 * - NONE: healthy RAM, run normally
 * - YIELD: low RAM detected persistently -> pause & optionally blank Instagram WebView
 * - RELEASE: RAM recovered persistently -> restore Instagram WebView & resume
 */
enum class MemGovState(val label: String) {
    NONE("RAM OK"),
    YIELD("RAM basse · pause"),
    RELEASE("RAM rétablie");

    companion object {
        fun fromName(raw: String?): MemGovState =
            entries.firstOrNull { it.name == raw } ?: NONE
    }
}

/**
 * Anti-oscillation memory governor (`MemGov`) preventing out-of-memory kills when
 * running up to 4 Chromium processes (~250–400 MB RAM each) concurrently.
 *
 * Pure Kotlin state machine (zero Android dependencies inside logic) for deterministic unit tests.
 */
class MemGov(
    val slotIndex: Int,
    private val badSamplesThreshold: Int = BAD_SAMPLES,
    private val calmDurationMs: Long = CALM_MS,
    private val minHoldDurationMs: Long = MIN_HOLD_MS,
    private val lowRamMb: Int = LOW_RAM_MB,
    private val recoverRamMb: Int = RECOVER_RAM_MB,
) {
    private var badSamples = 0
    private var yielding = false
    private var yieldStartedAtMs = 0L
    private var calmSinceMs = 0L
    private var lastState: MemGovState = MemGovState.NONE

    val currentState: MemGovState get() = lastState
    val isYielding: Boolean get() = yielding

    /**
     * Records a memory sample and returns the resulting governor signal.
     * Slots 2..4 yield proactively when 3+ bots are active and RAM dips below threshold;
     * Slot 1 (Principal) only yields under severe RAM pressure.
     */
    fun sample(
        availRamMb: Int,
        isLowMemory: Boolean,
        activeBotsCount: Int,
        nowMs: Long,
    ): MemGovState {
        val effectiveThreshold = when {
            slotIndex >= 2 && activeBotsCount >= 3 -> lowRamMb + 150
            slotIndex == 1 -> (lowRamMb - 120).coerceAtLeast(220)
            else -> lowRamMb
        }
        val effectiveRecover = effectiveThreshold + (recoverRamMb - lowRamMb).coerceAtLeast(150)

        val underPressure = isLowMemory || availRamMb <= effectiveThreshold
        val healthy = !isLowMemory && availRamMb >= effectiveRecover

        if (!yielding) {
            if (underPressure) {
                badSamples++
                if (badSamples >= badSamplesThreshold) {
                    yielding = true
                    yieldStartedAtMs = nowMs
                    calmSinceMs = 0L
                    lastState = MemGovState.YIELD
                    return MemGovState.YIELD
                }
            } else {
                badSamples = 0
            }
            lastState = MemGovState.NONE
            return MemGovState.NONE
        }

        // Currently yielding: apply MIN_HOLD_MS + CALM_MS hysteresis before releasing
        if (healthy) {
            if (calmSinceMs == 0L) calmSinceMs = nowMs
            val heldLongEnough = (nowMs - yieldStartedAtMs) >= minHoldDurationMs
            val calmLongEnough = (nowMs - calmSinceMs) >= calmDurationMs
            if (heldLongEnough && calmLongEnough) {
                yielding = false
                badSamples = 0
                calmSinceMs = 0L
                lastState = MemGovState.RELEASE
                return MemGovState.RELEASE
            }
        } else {
            calmSinceMs = 0L
        }

        lastState = MemGovState.YIELD
        return MemGovState.YIELD
    }

    /**
     * Immediate pressure signal from ComponentCallbacks2.onTrimMemory / onLowMemory.
     */
    fun notifyTrimMemory(isCritical: Boolean, nowMs: Long): MemGovState {
        badSamples = if (isCritical) badSamplesThreshold else (badSamples + 1).coerceAtMost(badSamplesThreshold)
        calmSinceMs = 0L
        if (!yielding && badSamples >= badSamplesThreshold) {
            yielding = true
            yieldStartedAtMs = nowMs
            lastState = MemGovState.YIELD
        }
        return lastState
    }

    fun reset() {
        badSamples = 0
        yielding = false
        yieldStartedAtMs = 0L
        calmSinceMs = 0L
        lastState = MemGovState.NONE
    }

    companion object {
        const val BAD_SAMPLES = 3
        const val CALM_MS = 15_000L
        const val MIN_HOLD_MS = 12_000L
        const val LOW_RAM_MB = 450
        const val RECOVER_RAM_MB = 650
    }
}
