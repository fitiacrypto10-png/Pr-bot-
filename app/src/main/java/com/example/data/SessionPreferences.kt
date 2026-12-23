package com.example.data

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

    fun clearAll() {
        val keepBubble = bubbleEnabled
        val keepClassic = bubbleForceClassic
        val keepSoftwareMode = webViewSoftwareMode
        val keepBatteryPrompt = batteryPromptShown
        val keepDataSaver = dataSaverEnabled
        prefs.edit().clear().apply()
        bubbleEnabled = keepBubble
        bubbleForceClassic = keepClassic
        webViewSoftwareMode = keepSoftwareMode
        batteryPromptShown = keepBatteryPrompt
        dataSaverEnabled = keepDataSaver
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
    }
}
