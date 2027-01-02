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
import androidx.webkit.ProfileStore
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewCompat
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
    val onRouteToSite: ((SiteTarget, String) -> Boolean)? = null,
    val onSiteApiAlert: (SiteTarget, Int, String?) -> Unit = { _, _, _ -> },
)

internal enum class NavigationDecision {
    ALLOW,
    IGNORE_SILENTLY,
    BLOCK_EXTERNAL,
}

@SuppressLint("SetJavaScriptEnabled")
object RestrictedWebViewFactory {

    const val DESKTOP_CHROME_USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
    const val TIKTOK_QR_LOGIN_URL = "https://www.tiktok.com/login/qrcode"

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
     * Returns true only when an Instagram HTTP 429 comes from a main page load or an
     * actual follow/like/challenge endpoint — never background analytics, CDN, or logging calls.
     */
    internal fun isActionCriticalInstagram429(isMainFrame: Boolean, rawUrl: String?): Boolean {
        if (isMainFrame) return true
        val lower = rawUrl?.lowercase().orEmpty()
        if (lower.isBlank()) return false
        if (lower.contains("logging") ||
            lower.contains("/ajax/bz") ||
            lower.contains("falco") ||
            lower.contains("metrics") ||
            lower.contains("rsrc.php") ||
            lower.contains("cdninstagram") ||
            lower.contains("fbcdn")
        ) {
            return false
        }
        return lower.contains("/friendships/") ||
            lower.contains("/likes/") ||
            lower.contains("/web/likes/") ||
            lower.contains("/web/friendships/") ||
            lower.contains("/challenge") ||
            lower.contains("/checkpoint")
    }

    /**
     * Resolves an in-app HTTPS URL (pr.social or instagram.com) from an intent:// or
     * instagram:// deep-link or l.instagram.com redirect wrapper, returning null if it points
     * anywhere external (such as Telegram or Play Store) so native apps are never launched.
     */
    internal fun resolveInAppUrlFromDeepLink(rawUrl: String?): String? {
        if (rawUrl.isNullOrBlank()) return null
        val trimmed = rawUrl.trim()
        val lower = trimmed.lowercase()

        if (lower.startsWith("intent://")) {
            // 1. Check S.browser_fallback_url=... inside #Intent;...;end
            val fallbackMatch = Regex("""(?:^|[;?])S\.browser_fallback_url=([^;]+)""").find(trimmed)
            if (fallbackMatch != null) {
                val decoded = try {
                    java.net.URLDecoder.decode(fallbackMatch.groupValues[1], "UTF-8")
                } catch (_: Exception) {
                    fallbackMatch.groupValues[1]
                }
                if (DomainWhitelist.validateUrl(decoded).isAllowed) {
                    return decoded
                }
            }
            // 2. Otherwise convert intent://<host>/<path>#Intent;... to https://<host>/<path>
            val withoutPrefix = trimmed.substring("intent://".length)
            val beforeIntent = withoutPrefix.substringBefore("#Intent").trimEnd('#')
            if (beforeIntent.isNotBlank()) {
                val normalizedPath = beforeIntent.replace(
                    Regex("""^(?:www\.)?instagram\.com/_u/([A-Za-z0-9_.]+)/?"""),
                    "www.instagram.com/$1/",
                )
                val candidate = "https://$normalizedPath"
                if (DomainWhitelist.validateUrl(candidate).isAllowed) {
                    return candidate
                }
            }
            return null
        }

        if (lower.startsWith("instagram://")) {
            val userMatch = Regex("""[?&]username=([A-Za-z0-9_.]+)""").find(trimmed)
            if (userMatch != null) {
                return "https://www.instagram.com/${userMatch.groupValues[1]}/"
            }
            return null
        }

        return null
    }

    /**
     * Mirrors Chrome behavior for HTTPS subframes/internal schemes so Instagram's cross-site
     * auth/storage iframes (e.g. facebook.com/ig_xsite_user_info/, fbsbx.com, about:blank,
     * data:, blob:) work cleanly, while blocking ALL native app deep-link schemes
     * (intent://, instagram://, tg://, telegram://, market://, fb://, whatsapp://, etc.)
     * in both main frames and subframes and keeping top-level navigation strictly locked to
     * pr.social and instagram.com.
     */
    internal fun decideNavigation(
        rawUrl: String?,
        isMainFrame: Boolean,
        allowTikTokOAuth: Boolean = false,
        allowGoogleOAuth: Boolean = false,
    ): NavigationDecision {
        if (rawUrl.isNullOrBlank()) return NavigationDecision.IGNORE_SILENTLY
        val trimmed = rawUrl.trim()
        val lower = trimmed.lowercase()

        // Always allow internal browser/WebView virtual schemes
        if (lower.startsWith("about:") ||
            lower.startsWith("data:") ||
            lower.startsWith("blob:") ||
            lower.startsWith("javascript:")
        ) {
            return NavigationDecision.ALLOW
        }

        // Extract explicit scheme (e.g. "https", "http", "intent", "instagram", "tg", "market")
        val colonIdx = lower.indexOf(':')
        val slashIdx = lower.indexOf('/')
        val scheme = if (colonIdx > 0 && (slashIdx < 0 || colonIdx < slashIdx)) {
            lower.substring(0, colonIdx)
        } else {
            ""
        }

        // Never leave the browser for ANY native app deep-link or custom URI scheme
        // (both main frame and embedded subframes)
        if (scheme != "https" && scheme != "http") {
            return NavigationDecision.IGNORE_SILENTLY
        }

        // Allow embedded HTTPS subframes required by Instagram/Meta/TikTok/Google (just like Chrome)
        if (!isMainFrame) {
            return NavigationDecision.ALLOW
        }

        // Strict top-level guard: pr.social, instagram.com, tiktok.com (HTTPS)
        val verdict = DomainWhitelist.validateUrl(trimmed)
        if (verdict.isAllowed) {
            return NavigationDecision.ALLOW
        }
        // Strictly scoped Google account/OAuth sign-in pages (TikTok, YouTube-linked Google, PR.SOCIAL)
        if (allowGoogleOAuth && DomainWhitelist.isAllowedGoogleOAuthUrl(trimmed)) {
            return NavigationDecision.ALLOW
        }
        // Strictly scoped Facebook/Google OAuth sign-in pages while logging into TikTok
        if (allowTikTokOAuth && DomainWhitelist.isAllowedTikTokOAuthUrl(trimmed)) {
            return NavigationDecision.ALLOW
        }
        return NavigationDecision.BLOCK_EXTERNAL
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

    private val cookieFlushExecutor = java.util.concurrent.Executors.newSingleThreadExecutor()
    private val lastCookieFlushAtMs = java.util.concurrent.atomic.AtomicLong(0L)

    private fun flushCookiesAsync(cookieManager: CookieManager) {
        val now = android.os.SystemClock.elapsedRealtime()
        val prev = lastCookieFlushAtMs.get()
        if (now - prev < 4_000L) return
        if (!lastCookieFlushAtMs.compareAndSet(prev, now)) return
        cookieFlushExecutor.execute {
            try {
                cookieManager.flush()
            } catch (_: Exception) {
                // Safe best-effort flush
            }
        }
    }

    /**
     * WebView subclass that keeps Chromium's compositor & JS timers active while PR SRY
     * runs in the background or when the phone screen is locked/off, and keeps vertical
     * scroll gestures strictly native without Compose parent interception delays.
     */
    class KeepAliveWebView(context: Context) : WebView(context) {
        @Volatile
        var keepAwakeInBackground: Boolean = false

        @Volatile
        var lastPageUrl: String = ""

        @Volatile
        var defaultMobileUserAgent: String = ""

        @Volatile
        var isDesktopModeEnabled: Boolean = false

        @Volatile
        var normalBrowserForSignupOrCaptcha: Boolean = false

        override fun onWindowVisibilityChanged(visibility: Int) {
            if (keepAwakeInBackground && visibility != View.VISIBLE) {
                super.onWindowVisibilityChanged(View.VISIBLE)
            } else {
                super.onWindowVisibilityChanged(visibility)
            }
        }

        override fun onTouchEvent(event: android.view.MotionEvent?): Boolean {
            if (event?.actionMasked == android.view.MotionEvent.ACTION_DOWN) {
                parent?.requestDisallowInterceptTouchEvent(true)
            }
            return super.onTouchEvent(event)
        }
    }

    /**
     * Switches an existing KeepAliveWebView between mobile and desktop (PC) User-Agent
     * in place (preserving cookies and session). Takes effect on the next loadUrl call.
     */
    fun applyDesktopMode(webView: WebView?, enabled: Boolean): Boolean {
        val kv = webView as? KeepAliveWebView ?: return false
        if (kv.isDesktopModeEnabled == enabled) return false
        kv.isDesktopModeEnabled = enabled
        return try {
            if (enabled) {
                kv.settings.userAgentString = DESKTOP_CHROME_USER_AGENT
                kv.settings.textZoom = 100
                kv.settings.useWideViewPort = true
                kv.settings.loadWithOverviewMode = true
            } else {
                val mobileUa = kv.defaultMobileUserAgent.ifBlank {
                    sanitizeWebViewUserAgent(WebSettings.getDefaultUserAgent(kv.context))
                }
                if (mobileUa.isNotBlank()) {
                    kv.settings.userAgentString = mobileUa
                }
            }
            true
        } catch (_: Throwable) {
            false
        }
    }

    fun create(
        context: Context,
        site: SiteTarget,
        attachScriptBridge: Boolean,
        useSoftwareRendering: Boolean = false,
        disableDataSaver: Boolean = false,
        desktopMode: Boolean = false,
        profileName: String? = null,
        allowTikTokOAuthProvider: () -> Boolean = { false },
        callbacks: WebViewCallbacks,
    ): KeepAliveWebView {
        return KeepAliveWebView(context).apply {
            var cookieManager: CookieManager? = try {
                CookieManager.getInstance()
            } catch (_: Throwable) {
                null
            }
            if (!profileName.isNullOrBlank()) {
                try {
                    if (WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
                        ProfileStore.getInstance().getOrCreateProfile(profileName)
                        WebViewCompat.setProfile(this, profileName)
                        cookieManager = WebViewCompat.getProfile(this).cookieManager
                    }
                } catch (_: Throwable) {
                    // Fall back cleanly to default profile if provider rejects multi-profile
                }
            }
            val activeCookieManager = cookieManager
            try {
                activeCookieManager?.setAcceptCookie(true)
            } catch (_: Throwable) {
                // Safe fallback if system WebView restricts cookie toggles
            }

            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            setBackgroundColor(android.graphics.Color.WHITE)

            // Disable Android/MIUI Force Dark on the WebView so Instagram isn't double-darkened into black
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                isForceDarkAllowed = false
            }

            // Use direct hardware compositor (LAYER_TYPE_NONE) by default for native 60fps+ scrolling,
            // or LAYER_TYPE_SOFTWARE only when compatibility recovery is explicitly enabled.
            setLayerType(
                if (useSoftwareRendering) View.LAYER_TYPE_SOFTWARE else View.LAYER_TYPE_NONE,
                null,
            )

            // Disable View<->Compose nested scrolling dispatch so 60/120Hz touch moves stay strictly native in Chromium
            isNestedScrollingEnabled = false
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            scrollBarStyle = View.SCROLLBARS_INSIDE_OVERLAY
            isVerticalScrollBarEnabled = true
            isHorizontalScrollBarEnabled = false
            isScrollbarFadingEnabled = true
            isFocusable = true
            isFocusableInTouchMode = true

            try {
                activeCookieManager?.setAcceptThirdPartyCookies(this, true)
            } catch (_: Throwable) {
                // Safe fallback
            }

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
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    // Matches Chrome's tile pre-rasterization so fast vertical scrolling never stalls or flashes
                    offscreenPreRaster = true
                }

                val cleanedUa = sanitizeWebViewUserAgent(userAgentString)
                defaultMobileUserAgent = cleanedUa
                isDesktopModeEnabled = desktopMode
                if (desktopMode) {
                    userAgentString = DESKTOP_CHROME_USER_AGENT
                    textZoom = 100
                } else if (cleanedUa.isNotEmpty()) {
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
                private fun handleUrlOverride(
                    view: WebView?,
                    targetUrl: String?,
                    isMainFrame: Boolean,
                    hasGesture: Boolean,
                ): Boolean {
                    val allowGoogleNow = site == SiteTarget.TIKTOK || site == SiteTarget.PR_SOCIAL
                    val allowOAuthNow = site == SiteTarget.TIKTOK && allowTikTokOAuthProvider()
                    return when (
                        decideNavigation(
                            rawUrl = targetUrl,
                            isMainFrame = isMainFrame,
                            allowTikTokOAuth = allowOAuthNow,
                            allowGoogleOAuth = allowGoogleNow,
                        )
                    ) {
                        NavigationDecision.ALLOW -> {
                            if (isMainFrame && targetUrl != null) {
                                val matched = DomainWhitelist.validateUrl(targetUrl).matchedSite
                                if (matched != null && matched != site &&
                                    callbacks.onRouteToSite?.invoke(matched, targetUrl) == true
                                ) {
                                    return true
                                }
                            }
                            false
                        }
                        NavigationDecision.IGNORE_SILENTLY -> {
                            // If user explicitly tapped an intent:// or instagram:// link (or clicked on PR.SOCIAL),
                            // convert it to an in-app HTTPS URL if allowed instead of leaving a dead tap.
                            // Never auto-redirect non-gesture probes on Instagram to avoid reload loops.
                            val resolved = if (hasGesture || site == SiteTarget.PR_SOCIAL) {
                                resolveInAppUrlFromDeepLink(targetUrl)
                            } else null

                            if (resolved != null) {
                                val matched = DomainWhitelist.validateUrl(resolved).matchedSite
                                if (matched != null && matched != site &&
                                    callbacks.onRouteToSite?.invoke(matched, resolved) == true
                                ) {
                                    return true
                                }
                                view?.loadUrl(resolved)
                                return true
                            }

                            callbacks.onConsoleLog(
                                "INFO",
                                "WebView",
                                site,
                                "Redirection vers application native bloquée (reste dans le navigateur).",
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

                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?,
                ): Boolean {
                    val targetUrl = request?.url?.toString()
                    val isMainFrame = request?.isForMainFrame == true
                    val hasGesture = request?.hasGesture() == true
                    return handleUrlOverride(view, targetUrl, isMainFrame, hasGesture)
                }

                @Deprecated("Fallback for older WebView overrides")
                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    url: String?,
                ): Boolean = handleUrlOverride(view, url, isMainFrame = true, hasGesture = true)

                private fun updateSignupCaptchaBypass(view: WebView?, url: String?) {
                    if (site != SiteTarget.INSTAGRAM || url.isNullOrBlank()) return
                    val kv = view as? KeepAliveWebView ?: return
                    if (DataSaverPolicy.isLoginOrChallengeUrl(url)) {
                        kv.normalBrowserForSignupOrCaptcha = true
                        try {
                            kv.settings.loadsImagesAutomatically = true
                            kv.settings.blockNetworkImage = false
                        } catch (_: Throwable) {
                        }
                    } else if (kv.normalBrowserForSignupOrCaptcha &&
                        DataSaverPolicy.isNormalInstagramTaskPage(url)
                    ) {
                        kv.normalBrowserForSignupOrCaptcha = false
                    }
                }

                override fun shouldInterceptRequest(
                    view: WebView?,
                    request: WebResourceRequest?,
                ): WebResourceResponse? {
                    val kv = view as? KeepAliveWebView
                    val bypassForSignup = kv?.normalBrowserForSignupOrCaptcha == true
                    if (request == null || disableDataSaver || bypassForSignup || !DataSaverPolicy.enabled) {
                        return super.shouldInterceptRequest(view, request)
                    }
                    val reqUrl = request.url?.toString()
                    val acceptHeader = request.requestHeaders?.get("Accept")
                        ?: request.requestHeaders?.get("accept")
                    val currentPageUrl = kv?.lastPageUrl
                    return DataSaverPolicy.intercept(
                        url = reqUrl,
                        isMainFrame = request.isForMainFrame,
                        pageUrl = currentPageUrl,
                        acceptHeader = acceptHeader,
                        disableForWebView = disableDataSaver,
                    ) ?: super.shouldInterceptRequest(view, request)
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
                        val googleOAuthAllowed = (site == SiteTarget.TIKTOK || site == SiteTarget.PR_SOCIAL) &&
                            DomainWhitelist.isAllowedGoogleOAuthUrl(url)
                        val tiktokOAuthAllowed = site == SiteTarget.TIKTOK &&
                            allowTikTokOAuthProvider() &&
                            DomainWhitelist.isAllowedTikTokOAuthUrl(url)
                        if (!verdict.isAllowed && !googleOAuthAllowed && !tiktokOAuthAllowed) {
                            view?.stopLoading()
                            callbacks.onBlockedNavigation(site, verdict.host, verdict.reason)
                            view?.loadUrl(site.homeUrl)
                            return
                        }
                        (view as? KeepAliveWebView)?.lastPageUrl = url
                        updateSignupCaptchaBypass(view, url)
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
                        (view as? KeepAliveWebView)?.lastPageUrl = url
                        updateSignupCaptchaBypass(view, url)
                        val bypassForSignup = (view as? KeepAliveWebView)?.normalBrowserForSignupOrCaptcha == true
                        when (site) {
                            SiteTarget.INSTAGRAM -> if (!disableDataSaver && !bypassForSignup) {
                                view?.evaluateJavascript(WebViewApiHooks.IG_SHIELD_HOOK_JS, null)
                            }
                            SiteTarget.PR_SOCIAL -> view?.evaluateJavascript(WebViewApiHooks.PR_API_HOOK_JS, null)
                            SiteTarget.TIKTOK -> Unit
                        }
                        val isOAuthPage = DomainWhitelist.isAllowedGoogleOAuthUrl(url) ||
                            (site == SiteTarget.TIKTOK && DomainWhitelist.isAllowedTikTokOAuthUrl(url))
                        if (!disableDataSaver && !bypassForSignup && !isOAuthPage && DataSaverPolicy.enabled && !DataSaverPolicy.isLoginOrChallengeUrl(url)) {
                            view?.evaluateJavascript(DataSaverPolicy.MEDIA_BLOCK_JS, null)
                        }
                        callbacks.onPageCommitVisible(site, url)
                    }
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    activeCookieManager?.let { flushCookiesAsync(it) }
                    if (!url.isNullOrBlank() && !url.startsWith("about:")) {
                        (view as? KeepAliveWebView)?.lastPageUrl = url
                        updateSignupCaptchaBypass(view, url)
                        val bypassForSignup = (view as? KeepAliveWebView)?.normalBrowserForSignupOrCaptcha == true
                        when (site) {
                            SiteTarget.INSTAGRAM -> if (!disableDataSaver && !bypassForSignup) {
                                view?.evaluateJavascript(WebViewApiHooks.IG_SHIELD_HOOK_JS, null)
                            }
                            SiteTarget.PR_SOCIAL -> view?.evaluateJavascript(WebViewApiHooks.PR_API_HOOK_JS, null)
                            SiteTarget.TIKTOK -> Unit
                        }
                        val isOAuthPage = DomainWhitelist.isAllowedGoogleOAuthUrl(url) ||
                            (site == SiteTarget.TIKTOK && DomainWhitelist.isAllowedTikTokOAuthUrl(url))
                        if (!disableDataSaver && !bypassForSignup && !isOAuthPage && DataSaverPolicy.enabled && !DataSaverPolicy.isLoginOrChallengeUrl(url)) {
                            view?.evaluateJavascript(DataSaverPolicy.MEDIA_BLOCK_JS, null)
                        }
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
                    val status = errorResponse?.statusCode ?: 0
                    if (site == SiteTarget.INSTAGRAM && status == 429 &&
                        isActionCriticalInstagram429(request?.isForMainFrame == true, request?.url?.toString())
                    ) {
                        val retryHeader = errorResponse?.responseHeaders?.get("Retry-After")
                            ?: errorResponse?.responseHeaders?.get("retry-after")
                        callbacks.onSiteApiAlert(site, 429, retryHeader)
                    }
                    if (request?.isForMainFrame == true) {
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
        try {
            val cookieManager = CookieManager.getInstance()
            cookieManager.removeAllCookies {
                try {
                    cookieManager.flush()
                } catch (_: Exception) {
                }
                onComplete()
            }
        } catch (_: Exception) {
            onComplete()
        }
    }
}
