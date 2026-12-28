package com.example.ui.screens

import com.example.BuildConfig
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.view.View
import android.webkit.WebView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.DataSaverOn
import androidx.compose.material.icons.filled.SystemUpdateAlt
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Warning
import com.example.browser.NetworkLatencyMonitor
import com.example.browser.VerifySpeedMode
import com.example.ui.components.PauseAnalysisDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.zIndex
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.browser.AutoRunnerState
import com.example.browser.AutoTaskEngine
import com.example.browser.RestrictedWebViewFactory
import com.example.browser.RunnerPhase
import com.example.browser.ScriptExecutor
import com.example.browser.TaskMode
import com.example.browser.WebViewAccessor
import com.example.browser.WebViewCallbacks
import com.example.data.BrowserSlot
import com.example.data.ScriptEntity
import com.example.domain.DomainWhitelist
import com.example.domain.ScriptTarget
import com.example.domain.SiteTarget
import com.example.ui.BlockedAttempt
import com.example.ui.BrowserCommand
import com.example.ui.MainUiState
import com.example.ui.ScriptRunEvent
import com.example.ui.theme.BlockedRose
import com.example.ui.theme.BlockedRoseContainer
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldOnPrimary
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.EmeraldText
import com.example.ui.theme.InstagramMagenta
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianSurfaceElevated
import com.example.ui.theme.PrSocialBlue
import com.example.ui.theme.RoyaleGold
import com.example.ui.theme.RoyaleGoldBright
import com.example.ui.theme.RoyaleGoldContainer
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.ui.theme.TikTokCyan
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharedFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class DualWebViewHolder {
    var prWebView: WebView? = null
    var igWebView: WebView? = null
    var ttWebView: WebView? = null

    fun get(site: SiteTarget): WebView? = when (site) {
        SiteTarget.PR_SOCIAL -> prWebView
        SiteTarget.INSTAGRAM -> igWebView
        SiteTarget.TIKTOK -> ttWebView
    }

    fun destroyAll() {
        RestrictedWebViewFactory.safeDestroy(prWebView)
        RestrictedWebViewFactory.safeDestroy(igWebView)
        RestrictedWebViewFactory.safeDestroy(ttWebView)
        prWebView = null
        igWebView = null
        ttWebView = null
    }
}

private fun formatCompactAddress(rawUrl: String): String =
    rawUrl
        .removePrefix("https://")
        .removePrefix("http://")
        .removePrefix("www.")
        .trimEnd('/')
        .ifBlank { "pr.social/tasks" }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrowserWorkspace(
    uiState: MainUiState,
    autoRunnerState: AutoRunnerState,
    scripts: List<ScriptEntity>,
    isVisible: Boolean,
    webViewHolder: DualWebViewHolder,
    browserCommands: SharedFlow<BrowserCommand>,
    scriptRunEvents: SharedFlow<ScriptRunEvent>,
    onAttachAccessor: (WebViewAccessor) -> Unit,
    onDetachAccessor: () -> Unit,
    onStartRunner: () -> Unit,
    onStopRunner: () -> Unit,
    onModeChange: (TaskMode) -> Unit,
    onCooldownChange: (Int) -> Unit,
    onToggleRunnerPanel: () -> Unit,
    onRefreshLiveData: () -> Unit,
    onClearPauseAnalysis: () -> Unit,
    onSelectSite: (SiteTarget) -> Unit,
    onUrlChanged: (SiteTarget, String) -> Unit,
    onProgressChanged: (SiteTarget, Int) -> Unit,
    onNavStateChanged: (SiteTarget, Boolean, Boolean) -> Unit,
    onPageFinished: (SiteTarget, String) -> Unit,
    onBlockedNavigation: (SiteTarget, String, String) -> Unit,
    onConsoleLog: (String, String, SiteTarget, String) -> Unit,
    onScriptDispatchResult: (Long, String, SiteTarget, Boolean, String) -> Unit,
    onRunScript: (ScriptEntity, SiteTarget) -> Unit,
    onToggleBubbleEnabled: (Boolean) -> Unit,
    onVibrationChange: (Boolean) -> Unit,
    onToggleDataSaver: (Boolean) -> Unit,
    onToggleNightMode: (Boolean) -> Unit,
    onSetVerifySpeedMode: (VerifySpeedMode) -> Unit = {},
    onMeasureNetworkSpeed: () -> Unit = {},
    onToggleDomScriptsPaused: (Boolean) -> Unit = {},
    onToggleRapidJsonEngine: (Boolean) -> Unit = {},
    onStartAllSlots: () -> Unit = {},
    onToggleSlotRunner: (BrowserSlot) -> Unit = {},
    onToggleWebViewSoftwareMode: (Boolean) -> Unit,
    onReturnToGate: () -> Unit,
    onOpenScriptsTab: () -> Unit,
    onOpenConsoleTab: () -> Unit,
    onOpenCookieManager: (SiteTarget) -> Unit = {},
    onSiteApiAlert: (SiteTarget, Int, String?) -> Unit = { _, _, _ -> },
    onDismissBlockedBanner: () -> Unit,
    onOpenBlockedSheet: () -> Unit,
    onCheckUpdates: () -> Unit,
    onRequestOverlayPermission: () -> Unit,
    onSendCommand: (BrowserCommand) -> Unit,
) {
    val context = LocalContext.current
    var prGeneration by remember { mutableIntStateOf(0) }
    var igGeneration by remember { mutableIntStateOf(0) }
    var ttGeneration by remember { mutableIntStateOf(0) }
    var showMenuSheet by remember { mutableStateOf(false) }
    var showPauseAnalysisDialog by remember { mutableStateOf(false) }

    var prErrorMessage by remember { mutableStateOf<String?>(null) }
    var igErrorMessage by remember { mutableStateOf<String?>(null) }
    var ttErrorMessage by remember { mutableStateOf<String?>(null) }
    var prFrameCommitted by remember { mutableStateOf(false) }
    var igFrameCommitted by remember { mutableStateOf(false) }
    var ttFrameCommitted by remember { mutableStateOf(false) }
    var prLoadToken by remember { mutableIntStateOf(0) }
    var igLoadToken by remember { mutableIntStateOf(0) }
    var ttLoadToken by remember { mutableIntStateOf(0) }
    var showBlackScreenHint by remember { mutableStateOf(false) }
    var prCrashCount by remember { mutableIntStateOf(0) }
    var igCrashCount by remember { mutableIntStateOf(0) }
    var ttCrashCount by remember { mutableIntStateOf(0) }
    var prPendingUrl by remember {
        mutableStateOf(uiState.prTabState.currentUrl.ifBlank { SiteTarget.PR_SOCIAL.homeUrl })
    }
    var igPendingUrl by remember {
        mutableStateOf(uiState.igTabState.currentUrl.ifBlank { SiteTarget.INSTAGRAM.homeUrl })
    }
    var ttPendingUrl by remember {
        mutableStateOf(uiState.ttTabState.currentUrl.ifBlank { SiteTarget.TIKTOK.homeUrl })
    }
    var lastSoftwareMode by remember { mutableStateOf(uiState.webViewSoftwareMode) }
    var lastBrowserSlot by remember { mutableStateOf(uiState.activeBrowserSlot) }
    var sessionSoftwareFallback by remember { mutableStateOf(false) }
    val effectiveSoftwareMode = uiState.webViewSoftwareMode || sessionSoftwareFallback

    // Reset pending URLs cleanly when switching between Principal / Navigateur 1 / Navigateur 2
    LaunchedEffect(uiState.activeBrowserSlot) {
        if (lastBrowserSlot != uiState.activeBrowserSlot) {
            lastBrowserSlot = uiState.activeBrowserSlot
            prPendingUrl = uiState.prTabState.currentUrl.takeIf {
                DomainWhitelist.isSiteUrl(it, SiteTarget.PR_SOCIAL)
            } ?: SiteTarget.PR_SOCIAL.homeUrl
            igPendingUrl = uiState.igTabState.currentUrl.takeIf {
                DomainWhitelist.isSiteUrl(it, SiteTarget.INSTAGRAM)
            } ?: SiteTarget.INSTAGRAM.homeUrl
            ttPendingUrl = uiState.ttTabState.currentUrl.takeIf {
                DomainWhitelist.isSiteUrl(it, SiteTarget.TIKTOK)
            } ?: SiteTarget.TIKTOK.homeUrl
            prFrameCommitted = false
            igFrameCommitted = false
            ttFrameCommitted = false
            prErrorMessage = null
            igErrorMessage = null
            ttErrorMessage = null
            showBlackScreenHint = false
            RestrictedWebViewFactory.safeDestroy(webViewHolder.prWebView)
            RestrictedWebViewFactory.safeDestroy(webViewHolder.igWebView)
            RestrictedWebViewFactory.safeDestroy(webViewHolder.ttWebView)
            webViewHolder.prWebView = null
            webViewHolder.igWebView = null
            webViewHolder.ttWebView = null
        }
    }

    // Recreate WebViews cleanly when toggling software rendering, keeping current URLs
    LaunchedEffect(uiState.webViewSoftwareMode) {
        if (lastSoftwareMode != uiState.webViewSoftwareMode) {
            lastSoftwareMode = uiState.webViewSoftwareMode
            sessionSoftwareFallback = false
            val savedPr = webViewHolder.prWebView?.url?.takeIf { it.startsWith("https://") }
            val savedIg = webViewHolder.igWebView?.url?.takeIf { it.startsWith("https://") }
            val savedTt = webViewHolder.ttWebView?.url?.takeIf { it.startsWith("https://") }
            prPendingUrl = savedPr ?: SiteTarget.PR_SOCIAL.homeUrl
            igPendingUrl = savedIg ?: SiteTarget.INSTAGRAM.homeUrl
            ttPendingUrl = savedTt ?: SiteTarget.TIKTOK.homeUrl
            prFrameCommitted = false
            igFrameCommitted = false
            ttFrameCommitted = false
            prErrorMessage = null
            igErrorMessage = null
            ttErrorMessage = null
            showBlackScreenHint = false
            RestrictedWebViewFactory.safeDestroy(webViewHolder.prWebView)
            RestrictedWebViewFactory.safeDestroy(webViewHolder.igWebView)
            RestrictedWebViewFactory.safeDestroy(webViewHolder.ttWebView)
            webViewHolder.prWebView = null
            webViewHolder.igWebView = null
            webViewHolder.ttWebView = null
            prGeneration++
            igGeneration++
            ttGeneration++
        }
    }

    val callbacks = remember {
        WebViewCallbacks(
            onUrlChanged = onUrlChanged,
            onProgressChanged = onProgressChanged,
            onNavStateChanged = onNavStateChanged,
             onPageStarted = { site, _ ->
                when (site) {
                    SiteTarget.PR_SOCIAL -> {
                        prFrameCommitted = false
                        prLoadToken++
                    }
                    SiteTarget.INSTAGRAM -> {
                        igFrameCommitted = false
                        igLoadToken++
                    }
                    SiteTarget.TIKTOK -> {
                        ttFrameCommitted = false
                        ttLoadToken++
                    }
                }
                showBlackScreenHint = false
            },
            onPageFinished = { site, url ->
                when (site) {
                    SiteTarget.PR_SOCIAL -> prFrameCommitted = true
                    SiteTarget.INSTAGRAM -> igFrameCommitted = true
                    SiteTarget.TIKTOK -> ttFrameCommitted = true
                }
                showBlackScreenHint = false
                onPageFinished(site, url)
            },
            onBlockedNavigation = onBlockedNavigation,
            onConsoleLog = onConsoleLog,
            onPageCommitVisible = { site, _ ->
                when (site) {
                    SiteTarget.PR_SOCIAL -> {
                        prErrorMessage = null
                        prFrameCommitted = true
                    }
                    SiteTarget.INSTAGRAM -> {
                        igErrorMessage = null
                        igFrameCommitted = true
                    }
                    SiteTarget.TIKTOK -> {
                        ttErrorMessage = null
                        ttFrameCommitted = true
                    }
                }
                showBlackScreenHint = false
            },
            onPageError = { site, message ->
                when (site) {
                    SiteTarget.PR_SOCIAL -> prErrorMessage = message
                    SiteTarget.INSTAGRAM -> igErrorMessage = message
                    SiteTarget.TIKTOK -> ttErrorMessage = message
                }
            },
            onRendererGone = { crashedSite, didCrash ->
                when (crashedSite) {
                    SiteTarget.PR_SOCIAL -> {
                        prPendingUrl = RestrictedWebViewFactory.cleanRecoveryUrl(
                            SiteTarget.PR_SOCIAL,
                            uiState.prTabState.currentUrl,
                        )
                        prFrameCommitted = false
                        RestrictedWebViewFactory.safeDestroy(webViewHolder.prWebView, rendererGone = true)
                        webViewHolder.prWebView = null
                        prCrashCount++
                        if (didCrash && !effectiveSoftwareMode && prCrashCount <= 1) {
                            sessionSoftwareFallback = true
                            prGeneration++
                        } else if (prCrashCount <= 2) {
                            prGeneration++
                        } else {
                            prErrorMessage = "Le moteur web s'est arrêté de façon répétée. Appuyez sur Réessayer."
                        }
                    }
                    SiteTarget.INSTAGRAM -> {
                        igPendingUrl = RestrictedWebViewFactory.cleanRecoveryUrl(
                            SiteTarget.INSTAGRAM,
                            uiState.igTabState.currentUrl,
                        )
                        igFrameCommitted = false
                        RestrictedWebViewFactory.safeDestroy(webViewHolder.igWebView, rendererGone = true)
                        webViewHolder.igWebView = null
                        igCrashCount++
                        if (didCrash && !effectiveSoftwareMode && igCrashCount <= 1) {
                            sessionSoftwareFallback = true
                            igGeneration++
                        } else if (igCrashCount <= 2) {
                            igGeneration++
                        } else {
                            igErrorMessage = "Le moteur web s'est arrêté de façon répétée. Appuyez sur Réessayer."
                        }
                    }
                    SiteTarget.TIKTOK -> {
                        ttPendingUrl = RestrictedWebViewFactory.cleanRecoveryUrl(
                            SiteTarget.TIKTOK,
                            uiState.ttTabState.currentUrl,
                        )
                        ttFrameCommitted = false
                        RestrictedWebViewFactory.safeDestroy(webViewHolder.ttWebView, rendererGone = true)
                        webViewHolder.ttWebView = null
                        ttCrashCount++
                        if (didCrash && !effectiveSoftwareMode && ttCrashCount <= 1) {
                            sessionSoftwareFallback = true
                            ttGeneration++
                        } else if (ttCrashCount <= 2) {
                            ttGeneration++
                        } else {
                            ttErrorMessage = "Le moteur web s'est arrêté de façon répétée. Appuyez sur Réessayer."
                        }
                    }
                }
            },
            onRouteToSite = { targetSite, url ->
                when (targetSite) {
                    SiteTarget.PR_SOCIAL -> {
                        prErrorMessage = null
                        prPendingUrl = url
                    }
                    SiteTarget.INSTAGRAM -> {
                        igErrorMessage = null
                        igPendingUrl = url
                    }
                    SiteTarget.TIKTOK -> {
                        ttErrorMessage = null
                        ttPendingUrl = url
                    }
                }
                val targetView = webViewHolder.get(targetSite)
                onSelectSite(targetSite)
                if (targetView != null) {
                    targetView.post {
                        targetView.onResume()
                        targetView.resumeTimers()
                        targetView.loadUrl(url)
                    }
                }
                true
            },
            onSiteApiAlert = onSiteApiAlert,
        )
    }

    val currentActiveCommitted = when (uiState.activeBrowserSite) {
        SiteTarget.PR_SOCIAL -> prFrameCommitted
        SiteTarget.INSTAGRAM -> igFrameCommitted
        SiteTarget.TIKTOK -> ttFrameCommitted
    }
    val currentActiveLoadToken = when (uiState.activeBrowserSite) {
        SiteTarget.PR_SOCIAL -> prLoadToken
        SiteTarget.INSTAGRAM -> igLoadToken
        SiteTarget.TIKTOK -> ttLoadToken
    }
    LaunchedEffect(
        isVisible,
        uiState.activeBrowserSite,
        currentActiveCommitted,
        currentActiveLoadToken,
    ) {
        showBlackScreenHint = false
        if (!isVisible || currentActiveCommitted) return@LaunchedEffect
        val waitMs = if (uiState.activeBrowserSite == SiteTarget.INSTAGRAM) 5_500L else 8_000L
        delay(waitMs)
        val stillUncommitted = when (uiState.activeBrowserSite) {
            SiteTarget.PR_SOCIAL -> !prFrameCommitted
            SiteTarget.INSTAGRAM -> !igFrameCommitted
            SiteTarget.TIKTOK -> !ttFrameCommitted
        }
        if (stillUncommitted) {
            showBlackScreenHint = true
        }
    }

    LaunchedEffect(browserCommands) {
        browserCommands.collect { command ->
            when (command) {
                is BrowserCommand.GoBack -> webViewHolder.get(command.site)?.goBack()
                is BrowserCommand.GoForward -> webViewHolder.get(command.site)?.goForward()
                is BrowserCommand.Reload -> {
                    when (command.site) {
                        SiteTarget.PR_SOCIAL -> prErrorMessage = null
                        SiteTarget.INSTAGRAM -> igErrorMessage = null
                        SiteTarget.TIKTOK -> ttErrorMessage = null
                    }
                    webViewHolder.get(command.site)?.apply {
                        onResume()
                        resumeTimers()
                        reload()
                    }
                }
                is BrowserCommand.GoHome -> {
                    when (command.site) {
                        SiteTarget.PR_SOCIAL -> prErrorMessage = null
                        SiteTarget.INSTAGRAM -> igErrorMessage = null
                        SiteTarget.TIKTOK -> ttErrorMessage = null
                    }
                    webViewHolder.get(command.site)?.loadUrl(command.site.homeUrl)
                }
            }
        }
    }

    LaunchedEffect(scriptRunEvents) {
        scriptRunEvents.collect { event ->
            val targetView = webViewHolder.get(event.targetSite)
            if (targetView == null) {
                onScriptDispatchResult(
                    event.scriptId,
                    event.scriptName,
                    event.targetSite,
                    false,
                    "Onglet WebView non initialisé",
                )
            } else {
                ScriptExecutor.execute(
                    webView = targetView,
                    scriptName = event.scriptName,
                    rawCode = event.code,
                ) { ok, detail ->
                    onScriptDispatchResult(event.scriptId, event.scriptName, event.targetSite, ok, detail)
                }
            }
        }
    }

    LaunchedEffect(autoRunnerState.isRunning) {
        (webViewHolder.prWebView as? RestrictedWebViewFactory.KeepAliveWebView)?.keepAwakeInBackground =
            autoRunnerState.isRunning
        (webViewHolder.igWebView as? RestrictedWebViewFactory.KeepAliveWebView)?.keepAwakeInBackground =
            autoRunnerState.isRunning
        (webViewHolder.ttWebView as? RestrictedWebViewFactory.KeepAliveWebView)?.keepAwakeInBackground =
            autoRunnerState.isRunning
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, webViewHolder, autoRunnerState.isRunning) {
        val wakeRunnables = mutableListOf<Runnable>()
        val observer = LifecycleEventObserver { _, event ->
            if (autoRunnerState.isRunning &&
                (event == Lifecycle.Event.ON_PAUSE ||
                    event == Lifecycle.Event.ON_STOP ||
                    event == Lifecycle.Event.ON_RESUME)
            ) {
                val wakeNow = {
                    listOfNotNull(
                        webViewHolder.prWebView,
                        webViewHolder.igWebView,
                        webViewHolder.ttWebView,
                    ).forEach { wv ->
                        (wv as? RestrictedWebViewFactory.KeepAliveWebView)?.keepAwakeInBackground = true
                        wv.onResume()
                        wv.resumeTimers()
                    }
                }
                wakeNow()
                if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                    val r1 = Runnable { wakeNow() }
                    val r2 = Runnable { wakeNow() }
                    wakeRunnables.add(r1)
                    wakeRunnables.add(r2)
                    webViewHolder.prWebView?.postDelayed(r1, 160L)
                    webViewHolder.prWebView?.postDelayed(r2, 620L)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            wakeRunnables.forEach { webViewHolder.prWebView?.removeCallbacks(it) }
        }
    }

    val mainHandler = remember { android.os.Handler(android.os.Looper.getMainLooper()) }
    DisposableEffect(webViewHolder) {
        onAttachAccessor(
            object : WebViewAccessor {
                override fun getWebView(site: SiteTarget): WebView? = webViewHolder.get(site)

                override fun switchVisibleSite(site: SiteTarget) {
                    onSelectSite(site)
                }

                override fun loadUrl(site: SiteTarget, url: String) {
                    when (site) {
                        SiteTarget.PR_SOCIAL -> prErrorMessage = null
                        SiteTarget.INSTAGRAM -> igErrorMessage = null
                        SiteTarget.TIKTOK -> ttErrorMessage = null
                    }
                    mainHandler.post {
                        webViewHolder.get(site)?.let { wv ->
                            wv.onResume()
                            wv.resumeTimers()
                            wv.loadUrl(url)
                        }
                    }
                }

                override fun reloadBypassCache(site: SiteTarget, fallbackUrl: String) {
                    when (site) {
                        SiteTarget.PR_SOCIAL -> prErrorMessage = null
                        SiteTarget.INSTAGRAM -> igErrorMessage = null
                        SiteTarget.TIKTOK -> ttErrorMessage = null
                    }
                    mainHandler.post {
                        webViewHolder.get(site)?.let { wv ->
                            (wv as? RestrictedWebViewFactory.KeepAliveWebView)?.keepAwakeInBackground = true
                            wv.onResume()
                            wv.resumeTimers()
                            wv.stopLoading()
                            val targetUrl = fallbackUrl.ifBlank { wv.url.orEmpty() }
                            if (targetUrl.isNotBlank()) {
                                wv.loadUrl(targetUrl, AutoTaskEngine.NO_CACHE_HEADERS)
                            } else {
                                wv.reload()
                            }
                        }
                    }
                }

                override fun setDesktopMode(site: SiteTarget, enabled: Boolean): Boolean {
                    val wv = webViewHolder.get(site) ?: return false
                    if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
                        return RestrictedWebViewFactory.applyDesktopMode(wv, enabled)
                    }
                    val latch = java.util.concurrent.CountDownLatch(1)
                    var changed = false
                    mainHandler.post {
                        changed = RestrictedWebViewFactory.applyDesktopMode(wv, enabled)
                        latch.countDown()
                    }
                    try {
                        latch.await(1_000L, java.util.concurrent.TimeUnit.MILLISECONDS)
                    } catch (_: Exception) {
                        // Safe best-effort wait
                    }
                    return changed
                }
            }
        )
        onDispose {
            onDetachAccessor()
            webViewHolder.destroyAll()
        }
    }

    val activeSite = uiState.activeBrowserSite
    val tabState = uiState.activeTabState
    val activeError = when (activeSite) {
        SiteTarget.PR_SOCIAL -> prErrorMessage
        SiteTarget.INSTAGRAM -> igErrorMessage
        SiteTarget.TIKTOK -> ttErrorMessage
    }
    val activeAccent = when (activeSite) {
        SiteTarget.PR_SOCIAL -> PrSocialBlue
        SiteTarget.INSTAGRAM -> InstagramMagenta
        SiteTarget.TIKTOK -> TikTokCyan
    }
    val availableSites = remember {
        listOf(SiteTarget.PR_SOCIAL, SiteTarget.INSTAGRAM, SiteTarget.TIKTOK)
    }
    val matchingQuickScripts = remember(scripts, activeSite) {
        scripts.filter { it.isEnabled && ScriptTarget.fromKey(it.targetSite).matches(activeSite) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg),
    ) {
        // Ultra-clean single top bar (matching Image 2: <   pr.social/tasks   ↻   ⋯)
        if (isVisible) {
            Surface(
                color = ObsidianSurface,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = {
                            if (tabState.canGoBack) {
                                onSendCommand(BrowserCommand.GoBack(activeSite))
                            } else {
                                val nextIdx = (availableSites.indexOf(activeSite) + 1) % availableSites.size
                                onSelectSite(availableSites[nextIdx])
                            }
                        },
                        modifier = Modifier.testTag("browser_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                            contentDescription = stringResource(R.string.browser_back_desc),
                            tint = TextPrimary,
                            modifier = Modifier.size(26.dp),
                        )
                    }

                    // Minimal clickable address text (tap cycles smoothly through connected sites)
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                val nextIdx = (availableSites.indexOf(activeSite) + 1) % availableSites.size
                                onSelectSite(availableSites[nextIdx])
                            }
                            .padding(horizontal = 6.dp)
                            .testTag("browser_site_title_button"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(activeAccent),
                        )
                        Spacer(Modifier.width(7.dp))
                        Text(
                            text = formatCompactAddress(tabState.currentUrl),
                            style = MaterialTheme.typography.titleSmall,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (uiState.activeBrowserSlot.isTemporary) {
                            Spacer(Modifier.width(6.dp))
                            Surface(
                                color = RoyaleGoldContainer,
                                shape = CircleShape,
                                border = BorderStroke(1.dp, RoyaleGold.copy(alpha = 0.55f)),
                            ) {
                                Text(
                                    text = uiState.activeBrowserSlot.shortLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = RoyaleGoldBright,
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                )
                            }
                        }
                        if (uiState.runningSlots.size > 1) {
                            Spacer(Modifier.width(6.dp))
                            Surface(
                                color = EmeraldContainer,
                                shape = CircleShape,
                                border = BorderStroke(1.dp, EmeraldPrimary.copy(alpha = 0.65f)),
                                modifier = Modifier.testTag("browser_multi_running_badge"),
                            ) {
                                Text(
                                    text = "${uiState.runningSlots.size}/3",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = EmeraldText,
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                        if (autoRunnerState.isRunning) {
                            Spacer(Modifier.width(6.dp))
                            val badge = AutoTaskEngine.formatCycleBadge(autoRunnerState)
                            Surface(
                                color = if (autoRunnerState.phase == RunnerPhase.BATCH_COOLDOWN) {
                                    Color(0x33F59E0B)
                                } else EmeraldContainer,
                                shape = CircleShape,
                            ) {
                                Text(
                                    text = badge,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (autoRunnerState.phase == RunnerPhase.BATCH_COOLDOWN) {
                                        Color(0xFFFBBF24)
                                    } else EmeraldText,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }

                    IconButton(
                        onClick = { onOpenCookieManager(activeSite) },
                        modifier = Modifier.testTag("browser_cookie_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Key,
                            contentDescription = "Connecter avec Cookie",
                            tint = RoyaleGoldBright,
                            modifier = Modifier.size(20.dp),
                        )
                    }

                    IconButton(
                        onClick = { onSendCommand(BrowserCommand.Reload(activeSite)) },
                        modifier = Modifier.testTag("browser_reload_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = stringResource(R.string.browser_reload_desc),
                            tint = TextPrimary,
                            modifier = Modifier.size(22.dp),
                        )
                    }

                    IconButton(
                        onClick = { showMenuSheet = true },
                        modifier = Modifier.testTag("browser_menu_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.MoreHoriz,
                            contentDescription = "Menu PR SRY",
                            tint = TextPrimary,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }
            }

            if (tabState.progress in 1..99) {
                LinearProgressIndicator(
                    progress = { tabState.progress / 100f },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp),
                    color = activeAccent,
                    trackColor = ObsidianSurface,
                )
            }

            // Compact blocked navigation banner shown ONLY when an external site was actually blocked
            AnimatedVisibility(
                visible = uiState.lastBlockedBannerHost != null,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                val host = uiState.lastBlockedBannerHost
                if (host != null) {
                    Surface(
                        color = BlockedRoseContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Warning,
                                contentDescription = null,
                                tint = BlockedRose,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.browser_blocked_banner, host),
                                style = MaterialTheme.typography.bodySmall,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(onClick = onDismissBlockedBanner) {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = stringResource(R.string.action_close),
                                    tint = TextSecondary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        // Persistent Dual WebView Stack kept at full bounds so DOM layout/visibility checks still work in background tabs
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            val prIsActive = isVisible && activeSite == SiteTarget.PR_SOCIAL
            val igIsActive = isVisible && activeSite == SiteTarget.INSTAGRAM
            val ttIsActive = isVisible && activeSite == SiteTarget.TIKTOK
            val keepBothAwake = autoRunnerState.isRunning

            key(prGeneration, uiState.activeBrowserSlot) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        RestrictedWebViewFactory.create(
                            context = ctx,
                            site = SiteTarget.PR_SOCIAL,
                            profileName = uiState.activeBrowserSlot.webViewProfileName,
                            attachScriptBridge = true,
                            useSoftwareRendering = effectiveSoftwareMode,
                            callbacks = callbacks,
                        ).also {
                            it.keepAwakeInBackground = keepBothAwake
                            webViewHolder.prWebView = it
                            it.visibility = if (prIsActive) View.VISIBLE else View.INVISIBLE
                            if (prIsActive || keepBothAwake) {
                                it.onResume()
                                it.resumeTimers()
                            } else {
                                it.onPause()
                            }
                            it.tag = prIsActive to keepBothAwake
                            val targetUrl = if (lastBrowserSlot != uiState.activeBrowserSlot) {
                                uiState.prTabState.currentUrl.takeIf { url ->
                                    DomainWhitelist.isSiteUrl(url, SiteTarget.PR_SOCIAL)
                                } ?: SiteTarget.PR_SOCIAL.homeUrl
                            } else {
                                prPendingUrl
                            }
                            it.loadUrl(targetUrl)
                        }
                    },
                    update = { view ->
                        val desired = prIsActive to keepBothAwake
                        val prev = view.tag as? Pair<*, *>
                        if (prev != desired) {
                            view.visibility = if (prIsActive) View.VISIBLE else View.INVISIBLE
                            view.isFocusable = prIsActive
                            view.isFocusableInTouchMode = prIsActive
                            view.importantForAccessibility = if (prIsActive) {
                                View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
                            } else {
                                View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                            }
                            (view as? RestrictedWebViewFactory.KeepAliveWebView)?.keepAwakeInBackground =
                                keepBothAwake
                            if (prIsActive || keepBothAwake) {
                                view.onResume()
                                view.resumeTimers()
                            } else {
                                // Pause inactive tab during manual browsing so foreground scroll gets full 60fps GPU/CPU
                                view.onPause()
                            }
                            view.tag = desired
                        }
                    },
                    onRelease = { view ->
                        RestrictedWebViewFactory.safeDestroy(view)
                        if (webViewHolder.prWebView === view) {
                            webViewHolder.prWebView = null
                        }
                    },
                )
            }

            key(igGeneration, uiState.activeBrowserSlot) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        RestrictedWebViewFactory.create(
                            context = ctx,
                            site = SiteTarget.INSTAGRAM,
                            profileName = uiState.activeBrowserSlot.webViewProfileName,
                            attachScriptBridge = true,
                            useSoftwareRendering = effectiveSoftwareMode,
                            callbacks = callbacks,
                        ).also {
                            it.keepAwakeInBackground = keepBothAwake
                            webViewHolder.igWebView = it
                            it.visibility = if (igIsActive) View.VISIBLE else View.INVISIBLE
                            val targetIgUrl = if (lastBrowserSlot != uiState.activeBrowserSlot) {
                                uiState.igTabState.currentUrl.takeIf { url ->
                                    DomainWhitelist.isSiteUrl(url, SiteTarget.INSTAGRAM)
                                } ?: SiteTarget.INSTAGRAM.homeUrl
                            } else {
                                igPendingUrl
                            }
                            if (activeSite == SiteTarget.INSTAGRAM || targetIgUrl != SiteTarget.INSTAGRAM.homeUrl) {
                                if (igIsActive || keepBothAwake) {
                                    it.onResume()
                                    it.resumeTimers()
                                } else {
                                    it.onPause()
                                }
                                it.loadUrl(targetIgUrl)
                            } else if (!keepBothAwake) {
                                it.onPause()
                            }
                            it.tag = igIsActive to keepBothAwake
                        }
                    },
                    update = { view ->
                        val desired = igIsActive to keepBothAwake
                        val prev = view.tag as? Pair<*, *>
                        if (prev != desired) {
                            view.visibility = if (igIsActive) View.VISIBLE else View.INVISIBLE
                            view.isFocusable = igIsActive
                            view.isFocusableInTouchMode = igIsActive
                            view.importantForAccessibility = if (igIsActive) {
                                View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
                            } else {
                                View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                            }
                            (view as? RestrictedWebViewFactory.KeepAliveWebView)?.keepAwakeInBackground =
                                keepBothAwake
                            if (igIsActive || keepBothAwake) {
                                if (igIsActive && !keepBothAwake && view.url.isNullOrBlank()) {
                                    view.loadUrl(igPendingUrl)
                                }
                                view.onResume()
                                view.resumeTimers()
                            } else {
                                // Pause hidden Instagram WebView during manual browsing so foreground scroll stays silky smooth
                                view.onPause()
                            }
                            view.tag = desired
                        }
                    },
                    onRelease = { view ->
                        RestrictedWebViewFactory.safeDestroy(view)
                        if (webViewHolder.igWebView === view) {
                            webViewHolder.igWebView = null
                        }
                    },
                )
            }

            key(ttGeneration, uiState.activeBrowserSlot) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        RestrictedWebViewFactory.create(
                            context = ctx,
                            site = SiteTarget.TIKTOK,
                            profileName = uiState.activeBrowserSlot.webViewProfileName,
                            attachScriptBridge = true,
                            useSoftwareRendering = effectiveSoftwareMode,
                            desktopMode = true,
                            allowTikTokOAuthProvider = { true },
                            callbacks = callbacks,
                        ).also {
                            it.keepAwakeInBackground = keepBothAwake
                            webViewHolder.ttWebView = it
                            it.visibility = if (ttIsActive) View.VISIBLE else View.INVISIBLE
                            val targetTtUrl = if (lastBrowserSlot != uiState.activeBrowserSlot) {
                                uiState.ttTabState.currentUrl.takeIf { url ->
                                    DomainWhitelist.isSiteUrl(url, SiteTarget.TIKTOK)
                                } ?: SiteTarget.TIKTOK.homeUrl
                            } else {
                                ttPendingUrl
                            }
                            if (activeSite == SiteTarget.TIKTOK || uiState.isTiktokConnected || targetTtUrl != SiteTarget.TIKTOK.homeUrl) {
                                if (ttIsActive || keepBothAwake) {
                                    it.onResume()
                                    it.resumeTimers()
                                } else {
                                    it.onPause()
                                }
                                it.loadUrl(targetTtUrl)
                            } else if (!keepBothAwake) {
                                it.onPause()
                            }
                            it.tag = ttIsActive to keepBothAwake
                        }
                    },
                    update = { view ->
                        val desired = ttIsActive to keepBothAwake
                        val prev = view.tag as? Pair<*, *>
                        if (prev != desired) {
                            view.visibility = if (ttIsActive) View.VISIBLE else View.INVISIBLE
                            view.isFocusable = ttIsActive
                            view.isFocusableInTouchMode = ttIsActive
                            view.importantForAccessibility = if (ttIsActive) {
                                View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
                            } else {
                                View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                            }
                            (view as? RestrictedWebViewFactory.KeepAliveWebView)?.keepAwakeInBackground =
                                keepBothAwake
                            if (ttIsActive || keepBothAwake) {
                                if (ttIsActive && !keepBothAwake && view.url.isNullOrBlank()) {
                                    view.loadUrl(ttPendingUrl)
                                }
                                view.onResume()
                                view.resumeTimers()
                            } else {
                                view.onPause()
                            }
                            view.tag = desired
                        }
                    },
                    onRelease = { view ->
                        RestrictedWebViewFactory.safeDestroy(view)
                        if (webViewHolder.ttWebView === view) {
                            webViewHolder.ttWebView = null
                        }
                    },
                )
            }

            // Compact non-blocking recovery pill if a page stays black or slow (especially ?mtn)
            if (isVisible && activeError == null && showBlackScreenHint) {
                val hasMtnParam = tabState.currentUrl.lowercase().contains("mtn")
                Surface(
                    color = ObsidianSurface.copy(alpha = 0.96f),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, ObsidianBorder),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 12.dp, vertical = 12.dp)
                        .fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Filled.Warning,
                                contentDescription = null,
                                tint = Color(0xFFFBBF24),
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.browser_black_screen_hint),
                                style = MaterialTheme.typography.labelLarge,
                                color = TextPrimary,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(
                                onClick = { showBlackScreenHint = false },
                                modifier = Modifier.testTag("dismiss_black_screen_hint"),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = stringResource(R.string.action_close),
                                    tint = TextSecondary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Button(
                                onClick = {
                                    showBlackScreenHint = false
                                    onToggleWebViewSoftwareMode(!uiState.webViewSoftwareMode)
                                },
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = EmeraldPrimary,
                                    contentColor = EmeraldOnPrimary,
                                ),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                modifier = Modifier.weight(1f).height(48.dp).testTag("recovery_compat_button"),
                            ) {
                                Text(
                                    text = stringResource(R.string.browser_compat_mode_action),
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            OutlinedButton(
                                onClick = {
                                    showBlackScreenHint = false
                                    val cleanUrl = RestrictedWebViewFactory.cleanRecoveryUrl(
                                        activeSite,
                                        tabState.currentUrl,
                                    )
                                    webViewHolder.get(activeSite)?.apply {
                                        onResume()
                                        resumeTimers()
                                        loadUrl(cleanUrl)
                                    }
                                },
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, ObsidianBorder),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                modifier = Modifier.weight(1f).height(48.dp).testTag("recovery_reload_button"),
                            ) {
                                Text(
                                    text = if (hasMtnParam) {
                                        stringResource(R.string.browser_reload_clean)
                                    } else {
                                        stringResource(R.string.login_action_retry)
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            OutlinedButton(
                                onClick = {
                                    try {
                                        val externalUrl = RestrictedWebViewFactory.cleanRecoveryUrl(
                                            activeSite,
                                            tabState.currentUrl,
                                        )
                                        // Resolve strictly a web browser package (never Instagram/Telegram App Links)
                                        val pm = context.packageManager
                                        val probeIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com"))
                                        val resolvedBrowsers = pm.queryIntentActivities(probeIntent, 0)
                                            .mapNotNull { it.activityInfo?.packageName }
                                            .filter { pkg ->
                                                pkg != context.packageName &&
                                                    !pkg.contains("instagram", ignoreCase = true) &&
                                                    !pkg.contains("telegram", ignoreCase = true)
                                            }
                                        val browserPkg = resolvedBrowsers.firstOrNull { it == "com.android.chrome" }
                                            ?: resolvedBrowsers.firstOrNull()
                                        if (browserPkg != null) {
                                            context.startActivity(
                                                Intent(Intent.ACTION_VIEW, Uri.parse(externalUrl)).apply {
                                                    setPackage(browserPkg)
                                                }
                                            )
                                        }
                                    } catch (_: Exception) {
                                        // No external browser available
                                    }
                                },
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, ObsidianBorder),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                modifier = Modifier.height(48.dp).testTag("recovery_chrome_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.OpenInBrowser,
                                    contentDescription = stringResource(R.string.browser_open_in_chrome),
                                    tint = TextPrimary,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = stringResource(R.string.browser_open_in_chrome),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }

            // Friendly error recovery overlay if PR.SOCIAL or Instagram refuses connection
            if (isVisible && activeError != null) {
                val accent = activeAccent
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(ObsidianBg.copy(alpha = 0.96f))
                        .padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Surface(
                        color = ObsidianSurface,
                        shape = RoundedCornerShape(18.dp),
                        border = BorderStroke(1.dp, BlockedRose.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Warning,
                                contentDescription = null,
                                tint = BlockedRose,
                                modifier = Modifier.size(32.dp),
                            )
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = stringResource(R.string.login_error_title, activeSite.displayName),
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = activeError,
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(Modifier.height(16.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                OutlinedButton(
                                    onClick = { onSendCommand(BrowserCommand.GoHome(activeSite)) },
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, ObsidianBorder),
                                    modifier = Modifier.weight(1f).height(48.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.login_action_open_home),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = TextPrimary,
                                    )
                                }
                                Button(
                                    onClick = { onSendCommand(BrowserCommand.Reload(activeSite)) },
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = accent,
                                        contentColor = TextPrimary,
                                    ),
                                    modifier = Modifier.weight(1f).height(48.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.login_action_retry),
                                        style = MaterialTheme.typography.labelLarge,
                                    )
                                }
                            }
                            TextButton(
                                onClick = {
                                    when (activeSite) {
                                        SiteTarget.PR_SOCIAL -> prErrorMessage = null
                                        SiteTarget.INSTAGRAM -> igErrorMessage = null
                                        SiteTarget.TIKTOK -> ttErrorMessage = null
                                    }
                                },
                                modifier = Modifier.height(48.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.login_action_show_page),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = TextSecondary,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Sleek Overflow Menu Bottom Sheet (houses all controls cleanly out of the main browser view)
    if (showMenuSheet) {
        val hasOverlayPerm = Settings.canDrawOverlays(context)
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showMenuSheet = false },
            sheetState = sheetState,
            containerColor = ObsidianSurface,
            contentColor = TextPrimary,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Switch between PR.SOCIAL and Instagram
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(ObsidianBg)
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    SiteSwitchPill(
                        label = "PR.SOCIAL",
                        accent = PrSocialBlue,
                        selected = activeSite == SiteTarget.PR_SOCIAL,
                        modifier = Modifier.weight(1f).testTag("menu_tab_pr_social"),
                        onClick = {
                            onSelectSite(SiteTarget.PR_SOCIAL)
                            showMenuSheet = false
                        },
                    )
                    SiteSwitchPill(
                        label = "Instagram",
                        accent = InstagramMagenta,
                        selected = activeSite == SiteTarget.INSTAGRAM,
                        modifier = Modifier.weight(1f).testTag("menu_tab_instagram"),
                        onClick = {
                            onSelectSite(SiteTarget.INSTAGRAM)
                            showMenuSheet = false
                        },
                    )
                    SiteSwitchPill(
                        label = "TikTok",
                        accent = TikTokCyan,
                        selected = activeSite == SiteTarget.TIKTOK,
                        modifier = Modifier.weight(1f).testTag("menu_tab_tiktok"),
                        onClick = {
                            onSelectSite(SiteTarget.TIKTOK)
                            showMenuSheet = false
                        },
                    )
                }

                // Compact PR SRY Control Card
                Surface(
                    color = ObsidianSurfaceElevated,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(
                        1.dp,
                        if (autoRunnerState.isRunning) EmeraldPrimary.copy(alpha = 0.45f) else ObsidianBorder,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = when {
                                        autoRunnerState.isRunning && autoRunnerState.isNightModeActive ->
                                            "PR SRY Nuit · Cycle #${autoRunnerState.cycleNumber.coerceAtLeast(1)}"
                                        autoRunnerState.isRunning -> "PR SRY · Cycle #${autoRunnerState.cycleNumber.coerceAtLeast(1)}"
                                        else -> "PR SRY · PR.SOCIAL + Instagram"
                                    },
                                    style = MaterialTheme.typography.titleSmall,
                                    color = TextPrimary,
                                )
                                Text(
                                    text = when {
                                        autoRunnerState.phase == RunnerPhase.BATCH_COOLDOWN &&
                                            autoRunnerState.batchRestRemainingSeconds > 0 ->
                                            "En pause · ${AutoTaskEngine.formatCountdownMmSs(autoRunnerState.batchRestRemainingSeconds)}"
                                        autoRunnerState.isRunning ->
                                            "${autoRunnerState.phase.label} · ${AutoTaskEngine.formatCycleBadge(autoRunnerState)}"
                                        else ->
                                            "Exécution automatique · ${uiState.activeBrowserSlot.shortLabel}"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Button(
                                onClick = {
                                    if (autoRunnerState.isRunning) onStopRunner() else onStartRunner()
                                },
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (autoRunnerState.isRunning) BlockedRose else EmeraldPrimary,
                                    contentColor = if (autoRunnerState.isRunning) TextPrimary else EmeraldOnPrimary,
                                ),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                                modifier = Modifier.height(48.dp).testTag("menu_runner_toggle_button"),
                            ) {
                                Icon(
                                    imageVector = if (autoRunnerState.isRunning) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = if (autoRunnerState.isRunning) "Arrêter" else "Lancer",
                                    style = MaterialTheme.typography.labelLarge,
                                )
                            }
                        }

                        // Compact mode selector
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            TaskMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = autoRunnerState.mode == mode,
                                    onClick = { onModeChange(mode) },
                                    label = {
                                        Text(
                                            text = mode.label,
                                            style = MaterialTheme.typography.labelSmall,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = EmeraldContainer,
                                        selectedLabelColor = EmeraldText,
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp),
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "Vibration de validation",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                            )
                            Switch(
                                checked = autoRunnerState.vibrationEnabled,
                                onCheckedChange = onVibrationChange,
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = EmeraldPrimary,
                                    checkedTrackColor = EmeraldContainer,
                                ),
                                modifier = Modifier.testTag("menu_vibration_switch"),
                            )
                        }

                        OutlinedButton(
                            onClick = {
                                showMenuSheet = false
                                showPauseAnalysisDialog = true
                            },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, EmeraldPrimary.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("menu_pause_analysis_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Analytics,
                                contentDescription = null,
                                tint = EmeraldText,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Rapport d'analyse PR.SOCIAL (${autoRunnerState.pauseAnalysis.totalPauses})",
                                style = MaterialTheme.typography.labelLarge,
                                color = EmeraldText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                // Multi-browser simultaneous card + Rapid Engine / DOM-pause toggle
                Surface(
                    color = ObsidianSurfaceElevated,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(
                        1.dp,
                        if (uiState.useRapidJsonEngine) EmeraldPrimary.copy(alpha = 0.55f) else ObsidianBorder,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Bolt,
                                contentDescription = null,
                                tint = if (uiState.useRapidJsonEngine) EmeraldPrimary else TextSecondary,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Principal : Scripts · Multi : Python + Scripts",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = TextPrimary,
                                )
                                Text(
                                    text = "Les navigateurs 1 & 2 utilisent Python (lien & vérif) + tes scripts IG isolés.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = EmeraldText,
                                )
                            }
                            Switch(
                                checked = uiState.useRapidJsonEngine,
                                onCheckedChange = onToggleRapidJsonEngine,
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = EmeraldOnPrimary,
                                    checkedTrackColor = EmeraldPrimary,
                                ),
                                modifier = Modifier.testTag("menu_rapid_engine_switch"),
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                                BrowserSlot.entries.forEach { slot ->
                                    val isLockedSlot = com.example.ui.MainViewModel.MULTI_ACCOUNT_LOCKED && slot.isTemporary
                                    val isRunningSlot = !isLockedSlot && uiState.runningSlots.contains(slot)
                                    val isReadySlot = !isLockedSlot && uiState.readySlots.contains(slot)
                                    val count = uiState.slotRunnerStates[slot]?.completedInSession ?: 0
                                    Surface(
                                        color = when {
                                            isRunningSlot -> EmeraldContainer
                                            isLockedSlot -> RoyaleGoldContainer.copy(alpha = 0.22f)
                                            else -> ObsidianBg
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(
                                            1.dp,
                                            when {
                                                isRunningSlot -> EmeraldPrimary
                                                isLockedSlot -> RoyaleGold.copy(alpha = 0.48f)
                                                else -> ObsidianBorder
                                            },
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable(enabled = isLockedSlot || isReadySlot || isRunningSlot) {
                                                onToggleSlotRunner(slot)
                                            }
                                            .testTag("menu_slot_toggle_${slot.id.lowercase()}"),
                                    ) {
                                        Column(
                                            modifier = Modifier.fillMaxSize(),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.Center,
                                        ) {
                                            Text(
                                                text = slot.shortLabel.replace("Navigateur ", "Nav "),
                                                style = MaterialTheme.typography.labelMedium,
                                                color = when {
                                                    isRunningSlot -> EmeraldText
                                                    isLockedSlot -> RoyaleGoldBright
                                                    else -> TextPrimary
                                                },
                                                maxLines = 1,
                                            )
                                            Text(
                                                text = when {
                                                    isLockedSlot -> "Bientôt"
                                                    isRunningSlot -> "Actif · $count"
                                                    isReadySlot -> "Lancer"
                                                    else -> "Vide"
                                                },
                                                fontFamily = JetBrainsMonoFontFamily,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = when {
                                                    isRunningSlot -> EmeraldPrimary
                                                    isLockedSlot -> RoyaleGold
                                                    else -> TextTertiary
                                                },
                                                maxLines = 1,
                                            )
                                        }
                                    }
                                }
                            }
                            if (!com.example.ui.MainViewModel.MULTI_ACCOUNT_LOCKED && uiState.readySlots.size > 1) {
                                OutlinedButton(
                                    onClick = {
                                        showMenuSheet = false
                                        onStartAllSlots()
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, EmeraldPrimary.copy(alpha = 0.65f)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("menu_start_all_slots_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.PlayArrow,
                                        contentDescription = null,
                                        tint = EmeraldPrimary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = "Tout lancer en parallèle (${uiState.readySlots.size}/3)",
                                        color = EmeraldText,
                                        style = MaterialTheme.typography.labelLarge,
                                    )
                                }
                            }
                    }
                }

                // Night Mode Auto Switch (23:00 start if online 22:00-01:00, stops at 06:00)
                Surface(
                    color = ObsidianSurfaceElevated,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(
                        1.dp,
                        if (uiState.nightModeEnabled) RoyaleGold.copy(alpha = 0.55f) else ObsidianBorder,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Bedtime,
                            contentDescription = null,
                            tint = if (uiState.nightModeEnabled) RoyaleGoldBright else TextSecondary,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Mode Nuit auto (23h → 06h)",
                                style = MaterialTheme.typography.titleSmall,
                                color = TextPrimary,
                            )
                            Text(
                                text = if (uiState.nightModeEnabled) {
                                    uiState.nightStatusLabel
                                } else {
                                    "Planification nocturne automatique"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (uiState.nightModeEnabled) RoyaleGoldBright else TextSecondary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Switch(
                            checked = uiState.nightModeEnabled,
                            onCheckedChange = onToggleNightMode,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = ObsidianBg,
                                checkedTrackColor = RoyaleGold,
                            ),
                            modifier = Modifier.testTag("menu_night_mode_switch"),
                        )
                    }
                }

                // Verification Speed ("Haute vitesse de vérification") & Live Network Latency (ms)
                val adaptiveTimings = remember(uiState.networkLatencyMs, uiState.verifySpeedMode) {
                    NetworkLatencyMonitor.computeTimings(
                        latencyMs = uiState.networkLatencyMs,
                        speedMode = uiState.verifySpeedMode,
                    )
                }
                val isHighSpeed = uiState.verifySpeedMode == VerifySpeedMode.HIGH
                Surface(
                    color = ObsidianSurfaceElevated,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(
                        1.dp,
                        if (isHighSpeed) EmeraldPrimary.copy(alpha = 0.6f) else ObsidianBorder,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Speed,
                                contentDescription = null,
                                tint = when (uiState.verifySpeedMode) {
                                    VerifySpeedMode.HIGH -> EmeraldPrimary
                                    VerifySpeedMode.SAFE -> RoyaleGoldBright
                                    VerifySpeedMode.AUTO -> TextPrimary
                                },
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Vitesse de vérification",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = TextPrimary,
                                )
                                val pingLabel = uiState.networkLatencyMs?.let { "$it ms · ${uiState.networkQualityLabel}" }
                                    ?: "Réseau non testé"
                                Text(
                                    text = "$pingLabel · IG ~${adaptiveTimings.displayConfirmSeconds} · PR ~${adaptiveTimings.displayPrWaitSeconds}",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (uiState.networkLatencyMs != null) EmeraldText else TextSecondary,
                                    maxLines = 2,
                                )
                            }
                            IconButton(
                                onClick = onMeasureNetworkSpeed,
                                enabled = !uiState.isMeasuringLatency,
                                modifier = Modifier.testTag("menu_network_test_button"),
                            ) {
                                if (uiState.isMeasuringLatency) {
                                    CircularProgressIndicator(
                                        strokeWidth = 2.dp,
                                        color = EmeraldPrimary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Filled.Refresh,
                                        contentDescription = "Tester la vitesse réseau (ms)",
                                        tint = EmeraldPrimary,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            VerifySpeedMode.entries.forEach { mode ->
                                val selected = uiState.verifySpeedMode == mode
                                val activeBorder = if (mode == VerifySpeedMode.SAFE) RoyaleGold else EmeraldPrimary
                                val activeBg = if (mode == VerifySpeedMode.SAFE) {
                                    RoyaleGoldContainer.copy(alpha = 0.35f)
                                } else {
                                    EmeraldContainer
                                }
                                val activeText = if (mode == VerifySpeedMode.SAFE) RoyaleGoldBright else EmeraldText
                                Surface(
                                    color = if (selected) activeBg else ObsidianBg,
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, if (selected) activeBorder else ObsidianBorder),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { onSetVerifySpeedMode(mode) }
                                        .testTag("menu_speed_${mode.id}"),
                                ) {
                                    Box(
                                        modifier = Modifier.fillMaxSize().padding(horizontal = 4.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = if (mode == VerifySpeedMode.HIGH) "Haute vitesse" else mode.shortLabel,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = if (selected) activeText else TextSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // External system floating bubble toggle
                Surface(
                    color = ObsidianSurfaceElevated,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, ObsidianBorder),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Layers,
                            contentDescription = null,
                            tint = EmeraldPrimary,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Bulle flottante externe",
                                style = MaterialTheme.typography.titleSmall,
                                color = TextPrimary,
                            )
                            Text(
                                text = if (hasOverlayPerm) {
                                    "Visible au-dessus des autres apps"
                                } else {
                                    "Autorisation requise pour afficher hors de l'app"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                            )
                        }
                        if (hasOverlayPerm) {
                            Switch(
                                checked = uiState.bubbleEnabled,
                                onCheckedChange = onToggleBubbleEnabled,
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = EmeraldOnPrimary,
                                    checkedTrackColor = EmeraldPrimary,
                                ),
                                modifier = Modifier.testTag("menu_bubble_switch"),
                            )
                        } else {
                            Button(
                                onClick = {
                                    showMenuSheet = false
                                    onRequestOverlayPermission()
                                },
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = EmeraldPrimary,
                                    contentColor = EmeraldOnPrimary,
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                modifier = Modifier.height(48.dp),
                            ) {
                                Text("Autoriser", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }

                // Eco Data Mode switch (blocks HD videos/reels, CDN photos, fonts & telemetry -> 1 GB lasts 5–6h+)
                Surface(
                    color = ObsidianSurfaceElevated,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(
                        1.dp,
                        if (uiState.dataSaverEnabled) EmeraldPrimary.copy(alpha = 0.55f) else ObsidianBorder,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DataSaverOn,
                            contentDescription = null,
                            tint = if (uiState.dataSaverEnabled) EmeraldPrimary else TextSecondary,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Éco Data (1 Go → 5–6h)",
                                style = MaterialTheme.typography.titleSmall,
                                color = TextPrimary,
                            )
                            Text(
                                text = if (uiState.dataSaverEnabled) {
                                    if (uiState.dataSaverBlockedCount > 0L) {
                                        "Actif · ${uiState.dataSaverBlockedCount} médias bloqués"
                                    } else {
                                        "Vidéos, reels, photos CDN & suivi bloqués"
                                    }
                                } else {
                                    "Désactivé (images & vidéos complètes)"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (uiState.dataSaverEnabled) EmeraldText else TextSecondary,
                            )
                        }
                        Switch(
                            checked = uiState.dataSaverEnabled,
                            onCheckedChange = { enabled ->
                                onToggleDataSaver(enabled)
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = EmeraldOnPrimary,
                                checkedTrackColor = EmeraldPrimary,
                            ),
                            modifier = Modifier.testTag("menu_data_saver_switch"),
                        )
                    }
                }

                // Software rendering compatibility switch (fixes black screen on MIUI / certain WebView builds)
                Surface(
                    color = ObsidianSurfaceElevated,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(
                        1.dp,
                        if (uiState.webViewSoftwareMode) EmeraldPrimary.copy(alpha = 0.5f) else ObsidianBorder,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Tune,
                            contentDescription = null,
                            tint = if (uiState.webViewSoftwareMode) EmeraldPrimary else TextSecondary,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.browser_compat_mode_title),
                                style = MaterialTheme.typography.titleSmall,
                                color = TextPrimary,
                            )
                            Text(
                                text = if (uiState.webViewSoftwareMode) {
                                    stringResource(R.string.browser_compat_mode_on)
                                } else {
                                    stringResource(R.string.browser_compat_mode_off)
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                            )
                        }
                        Switch(
                            checked = uiState.webViewSoftwareMode,
                            onCheckedChange = { enabled ->
                                showMenuSheet = false
                                onToggleWebViewSoftwareMode(enabled)
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = EmeraldOnPrimary,
                                checkedTrackColor = EmeraldPrimary,
                            ),
                            modifier = Modifier.testTag("menu_compat_mode_switch"),
                        )
                    }
                }

                // Cookie multi-account import/export & 1-tap switcher
                OutlinedButton(
                    onClick = {
                        showMenuSheet = false
                        onOpenCookieManager(activeSite)
                    },
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, RoyaleGold.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("menu_cookie_manager_button"),
                ) {
                    val multiLocked = com.example.ui.MainViewModel.MULTI_ACCOUNT_LOCKED
                    Icon(
                        imageVector = if (multiLocked) Icons.Filled.Lock else Icons.Filled.Key,
                        contentDescription = null,
                        tint = RoyaleGoldBright,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (multiLocked) {
                            "Multi-compte · Bientôt"
                        } else {
                            "Multi-compte avec cookies · ${uiState.activeBrowserSlot.shortLabel}"
                        },
                        color = TextPrimary,
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                // Check for updates (GitHub -> MediaFire announcement)
                OutlinedButton(
                    onClick = {
                        showMenuSheet = false
                        onCheckUpdates()
                    },
                    enabled = !uiState.isCheckingUpdate,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, ObsidianBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("menu_check_updates_button"),
                ) {
                    if (uiState.isCheckingUpdate) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            color = EmeraldPrimary,
                            modifier = Modifier.size(16.dp),
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Filled.SystemUpdateAlt,
                            contentDescription = null,
                            tint = if (uiState.autoUpdatePaused) RoyaleGoldBright else EmeraldPrimary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = when {
                            uiState.isCheckingUpdate -> "Vérification..."
                            uiState.autoUpdatePaused ->
                                "Mises à jour en pause · v${BuildConfig.VERSION_NAME} (#${BuildConfig.VERSION_CODE})"
                            else ->
                                "Vérifier les mises à jour · v${BuildConfig.VERSION_NAME} (#${BuildConfig.VERSION_CODE})"
                        },
                        color = TextPrimary,
                        style = MaterialTheme.typography.labelLarge,
                    )
                }

                // Quick Navigation Actions Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    MenuTileButton(
                        icon = Icons.Filled.VerifiedUser,
                        label = "Portail",
                        tint = EmeraldPrimary,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            showMenuSheet = false
                            onReturnToGate()
                        },
                    )
                    MenuTileButton(
                        icon = Icons.Filled.Home,
                        label = "Accueil",
                        modifier = Modifier.weight(1f),
                        onClick = {
                            onSendCommand(BrowserCommand.GoHome(activeSite))
                            showMenuSheet = false
                        },
                    )
                    MenuTileButton(
                        icon = if (uiState.isAdminUnlocked) Icons.Filled.Code else Icons.Filled.Lock,
                        label = "Scripts",
                        tint = if (uiState.isAdminUnlocked) TextPrimary else Color(0xFFFBBF24),
                        modifier = Modifier.weight(1f),
                        onClick = {
                            showMenuSheet = false
                            onOpenScriptsTab()
                        },
                    )
                    MenuTileButton(
                        icon = Icons.Filled.Terminal,
                        label = "Console",
                        modifier = Modifier.weight(1f),
                        onClick = {
                            showMenuSheet = false
                            onOpenConsoleTab()
                        },
                    )
                    MenuTileButton(
                        icon = Icons.Filled.Shield,
                        label = "${uiState.blockedAttempts.size}",
                        tint = if (uiState.blockedAttempts.isNotEmpty()) BlockedRose else EmeraldPrimary,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            showMenuSheet = false
                            onOpenBlockedSheet()
                        },
                    )
                }

                // Quick Scripts Strip (only visible when Admin Scripts space is unlocked)
                if (uiState.isAdminUnlocked && matchingQuickScripts.isNotEmpty()) {
                    Text(
                        text = "Scripts rapides (${activeSite.displayName})",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary,
                    )
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(matchingQuickScripts, key = { it.id }) { script ->
                            Surface(
                                color = EmeraldContainer.copy(alpha = 0.85f),
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, EmeraldPrimary.copy(alpha = 0.4f)),
                                modifier = Modifier
                                    .height(48.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        showMenuSheet = false
                                        onRunScript(script, activeSite)
                                    },
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.PlayArrow,
                                        contentDescription = null,
                                        tint = EmeraldPrimary,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = script.name,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = EmeraldText,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showPauseAnalysisDialog) {
        PauseAnalysisDialog(
            runner = autoRunnerState,
            onClearAnalysis = onClearPauseAnalysis,
            onDismiss = { showPauseAnalysisDialog = false },
        )
    }
}

@Composable
private fun SiteSwitchPill(
    label: String,
    accent: Color,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        color = if (selected) ObsidianSurfaceElevated else Color.Transparent,
        shape = RoundedCornerShape(10.dp),
        border = if (selected) BorderStroke(1.dp, accent.copy(alpha = 0.65f)) else null,
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(if (selected) accent else TextTertiary),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                color = if (selected) TextPrimary else TextSecondary,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            )
        }
    }
}

@Composable
private fun MenuTileButton(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    tint: Color = TextPrimary,
    onClick: () -> Unit,
) {
    Surface(
        color = ObsidianSurfaceElevated,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, ObsidianBorder),
        modifier = modifier
            .height(58.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = tint,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary,
                maxLines = 1,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BlockedDomainsSheet(
    attempts: List<BlockedAttempt>,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val timeFormatter = remember { SimpleDateFormat("HH:mm:ss", Locale.FRANCE) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ObsidianSurface,
        contentColor = TextPrimary,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.Shield,
                    contentDescription = null,
                    tint = EmeraldPrimary,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = stringResource(R.string.blocked_sheet_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary,
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.blocked_sheet_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
            )
            Spacer(Modifier.height(14.dp))

            if (attempts.isEmpty()) {
                Surface(
                    color = ObsidianSurfaceElevated,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = stringResource(R.string.blocked_sheet_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    items(attempts) { attempt ->
                        Surface(
                            color = BlockedRoseContainer.copy(alpha = 0.65f),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, BlockedRose.copy(alpha = 0.35f)),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Warning,
                                    contentDescription = null,
                                    tint = BlockedRose,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = attempt.blockedHost,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = TextPrimary,
                                    )
                                    Text(
                                        text = "${attempt.reason} • depuis ${attempt.sourceSite.displayName}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextSecondary,
                                    )
                                }
                                Text(
                                    text = timeFormatter.format(Date(attempt.timestamp)),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextTertiary,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
