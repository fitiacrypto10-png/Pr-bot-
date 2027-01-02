package com.example.multiprocess

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.MutableContextWrapper
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import com.example.PrSryApplication
import com.example.browser.AutoTaskEngine
import com.example.browser.RestrictedWebViewFactory
import com.example.browser.WebViewAccessor
import com.example.browser.WebViewCallbacks
import com.example.domain.DomainWhitelist
import com.example.domain.SiteTarget
import java.io.ByteArrayInputStream

/**
 * Per-process singleton hosting 3 isolated WebViews inside each Linux process (:wb1–:wb4):
 * 1. `brainWebView`  -> https://webbrain.local/brain.html (intercepted locally via serveAsset)
 * 2. `prWebView`     -> PR.SOCIAL (https://pr.social/tasks)
 * 3. `igWebView`     -> Instagram (https://www.instagram.com/)
 *
 * Each WebView is wrapped in a MutableContextWrapper so it can move seamlessly between
 * the hidden overlay window (`overlayRoot`) and `WebBrowserX` (`activityBox`) without
 * destroying or reloading the session.
 */
class WebHost private constructor(
    appContext: Context,
    val slotIndex: Int,
) : WebViewAccessor {

    private val appCtx: Context = appContext.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val wm: WindowManager? = appCtx.getSystemService(Context.WINDOW_SERVICE) as? WindowManager

    private val brCtx = MutableContextWrapper(appCtx)
    private val prCtx = MutableContextWrapper(appCtx)
    private val igCtx = MutableContextWrapper(appCtx)

    private var overlayRoot: FrameLayout? = null
    private var overlayAdded: Boolean = false
    @Volatile
    var overlayMode: IsolatedOverlayMode = IsolatedOverlayMode.INVISIBLE_FULL
        private set

    @Volatile
    var brainWebView: WebView? = null
        private set
    @Volatile
    var prWebView: RestrictedWebViewFactory.KeepAliveWebView? = null
        private set
    @Volatile
    var igWebView: RestrictedWebViewFactory.KeepAliveWebView? = null
        private set

    @Volatile
    var manualActive: Boolean = false
        private set
    @Volatile
    var memBlanked: Boolean = false
        private set
    @Volatile
    var isPrConnected: Boolean = false
        private set
    @Volatile
    var isIgConnected: Boolean = false
        private set
    @Volatile
    var lastTickAtMs: Long = System.currentTimeMillis()
        private set
    @Volatile
    var lastEventAtMs: Long = System.currentTimeMillis()
        private set
    @Volatile
    var brainAtMs: Long = System.currentTimeMillis()
        private set
    @Volatile
    var dataSaverEnabled: Boolean = true

    private var attachedActivityContainer: FrameLayout? = null
    private var attachedSite: SiteTarget = SiteTarget.PR_SOCIAL

    private val recentLogs = ArrayDeque<String>(12)
    var onStateDirty: (() -> Unit)? = null
    var onManualChanged: ((Boolean) -> Unit)? = null
    var onSiteHttpAlert: ((SiteTarget, Int, String?) -> Unit)? = null
    var onLogLine: ((String) -> Unit)? = null

    fun ensureInitialized(attachOverlay: Boolean = true) {
        runOnMainSyncOrPost {
            if (attachOverlay) {
                ensureOverlayContainer()
            } else if (overlayRoot == null) {
                overlayRoot = FrameLayout(appCtx).apply {
                    alpha = 0.01f
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                }
            }
            if (brainWebView == null) {
                brainWebView = createBrainWebView()
                attachToOverlay(brainWebView!!)
                brainWebView?.loadUrl(IsolatedBotContract.BRAIN_URL)
            }
            if (prWebView == null) {
                prWebView = createSiteWebView(SiteTarget.PR_SOCIAL, prCtx)
                attachToOverlay(prWebView!!)
                prWebView?.loadUrl(SiteTarget.PR_SOCIAL.homeUrl)
            }
            if (igWebView == null) {
                igWebView = createSiteWebView(SiteTarget.INSTAGRAM, igCtx)
                attachToOverlay(igWebView!!)
                igWebView?.loadUrl(SiteTarget.INSTAGRAM.homeUrl)
            }
            refreshCookieFlags()
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createBrainWebView(): WebView {
        return WebView(brCtx).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.cacheMode = WebSettings.LOAD_NO_CACHE
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            addJavascriptInterface(BrainJsBridge(), "PrSryBrain")
            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(
                    view: WebView?,
                    request: WebResourceRequest?,
                ): WebResourceResponse? {
                    val uri = request?.url ?: return null
                    if (uri.host.equals(IsolatedBotContract.BRAIN_HOST, ignoreCase = true)) {
                        return serveAsset(uri.path ?: "/brain.html")
                    }
                    return null
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    brainAtMs = System.currentTimeMillis()
                    view?.evaluateJavascript("window.Brain && window.Brain.init($slotIndex);", null)
                }

                override fun onRenderProcessGone(
                    view: WebView?,
                    detail: RenderProcessGoneDetail?,
                ): Boolean {
                    appendLog("Brain renderer arrêté — recréation.")
                    recreateSite("brain")
                    return true
                }
            }
        }
    }

    private fun serveAsset(rawPath: String): WebResourceResponse {
        val cleanName = rawPath.trimStart('/').ifBlank { "brain.html" }
        val assetPath = "webbrain/$cleanName"
        return try {
            val stream = appCtx.assets.open(assetPath)
            val mime = when {
                cleanName.endsWith(".js") -> "application/javascript"
                cleanName.endsWith(".css") -> "text/css"
                else -> "text/html"
            }
            WebResourceResponse(mime, "UTF-8", stream)
        } catch (_: Throwable) {
            WebResourceResponse(
                "text/plain",
                "UTF-8",
                404,
                "Not Found",
                emptyMap(),
                ByteArrayInputStream(ByteArray(0)),
            )
        }
    }

    private fun createSiteWebView(
        site: SiteTarget,
        wrapperCtx: MutableContextWrapper,
    ): RestrictedWebViewFactory.KeepAliveWebView {
        val callbacks = WebViewCallbacks(
            onUrlChanged = { target, _ ->
                lastEventAtMs = System.currentTimeMillis()
                refreshCookieFlags()
                onStateDirty?.invoke()
                if (target == SiteTarget.PR_SOCIAL) {
                    lastTickAtMs = System.currentTimeMillis()
                }
            },
            onProgressChanged = { _, _ ->
                lastEventAtMs = System.currentTimeMillis()
            },
            onNavStateChanged = { _, _, _ -> },
            onPageFinished = { target, url ->
                lastEventAtMs = System.currentTimeMillis()
                refreshCookieFlags()
                appendLog("${target.displayName} chargé (${url.take(40)})")
                onStateDirty?.invoke()
            },
            onBlockedNavigation = { target, blockedUrl, reason ->
                appendLog("Bloqué (${target.displayName}) : ${blockedUrl.take(36)} ($reason)")
            },
            onConsoleLog = { level, source, target, message ->
                if (level == "ERROR" || level == "WARN") {
                    appendLog("[$source/${target.displayName}] ${message.take(70)}")
                }
            },
            onPageStarted = { _, _ ->
                lastEventAtMs = System.currentTimeMillis()
            },
            onRendererGone = { target, didCrash ->
                appendLog("WebView ${target.displayName} interrompue (crash=$didCrash) — recréation.")
                recreateSite(if (target == SiteTarget.PR_SOCIAL) "pr" else "ig")
            },
            onSiteApiAlert = { target, statusCode, retryAfter ->
                onSiteHttpAlert?.invoke(target, statusCode, retryAfter)
            },
        )
        return RestrictedWebViewFactory.create(
            context = wrapperCtx,
            site = site,
            attachScriptBridge = false,
            useSoftwareRendering = false,
            disableDataSaver = !dataSaverEnabled,
            desktopMode = false,
            profileName = null, // Already isolated at OS level via setDataDirectorySuffix("wbX")!
            callbacks = callbacks,
        ).apply {
            keepAwakeInBackground = true
        }
    }

    private fun ensureOverlayContainer() {
        if (overlayRoot == null) {
            overlayRoot = FrameLayout(appCtx).apply {
                alpha = 0.01f
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            }
        }
        val root = overlayRoot ?: return
        val canOverlay = try {
            Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(appCtx)
        } catch (_: Throwable) {
            false
        }
        if (!canOverlay || wm == null) return

        val (w, h) = if (overlayMode == IsolatedOverlayMode.MINI_1PX) {
            1 to 1
        } else {
            val dm = appCtx.resources.displayMetrics
            dm.widthPixels.coerceAtLeast(360) to dm.heightPixels.coerceAtLeast(640)
        }
        val params = WindowManager.LayoutParams(
            w,
            h,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            },
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 0
            y = 0
        }
        try {
            if (!overlayAdded) {
                wm.addView(root, params)
                overlayAdded = true
            } else {
                wm.updateViewLayout(root, params)
            }
        } catch (_: Throwable) {
            overlayAdded = false
        }
    }

    fun setOverlayMode(mode: IsolatedOverlayMode) {
        if (overlayMode == mode) return
        overlayMode = mode
        runOnMainSyncOrPost {
            if (overlayAdded) {
                ensureOverlayContainer()
            }
            onStateDirty?.invoke()
        }
    }

    fun isOverlayAttached(): Boolean = overlayAdded

    private fun attachToOverlay(view: WebView) {
        val parent = view.parent as? ViewGroup
        if (parent != null && parent !== overlayRoot) {
            parent.removeView(view)
        }
        val root = overlayRoot ?: return
        if (view.parent == null) {
            root.addView(
                view,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                ),
            )
        }
    }

    /**
     * Moves the live PR.SOCIAL or Instagram WebView into `WebBrowserX` without losing session
     * and pauses ONLY this slot's bot (`Brain.setManual(true)`).
     */
    fun attachToActivity(activity: Activity, container: FrameLayout, site: SiteTarget) {
        runOnMainSyncOrPost {
            ensureInitialized(attachOverlay = false)
            attachedActivityContainer = container
            attachedSite = site
            manualActive = true
            brainWebView?.evaluateJavascript("window.Brain && window.Brain.setManual(true);", null)
            onManualChanged?.invoke(true)

            showSiteInContainer(activity, container, site)
            appendLog("Mode manuel activé (${site.displayName})")
            onStateDirty?.invoke()
        }
    }

    fun switchActivitySite(activity: Activity, container: FrameLayout, site: SiteTarget) {
        runOnMainSyncOrPost {
            attachedActivityContainer = container
            attachedSite = site
            showSiteInContainer(activity, container, site)
            onStateDirty?.invoke()
        }
    }

    private fun showSiteInContainer(activity: Activity, container: FrameLayout, site: SiteTarget) {
        // First return any other WebView to overlay
        listOf(SiteTarget.PR_SOCIAL to prWebView, SiteTarget.INSTAGRAM to igWebView).forEach { (s, wv) ->
            if (wv != null && s != site) {
                (wv.parent as? ViewGroup)?.removeView(wv)
                when (s) {
                    SiteTarget.PR_SOCIAL -> prCtx.baseContext = appCtx
                    SiteTarget.INSTAGRAM -> igCtx.baseContext = appCtx
                    else -> {}
                }
                attachToOverlay(wv)
            }
        }
        val targetView = if (site == SiteTarget.PR_SOCIAL) prWebView else igWebView
        val targetCtx = if (site == SiteTarget.PR_SOCIAL) prCtx else igCtx
        if (targetView != null) {
            targetCtx.baseContext = activity
            (targetView.parent as? ViewGroup)?.removeView(targetView)
            container.removeAllViews()
            container.addView(
                targetView,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                ),
            )
            targetView.visibility = View.VISIBLE
            targetView.onResume()
            targetView.resumeTimers()
        }
    }

    /**
     * Returns the live WebView back to the hidden overlay container and resumes THIS slot's bot.
     */
    fun detachFromActivity() {
        runOnMainSyncOrPost {
            attachedActivityContainer?.removeAllViews()
            attachedActivityContainer = null
            prCtx.baseContext = appCtx
            igCtx.baseContext = appCtx
            prWebView?.let { attachToOverlay(it) }
            igWebView?.let { attachToOverlay(it) }
            refreshCookieFlags()
            manualActive = false
            brainWebView?.evaluateJavascript("window.Brain && window.Brain.setManual(false);", null)
            onManualChanged?.invoke(false)
            appendLog("Mode manuel fermé — retour en arrière-plan")
            onStateDirty?.invoke()
        }
    }

    /**
     * Blanks Instagram WebView under persistent low-RAM pressure (MemGov YIELD).
     */
    fun memBlank() {
        runOnMainSyncOrPost {
            if (memBlanked || manualActive) return@runOnMainSyncOrPost
            memBlanked = true
            brainWebView?.evaluateJavascript("window.Brain && window.Brain.setMem(true);", null)
            igWebView?.let {
                try {
                    it.stopLoading()
                    it.loadUrl("about:blank")
                    it.clearCache(false)
                    it.onPause()
                } catch (_: Throwable) {
                }
            }
            appendLog("MemGov YIELD — Instagram mis en veille (RAM libérée)")
            onStateDirty?.invoke()
        }
    }

    /**
     * Restores Instagram WebView once RAM recovers (MemGov RELEASE).
     */
    fun memRestore() {
        runOnMainSyncOrPost {
            if (!memBlanked) return@runOnMainSyncOrPost
            memBlanked = false
            brainWebView?.evaluateJavascript("window.Brain && window.Brain.setMem(false);", null)
            igWebView?.let {
                try {
                    it.onResume()
                    it.resumeTimers()
                    it.loadUrl(SiteTarget.INSTAGRAM.homeUrl)
                } catch (_: Throwable) {
                }
            }
            appendLog("MemGov RELEASE — Instagram restauré")
            onStateDirty?.invoke()
        }
    }

    fun nudge() {
        runOnMainSyncOrPost {
            lastTickAtMs = System.currentTimeMillis()
            brainWebView?.evaluateJavascript("window.Brain && window.Brain.nudge();", null)
            prWebView?.resumeTimers()
            igWebView?.resumeTimers()
            appendLog("Watchdog nudge envoyé")
        }
    }

    fun recreateSite(which: String) {
        runOnMainSyncOrPost {
            when (which) {
                "brain" -> {
                    destroyWebViewSafely(brainWebView)
                    brainWebView = createBrainWebView()
                    attachToOverlay(brainWebView!!)
                    brainWebView?.loadUrl(IsolatedBotContract.BRAIN_URL)
                }
                "pr" -> {
                    val wasInActivity = manualActive && attachedSite == SiteTarget.PR_SOCIAL && attachedActivityContainer != null
                    destroyWebViewSafely(prWebView)
                    prWebView = createSiteWebView(SiteTarget.PR_SOCIAL, prCtx)
                    if (wasInActivity) {
                        val act = prCtx.baseContext as? Activity
                        val container = attachedActivityContainer
                        if (act != null && container != null) {
                            showSiteInContainer(act, container, SiteTarget.PR_SOCIAL)
                        } else {
                            attachToOverlay(prWebView!!)
                        }
                    } else {
                        attachToOverlay(prWebView!!)
                    }
                    prWebView?.loadUrl(SiteTarget.PR_SOCIAL.homeUrl)
                }
                "ig" -> {
                    val wasInActivity = manualActive && attachedSite == SiteTarget.INSTAGRAM && attachedActivityContainer != null
                    destroyWebViewSafely(igWebView)
                    igWebView = createSiteWebView(SiteTarget.INSTAGRAM, igCtx)
                    if (wasInActivity) {
                        val act = igCtx.baseContext as? Activity
                        val container = attachedActivityContainer
                        if (act != null && container != null) {
                            showSiteInContainer(act, container, SiteTarget.INSTAGRAM)
                        } else {
                            attachToOverlay(igWebView!!)
                        }
                    } else {
                        attachToOverlay(igWebView!!)
                    }
                    igWebView?.loadUrl(SiteTarget.INSTAGRAM.homeUrl)
                }
            }
            onStateDirty?.invoke()
        }
    }

    /**
     * Wipes ONLY this process's cookies, localStorage, IndexedDB, and cache.
     * Guaranteed zero effect on the other 3 isolated processes.
     */
    fun clearAll() {
        runOnMainSyncOrPost {
            try {
                val cm = CookieManager.getInstance()
                cm.removeAllCookies(null)
                cm.flush()
            } catch (_: Throwable) {
            }
            try {
                WebStorage.getInstance().deleteAllData()
            } catch (_: Throwable) {
            }
            try {
                prWebView?.clearCache(true)
                prWebView?.clearHistory()
                igWebView?.clearCache(true)
                igWebView?.clearHistory()
            } catch (_: Throwable) {
            }
            isPrConnected = false
            isIgConnected = false
            prWebView?.loadUrl(SiteTarget.PR_SOCIAL.homeUrl)
            igWebView?.loadUrl(SiteTarget.INSTAGRAM.homeUrl)
            appendLog("Données isolées effacées (slot $slotIndex uniquement)")
            onStateDirty?.invoke()
        }
    }

    fun refreshCookieFlags() {
        try {
            val cm = CookieManager.getInstance()
            val prCookies = cm.getCookie(SiteTarget.PR_SOCIAL.homeUrl)
            val igCookies = cm.getCookie(SiteTarget.INSTAGRAM.homeUrl)
            isPrConnected = DomainWhitelist.detectSessionFromCookies(SiteTarget.PR_SOCIAL, prCookies)
            isIgConnected = DomainWhitelist.detectSessionFromCookies(SiteTarget.INSTAGRAM, igCookies)
        } catch (_: Throwable) {
        }
    }

    fun reloadSite(site: SiteTarget) {
        runOnMainSyncOrPost {
            getWebView(site)?.reload()
        }
    }

    fun recordTick() {
        lastTickAtMs = System.currentTimeMillis()
    }

    fun appendLog(msg: String) {
        synchronized(recentLogs) {
            if (recentLogs.size >= 8) recentLogs.removeFirst()
            recentLogs.addLast(msg)
        }
        onLogLine?.invoke(msg)
    }

    fun recentLogsSnapshot(): List<String> = synchronized(recentLogs) { recentLogs.toList() }

    fun releaseOverlay() {
        runOnMainSyncOrPost {
            if (overlayAdded && overlayRoot != null) {
                try {
                    wm?.removeView(overlayRoot)
                } catch (_: Throwable) {
                }
                overlayAdded = false
            }
        }
    }

    fun currentDataDirSuffix(): String = PrSryApplication.activeDataDirSuffix

    override fun getWebView(site: SiteTarget): WebView? = when (site) {
        SiteTarget.PR_SOCIAL -> prWebView
        SiteTarget.INSTAGRAM -> igWebView
        SiteTarget.TIKTOK -> null
    }

    override fun switchVisibleSite(site: SiteTarget) {
        // In background overlay mode, both WebViews remain attached to overlayRoot.
        lastEventAtMs = System.currentTimeMillis()
    }

    override fun loadUrl(site: SiteTarget, url: String) {
        runOnMainSyncOrPost {
            getWebView(site)?.loadUrl(url)
        }
    }

    override fun reloadBypassCache(site: SiteTarget, fallbackUrl: String) {
        runOnMainSyncOrPost {
            val wv = getWebView(site) ?: return@runOnMainSyncOrPost
            wv.clearCache(false)
            wv.loadUrl(fallbackUrl)
        }
    }

    override fun setDesktopMode(site: SiteTarget, enabled: Boolean): Boolean {
        val wv = getWebView(site) as? RestrictedWebViewFactory.KeepAliveWebView ?: return false
        return RestrictedWebViewFactory.applyDesktopMode(wv, enabled)
    }

    private fun destroyWebViewSafely(wv: WebView?) {
        if (wv == null) return
        try {
            (wv.parent as? ViewGroup)?.removeView(wv)
            wv.stopLoading()
            wv.destroy()
        } catch (_: Throwable) {
        }
    }

    private fun runOnMainSyncOrPost(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }

    private inner class BrainJsBridge {
        @JavascriptInterface
        fun onHeartbeat(slot: Int, ticks: Int, manual: Boolean, memYield: Boolean) {
            brainAtMs = System.currentTimeMillis()
            lastTickAtMs = brainAtMs
        }

        @JavascriptInterface
        fun onManualChanged(manual: Boolean) {
            manualActive = manual
            onManualChanged?.invoke(manual)
            onStateDirty?.invoke()
        }

        @JavascriptInterface
        fun onMemChanged(memYield: Boolean) {
            onStateDirty?.invoke()
        }
    }

    companion object {
        @Volatile
        private var instance: WebHost? = null

        fun get(context: Context, slotIndex: Int): WebHost {
            val clamped = IsolatedBotContract.clampSlot(slotIndex)
            val existing = instance
            if (existing != null && existing.slotIndex == clamped) return existing
            return synchronized(this) {
                instance?.takeIf { it.slotIndex == clamped } ?: WebHost(context, clamped).also {
                    instance = it
                }
            }
        }
    }
}
