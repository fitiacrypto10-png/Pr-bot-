package com.example.browser

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.os.Message
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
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
)

@SuppressLint("SetJavaScriptEnabled")
object RestrictedWebViewFactory {

    fun create(
        context: Context,
        site: SiteTarget,
        attachScriptBridge: Boolean,
        callbacks: WebViewCallbacks,
    ): WebView {
        val cookieManager = CookieManager.getInstance()
        cookieManager.setAcceptCookie(true)

        return WebView(context).apply {
            setBackgroundColor(android.graphics.Color.parseColor("#090B10"))
            cookieManager.setAcceptThirdPartyCookies(this, true)

            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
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
                // Clean mobile Chromium-compatible UA without forcing non-standard strings
                mediaPlaybackRequiresUserGesture = true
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
                    val verdict = DomainWhitelist.validateUrl(targetUrl)
                    return if (verdict.isAllowed) {
                        false // Allow WebView to navigate inside pr.social / instagram.com
                    } else {
                        callbacks.onBlockedNavigation(site, verdict.host, verdict.reason)
                        true // Strictly block any external site or unsafe scheme!
                    }
                }

                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                    super.onPageStarted(view, url, favicon)
                    if (url != null) {
                        val verdict = DomainWhitelist.validateUrl(url)
                        if (!verdict.isAllowed && url != "about:blank") {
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

                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    CookieManager.getInstance().flush()
                    if (url != null) {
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
                    error: android.webkit.WebResourceError?,
                ) {
                    super.onReceivedError(view, request, error)
                    if (request?.isForMainFrame == true) {
                        val desc = error?.description?.toString() ?: "Erreur de chargement"
                        val code = error?.errorCode ?: -1
                        callbacks.onConsoleLog(
                            "ERROR",
                            "WebView",
                            site,
                            "Chargement impossible ($code) : $desc",
                        )
                    }
                }

                override fun onRenderProcessGone(
                    view: WebView?,
                    detail: android.webkit.RenderProcessGoneDetail?,
                ): Boolean {
                    callbacks.onConsoleLog(
                        "ERROR",
                        "WebView",
                        site,
                        "Le moteur web a redémarré. Rechargez la page si besoin.",
                    )
                    return true
                }
            }

            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                    callbacks.onProgressChanged(site, newProgress)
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
                                v?.destroy()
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

    fun clearAllSessionCookies(onComplete: () -> Unit) {
        val cm = CookieManager.getInstance()
        cm.removeAllCookies {
            cm.flush()
            onComplete()
        }
    }
}
