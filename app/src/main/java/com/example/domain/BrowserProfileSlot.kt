package com.example.domain

import android.webkit.CookieManager
import android.webkit.WebView
import androidx.webkit.Profile
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import org.json.JSONArray
import org.json.JSONObject

const val MULTI_SLOT_COUNT = 3

data class BrowserSlotDefinition(
    val id: Int,
    val shortCode: String,
    val defaultLabel: String,
    val profileName: String,
    val accentHex: String,
)

data class BrowserSlotSnapshot(
    val slotId: Int,
    val customLabel: String = "",
    val prConfirmed: Boolean = false,
    val igConfirmed: Boolean = false,
    val igUsername: String? = null,
    val balance: Double? = null,
    val todayCount: Int? = null,
    val validated: Int? = null,
    val verifying: Int? = null,
    val rejected: Int? = null,
    val completedInSession: Int = 0,
    val completedTotal: Int = 0,
    val cycleNumber: Int = 1,
    val cycleArmed: Boolean = true,
    val midPauseDoneInCycle: Boolean = false,
    val tasksSinceLastPrPause: Int = 0,
    val waitingForPrPauseAfter50: Boolean = false,
    val lastStatus: String = "",
    val pauseAnalysisJson: String = "",
    val prLastUrl: String = SiteTarget.PR_SOCIAL.homeUrl,
    val igLastUrl: String = SiteTarget.INSTAGRAM.homeUrl,
) {
    val definition: BrowserSlotDefinition
        get() = BrowserProfileSlots.definitionFor(slotId)

    val displayName: String
        get() = customLabel.trim().ifBlank { definition.defaultLabel }

    val shortCode: String
        get() = definition.shortCode

    val profileName: String
        get() = definition.profileName

    val connectedCount: Int
        get() = (if (prConfirmed) 1 else 0) + (if (igConfirmed) 1 else 0)

    val isFullyConnected: Boolean
        get() = prConfirmed && igConfirmed
}

data class BubbleSlotSummary(
    val id: Int,
    val shortCode: String,
    val label: String,
    val accentHex: String,
    val prConnected: Boolean,
    val igConnected: Boolean,
    val isActive: Boolean,
    val isActivated: Boolean = false,
    val isRunning: Boolean,
    val isPaused: Boolean,
    val completedInSession: Int,
    val igUsername: String? = null,
    val balance: Double? = null,
    val cooldownRemainingSec: Int = 0,
) {
    val isReady: Boolean get() = prConnected && igConnected
}

enum class RelayYieldReason(val label: String) {
    POST_TASK_COOLDOWN("Pause 6s"),
    NO_TASKS("Aucune tâche"),
    CYCLE_PAUSE("Pause 25 min"),
    RATE_LIMITED("Limite IG"),
}

data class RelayYieldEvent(
    val reason: RelayYieldReason,
    val waitMs: Long,
)

data class RelaySelection(
    val nextSlotId: Int,
    val waitMs: Long,
)

data class DeviceRamInfo(
    val totalGb: Double,
    val recommendedSlots: Int,
    val isLowRam: Boolean,
)

object RelayScheduler {
    /**
     * Picks the next ready browser slot using round-robin strictly after [currentSlotId].
     * - If another activated slot has cooldown expired (readyAtMs <= nowMs), switches immediately (waitMs = 0).
     * - Else if current slot is ready now, stays on it.
     * - Else picks the slot unlocking soonest so zero seconds are wasted.
     */
    fun pickNextSlot(
        currentSlotId: Int,
        activatedIds: Collection<Int>,
        readyAtMsMap: Map<Int, Long>,
        nowMs: Long,
    ): RelaySelection? {
        val sorted = activatedIds.filter { it in 1..MULTI_SLOT_COUNT }.distinct().sorted()
        if (sorted.isEmpty()) return null
        if (sorted.size == 1) {
            val only = sorted.first()
            val wait = ((readyAtMsMap[only] ?: 0L) - nowMs).coerceAtLeast(0L)
            return RelaySelection(only, wait)
        }

        val currentIdx = sorted.indexOf(currentSlotId).takeIf { it >= 0 } ?: -1
        val rotatedOthers = (1 until sorted.size).map { step ->
            sorted[(currentIdx + step) % sorted.size]
        }

        // 1. Prefer another activated slot already ready right now
        val immediatelyReady = rotatedOthers.firstOrNull { id ->
            (readyAtMsMap[id] ?: 0L) <= nowMs
        }
        if (immediatelyReady != null) {
            return RelaySelection(immediatelyReady, 0L)
        }

        // 2. Otherwise stay on current slot if it happens to be ready
        if (currentSlotId in sorted && (readyAtMsMap[currentSlotId] ?: 0L) <= nowMs) {
            return RelaySelection(currentSlotId, 0L)
        }

        // 3. All slots cooling down -> pick the one unlocking earliest (preferring others on tie)
        val orderedCandidates = if (currentSlotId in sorted) rotatedOthers + currentSlotId else sorted
        val soonest = orderedCandidates.minByOrNull { id -> (readyAtMsMap[id] ?: 0L) - nowMs } ?: sorted.first()
        val waitMs = ((readyAtMsMap[soonest] ?: 0L) - nowMs).coerceAtLeast(0L)
        return RelaySelection(soonest, waitMs)
    }

    fun recommendedSlotsForRamGb(totalGb: Double): Int = when {
        totalGb <= 0.0 -> 2
        totalGb < 3.6 -> 1
        totalGb < 5.2 -> 2
        else -> MULTI_SLOT_COUNT
    }
}

data class MultiActivationSummary(
    val readyIds: List<Int>,
    val activatedIds: List<Int>,
)

object BrowserProfileSlots {
    val DEFINITIONS: List<BrowserSlotDefinition> = listOf(
        BrowserSlotDefinition(
            id = 1,
            shortCode = "N1",
            defaultLabel = "Navigateur 1",
            profileName = Profile.DEFAULT_PROFILE_NAME,
            accentHex = "#10E89F",
        ),
        BrowserSlotDefinition(
            id = 2,
            shortCode = "N2",
            defaultLabel = "Navigateur 2",
            profileName = "pr_slot_2",
            accentHex = "#60A5FA",
        ),
        BrowserSlotDefinition(
            id = 3,
            shortCode = "N3",
            defaultLabel = "Navigateur 3",
            profileName = "pr_slot_3",
            accentHex = "#E1306C",
        ),
    )

    fun definitionFor(slotId: Int): BrowserSlotDefinition =
        DEFINITIONS.firstOrNull { it.id == slotId } ?: DEFINITIONS.first()

    fun sanitizeSlotId(slotId: Int): Int =
        if (slotId in 1..MULTI_SLOT_COUNT) slotId else 1

    fun parseActivatedSlotIds(csv: String?): Set<Int> {
        if (csv.isNullOrBlank()) return emptySet()
        return csv.split(',')
            .mapNotNull { it.trim().toIntOrNull() }
            .filter { it in 1..MULTI_SLOT_COUNT }
            .toSet()
    }

    fun formatActivatedSlotIds(ids: Collection<Int>): String =
        ids.filter { it in 1..MULTI_SLOT_COUNT }.distinct().sorted().joinToString(",")

    fun resolveActivatedIds(
        slots: List<BrowserSlotSnapshot>,
        savedActivatedIds: Set<Int> = emptySet(),
    ): Set<Int> {
        val readyIds = slots.filter { it.isFullyConnected && it.slotId in 1..MULTI_SLOT_COUNT }.map { it.slotId }.toSet()
        if (readyIds.isEmpty()) return emptySet()
        val intersection = savedActivatedIds.intersect(readyIds)
        return if (intersection.isNotEmpty()) intersection else readyIds
    }

    fun formatSlotCodesList(slotIds: Collection<Int>): String =
        slotIds.filter { it in 1..MULTI_SLOT_COUNT }.distinct().sorted()
            .joinToString(", ") { definitionFor(it).shortCode }

    fun defaultSnapshots(
        slot1PrConfirmed: Boolean = false,
        slot1IgConfirmed: Boolean = false,
        slot1PauseAnalysisJson: String = "",
    ): List<BrowserSlotSnapshot> = DEFINITIONS.map { def ->
        if (def.id == 1) {
            BrowserSlotSnapshot(
                slotId = def.id,
                prConfirmed = slot1PrConfirmed,
                igConfirmed = slot1IgConfirmed,
                pauseAnalysisJson = slot1PauseAnalysisJson,
            )
        } else {
            BrowserSlotSnapshot(slotId = def.id)
        }
    }

    fun mergeWithDefaults(parsed: List<BrowserSlotSnapshot>): List<BrowserSlotSnapshot> {
        val byId = parsed.associateBy { it.slotId }
        return DEFINITIONS.map { def ->
            val found = byId[def.id]
            if (found != null) {
                found.copy(
                    slotId = def.id,
                    cycleNumber = found.cycleNumber.coerceAtLeast(1),
                    prLastUrl = found.prLastUrl.ifBlank { SiteTarget.PR_SOCIAL.homeUrl },
                    igLastUrl = found.igLastUrl.ifBlank { SiteTarget.INSTAGRAM.homeUrl },
                )
            } else {
                BrowserSlotSnapshot(slotId = def.id)
            }
        }
    }

    fun toJsonString(snapshots: List<BrowserSlotSnapshot>): String {
        val arr = JSONArray()
        mergeWithDefaults(snapshots).forEach { s ->
            val obj = JSONObject()
            obj.put("slotId", s.slotId)
            obj.put("customLabel", s.customLabel)
            obj.put("prConfirmed", s.prConfirmed)
            obj.put("igConfirmed", s.igConfirmed)
            if (s.igUsername != null) obj.put("igUsername", s.igUsername)
            if (s.balance != null) obj.put("balance", s.balance)
            if (s.todayCount != null) obj.put("todayCount", s.todayCount)
            if (s.validated != null) obj.put("validated", s.validated)
            if (s.verifying != null) obj.put("verifying", s.verifying)
            if (s.rejected != null) obj.put("rejected", s.rejected)
            obj.put("completedInSession", s.completedInSession)
            obj.put("completedTotal", s.completedTotal)
            obj.put("cycleNumber", s.cycleNumber)
            obj.put("cycleArmed", s.cycleArmed)
            obj.put("midPauseDoneInCycle", s.midPauseDoneInCycle)
            obj.put("tasksSinceLastPrPause", s.tasksSinceLastPrPause)
            obj.put("waitingForPrPauseAfter50", s.waitingForPrPauseAfter50)
            obj.put("lastStatus", s.lastStatus)
            obj.put("pauseAnalysisJson", s.pauseAnalysisJson)
            obj.put("prLastUrl", s.prLastUrl)
            obj.put("igLastUrl", s.igLastUrl)
            arr.put(obj)
        }
        return arr.toString()
    }

    fun fromJsonString(
        raw: String?,
        fallbackSlot1PrConfirmed: Boolean = false,
        fallbackSlot1IgConfirmed: Boolean = false,
        fallbackSlot1PauseAnalysisJson: String = "",
    ): List<BrowserSlotSnapshot> {
        if (raw.isNullOrBlank()) {
            return defaultSnapshots(
                slot1PrConfirmed = fallbackSlot1PrConfirmed,
                slot1IgConfirmed = fallbackSlot1IgConfirmed,
                slot1PauseAnalysisJson = fallbackSlot1PauseAnalysisJson,
            )
        }
        return try {
            val arr = JSONArray(raw)
            val parsed = mutableListOf<BrowserSlotSnapshot>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optInt("slotId", -1)
                if (id !in 1..MULTI_SLOT_COUNT) continue
                parsed += BrowserSlotSnapshot(
                    slotId = id,
                    customLabel = obj.optString("customLabel", ""),
                    prConfirmed = obj.optBoolean("prConfirmed", false),
                    igConfirmed = obj.optBoolean("igConfirmed", false),
                    igUsername = obj.optString("igUsername").takeIf { it.isNotBlank() && it != "null" },
                    balance = if (obj.has("balance") && !obj.isNull("balance")) obj.optDouble("balance") else null,
                    todayCount = if (obj.has("todayCount") && !obj.isNull("todayCount")) obj.optInt("todayCount") else null,
                    validated = if (obj.has("validated") && !obj.isNull("validated")) obj.optInt("validated") else null,
                    verifying = if (obj.has("verifying") && !obj.isNull("verifying")) obj.optInt("verifying") else null,
                    rejected = if (obj.has("rejected") && !obj.isNull("rejected")) obj.optInt("rejected") else null,
                    completedInSession = obj.optInt("completedInSession", 0).coerceAtLeast(0),
                    completedTotal = obj.optInt("completedTotal", 0).coerceAtLeast(0),
                    cycleNumber = obj.optInt("cycleNumber", 1).coerceAtLeast(1),
                    cycleArmed = obj.optBoolean("cycleArmed", true),
                    midPauseDoneInCycle = obj.optBoolean("midPauseDoneInCycle", false),
                    tasksSinceLastPrPause = obj.optInt("tasksSinceLastPrPause", 0).coerceAtLeast(0),
                    waitingForPrPauseAfter50 = obj.optBoolean("waitingForPrPauseAfter50", false),
                    lastStatus = obj.optString("lastStatus", ""),
                    pauseAnalysisJson = obj.optString("pauseAnalysisJson", ""),
                    prLastUrl = obj.optString("prLastUrl", SiteTarget.PR_SOCIAL.homeUrl)
                        .ifBlank { SiteTarget.PR_SOCIAL.homeUrl },
                    igLastUrl = obj.optString("igLastUrl", SiteTarget.INSTAGRAM.homeUrl)
                        .ifBlank { SiteTarget.INSTAGRAM.homeUrl },
                )
            }
            mergeWithDefaults(parsed)
        } catch (_: Exception) {
            defaultSnapshots(
                slot1PrConfirmed = fallbackSlot1PrConfirmed,
                slot1IgConfirmed = fallbackSlot1IgConfirmed,
                slot1PauseAnalysisJson = fallbackSlot1PauseAnalysisJson,
            )
        }
    }
}

/**
 * Wraps AndroidX WebKit multi-profile Chromium isolation (ProfileStore / WebViewCompat.setProfile).
 * Slot 1 uses the default profile so existing sessions stay intact.
 * Slots 2..4 receive separate Chromium cookie jars, localStorage, IndexedDB, and WebStorage.
 * Falls back safely without crashing if the device's System WebView lacks MULTI_PROFILE support.
 */
object BrowserProfileManager {

    fun isMultiProfileSupported(): Boolean = try {
        WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)
    } catch (_: Throwable) {
        false
    }

    fun applyProfile(webView: WebView, profileName: String): Boolean {
        if (!isMultiProfileSupported()) return false
        return try {
            if (profileName != Profile.DEFAULT_PROFILE_NAME) {
                WebViewCompat.setProfile(webView, profileName)
            }
            true
        } catch (_: Throwable) {
            false
        }
    }

    fun getCookieManager(profileName: String): CookieManager? = try {
        if (isMultiProfileSupported() && profileName != Profile.DEFAULT_PROFILE_NAME) {
            ProfileStore.getInstance().getOrCreateProfile(profileName).cookieManager
        } else {
            CookieManager.getInstance()
        }
    } catch (_: Throwable) {
        try {
            CookieManager.getInstance()
        } catch (_: Throwable) {
            null
        }
    }

    fun flushProfileCookies(profileName: String) {
        try {
            getCookieManager(profileName)?.flush()
        } catch (_: Throwable) {
            // Safe best-effort flush
        }
    }

    fun clearProfileData(profileName: String, onComplete: () -> Unit) {
        try {
            val isDedicated = isMultiProfileSupported() && profileName != Profile.DEFAULT_PROFILE_NAME
            if (isDedicated) {
                val profile = ProfileStore.getInstance().getProfile(profileName)
                if (profile != null) {
                    try {
                        profile.webStorage.deleteAllData()
                    } catch (_: Throwable) {
                        // Best-effort storage wipe
                    }
                    profile.cookieManager.removeAllCookies {
                        try {
                            profile.cookieManager.flush()
                        } catch (_: Throwable) {
                        }
                        onComplete()
                    }
                    return
                }
            }
            val cm = CookieManager.getInstance()
            cm.removeAllCookies {
                try {
                    cm.flush()
                } catch (_: Throwable) {
                }
                onComplete()
            }
        } catch (_: Throwable) {
            onComplete()
        }
    }

    fun clearAllProfilesData(onComplete: () -> Unit) {
        val names = BrowserProfileSlots.DEFINITIONS.map { it.profileName }
        fun step(index: Int) {
            if (index >= names.size) {
                onComplete()
                return
            }
            val name = names[index]
            if (name != Profile.DEFAULT_PROFILE_NAME && !isMultiProfileSupported()) {
                step(index + 1)
                return
            }
            clearProfileData(name) {
                step(index + 1)
            }
        }
        step(0)
    }
}
