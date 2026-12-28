package com.example.data

import com.example.browser.UpdateChecker

import android.content.Context
import android.content.SharedPreferences

/**
 * Stores only non-sensitive UI confirmation flags (never passwords, cookies, or tokens).
 */
class SessionPreferences(context: Context) {
    private val prefs: SharedPreferences = context.applicationContext
        .getSharedPreferences("pr_browser_session_flags", Context.MODE_PRIVATE)

    var prSocialConfirmed: Boolean
        get() = prefs.getBoolean(KEY_PR_CONFIRMED, false)
        set(value) = prefs.edit().putBoolean(KEY_PR_CONFIRMED, value).apply()

    var instagramConfirmed: Boolean
        get() = prefs.getBoolean(KEY_IG_CONFIRMED, false)
        set(value) = prefs.edit().putBoolean(KEY_IG_CONFIRMED, value).apply()

    var tiktokConfirmed: Boolean
        get() = prefs.getBoolean(KEY_TT_CONFIRMED, false)
        set(value) = prefs.edit().putBoolean(KEY_TT_CONFIRMED, value).apply()

    var ttSyncStepDone: Boolean
        get() = prefs.getBoolean(KEY_TT_SYNC_STEP_DONE, false)
        set(value) = prefs.edit().putBoolean(KEY_TT_SYNC_STEP_DONE, value).apply()

    var tiktokDesktopMode: Boolean
        get() = prefs.getBoolean(KEY_TT_DESKTOP_MODE, false)
        set(value) = prefs.edit().putBoolean(KEY_TT_DESKTOP_MODE, value).apply()

    var savedSocialAccountId: Long?
        get() = prefs.getLong(KEY_PR_SOCIAL_ACCOUNT_ID, -1L).takeIf { it > 0L }
        set(value) {
            if (value != null && value > 0L) {
                prefs.edit().putLong(KEY_PR_SOCIAL_ACCOUNT_ID, value).apply()
            } else {
                prefs.edit().remove(KEY_PR_SOCIAL_ACCOUNT_ID).apply()
            }
        }

    var savedMainIgUsername: String
        get() = prefs.getString(KEY_PR_MAIN_IG_USERNAME, "")?.trim()?.lowercase()?.removePrefix("@").orEmpty()
        set(value) {
            val clean = value.trim().lowercase().removePrefix("@")
            if (clean.isNotEmpty()) {
                prefs.edit().putString(KEY_PR_MAIN_IG_USERNAME, clean).apply()
            } else {
                prefs.edit().remove(KEY_PR_MAIN_IG_USERNAME).apply()
            }
        }

    var bubbleEnabled: Boolean
        get() = prefs.getBoolean(KEY_BUBBLE_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_BUBBLE_ENABLED, value).apply()

    var bubbleForceClassic: Boolean
        get() = prefs.getBoolean(KEY_BUBBLE_FORCE_CLASSIC, false)
        set(value) = prefs.edit().putBoolean(KEY_BUBBLE_FORCE_CLASSIC, value).apply()

    var webViewSoftwareMode: Boolean
        get() {
            if (!prefs.getBoolean(KEY_SOFTWARE_MODE_RESET_V1, false)) {
                prefs.edit()
                    .putBoolean(KEY_WEBVIEW_SOFTWARE_MODE, false)
                    .putBoolean(KEY_SOFTWARE_MODE_RESET_V1, true)
                    .apply()
                return false
            }
            return prefs.getBoolean(KEY_WEBVIEW_SOFTWARE_MODE, false)
        }
        set(value) = prefs.edit()
            .putBoolean(KEY_WEBVIEW_SOFTWARE_MODE, value)
            .putBoolean(KEY_SOFTWARE_MODE_RESET_V1, true)
            .apply()

    var batteryPromptShown: Boolean
        get() = prefs.getBoolean(KEY_BATTERY_PROMPT_SHOWN, false)
        set(value) = prefs.edit().putBoolean(KEY_BATTERY_PROMPT_SHOWN, value).apply()

    var dataSaverEnabled: Boolean
        get() = prefs.getBoolean(KEY_DATA_SAVER_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_DATA_SAVER_ENABLED, value).apply()

    var updateFeedUrl: String
        get() = prefs.getString(KEY_UPDATE_FEED_URL, UpdateChecker.DEFAULT_FEED_URL)
            ?.trim()
            ?.ifBlank { UpdateChecker.DEFAULT_FEED_URL }
            ?: UpdateChecker.DEFAULT_FEED_URL
        set(value) = prefs.edit().putString(KEY_UPDATE_FEED_URL, value.trim()).apply()

    var dismissedUpdateKey: String
        get() = prefs.getString(KEY_DISMISSED_UPDATE_KEY, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_DISMISSED_UPDATE_KEY, value).apply()

    var lastSeenUpdateUrl: String
        get() = prefs.getString(KEY_LAST_SEEN_UPDATE_URL, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_LAST_SEEN_UPDATE_URL, value).apply()

    var pauseAnalysisJson: String
        get() = prefs.getString(KEY_PAUSE_ANALYSIS_JSON, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_PAUSE_ANALYSIS_JSON, value).apply()

    var nightModeEnabled: Boolean
        get() = prefs.getBoolean(KEY_NIGHT_MODE_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_NIGHT_MODE_ENABLED, value).apply()

    var nightActivatedKey: String
        get() = prefs.getString(KEY_NIGHT_ACTIVATED_KEY, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_NIGHT_ACTIVATED_KEY, value).apply()

    var nightStoppedKey: String
        get() = prefs.getString(KEY_NIGHT_STOPPED_KEY, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_NIGHT_STOPPED_KEY, value).apply()

    var nightOnlineWindowKey: String
        get() = prefs.getString(KEY_NIGHT_ONLINE_WINDOW_KEY, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_NIGHT_ONLINE_WINDOW_KEY, value).apply()

    var activeBrowserSlotId: String
        get() = prefs.getString(KEY_ACTIVE_BROWSER_SLOT, "PRINCIPAL")?.ifBlank { "PRINCIPAL" } ?: "PRINCIPAL"
        set(value) = prefs.edit().putString(KEY_ACTIVE_BROWSER_SLOT, value).apply()

    var domScriptsPaused: Boolean
        get() {
            if (!prefs.getBoolean(KEY_HYBRID_SYNC_DEFAULT_V2, false)) {
                prefs.edit()
                    .putBoolean(KEY_DOM_SCRIPTS_PAUSED, false)
                    .putBoolean(KEY_USE_RAPID_JSON_ENGINE, true)
                    .putBoolean(KEY_HYBRID_SYNC_DEFAULT_V2, true)
                    .apply()
                return false
            }
            return prefs.getBoolean(KEY_DOM_SCRIPTS_PAUSED, false)
        }
        set(value) = prefs.edit()
            .putBoolean(KEY_DOM_SCRIPTS_PAUSED, value)
            .putBoolean(KEY_HYBRID_SYNC_DEFAULT_V2, true)
            .apply()

    var useRapidJsonEngine: Boolean
        get() {
            if (!prefs.getBoolean(KEY_HYBRID_SYNC_DEFAULT_V2, false)) {
                prefs.edit()
                    .putBoolean(KEY_DOM_SCRIPTS_PAUSED, false)
                    .putBoolean(KEY_USE_RAPID_JSON_ENGINE, true)
                    .putBoolean(KEY_HYBRID_SYNC_DEFAULT_V2, true)
                    .apply()
                return true
            }
            return prefs.getBoolean(KEY_USE_RAPID_JSON_ENGINE, true)
        }
        set(value) = prefs.edit()
            .putBoolean(KEY_USE_RAPID_JSON_ENGINE, value)
            .putBoolean(KEY_HYBRID_SYNC_DEFAULT_V2, true)
            .apply()

    var autoUpdatePaused: Boolean
        get() {
            if (!prefs.getBoolean(KEY_AUTO_UPDATE_REACTIVATED_V2, false)) {
                prefs.edit()
                    .putBoolean(KEY_AUTO_UPDATE_PAUSED, false)
                    .putBoolean(KEY_AUTO_UPDATE_REACTIVATED_V2, true)
                    .apply()
                return false
            }
            return prefs.getBoolean(KEY_AUTO_UPDATE_PAUSED, false)
        }
        set(value) = prefs.edit()
            .putBoolean(KEY_AUTO_UPDATE_PAUSED, value)
            .putBoolean(KEY_AUTO_UPDATE_REACTIVATED_V2, true)
            .apply()

    var verifySpeedModeId: String
        get() = prefs.getString(KEY_VERIFY_SPEED_MODE, "auto")?.ifBlank { "auto" } ?: "auto"
        set(value) = prefs.edit().putString(KEY_VERIFY_SPEED_MODE, value).apply()

    var lastMeasuredLatencyMs: Int
        get() = prefs.getInt(KEY_LAST_LATENCY_MS, -1)
        set(value) = prefs.edit().putInt(KEY_LAST_LATENCY_MS, value).apply()

    fun getMultiSlotPrCookie(slotId: String): String =
        prefs.getString("multi_${slotId}_pr_cookie", "").orEmpty()

    fun setMultiSlotPrCookie(slotId: String, value: String) {
        prefs.edit()
            .putString("multi_${slotId}_pr_cookie", value)
            .putBoolean("multi_${slotId}_pr_expired", false)
            .putLong("multi_${slotId}_updated_at", System.currentTimeMillis())
            .apply()
    }

    fun getMultiSlotIgCookie(slotId: String): String =
        prefs.getString("multi_${slotId}_ig_cookie", "").orEmpty()

    fun setMultiSlotIgCookie(slotId: String, value: String) {
        prefs.edit()
            .putString("multi_${slotId}_ig_cookie", value)
            .putBoolean("multi_${slotId}_ig_expired", false)
            .putLong("multi_${slotId}_updated_at", System.currentTimeMillis())
            .apply()
    }

    fun isMultiSlotPrExpired(slotId: String): Boolean =
        prefs.getBoolean("multi_${slotId}_pr_expired", false)

    fun setMultiSlotPrExpired(slotId: String, expired: Boolean) {
        prefs.edit().putBoolean("multi_${slotId}_pr_expired", expired).apply()
    }

    fun isMultiSlotIgExpired(slotId: String): Boolean =
        prefs.getBoolean("multi_${slotId}_ig_expired", false)

    fun setMultiSlotIgExpired(slotId: String, expired: Boolean) {
        prefs.edit().putBoolean("multi_${slotId}_ig_expired", expired).apply()
    }

    fun getMultiSlotUpdatedAt(slotId: String): Long =
        prefs.getLong("multi_${slotId}_updated_at", 0L)

    fun getFallbackSnapshotCookie(slotId: String, siteKey: String): String =
        prefs.getString("fallback_${slotId}_${siteKey}_cookie", "").orEmpty()

    fun setFallbackSnapshotCookie(slotId: String, siteKey: String, value: String) {
        prefs.edit().putString("fallback_${slotId}_${siteKey}_cookie", value).apply()
    }

    fun clearMultiSlot(slotId: String) {
        prefs.edit()
            .remove("multi_${slotId}_pr_cookie")
            .remove("multi_${slotId}_ig_cookie")
            .remove("multi_${slotId}_pr_expired")
            .remove("multi_${slotId}_ig_expired")
            .remove("multi_${slotId}_updated_at")
            .remove("fallback_${slotId}_PR_SOCIAL_cookie")
            .remove("fallback_${slotId}_INSTAGRAM_cookie")
            .apply()
    }

    fun clearAll() {
        val keepBubble = bubbleEnabled
        val keepClassic = bubbleForceClassic
        val keepSoftwareMode = webViewSoftwareMode
        val keepBatteryPrompt = batteryPromptShown
        val keepDataSaver = dataSaverEnabled
        val keepUpdateFeed = updateFeedUrl
        val keepDismissedUpdate = dismissedUpdateKey
        val keepLastSeenUpdate = lastSeenUpdateUrl
        val keepPauseAnalysis = pauseAnalysisJson
        val keepNightMode = nightModeEnabled
        val keepDomScriptsPaused = domScriptsPaused
        val keepRapidJsonEngine = useRapidJsonEngine
        val keepAutoUpdatePaused = autoUpdatePaused
        val keepVerifySpeed = verifySpeedModeId
        val keepLastLatency = lastMeasuredLatencyMs
        val keepTtDesktopMode = tiktokDesktopMode
        prefs.edit().clear().apply()
        bubbleEnabled = keepBubble
        bubbleForceClassic = keepClassic
        webViewSoftwareMode = keepSoftwareMode
        batteryPromptShown = keepBatteryPrompt
        dataSaverEnabled = keepDataSaver
        updateFeedUrl = keepUpdateFeed
        dismissedUpdateKey = keepDismissedUpdate
        lastSeenUpdateUrl = keepLastSeenUpdate
        pauseAnalysisJson = keepPauseAnalysis
        nightModeEnabled = keepNightMode
        domScriptsPaused = keepDomScriptsPaused
        useRapidJsonEngine = keepRapidJsonEngine
        autoUpdatePaused = keepAutoUpdatePaused
        verifySpeedModeId = keepVerifySpeed
        lastMeasuredLatencyMs = keepLastLatency
        tiktokDesktopMode = keepTtDesktopMode
    }

    companion object {
        private const val KEY_ACTIVE_BROWSER_SLOT = "active_browser_slot"
        private const val KEY_PR_CONFIRMED = "pr_social_confirmed"
        private const val KEY_IG_CONFIRMED = "instagram_confirmed"
        private const val KEY_TT_CONFIRMED = "tiktok_confirmed"
        private const val KEY_TT_SYNC_STEP_DONE = "tt_sync_step_done"
        private const val KEY_TT_DESKTOP_MODE = "tiktok_desktop_mode"
        private const val KEY_PR_SOCIAL_ACCOUNT_ID = "pr_social_account_id"
        private const val KEY_PR_MAIN_IG_USERNAME = "pr_main_ig_username"
        private const val KEY_BUBBLE_ENABLED = "bubble_enabled"
        private const val KEY_BUBBLE_FORCE_CLASSIC = "bubble_force_classic"
        private const val KEY_WEBVIEW_SOFTWARE_MODE = "webview_software_mode"
        private const val KEY_SOFTWARE_MODE_RESET_V1 = "webview_software_mode_reset_v1"
        private const val KEY_BATTERY_PROMPT_SHOWN = "battery_prompt_shown"
        private const val KEY_DATA_SAVER_ENABLED = "data_saver_enabled"
        private const val KEY_UPDATE_FEED_URL = "update_feed_url"
        private const val KEY_DISMISSED_UPDATE_KEY = "dismissed_update_key"
        private const val KEY_LAST_SEEN_UPDATE_URL = "last_seen_update_url"
        private const val KEY_PAUSE_ANALYSIS_JSON = "pr_pause_analysis_json"
        private const val KEY_NIGHT_MODE_ENABLED = "night_mode_enabled"
        private const val KEY_NIGHT_ACTIVATED_KEY = "night_activated_key"
        private const val KEY_NIGHT_STOPPED_KEY = "night_stopped_key"
        private const val KEY_NIGHT_ONLINE_WINDOW_KEY = "night_online_window_key"
        private const val KEY_DOM_SCRIPTS_PAUSED = "dom_scripts_paused"
        private const val KEY_USE_RAPID_JSON_ENGINE = "use_rapid_json_engine"
        private const val KEY_HYBRID_SYNC_DEFAULT_V2 = "hybrid_sync_default_v2"
        private const val KEY_AUTO_UPDATE_PAUSED = "auto_update_paused"
        private const val KEY_AUTO_UPDATE_REACTIVATED_V2 = "auto_update_reactivated_v2"
        private const val KEY_VERIFY_SPEED_MODE = "verify_speed_mode"
        private const val KEY_LAST_LATENCY_MS = "last_measured_latency_ms"
    }
}
