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

    var activeSlotId: Int
        get() = prefs.getInt(KEY_ACTIVE_SLOT_ID, 1).coerceIn(1, 3)
        set(value) = prefs.edit().putInt(KEY_ACTIVE_SLOT_ID, value.coerceIn(1, 3)).apply()

    var slotsStateJson: String
        get() = prefs.getString(KEY_SLOTS_STATE_JSON, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_SLOTS_STATE_JSON, value).apply()

    var activatedSlotIdsCsv: String
        get() = prefs.getString(KEY_ACTIVATED_SLOT_IDS_CSV, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_ACTIVATED_SLOT_IDS_CSV, value).apply()

    var relayModeEnabled: Boolean
        get() = prefs.getBoolean(KEY_RELAY_MODE_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_RELAY_MODE_ENABLED, value).apply()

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
        val keepRelayMode = relayModeEnabled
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
        relayModeEnabled = keepRelayMode
        activeSlotId = 1
        slotsStateJson = ""
        activatedSlotIdsCsv = ""
    }

    companion object {
        private const val KEY_PR_CONFIRMED = "pr_social_confirmed"
        private const val KEY_IG_CONFIRMED = "instagram_confirmed"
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
        private const val KEY_ACTIVE_SLOT_ID = "multi_active_slot_id"
        private const val KEY_SLOTS_STATE_JSON = "multi_slots_state_json"
        private const val KEY_ACTIVATED_SLOT_IDS_CSV = "multi_activated_slot_ids_csv"
        private const val KEY_RELAY_MODE_ENABLED = "multi_relay_mode_enabled"
    }
}
