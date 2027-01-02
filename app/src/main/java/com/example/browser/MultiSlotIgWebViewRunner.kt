package com.example.browser

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.webkit.CookieManager
import android.webkit.WebView
import com.example.data.BrowserSlot
import com.example.data.CookieAccountStore
import com.example.domain.DomainWhitelist
import com.example.domain.SiteTarget
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import org.json.JSONTokener
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.resume

data class MultiSlotIgScriptResult(
    val outcome: AutoTaskEngine.HybridIgFallbackOutcome,
    val detail: String = "",
    val blockKind: String = "",
    val updatedIgCookie: String = "",
)

/**
 * Manages one isolated offscreen Instagram WebView per temporary multi-account slot
 * (MULTI_1 and MULTI_2).
 *
 * Each slot uses its own Chromium profile (via MULTI_PROFILE) so cookies and sessions never mix
 * with Principal or with the other multi-slot. When Python finds a task and sends the resolved
 * Instagram URL, this runner loads it and executes the user's real bundled scripts
 * (`auto_ig_follow.js` / `ig_like.js`) directly inside that isolated WebView.
 */
class MultiSlotIgWebViewRunner(
    private val context: Context,
    private val cookieStore: CookieAccountStore,
    private val log: (level: String, source: String, site: String, message: String) -> Unit,
    private val timingsProvider: () -> AdaptiveFollowTimings = {
        NetworkLatencyMonitor.computeTimings(null, VerifySpeedMode.AUTO)
    },
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val scriptCache = ConcurrentHashMap<String, String>()
    private val webViews = ConcurrentHashMap<BrowserSlot, RestrictedWebViewFactory.KeepAliveWebView>()
    private val slotMutexes = ConcurrentHashMap<BrowserSlot, Mutex>()
    private val pageLoadTokens = ConcurrentHashMap<BrowserSlot, AtomicLong>()
    private val lastLoadedUrls = ConcurrentHashMap<BrowserSlot, String>()
    private val pendingHttpAlerts = ConcurrentHashMap<BrowserSlot, Int>()
    private val slotCookiesSynced = ConcurrentHashMap<BrowserSlot, String>()

    fun isMultiProfileSupported(): Boolean = cookieStore.isMultiProfileSupported()

    fun activeWebViewCount(): Int = webViews.size

    private fun tokenFor(slot: BrowserSlot): AtomicLong =
        pageLoadTokens.computeIfAbsent(slot) { AtomicLong(0L) }

    private fun mutexFor(slot: BrowserSlot): Mutex =
        slotMutexes.computeIfAbsent(slot) { Mutex() }

    suspend fun executeIgTaskAction(
        slot: BrowserSlot,
        targetUrl: String,
        taskKind: String,
        igCookieHeader: String,
    ): MultiSlotIgScriptResult = mutexFor(slot).withLock {
        executeIgTaskActionLocked(slot, targetUrl, taskKind, igCookieHeader)
    }

    private suspend fun executeIgTaskActionLocked(
        slot: BrowserSlot,
        targetUrl: String,
        taskKind: String,
        igCookieHeader: String,
    ): MultiSlotIgScriptResult {
        if (!slot.isTemporary) {
            return MultiSlotIgScriptResult(
                outcome = AutoTaskEngine.HybridIgFallbackOutcome.FAILED,
                detail = "Le navigateur Principal utilise ses propres scripts WebView.",
            )
        }
        if (!isMultiProfileSupported()) {
            return MultiSlotIgScriptResult(
                outcome = AutoTaskEngine.HybridIgFallbackOutcome.FAILED,
                detail = "MULTI_PROFILE Chromium non supporté par cet appareil pour isoler 2 WebViews Instagram en parallèle.",
            )
        }
        if (targetUrl.isBlank() || !DomainWhitelist.isSiteUrl(targetUrl, SiteTarget.INSTAGRAM)) {
            return MultiSlotIgScriptResult(
                outcome = AutoTaskEngine.HybridIgFallbackOutcome.UNAVAILABLE,
                detail = "Lien Instagram invalide : $targetUrl",
            )
        }

        val wv = getOrCreateWebView(slot) ?: return MultiSlotIgScriptResult(
            outcome = AutoTaskEngine.HybridIgFallbackOutcome.FAILED,
            detail = "Impossible d'initialiser la WebView isolée de ${slot.shortLabel}.",
        )

        // Ensure the slot's pasted IG session cookie is present inside its isolated profile
        if (igCookieHeader.isNotBlank() && slotCookiesSynced[slot] != igCookieHeader) {
            cookieStore.syncCookiesIntoLiveManager(slot, SiteTarget.INSTAGRAM, igCookieHeader)
            slotCookiesSynced[slot] = igCookieHeader
        }

        pendingHttpAlerts.remove(slot)
        val isFollowTask = taskKind != "like"
        val actionScript = if (isFollowTask) "auto_ig_follow.js" else "ig_like.js"
        val stateScript = if (isFollowTask) "auto_ig_state.js" else "ig_like_state.js"
        val expectedConfirmed = if (isFollowTask) "following" else "liked"
        val timings = timingsProvider()
        val targetKey = normalizeIgUrlKey(targetUrl)

        val tokenBefore = tokenFor(slot).get()
        loadUrlOnMain(slot, wv, targetUrl)

        var waited = 0
        while (tokenFor(slot).get() == tokenBefore && waited < timings.igPageLoadTimeoutMs) {
            delay(250L)
            waited += 250
            if (waited % 2_000 == 0) {
                keepAwakeOnMain(wv)
            }
            if (waited >= 3_000 && waited % 1_000 == 0 && targetKey.isNotEmpty()) {
                val currentKey = normalizeIgUrlKey(readWebViewUrl(wv))
                if (currentKey == targetKey) {
                    val probe = evalScriptJson(wv, stateScript)
                    val probeState = probe?.optString("r", "unknown") ?: "unknown"
                    if (AutoTaskEngine.shouldExitIgLoadWaitEarly(currentKey, targetKey, probeState, taskKind)) {
                        break
                    }
                }
            }
        }
        delay(if (isFollowTask) 350L else 550L)

        var actionRes = evalScriptJson(wv, actionScript)
        var actionCode = actionRes?.optString("r", "notfound") ?: "notfound"
        var rateLimited = actionRes?.optBoolean("rate", false) == true

        // Time-based React render wait (matches Principal's slow-network protection)
        val renderStartMs = SystemClock.elapsedRealtime()
        val renderDeadlineMs = renderStartMs + timings.igRenderWaitTimeoutMs
        var retryFind = 0
        while (!rateLimited &&
            (actionCode == "notfound" || actionCode == "dismissed" || actionCode == "error") &&
            SystemClock.elapsedRealtime() < renderDeadlineMs
        ) {
            retryFind++
            if (actionCode == "notfound") {
                if (retryFind == 3 || retryFind == 6) {
                    evalRaw(wv, "window.scrollBy(0, 180);")
                } else if (retryFind == 8) {
                    evalRaw(wv, "window.scrollTo(0, 0);")
                }
            }
            if (retryFind % 3 == 0) {
                keepAwakeOnMain(wv)
            }
            delay(timings.igRenderPollIntervalMs)
            actionRes = evalScriptJson(wv, actionScript)
            actionCode = actionRes?.optString("r", "notfound") ?: "notfound"
            rateLimited = actionRes?.optBoolean("rate", false) == true
        }

        val freshCookie = readLiveCookie(slot)
        pendingHttpAlerts.remove(slot)?.let { code ->
            return MultiSlotIgScriptResult(
                outcome = AutoTaskEngine.HybridIgFallbackOutcome.RATE_LIMITED,
                detail = "Alerte HTTP Instagram $code dans ${slot.shortLabel}",
                blockKind = "http_$code",
                updatedIgCookie = freshCookie,
            )
        }
        if (rateLimited) {
            val blockKind = actionRes?.optString("blockKind", "").orEmpty().trim()
            if (blockKind.isNotBlank()) {
                return MultiSlotIgScriptResult(
                    outcome = AutoTaskEngine.HybridIgFallbackOutcome.RATE_LIMITED,
                    detail = "Limite Instagram ($blockKind) détectée dans ${slot.shortLabel}",
                    blockKind = blockKind,
                    updatedIgCookie = freshCookie,
                )
            }
        }

        return when (actionCode) {
            "login" -> {
                delay(2_000L)
                val recheck = evalScriptJson(wv, actionScript)
                if (recheck?.optString("r") == "login") {
                    MultiSlotIgScriptResult(
                        outcome = AutoTaskEngine.HybridIgFallbackOutcome.NEEDS_LOGIN,
                        detail = "Session Instagram expirée dans la WebView isolée de ${slot.shortLabel}",
                        updatedIgCookie = freshCookie,
                    )
                } else {
                    MultiSlotIgScriptResult(
                        outcome = AutoTaskEngine.HybridIgFallbackOutcome.FAILED,
                        detail = "Redirection connexion Instagram temporaire ($actionCode)",
                        updatedIgCookie = freshCookie,
                    )
                }
            }
            "unavailable" -> {
                val reason = actionRes?.optString("reason", "broken").orEmpty()
                MultiSlotIgScriptResult(
                    outcome = AutoTaskEngine.HybridIgFallbackOutcome.UNAVAILABLE,
                    detail = if (reason == "restricted") "Profil IG restreint" else "Page IG introuvable/supprimée",
                    updatedIgCookie = freshCookie,
                )
            }
            "review_dismissed", "review_required" -> {
                delay(400L)
                val afterReview = evalScriptJson(wv, stateScript)
                if (afterReview?.optString("r") == "following") {
                    MultiSlotIgScriptResult(
                        outcome = AutoTaskEngine.HybridIgFallbackOutcome.SUCCESS,
                        detail = "Popup de validation fermée (OK) — abonnement confirmé (${slot.shortLabel})",
                        updatedIgCookie = readLiveCookie(slot),
                    )
                } else {
                    MultiSlotIgScriptResult(
                        outcome = AutoTaskEngine.HybridIgFallbackOutcome.UNAVAILABLE,
                        detail = "Profil IG exigeant une validation manuelle (popup OK fermée)",
                        updatedIgCookie = readLiveCookie(slot),
                    )
                }
            }
            "already" -> {
                MultiSlotIgScriptResult(
                    outcome = AutoTaskEngine.HybridIgFallbackOutcome.SUCCESS,
                    detail = "Déjà effectué ($taskKind) via $actionScript",
                    updatedIgCookie = freshCookie,
                )
            }
            "clicked", "located" -> {
                if (actionCode == "located" && actionRes != null) {
                    performNativeTap(
                        webView = wv,
                        cx = actionRes.optDouble("cx", 0.0),
                        cy = actionRes.optDouble("cy", 0.0),
                        vw = actionRes.optDouble("vw", 0.0),
                        vh = actionRes.optDouble("vh", 0.0),
                    )
                }
                if (isFollowTask) {
                    confirmFollowInSlot(
                        slot = slot,
                        wv = wv,
                        actionScript = actionScript,
                        stateScript = stateScript,
                        timings = timings,
                    )
                } else {
                    delay(600L)
                    var confirmRes = evalScriptJson(wv, stateScript)
                    if (confirmRes?.optBoolean("rate", false) == true) {
                        val blockKind = confirmRes.optString("blockKind", "").trim()
                        if (blockKind.isNotBlank()) {
                            return MultiSlotIgScriptResult(
                                outcome = AutoTaskEngine.HybridIgFallbackOutcome.RATE_LIMITED,
                                detail = "Limite Instagram ($blockKind) après J'aime",
                                blockKind = blockKind,
                                updatedIgCookie = readLiveCookie(slot),
                            )
                        }
                    }
                    var confirmedState = confirmRes?.optString("r", "unknown") ?: "unknown"
                    if (confirmedState != expectedConfirmed) {
                        evalRaw(wv, "window.__pbLocateOnly = 1;")
                        val locRes = evalScriptJson(wv, "ig_like.js")
                        evalRaw(wv, "window.__pbLocateOnly = 0;")
                        val locCode = locRes?.optString("r", "") ?: ""
                        if (locCode == "already") {
                            confirmedState = "liked"
                        } else if (locCode == "located" && locRes != null) {
                            val tapped = performNativeTap(
                                webView = wv,
                                cx = locRes.optDouble("cx", 0.0),
                                cy = locRes.optDouble("cy", 0.0),
                                vw = locRes.optDouble("vw", 0.0),
                                vh = locRes.optDouble("vh", 0.0),
                            )
                            if (tapped) {
                                delay(550L)
                                confirmRes = evalScriptJson(wv, stateScript)
                                confirmedState = confirmRes?.optString("r", "unknown") ?: "unknown"
                            }
                        }
                    }
                    if (confirmedState == expectedConfirmed) {
                        MultiSlotIgScriptResult(
                            outcome = AutoTaskEngine.HybridIgFallbackOutcome.SUCCESS,
                            detail = "J'aime confirmé via $actionScript (${slot.shortLabel})",
                            updatedIgCookie = readLiveCookie(slot),
                        )
                    } else {
                        MultiSlotIgScriptResult(
                            outcome = AutoTaskEngine.HybridIgFallbackOutcome.FAILED,
                            detail = "J'aime non confirmé ($confirmedState) via $stateScript",
                            updatedIgCookie = readLiveCookie(slot),
                        )
                    }
                }
            }
            else -> {
                MultiSlotIgScriptResult(
                    outcome = AutoTaskEngine.HybridIgFallbackOutcome.FAILED,
                    detail = "Bouton Instagram introuvable ($actionCode) après $retryFind essais",
                    updatedIgCookie = freshCookie,
                )
            }
        }
    }

    private suspend fun confirmFollowInSlot(
        slot: BrowserSlot,
        wv: WebView,
        actionScript: String,
        stateScript: String,
        timings: AdaptiveFollowTimings,
    ): MultiSlotIgScriptResult {
        for (attempt in 1..timings.maxFollowAttempts) {
            delay(timings.initialConfirmDelayMs)
            var sawFollowing = false
            var revertedToBlue = false

            for (poll in 1..timings.maxConfirmPolls) {
                val stateRes = evalScriptJson(wv, stateScript)
                if (stateRes?.optBoolean("rate", false) == true) {
                    val blockKind = stateRes.optString("blockKind", "").trim()
                    if (blockKind.isNotBlank()) {
                        return MultiSlotIgScriptResult(
                            outcome = AutoTaskEngine.HybridIgFallbackOutcome.RATE_LIMITED,
                            detail = "Limite Instagram ($blockKind) dans ${slot.shortLabel}",
                            blockKind = blockKind,
                            updatedIgCookie = readLiveCookie(slot),
                        )
                    }
                }
                when (stateRes?.optString("r", "unknown") ?: "unknown") {
                    "following" -> {
                        sawFollowing = true
                        break
                    }
                    "follow" -> {
                        revertedToBlue = true
                        break
                    }
                    "review_dismissed", "review_required" -> {
                        delay(400L)
                        val afterReview = evalScriptJson(wv, stateScript)
                        if (afterReview?.optString("r") == "following") {
                            sawFollowing = true
                            break
                        }
                        return MultiSlotIgScriptResult(
                            outcome = AutoTaskEngine.HybridIgFallbackOutcome.UNAVAILABLE,
                            detail = "Profil IG exigeant une validation manuelle (popup OK fermée)",
                            updatedIgCookie = readLiveCookie(slot),
                        )
                    }
                    else -> delay(timings.pollIntervalMs)
                }
            }

            if (sawFollowing) {
                delay(timings.stabilityCheckDelayMs)
                var stable = false
                var bouncedBack = false
                for (stabilityPoll in 1..3) {
                    val recheck = evalScriptJson(wv, stateScript)
                    if (recheck?.optBoolean("rate", false) == true) {
                        val blockKind = recheck.optString("blockKind", "").trim()
                        if (blockKind.isNotBlank()) {
                            return MultiSlotIgScriptResult(
                                outcome = AutoTaskEngine.HybridIgFallbackOutcome.RATE_LIMITED,
                                detail = "Limite Instagram ($blockKind) dans ${slot.shortLabel}",
                                blockKind = blockKind,
                                updatedIgCookie = readLiveCookie(slot),
                            )
                        }
                    }
                    when (recheck?.optString("r", "unknown") ?: "unknown") {
                        "following" -> {
                            stable = true
                            break
                        }
                        "follow" -> {
                            bouncedBack = true
                            break
                        }
                        else -> delay(timings.pollIntervalMs)
                    }
                }
                if (stable) {
                    return MultiSlotIgScriptResult(
                        outcome = AutoTaskEngine.HybridIgFallbackOutcome.SUCCESS,
                        detail = "Suivi confirmé et stable ($attempt/${timings.maxFollowAttempts} · ${slot.shortLabel})",
                        updatedIgCookie = readLiveCookie(slot),
                    )
                }
                if (bouncedBack) {
                    revertedToBlue = true
                }
            }

            if (attempt < timings.maxFollowAttempts) {
                val reason = if (revertedToBlue) "redevenu bleu" else "non confirmé"
                log("WARN", actionScript, slot.shortLabel, "Suivi $reason — nouvel appui (${attempt + 1}/${timings.maxFollowAttempts}).")
                delay(timings.retryCooldownMs)
                val retryRes = evalScriptJson(wv, actionScript)
                if (retryRes?.optBoolean("rate", false) == true) {
                    val blockKind = retryRes.optString("blockKind", "").trim()
                    if (blockKind.isNotBlank()) {
                        return MultiSlotIgScriptResult(
                            outcome = AutoTaskEngine.HybridIgFallbackOutcome.RATE_LIMITED,
                            detail = "Limite Instagram ($blockKind) dans ${slot.shortLabel}",
                            blockKind = blockKind,
                            updatedIgCookie = readLiveCookie(slot),
                        )
                    }
                }
                when (retryRes?.optString("r", "notfound") ?: "notfound") {
                    "review_dismissed", "review_required" -> {
                        delay(400L)
                        val afterReview = evalScriptJson(wv, stateScript)
                        if (afterReview?.optString("r") == "following") {
                            return MultiSlotIgScriptResult(
                                outcome = AutoTaskEngine.HybridIgFallbackOutcome.SUCCESS,
                                detail = "Popup de validation fermée (OK) — suivi confirmé (${slot.shortLabel})",
                                updatedIgCookie = readLiveCookie(slot),
                            )
                        }
                        return MultiSlotIgScriptResult(
                            outcome = AutoTaskEngine.HybridIgFallbackOutcome.UNAVAILABLE,
                            detail = "Profil IG exigeant une validation manuelle (popup OK fermée)",
                            updatedIgCookie = readLiveCookie(slot),
                        )
                    }
                    "already" -> {
                        delay(timings.stabilityCheckDelayMs.coerceAtMost(1_500L))
                        val finalCheck = evalScriptJson(wv, stateScript)
                        if (finalCheck?.optString("r") == "following") {
                            return MultiSlotIgScriptResult(
                                outcome = AutoTaskEngine.HybridIgFallbackOutcome.SUCCESS,
                                detail = "Suivi confirmé après reprise (${slot.shortLabel})",
                                updatedIgCookie = readLiveCookie(slot),
                            )
                        }
                    }
                    "unavailable" -> {
                        val uReason = retryRes?.optString("reason", "broken").orEmpty()
                        return MultiSlotIgScriptResult(
                            outcome = AutoTaskEngine.HybridIgFallbackOutcome.UNAVAILABLE,
                            detail = if (uReason == "restricted") "Profil IG restreint" else "Page IG introuvable/supprimée",
                            updatedIgCookie = readLiveCookie(slot),
                        )
                    }
                    "login" -> {
                        return MultiSlotIgScriptResult(
                            outcome = AutoTaskEngine.HybridIgFallbackOutcome.NEEDS_LOGIN,
                            detail = "Session Instagram expirée dans ${slot.shortLabel}",
                            updatedIgCookie = readLiveCookie(slot),
                        )
                    }
                }
            }
        }
        return MultiSlotIgScriptResult(
            outcome = AutoTaskEngine.HybridIgFallbackOutcome.UNAVAILABLE,
            detail = "Bouton Suivre refusé après ${timings.maxFollowAttempts} tentatives (${slot.shortLabel}) — tâche annulée",
            updatedIgCookie = readLiveCookie(slot),
        )
    }

    suspend fun runWarmupStep(slot: BrowserSlot, allowLike: Boolean): String? {
        if (!slot.isTemporary || !isMultiProfileSupported()) return null
        val wv = webViews[slot] ?: return null
        return mutexFor(slot).withLock {
            val currentUrl = lastLoadedUrls[slot].orEmpty()
            if (!currentUrl.contains("instagram.com", ignoreCase = true)) {
                val tokenBefore = tokenFor(slot).get()
                loadUrlOnMain(slot, wv, SiteTarget.INSTAGRAM.homeUrl)
                var waited = 0
                while (tokenFor(slot).get() == tokenBefore && waited < 6_000) {
                    delay(250L)
                    waited += 250
                }
                delay(700L)
            }
            evalRaw(wv, "window.__pbWarmupAllowLike = ${if (allowLike) 1 else 0};")
            val res = evalScriptJson(wv, "auto_ig_warmup.js")
            res?.optString("r")?.takeIf { it.isNotBlank() }
        }
    }

    fun markCookieDirty(slot: BrowserSlot) {
        slotCookiesSynced.remove(slot)
    }

    fun releaseSlot(slot: BrowserSlot) {
        slotCookiesSynced.remove(slot)
        lastLoadedUrls.remove(slot)
        pageLoadTokens.remove(slot)
        pendingHttpAlerts.remove(slot)
        val removed = webViews.remove(slot) ?: return
        mainHandler.post {
            RestrictedWebViewFactory.safeDestroy(removed)
        }
    }

    fun releaseAll() {
        BrowserSlot.multiSlots.forEach { releaseSlot(it) }
    }

    private suspend fun getOrCreateWebView(slot: BrowserSlot): RestrictedWebViewFactory.KeepAliveWebView? {
        webViews[slot]?.let { return it }
        val profileName = slot.webViewProfileName ?: return null
        return withTimeoutOrNull(5_000L) {
            suspendCancellableCoroutine { cont ->
                mainHandler.post {
                    try {
                        webViews[slot]?.let { existing ->
                            if (cont.isActive) cont.resume(existing)
                            return@post
                        }
                        val callbacks = WebViewCallbacks(
                            onUrlChanged = { _, url -> lastLoadedUrls[slot] = url },
                            onProgressChanged = { _, _ -> },
                            onNavStateChanged = { _, _, _ -> },
                            onPageFinished = { _, url ->
                                lastLoadedUrls[slot] = url
                                tokenFor(slot).incrementAndGet()
                            },
                            onBlockedNavigation = { _, host, reason ->
                                log("WARN", "MultiWebView", slot.shortLabel, "Navigation bloquée : $host ($reason)")
                            },
                            onConsoleLog = { level, source, _, msg ->
                                if (level == "ERROR" || level == "WARN") {
                                    log(level, source, slot.shortLabel, msg)
                                }
                            },
                            onRendererGone = { _, didCrash ->
                                log(
                                    "WARN",
                                    "MultiWebView",
                                    slot.shortLabel,
                                    "Renderer WebView IG relancé (crash=$didCrash).",
                                )
                                releaseSlot(slot)
                            },
                            onSiteApiAlert = { _, code, _ ->
                                if (code == 429 || code == 403) {
                                    pendingHttpAlerts[slot] = code
                                }
                            },
                        )
                        val wv = RestrictedWebViewFactory.create(
                            context = context,
                            site = SiteTarget.INSTAGRAM,
                            profileName = profileName,
                            attachScriptBridge = true,
                            useSoftwareRendering = false,
                            callbacks = callbacks,
                        )
                        // Measure & layout to realistic mobile viewport so getBoundingClientRect()
                        // and visibility checks inside auto_ig_follow.js / ig_like.js succeed offscreen.
                        val density = context.resources.displayMetrics.density.coerceAtLeast(1f)
                        val widthPx = (412f * density).toInt().coerceAtLeast(720)
                        val heightPx = (860f * density).toInt().coerceAtLeast(1280)
                        wv.measure(
                            View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY),
                            View.MeasureSpec.makeMeasureSpec(heightPx, View.MeasureSpec.EXACTLY),
                        )
                        wv.layout(0, 0, widthPx, heightPx)
                        wv.keepAwakeInBackground = true
                        wv.onResume()
                        wv.resumeTimers()
                        webViews[slot] = wv
                        log(
                            "INFO",
                            "MultiWebView",
                            slot.shortLabel,
                            "🌐 WebView Instagram isolée prête (profil $profileName · ${widthPx}×${heightPx}).",
                        )
                        if (cont.isActive) cont.resume(wv)
                    } catch (t: Throwable) {
                        log(
                            "ERROR",
                            "MultiWebView",
                            slot.shortLabel,
                            "Échec création WebView isolée : ${t.message}",
                        )
                        if (cont.isActive) cont.resume(null)
                    }
                }
            }
        }
    }

    private suspend fun loadUrlOnMain(slot: BrowserSlot, webView: WebView, url: String) {
        withTimeoutOrNull(3_000L) {
            suspendCancellableCoroutine<Unit> { cont ->
                mainHandler.post {
                    try {
                        webView.onResume()
                        webView.resumeTimers()
                        webView.loadUrl(url)
                        lastLoadedUrls[slot] = url
                    } catch (_: Exception) {
                        // Safe no-op
                    }
                    if (cont.isActive) cont.resume(Unit)
                }
            }
        }
    }

    private fun keepAwakeOnMain(webView: RestrictedWebViewFactory.KeepAliveWebView) {
        mainHandler.post {
            try {
                webView.keepAwakeInBackground = true
                webView.onResume()
                webView.resumeTimers()
            } catch (_: Exception) {
            }
        }
    }

    private suspend fun readWebViewUrl(webView: WebView): String =
        withTimeoutOrNull(1_000L) {
            suspendCancellableCoroutine { cont ->
                mainHandler.post {
                    try {
                        if (cont.isActive) cont.resume(webView.url.orEmpty())
                    } catch (_: Exception) {
                        if (cont.isActive) cont.resume("")
                    }
                }
            }
        } ?: ""

    private fun normalizeIgUrlKey(raw: String): String {
        val trimmed = raw.trim().lowercase()
        if (trimmed.isEmpty()) return ""
        return trimmed
            .substringBefore('?')
            .substringBefore('#')
            .removePrefix("https://")
            .removePrefix("http://")
            .removePrefix("www.")
            .removePrefix("m.")
            .trimEnd('/')
    }

    private fun readLiveCookie(slot: BrowserSlot): String {
        return try {
            val cm: CookieManager = cookieStore.resolveCookieManager(slot) ?: return ""
            cm.getCookie(SiteTarget.INSTAGRAM.homeUrl).orEmpty()
        } catch (_: Throwable) {
            ""
        }
    }

    private suspend fun evalScriptJson(webView: WebView, filename: String): JSONObject? {
        val code = scriptCache.getOrPut(filename) {
            BundledScripts.loadSource(context, filename)
        }
        val raw = evalRaw(webView, code) ?: return null
        return decodeJsJsonResult(raw)
    }

    private suspend fun evalRaw(webView: WebView, js: String): String? =
        withTimeoutOrNull(12_000L) {
            suspendCancellableCoroutine { cont ->
                mainHandler.post {
                    try {
                        webView.onResume()
                        webView.resumeTimers()
                        webView.evaluateJavascript(js) { result ->
                            if (cont.isActive) cont.resume(result)
                        }
                    } catch (_: Exception) {
                        if (cont.isActive) cont.resume(null)
                    }
                }
            }
        }

    private fun decodeJsJsonResult(raw: String): JSONObject? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed == "null" || trimmed == "undefined") return null
        return try {
            val first = JSONTokener(trimmed).nextValue()
            when (first) {
                is JSONObject -> first
                is String -> {
                    val inner = first.trim()
                    if (inner.startsWith("{")) JSONObject(inner) else null
                }
                else -> null
            }
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun performNativeTap(
        webView: WebView,
        cx: Double,
        cy: Double,
        vw: Double,
        vh: Double,
    ): Boolean {
        if (vw <= 0.0 || vh <= 0.0 || cx <= 0.0 || cy <= 0.0) return false
        val downSent = withTimeoutOrNull(2_000L) {
            suspendCancellableCoroutine<Triple<Long, Float, Float>?> { cont ->
                mainHandler.post {
                    try {
                        val w = webView.width
                        val h = webView.height
                        if (w <= 0 || h <= 0) {
                            if (cont.isActive) cont.resume(null)
                            return@post
                        }
                        val px = ((cx / vw) * w).toFloat().coerceIn(2f, (w - 2).toFloat())
                        val py = ((cy / vh) * h).toFloat().coerceIn(2f, (h - 2).toFloat())
                        val downTime = SystemClock.uptimeMillis()
                        val down = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, px, py, 0)
                        webView.dispatchTouchEvent(down)
                        down.recycle()
                        if (cont.isActive) cont.resume(Triple(downTime, px, py))
                    } catch (_: Exception) {
                        if (cont.isActive) cont.resume(null)
                    }
                }
            }
        } ?: return false

        delay(70L)

        return withTimeoutOrNull(2_000L) {
            suspendCancellableCoroutine { cont ->
                mainHandler.post {
                    try {
                        val (downTime, px, py) = downSent
                        val up = MotionEvent.obtain(
                            downTime,
                            SystemClock.uptimeMillis(),
                            MotionEvent.ACTION_UP,
                            px,
                            py,
                            0,
                        )
                        webView.dispatchTouchEvent(up)
                        up.recycle()
                        if (cont.isActive) cont.resume(true)
                    } catch (_: Exception) {
                        if (cont.isActive) cont.resume(false)
                    }
                }
            }
        } ?: false
    }
}
