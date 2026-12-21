package com.example.browser

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.net.http.SslError
import android.os.Message
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.example.domain.DomainWhitelist
import com.example.domain.SiteTarget

data class WebViewCallbacks(
    val onUrlChanged: (SiteTarget, String) -> Unit,
    val onProgressChanged: (SiteTarget, Int) -> Unit,
    val onNavStateChanged: (SiteTarget, Boolean, Boolean) -> Unit,
    val onPageFinished: (SiteTarget, String) -> Unit,
    val onBlockedNavigation: (SiteTarget, String, String) -> Unit,
    val onConsoleLog: (level: String, source: String, site: SiteTarget, message: String) -> Unit,
    val onPageCommitVisible: (SiteTarget, String) -> Unit = { _, _ -> },
    val onPageError: (SiteTarget, String) -> Unit = { _, _ -> },
)

@SuppressLint("SetJavaScriptEnabled")
object RestrictedWebViewFactory {

    /**
     * Removes only the Android WebView tokens ("; wv" and "Version/x.x ") from the device's real
     * Chromium User-Agent so sites like Instagram render their normal mobile web page instead of
     * a broken WebView fallback, while preserving the real Android and Chrome versions.
     */
    internal fun sanitizeWebViewUserAgent(defaultUserAgent: String?): String {
        if (defaultUserAgent.isNullOrBlank()) return ""
        return defaultUserAgent
            .replace("; wv)", ")")
            .replace("; wv;", ";")
            .replace(Regex("""\bVersion/\d+(?:\.\d+)*\s*"""), "")
            .replace(Regex("""\s{2,}"""), " ")
            .trim()
    }

    private fun friendlyErrorMessage(errorCode: Int, description: String): String = when (errorCode) {
        WebViewClient.ERROR_HOST_LOOKUP,
        WebViewClient.ERROR_CONNECT,
        -> "Impossible de joindre le serveur. Vérifiez votre connexion internet ($description)."
        WebViewClient.ERROR_TIMEOUT -> "Délai dépassé : la connexion est trop lente ($description)."
        WebViewClient.ERROR_FAILED_SSL_HANDSHAKE -> "Échec de la connexion sécurisée TLS/SSL ($description)."
        WebViewClient.ERROR_PROXY_AUTHENTICATION -> "Authentification proxy requise ($description)."
        else -> "Chargement impossible ($errorCode) : $description"
    }

    fun create(
        context: Context,
        site: SiteTarget,
        attachScriptBridge: Boolean,
        callbacks: WebViewCallbacks,
    ): WebView {
        val cookieManager = CookieManager.getInstance()
        cookieManager.setAcceptCookie(true)

        return WebView(context).apply {
            // Light neutral canvas ensures unpainted light-mode pages never show black text on black
            setBackgroundColor(android.graphics.Color.WHITE)
            cookieManager.setAcceptThirdPartyCookies(this, true)

            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                @Suppress("DEPRECATION")
                databaseEnabled = true
                loadsImagesAutomatically = true
                blockNetworkImage = false
                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                allowFileAccess = false
                allowContentAccess = false
                @Suppress("DEPRECATION")
                allowFileAccessFromFileURLs = false
                @Suppress("DEPRECATION")
                allowUniversalAccessFromFileURLs = false
                setSupportMultipleWindows(true)
                javaScriptCanOpenWindowsAutomatically = false
                builtInZoomControls = true
                displayZoomControls = false
                useWideViewPort = true
                loadWithOverviewMode = true
                cacheMode = WebSettings.LOAD_DEFAULT
                mediaPlaybackRequiresUserGesture = true
                val cleanedUa = sanitizeWebViewUserAgent(userAgentString)
                if (cleanedUa.isNotEmpty()) {
                    userAgentString = cleanedUa
                }
            }

            if (attachScriptBridge) {
                addJavascriptInterface(
                    PRBrowserJsBridge(site = site, onConsoleLog = callbacks.onConsoleLog),
                    ScriptExecutor.BRIDGE_NAME,
                )
            }

            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?,
                ): Boolean {
                    val targetUrl = request?.url?.toString() ?: return true
                    val isMainFrame = request.isForMainFrame

                    // Allow internal blank iframes used by Instagram/Meta web apps
                    if (!isMainFrame && (targetUrl == "about:blank" || targetUrl == "about:srcdoc")) {
                        return false
                    }

                    // Silently ignore native app deep-link handoffs (e.g. "Ouvrir dans l'app")
                    val lower = targetUrl.lowercase()
                    if (lower.startsWith("intent://") ||
                        lower.startsWith("instagram://") ||
                        lower.startsWith("market://")
                    ) {
                        callbacks.onConsoleLog(
                            "INFO",
                            "WebView",
                            site,
                            "Redirection vers application native ignorée.",
                        )
                        return true
                    }

                    val verdict = DomainWhitelist.validateUrl(targetUrl)
                    return if (verdict.isAllowed) {
                        false // Allow WebView to navigate inside pr.social / instagram.com
                    } else {
                        if (isMainFrame) {
                            callbacks.onBlockedNavigation(site, verdict.host, verdict.reason)
                        }
                        true // Strictly block any external site or unsafe scheme!
                    }
                }

                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                    super.onPageStarted(view, url, favicon)
                    view?.onResume()
                    view?.resumeTimers()
                    if (url != null) {
                        if (url == "about:blank" || url == "about:srcdoc") return
                        val verdict = DomainWhitelist.validateUrl(url)
                        if (!verdict.isAllowed) {
                            view?.stopLoading()
                            callbacks.onBlockedNavigation(site, verdict.host, verdict.reason)
                            view?.loadUrl(site.homeUrl)
                            return
                        }
                        callbacks.onUrlChanged(site, url)
                    }
                    view?.let {
                        callbacks.onNavStateChanged(site, it.canGoBack(), it.canGoForward())
                    }
                }

                override fun onPageCommitVisible(view: WebView?, url: String?) {
                    super.onPageCommitVisible(view, url)
                    if (!url.isNullOrBlank() && url != "about:blank") {
                        callbacks.onPageCommitVisible(site, url)
                    }
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    CookieManager.getInstance().flush()
                    if (url != null && url != "about:blank") {
                        callbacks.onUrlChanged(site, url)
                        callbacks.onPageFinished(site, url)
                    }
                    view?.let {
                        callbacks.onNavStateChanged(site, it.canGoBack(), it.canGoForward())
                    }
                }

                override fun onReceivedError(
                    view: WebView?,
                    request: WebResourceRequest?,
                    error: WebResourceError?,
                ) {
                    super.onReceivedError(view, request, error)
                    if (request?.isForMainFrame == true) {
                        val desc = error?.description?.toString() ?: "Erreur de chargement"
                        val code = error?.errorCode ?: -1
                        val lowerDesc = desc.lowercase()
                        // Ignore benign cancellations triggered by JS redirects inside Instagram
                        if (lowerDesc.contains("err_aborted") ||
                            lowerDesc.contains("err_connection_aborted")
                        ) {
                            return
                        }
                        val message = if (lowerDesc.contains("err_http_response_code_failure")) {
                            "Le serveur a refusé la page (${site.displayName} — ERR_HTTP_RESPONSE_CODE_FAILURE). Sur l'émulateur cloud, Instagram bloque parfois l'adresse IP partagée : testez l'APK sur votre téléphone en Wi-Fi ou 4G."
                        } else {
                            friendlyErrorMessage(code, desc)
                        }
                        callbacks.onConsoleLog("ERROR", "WebView", site, message)
                        callbacks.onPageError(site, message)
                    }
                }

                override fun onReceivedHttpError(
                    view: WebView?,
                    request: WebResourceRequest?,
                    errorResponse: WebResourceResponse?,
                ) {
                    super.onReceivedHttpError(view, request, errorResponse)
                    if (request?.isForMainFrame == true) {
                        val status = errorResponse?.statusCode ?: 0
                        val reqUrl = request.url?.toString().orEmpty()
                        if (status >= 400) {
                            val reason = errorResponse?.reasonPhrase?.takeIf { it.isNotBlank() } ?: "Erreur HTTP"
                            val logMsg = "HTTP $status ($reason) sur ${request.url?.host ?: site.primaryDomain}"
                            callbacks.onConsoleLog("WARN", "WebView", site, logMsg)

                            // Auto-fallback once if Instagram rejected /accounts/login/ directly
                            if (site == SiteTarget.INSTAGRAM &&
                                reqUrl.contains("/accounts/login") &&
                                view?.tag != "ig_home_fallback_done"
                            ) {
                                view?.tag = "ig_home_fallback_done"
                                view?.post { view.loadUrl(site.homeUrl) }
                                return
                            }

                            if (status == 429 || status == 403 || status >= 500) {
                                val userMsg = when (status) {
                                    429 -> "HTTP 429 : Instagram limite temporairement cette adresse IP (fréquent sur l'émulateur cloud ou un VPN). Essayez sur votre téléphone en 4G/Wi-Fi ou attendez quelques minutes."
                                    403 -> "HTTP 403 : Accès refusé par ${site.displayName} sur cette connexion/IP. Essayez de changer de réseau (Wi-Fi/4G) ou désactivez le VPN."
                                    else -> "$logMsg. Réessayez dans un instant."
                                }
                                callbacks.onPageError(site, userMsg)
                            }
                        }
                    }
                }

                override fun onReceivedSslError(
                    view: WebView?,
                    handler: SslErrorHandler?,
                    error: SslError?,
                ) {
                    handler?.cancel()
                    val primaryError = error?.primaryError ?: -1
                    val message = "Erreur de sécurité SSL/TLS (code $primaryError). Vérifiez la date/heure du téléphone et votre réseau."
                    callbacks.onConsoleLog("ERROR", "WebView", site, message)
                    callbacks.onPageError(site, message)
                }

                override fun onRenderProcessGone(
                    view: WebView?,
                    detail: RenderProcessGoneDetail?,
                ): Boolean {
                    val message = "Le moteur web a redémarré. Appuyez sur Réessayer."
                    callbacks.onConsoleLog("ERROR", "WebView", site, message)
                    callbacks.onPageError(site, message)
                    return true
                }
            }

            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                    callbacks.onProgressChanged(site, newProgress)
                }

                override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
                    if (consoleMessage != null && consoleMessage.messageLevel() == ConsoleMessage.MessageLevel.ERROR) {
                        callbacks.onConsoleLog(
                            "ERROR",
                            "JS",
                            site,
                            "${consoleMessage.message()} (L.${consoleMessage.lineNumber()})",
                        )
                    }
                    return true
                }

                // Intercept window.open / target="_blank" so popups can NEVER escape the domain whitelist
                override fun onCreateWindow(
                    view: WebView?,
                    isDialog: Boolean,
                    isUserGesture: Boolean,
                    resultMsg: Message?,
                ): Boolean {
                    val tempWebView = WebView(context).apply {
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(
                                v: WebView?,
                                request: WebResourceRequest?,
                            ): Boolean {
                                val popupUrl = request?.url?.toString()
                                val verdict = DomainWhitelist.validateUrl(popupUrl)
                                if (verdict.isAllowed && popupUrl != null) {
                                    view?.loadUrl(popupUrl)
                                } else {
                                    callbacks.onBlockedNavigation(
                                        site,
                                        verdict.host,
                                        verdict.reason.ifBlank { "Popup externe bloqué" },
                                    )
                                }
                                safeDestroy(v)
                                return true
                            }
                        }
                    }
                    val transport = resultMsg?.obj as? WebView.WebViewTransport
                    transport?.webView = tempWebView
                    resultMsg?.sendToTarget()
                    return true
                }
            }
        }
    }

    fun safeDestroy(webView: WebView?) {
        if (webView == null) return
        try {
            webView.stopLoading()
            webView.webChromeClient = null
            webView.removeJavascriptInterface(ScriptExecutor.BRIDGE_NAME)
            webView.destroy()
        } catch (_: Exception) {
            // Best-effort cleanup on older Android WebView builds
        }
    }

    fun clearAllSessionCookies(onComplete: () -> Unit) {
        val cm = CookieManager.getInstance()
        cm.removeAllCookies {
            cm.flush()
            onComplete()
        }
    }
}

