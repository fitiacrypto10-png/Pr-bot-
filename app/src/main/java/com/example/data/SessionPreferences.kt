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
    }

    companion object {
        private const val KEY_PR_CONFIRMED = "pr_social_confirmed"
        private const val KEY_IG_CONFIRMED = "instagram_confirmed"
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
    }
}
