package com.example.browser

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.net.http.SslError
import android.os.Build
import android.view.View
import android.view.ViewGroup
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
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature
import com.example.domain.DomainWhitelist
import com.example.domain.SiteTarget

data class WebViewCallbacks(
    val onUrlChanged: (SiteTarget, String) -> Unit,
    val onProgressChanged: (SiteTarget, Int) -> Unit,
    val onNavStateChanged: (SiteTarget, Boolean, Boolean) -> Unit,
    val onPageFinished: (SiteTarget, String) -> Unit,
    val onBlockedNavigation: (SiteTarget, String, String) -> Unit,
    val onConsoleLog: (level: String, source: String, site: SiteTarget, message: String) -> Unit,
    val onPageStarted: (SiteTarget, String) -> Unit = { _, _ -> },
    val onPageCommitVisible: (SiteTarget, String) -> Unit = { _, _ -> },
    val onPageError: (SiteTarget, String) -> Unit = { _, _ -> },
    val onRendererGone: (SiteTarget, Boolean) -> Unit = { _, _ -> },
)

internal enum class NavigationDecision {
    ALLOW,
    IGNORE_SILENTLY,
    BLOCK_EXTERNAL,
}

@SuppressLint("SetJavaScriptEnabled")
object RestrictedWebViewFactory {

    /**
     * Removes only Android WebView tokens ("; wv" and "Version/x.x ") from the device's real
     * Chromium User-Agent while preserving the exact Android and Chrome versions.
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

    /**
     * Returns a clean Instagram login URL without transient query flags such as "?mtn"
     * when the user hits the recovery action after a slow/black screen.
     */
    internal fun cleanRecoveryUrl(site: SiteTarget, rawUrl: String?): String {
        if (site == SiteTarget.INSTAGRAM && !rawUrl.isNullOrBlank()) {
            val lower = rawUrl.lowercase()
            if (lower.contains("/accounts/login") && (lower.contains("?mtn") || lower.contains("&mtn"))) {
                return "https://www.instagram.com/accounts/login/"
            }
        }
        return rawUrl?.takeIf { DomainWhitelist.validateUrl(it).isAllowed } ?: site.homeUrl
    }

    /**
     * Mirrors Chrome behavior for subframes/internal schemes so Instagram's cross-site auth/storage
     * iframes (e.g. facebook.com/ig_xsite_user_info/, fbsbx.com, about:blank, data:, blob:) work
     * cleanly, while keeping top-level navigation strictly locked to pr.social and instagram.com.
     */
    internal fun decideNavigation(rawUrl: String?, isMainFrame: Boolean): NavigationDecision {
        if (rawUrl.isNullOrBlank()) return NavigationDecision.IGNORE_SILENTLY
        val lower = rawUrl.trim().lowercase()

        // Never leave the browser for native app deep-links (intent://, instagram://, market://)
        if (lower.startsWith("intent://") ||
            lower.startsWith("instagram://") ||
            lower.startsWith("market://")
        ) {
            return NavigationDecision.IGNORE_SILENTLY
        }

        // Always allow internal browser/WebView virtual schemes
        if (lower.startsWith("about:") ||
            lower.startsWith("data:") ||
            lower.startsWith("blob:") ||
            lower.startsWith("javascript:")
        ) {
            return NavigationDecision.ALLOW
        }

        // Allow embedded subframes required by Instagram/Meta (just like Chrome)
        if (!isMainFrame) {
            return NavigationDecision.ALLOW
        }

        // Strict top-level guard: ONLY pr.social and instagram.com (HTTPS)
        val verdict = DomainWhitelist.validateUrl(rawUrl)
        return if (verdict.isAllowed) {
            NavigationDecision.ALLOW
        } else {
            NavigationDecision.BLOCK_EXTERNAL
        }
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

    private val defaultWhitePoster: Bitmap by lazy {
        Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).apply {
            eraseColor(android.graphics.Color.WHITE)
        }
    }

    fun create(
        context: Context,
        site: SiteTarget,
        attachScriptBridge: Boolean,
        useSoftwareRendering: Boolean = false,
        callbacks: WebViewCallbacks,
    ): WebView {
        val cookieManager = CookieManager.getInstance()
        cookieManager.setAcceptCookie(true)

        return WebView(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            setBackgroundColor(android.graphics.Color.WHITE)

            // Disable Android/MIUI Force Dark on the WebView so Instagram isn't double-darkened into black
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                isForceDarkAllowed = false
            }

            // Use LAYER_TYPE_NONE by default (avoids unnecessary offscreen GPU FBO textures that trigger
            // rendernode / Chromium renderer crashes), or LAYER_TYPE_SOFTWARE for compatibility recovery.
            setLayerType(
                if (useSoftwareRendering) View.LAYER_TYPE_SOFTWARE else View.LAYER_TYPE_NONE,
                null,
            )

            cookieManager.setAcceptThirdPartyCookies(this, true)

            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                @Suppress("DEPRECATION")
                databaseEnabled = true
                loadsImagesAutomatically = true
                blockNetworkImage = false
                allowContentAccess = true
                // Keep local file access disabled for security
                allowFileAccess = false
                @Suppress("DEPRECATION")
                allowFileAccessFromFileURLs = false
                @Suppress("DEPRECATION")
                allowUniversalAccessFromFileURLs = false
                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                // Single-window mode keeps dialogs/links inside this full-featured WebView (just like Chrome tab)
                setSupportMultipleWindows(false)
                javaScriptCanOpenWindowsAutomatically = true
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

                // Disable WebView's X-Requested-With package header so requests match Chrome
                try {
                    if (WebViewFeature.isFeatureSupported(WebViewFeature.REQUESTED_WITH_HEADER_ALLOW_LIST)) {
                        WebSettingsCompat.setRequestedWithHeaderOriginAllowList(this, emptySet())
                    }
                } catch (_: Exception) {
                    // Older system WebView build; safely skip
                }

                // Prevent Android 10–15 WebView algorithmic/force darkening from turning Instagram black
                try {
                    if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
                        WebSettingsCompat.setAlgorithmicDarkeningAllowed(this, false)
                    }
                    @Suppress("DEPRECATION")
                    if (WebViewFeature.isFeatureSupported(WebViewFeature.FORCE_DARK)) {
                        @Suppress("DEPRECATION")
                        WebSettingsCompat.setForceDark(this, WebSettingsCompat.FORCE_DARK_OFF)
                    }
                } catch (_: Exception) {
                    // Older system WebView build; safely skip
                }
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false)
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
                    val targetUrl = request?.url?.toString()
                    val isMainFrame = request?.isForMainFrame == true
                    return when (decideNavigation(targetUrl, isMainFrame)) {
                        NavigationDecision.ALLOW -> false
                        NavigationDecision.IGNORE_SILENTLY -> {
                            callbacks.onConsoleLog(
                                "INFO",
                                "WebView",
                                site,
                                "Redirection vers application native ignorée.",
                            )
                            true
                        }
                        NavigationDecision.BLOCK_EXTERNAL -> {
                            val verdict = DomainWhitelist.validateUrl(targetUrl)
                            callbacks.onBlockedNavigation(site, verdict.host, verdict.reason)
                            true
                        }
                    }
                }

                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                    super.onPageStarted(view, url, favicon)
                    view?.onResume()
                    view?.resumeTimers()
                    if (!url.isNullOrBlank()) {
                        val lower = url.lowercase()
                        if (lower.startsWith("about:") ||
                            lower.startsWith("data:") ||
                            lower.startsWith("blob:")
                        ) {
                            return
                        }
                        val verdict = DomainWhitelist.validateUrl(url)
                        if (!verdict.isAllowed) {
                            view?.stopLoading()
                            callbacks.onBlockedNavigation(site, verdict.host, verdict.reason)
                            view?.loadUrl(site.homeUrl)
                            return
                        }
                        callbacks.onUrlChanged(site, url)
                        callbacks.onPageStarted(site, url)
                    }
                    view?.let {
                        callbacks.onNavStateChanged(site, it.canGoBack(), it.canGoForward())
                    }
                }

                override fun onPageCommitVisible(view: WebView?, url: String?) {
                    super.onPageCommitVisible(view, url)
                    if (!url.isNullOrBlank() && !url.startsWith("about:")) {
                        callbacks.onPageCommitVisible(site, url)
                    }
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    CookieManager.getInstance().flush()
                    if (!url.isNullOrBlank() && !url.startsWith("about:")) {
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
                        if (lowerDesc.contains("err_aborted") ||
                            lowerDesc.contains("err_connection_aborted")
                        ) {
                            return
                        }
                        val message = if (lowerDesc.contains("err_http_response_code_failure")) {
                            "Le serveur a refusé la page (${site.displayName} — ERR_HTTP_RESPONSE_CODE_FAILURE). Essayez en Wi-Fi/4G sur votre téléphone ou attendez quelques instants."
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
                        if (status >= 400) {
                            val reason = errorResponse?.reasonPhrase?.takeIf { it.isNotBlank() } ?: "Erreur HTTP"
                            val logMsg = "HTTP $status ($reason) sur ${request.url?.host ?: site.primaryDomain}"
                            callbacks.onConsoleLog("WARN", "WebView", site, logMsg)
                            // Never cover a working HTML error/challenge page unless truly blocked or down
                            if (status == 429 || status >= 500) {
                                val userMsg = if (status == 429) {
                                    "HTTP 429 : Instagram limite temporairement cette adresse IP. Changez de réseau (Wi-Fi/4G) ou attendez quelques minutes."
                                } else {
                                    "$logMsg. Réessayez dans un instant."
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
                    val didCrash = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        detail?.didCrash() == true
                    } else {
                        false
                    }
                    val message = if (didCrash) {
                        "Le moteur web a planté (bascule automatique en mode compatible)."
                    } else {
                        "Le moteur web a été libéré par le système (mémoire faible)."
                    }
                    callbacks.onConsoleLog("ERROR", "WebView", site, message)
                    callbacks.onRendererGone(site, didCrash)
                    return true
                }
            }

            webChromeClient = object : WebChromeClient() {
                override fun getDefaultVideoPoster(): Bitmap = defaultWhitePoster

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
            }
        }
    }

    fun safeDestroy(webView: WebView?, rendererGone: Boolean = false) {
        if (webView == null) return
        try {
            (webView.parent as? ViewGroup)?.removeView(webView)
            webView.webChromeClient = null
            if (!rendererGone) {
                webView.stopLoading()
                try {
                    webView.removeJavascriptInterface(ScriptExecutor.BRIDGE_NAME)
                } catch (_: Exception) {
                    // Bridge may not be attached on login-only WebViews
                }
                webView.loadUrl("about:blank")
                webView.onPause()
            }
            webView.removeAllViews()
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
