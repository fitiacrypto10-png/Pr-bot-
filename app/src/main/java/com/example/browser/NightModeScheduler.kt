package com.example.browser

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

enum class NightModeStatus {
    DISABLED,
    ARMED_WAITING,
    PRE_WINDOW_WAITING,
    WAITING_ONLINE,
    ACTIVE,
    MISSED_WINDOW,
    STOPPED_FOR_TONIGHT,
}

data class NightModeDecision(
    val status: NightModeStatus,
    val nightKey: String?,
    val isInActivationWindow: Boolean,
    val shouldMarkOnlineWindow: Boolean,
    val shouldBeNightActive: Boolean,
    val shouldAutoStart: Boolean,
    val shouldStopForMorning: Boolean,
    val newActivatedNightKey: String,
    val statusLabel: String,
)

/**
 * Pure schedule & activation-window evaluator for PR SRY Mode Nuit:
 * - Target start hour: 23:00
 * - Online/activation window: 22:00 .. 01:00 (starts at 23:00, catches late online reconnect until 00:59)
 * - Cutoff after 01:00: if NOT activated between 23:00 and 00:59, stays OFF for the rest of that night
 * - End hour: 06:00 (cleanly stops if it was active for that night)
 */
object NightModeScheduler {
    const val PRE_WINDOW_START_HOUR = 22 // 22h00
    const val START_HOUR = 23            // 23h00
    const val ACTIVATION_CUTOFF_HOUR = 1 // 01h00
    const val END_HOUR = 6               // 06h00

    private fun formatDateKey(cal: Calendar): String {
        val formatter = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        formatter.timeZone = cal.timeZone
        return formatter.format(cal.time)
    }

    fun computeNightKey(now: Calendar = Calendar.getInstance()): String? {
        val hour = now.get(Calendar.HOUR_OF_DAY)
        return when {
            hour >= PRE_WINDOW_START_HOUR -> formatDateKey(now)
            hour < END_HOUR -> {
                val prev = (now.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, -1) }
                formatDateKey(prev)
            }
            else -> null
        }
    }

    fun evaluate(
        now: Calendar = Calendar.getInstance(),
        featureEnabled: Boolean,
        isOnline: Boolean,
        canRunAccounts: Boolean,
        isRunnerRunning: Boolean,
        isNightCurrentlyRunning: Boolean,
        activatedNightKey: String,
        manuallyStoppedNightKey: String,
    ): NightModeDecision {
        val nightKey = computeNightKey(now)
        val hour = now.get(Calendar.HOUR_OF_DAY)

        if (!featureEnabled) {
            return NightModeDecision(
                status = NightModeStatus.DISABLED,
                nightKey = nightKey,
                isInActivationWindow = false,
                shouldMarkOnlineWindow = false,
                shouldBeNightActive = false,
                shouldAutoStart = false,
                shouldStopForMorning = false,
                newActivatedNightKey = activatedNightKey,
                statusLabel = "Désactivé",
            )
        }

        // Daytime (06:00 .. 21:59)
        if (nightKey == null) {
            val stopMorning = isNightCurrentlyRunning
            return NightModeDecision(
                status = NightModeStatus.ARMED_WAITING,
                nightKey = null,
                isInActivationWindow = false,
                shouldMarkOnlineWindow = false,
                shouldBeNightActive = false,
                shouldAutoStart = false,
                shouldStopForMorning = stopMorning,
                newActivatedNightKey = activatedNightKey,
                statusLabel = "Armé · 23h00 → 06h00",
            )
        }

        val inPreOrActivationWindow = hour >= PRE_WINDOW_START_HOUR || hour < ACTIVATION_CUTOFF_HOUR
        val markOnlineWindow = inPreOrActivationWindow && isOnline

        // Case 1: Tonight's Night Mode was ALREADY legitimately activated (between 23:00 and 00:59)
        if (activatedNightKey == nightKey) {
            if (manuallyStoppedNightKey == nightKey) {
                return NightModeDecision(
                    status = NightModeStatus.STOPPED_FOR_TONIGHT,
                    nightKey = nightKey,
                    isInActivationWindow = false,
                    shouldMarkOnlineWindow = markOnlineWindow,
                    shouldBeNightActive = false,
                    shouldAutoStart = false,
                    shouldStopForMorning = false,
                    newActivatedNightKey = activatedNightKey,
                    statusLabel = "Arrêté pour cette nuit",
                )
            }
            return NightModeDecision(
                status = NightModeStatus.ACTIVE,
                nightKey = nightKey,
                isInActivationWindow = hour == START_HOUR || hour < ACTIVATION_CUTOFF_HOUR,
                shouldMarkOnlineWindow = markOnlineWindow,
                shouldBeNightActive = true,
                shouldAutoStart = !isRunnerRunning && isOnline && canRunAccounts,
                shouldStopForMorning = false,
                newActivatedNightKey = nightKey,
                statusLabel = "Actif · fin auto à 06h00",
            )
        }

        // Case 2: 22:00 .. 22:59 — Pre-start online check window, waiting for 23:00
        if (hour == PRE_WINDOW_START_HOUR) {
            val label = if (isOnline) {
                "En ligne · début auto à 23h00"
            } else {
                "Hors ligne · en attente de 23h00"
            }
            return NightModeDecision(
                status = NightModeStatus.PRE_WINDOW_WAITING,
                nightKey = nightKey,
                isInActivationWindow = true,
                shouldMarkOnlineWindow = markOnlineWindow,
                shouldBeNightActive = false,
                shouldAutoStart = false,
                shouldStopForMorning = false,
                newActivatedNightKey = activatedNightKey,
                statusLabel = label,
            )
        }

        // Case 3: 23:00 .. 00:59 — Active launch window (between 11 PM and 1 AM)
        if (hour == START_HOUR || hour < ACTIVATION_CUTOFF_HOUR) {
            if (manuallyStoppedNightKey == nightKey) {
                return NightModeDecision(
                    status = NightModeStatus.STOPPED_FOR_TONIGHT,
                    nightKey = nightKey,
                    isInActivationWindow = true,
                    shouldMarkOnlineWindow = markOnlineWindow,
                    shouldBeNightActive = false,
                    shouldAutoStart = false,
                    shouldStopForMorning = false,
                    newActivatedNightKey = activatedNightKey,
                    statusLabel = "Arrêté pour cette nuit",
                )
            }
            if (!isOnline || !canRunAccounts) {
                val waitingLabel = if (!isOnline) {
                    "Hors ligne · attente connexion (avant 01h00)"
                } else {
                    "Connectez vos comptes (fenêtre jusqu'à 01h00)"
                }
                return NightModeDecision(
                    status = NightModeStatus.WAITING_ONLINE,
                    nightKey = nightKey,
                    isInActivationWindow = true,
                    shouldMarkOnlineWindow = false,
                    shouldBeNightActive = false,
                    shouldAutoStart = false,
                    shouldStopForMorning = false,
                    newActivatedNightKey = activatedNightKey,
                    statusLabel = waitingLabel,
                )
            }
            return NightModeDecision(
                status = NightModeStatus.ACTIVE,
                nightKey = nightKey,
                isInActivationWindow = true,
                shouldMarkOnlineWindow = true,
                shouldBeNightActive = true,
                shouldAutoStart = !isRunnerRunning,
                shouldStopForMorning = false,
                newActivatedNightKey = nightKey,
                statusLabel = "Actif · fin auto à 06h00",
            )
        }

        // Case 4: 01:00 .. 05:59 AND NOT activated before 01:00 -> stay OFF!
        return NightModeDecision(
            status = NightModeStatus.MISSED_WINDOW,
            nightKey = nightKey,
            isInActivationWindow = false,
            shouldMarkOnlineWindow = false,
            shouldBeNightActive = false,
            shouldAutoStart = false,
            shouldStopForMorning = false,
            newActivatedNightKey = activatedNightKey,
            statusLabel = "Inactif (fenêtre 23h–01h manquée)",
        )
    }
}
