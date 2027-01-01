package com.example

import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.os.Build
import android.os.Process
import android.util.Log
import android.webkit.WebView
import com.example.multiprocess.IsolatedBotContract

/**
 * Configures strict OS-level Chromium data directory isolation BEFORE any WebView
 * or CookieManager is initialized in each Linux process:
 * - Main UI process  -> "main_ui"
 * - Process :wb1     -> "wb1" (Compte 1 · Principal isolé)
 * - Process :wb2     -> "wb2" (Compte 2)
 * - Process :wb3     -> "wb3" (Compte 3)
 * - Process :wb4     -> "wb4" (Compte 4)
 *
 * Requires Android 9+ (API 28). On API 24-27, skips setDataDirectorySuffix safely
 * so the app never crashes with NoSuchMethodError.
 */
class PrSryApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        val procName = resolveCurrentProcessName(this)
        val suffix = IsolatedBotContract.dataDirectorySuffixForProcess(procName)
        activeProcessName = procName
        activeDataDirSuffix = suffix
        isDataDirIsolated = applyWebViewDataDirectorySuffix(suffix)
    }

    private fun applyWebViewDataDirectorySuffix(suffix: String): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            return false
        }
        return try {
            WebView.setDataDirectorySuffix(suffix)
            true
        } catch (t: Throwable) {
            // Can throw IllegalStateException if a WebView was initialized early by a vendor hook.
            Log.w(TAG, "setDataDirectorySuffix($suffix) skipped: ${t.message}")
            false
        }
    }

    companion object {
        private const val TAG = "PrSryApp"

        @Volatile
        var activeProcessName: String = ""
            private set

        @Volatile
        var activeDataDirSuffix: String = IsolatedBotContract.SUFFIX_MAIN_UI
            private set

        @Volatile
        var isDataDirIsolated: Boolean = false
            private set

        fun resolveCurrentProcessName(context: Context): String {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                try {
                    val name = getProcessName()
                    if (!name.isNullOrBlank()) return name
                } catch (_: Throwable) {
                    // Fall through to ActivityManager lookup
                }
            }
            return try {
                val myPid = Process.myPid()
                val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
                am?.runningAppProcesses?.firstOrNull { it.pid == myPid }?.processName
                    ?: context.packageName
            } catch (_: Throwable) {
                context.packageName
            }
        }
    }
}
