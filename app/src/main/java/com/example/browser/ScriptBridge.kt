package com.example.browser

import android.webkit.JavascriptInterface
import android.webkit.WebView
import com.example.domain.SiteTarget
import org.json.JSONObject

/**
 * Minimal, read-no-secrets JavaScript bridge exposed strictly inside allowed domains.
 * Allows executed user scripts to emit console output back to the app's log viewer.
 */
class PRBrowserJsBridge(
    private val site: SiteTarget,
    private val onConsoleLog: (level: String, source: String, site: SiteTarget, message: String) -> Unit,
) {
    @JavascriptInterface
    fun log(level: String?, source: String?, message: String?) {
        val safeLevel = when (level?.uppercase()) {
            "WARN" -> "WARN"
            "ERROR" -> "ERROR"
            "INFO" -> "INFO"
            else -> "LOG"
        }
        val safeSource = (source ?: "Script").take(80)
        val safeMessage = (message ?: "").take(2000)
        onConsoleLog(safeLevel, safeSource, site, safeMessage)
    }
}

object ScriptExecutor {
    const val BRIDGE_NAME = "PRBrowserBridge"

    fun wrapScript(scriptName: String, rawCode: String): String {
        val quotedSource = JSONObject.quote(scriptName)
        return """
            (function() {
              const __source = $quotedSource;
              const __bridge = window.$BRIDGE_NAME;
              const __emit = function(level, args) {
                try {
                  const text = Array.from(args).map(function(a) {
                    if (a === null || a === undefined) return String(a);
                    if (typeof a === 'object') {
                      try { return JSON.stringify(a); } catch (_) { return String(a); }
                    }
                    return String(a);
                  }).join(' ');
                  if (__bridge && __bridge.log) {
                    __bridge.log(level, __source, text);
                  }
                } catch (_) {}
              };
              const __origLog = console.log;
              const __origWarn = console.warn;
              const __origError = console.error;
              const __origInfo = console.info;
              console.log = function() { __emit('LOG', arguments); __origLog && __origLog.apply(console, arguments); };
              console.info = function() { __emit('INFO', arguments); __origInfo && __origInfo.apply(console, arguments); };
              console.warn = function() { __emit('WARN', arguments); __origWarn && __origWarn.apply(console, arguments); };
              console.error = function() { __emit('ERROR', arguments); __origError && __origError.apply(console, arguments); };
              const __restore = function() {
                console.log = __origLog;
                console.warn = __origWarn;
                console.error = __origError;
                console.info = __origInfo;
              };
              Promise.resolve().then(async function() {
                $rawCode
              }).then(function(res) {
                if (res !== undefined) {
                  __emit('INFO', ['Résultat :', res]);
                } else {
                  __emit('INFO', ['Script terminé avec succès.']);
                }
                __restore();
              }).catch(function(err) {
                const msg = (err && err.stack) ? err.message + ' — ' + err.stack.split('\n')[0] : String(err);
                __emit('ERROR', ['Erreur JS :', msg]);
                __restore();
              });
              return 'STARTED';
            })();
        """.trimIndent()
    }

    fun execute(
        webView: WebView,
        scriptName: String,
        rawCode: String,
        onDispatched: (ok: Boolean, detail: String) -> Unit,
    ) {
        val wrapped = wrapScript(scriptName, rawCode)
        webView.post {
            try {
                webView.evaluateJavascript(wrapped) { result ->
                    if (result != null && result.contains("STARTED")) {
                        onDispatched(true, "Exécution lancée")
                    } else {
                        onDispatched(true, result ?: "Injecté")
                    }
                }
            } catch (e: Exception) {
                onDispatched(false, e.message ?: "Erreur d'injection")
            }
        }
    }
}
