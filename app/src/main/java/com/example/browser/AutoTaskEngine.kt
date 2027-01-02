package com.example.browser

import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.webkit.WebView
import com.example.domain.DomainWhitelist
import com.example.domain.SiteTarget
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.random.Random

enum class TaskMode(val label: String) {
    FOLLOW_ONLY("Abonnements"),
    LIKE_ONLY("J'aime"),
    FOLLOW_THEN_LIKE("Abo + J'aime"),
}

enum class RunnerPhase(val label: String) {
    IDLE("En veille"),
    CHECKING_STATS("Vérification Mes tâches"),
    CHECKING_IG("Vérification Instagram"),
    SELECTING_TASK("Sélection PR.SOCIAL"),
    OPENING_PANEL("Analyse de la fiche"),
    STARTING_TASK("Démarrage tâche"),
    FINDING_LINK("Extraction du lien"),
    LOADING_INSTAGRAM("Ouverture Instagram"),
    EXECUTING_IG_ACTION("Action Instagram"),
    CONFIRMING_IG_ACTION("Confirmation IG"),
    VERIFYING_PR("Validation PR.SOCIAL"),
    COOLDOWN("Pause sécurité"),
    BATCH_COOLDOWN("Pause 5 min"),
    PAUSED("En pause"),
    RATE_LIMITED("Limite détectée"),
    NEEDS_LOGIN("Reconnexion requise"),
    NO_TASKS("Aucune tâche disponible"),
    COMPLETED("Cycle terminé"),
}

data class PrSocialStats(
    val balance: Double? = null,
    val inProgress: Int? = null,
    val verifying: Int? = null,
    val rejected: Int? = null,
    val validated: Int? = null,
    val todayGain: Double? = null,
    val todayCount: Int? = null,
    val paidTotal: Double? = null,
    val lastHourCount: Int? = null,
    val lastScanPages: Int = 0,
    val baselineValidated: Int? = null,
    val baselineRejected: Int? = null,
    val baselineVerifying: Int? = null,
    val baselineEarned: Double? = null,
    val sessionValidated: Int = 0,
    val sessionVerifyingDelta: Int = 0,
    val sessionRejected: Int = 0,
    val sessionEarned: Double = 0.0,
    val updatedAt: Long? = null,
)

data class AutoRunnerState(
    val isRunning: Boolean = false,
    val isPaused: Boolean = false,
    val phase: RunnerPhase = RunnerPhase.IDLE,
    val mode: TaskMode = TaskMode.FOLLOW_THEN_LIKE,
    val currentTaskKind: String = "follow", // "follow" | "like"
    val currentTargetUrl: String = "",
    val completedInSession: Int = 0,
    val completedTotal: Int = 0,
    val cycleNumber: Int = 1,
    val cycleArmed: Boolean = true,
    val midPauseDoneInCycle: Boolean = false,
    val tasksSinceLastPrPause: Int = 0,
    val waitingForPrPauseAfter50: Boolean = false,
    val skippedInSession: Int = 0,
    val errorsInSession: Int = 0,
    val batchRestRemainingSeconds: Int = 0,
    val igUsername: String? = null,
    val ttUsername: String? = null,
    val activeTaskPlatform: String = "instagram",
    val stats: PrSocialStats = PrSocialStats(),
    val lastDetail: String = "Prêt · Cycle 45 tâches (pause 25 min)",
    val pauseReason: String = "",
    val cooldownSeconds: Int = 6,
    val maxTasksPerSession: Int = AutoTaskEngine.CYCLE_TOTAL_TASKS,
    val activeScriptView: Boolean = false,
    val vibrationEnabled: Boolean = false,
    val nightModeEnabled: Boolean = false,
    val isNightModeActive: Boolean = false,
    val nightStatusLabel: String = "Désactivé",
    val igShieldRemainingSeconds: Int = 0,
    val igShieldReason: String = "",
    val followReviewRemainingSeconds: Int = 0,
    val verifySpeedMode: VerifySpeedMode = VerifySpeedMode.AUTO,
    val networkLatencyMs: Int? = null,
    val networkQualityLabel: String = "Auto",
    val pauseAnalysis: PrPauseAnalysisSummary = PrPauseAnalysisSummary(),
)

interface WebViewAccessor {
    fun getWebView(site: SiteTarget): WebView?
    fun switchVisibleSite(site: SiteTarget)
    fun loadUrl(site: SiteTarget, url: String)
    fun reloadBypassCache(site: SiteTarget, fallbackUrl: String) {
        loadUrl(site, fallbackUrl)
    }
    fun setDesktopMode(site: SiteTarget, enabled: Boolean): Boolean = false
}

/**
 * Orchestrates the exact state machine encoded in the user's bundled scripts
 * across the restricted PR.SOCIAL and Instagram WebViews.
 */
class AutoTaskEngine(
    private val context: Context,
    private val scope: CoroutineScope,
    private val log: (level: String, source: String, site: String, message: String) -> Unit,
    private val onBlockedExternal: (SiteTarget, String, String) -> Unit,
    private val onToast: (String) -> Unit,
) {
    private val _state = MutableStateFlow(AutoRunnerState())
    val state: StateFlow<AutoRunnerState> = _state.asStateFlow()

    private var runnerJob: Job? = null
    private var accessor: WebViewAccessor? = null
    private var lastLoadedIgUrl: String = ""
    private var lastLoadedTtUrl: String = ""
    @Volatile
    private var igPageLoadToken: Long = 0L
    @Volatile
    private var ttPageLoadToken: Long = 0L
    @Volatile
    private var prPageLoadToken: Long = 0L
    @Volatile
    private var activeTaskPlatform: String = "instagram"
    @Volatile
    private var igPausedUntilMs: Long = 0L
    @Volatile
    private var igPauseStartedAtMs: Long = 0L
    @Volatile
    private var ttPausedUntilMs: Long = 0L
    @Volatile
    private var verifiedTtTasksCount: Int = 0
    @Volatile
    private var ttSyncAttemptedThisSession: Boolean = false
    private val mainHandler = Handler(Looper.getMainLooper())

    private val scriptCache = mutableMapOf<String, String>()
    private val triedTaskKeys = mutableSetOf<String>()
    private val smartTracker = PrSmartSessionTracker()
    private var tasksSinceMyTasksSync = 0
    private val pausedFlow = MutableStateFlow(false)
    private var phaseBeforePause: RunnerPhase = RunnerPhase.SELECTING_TASK
    private var detailBeforePause: String = ""
    private var lastPauseAnchorMs: Long = 0L
    private val recentCompletedTimestampsMs = mutableListOf<Long>()
    var onPauseAnalysisChanged: ((PrPauseAnalysisSummary) -> Unit)? = null
    var pythonApiClient: PythonApiClient? = null
    var prCookieProvider: (() -> String)? = null
    var isInstagramConnectedProvider: (() -> Boolean)? = null
    var isTikTokConnectedProvider: (() -> Boolean)? = null
    var isTtSyncDoneProvider: (() -> Boolean)? = null
    var onTtSyncDone: (() -> Unit)? = null
    @Volatile
    private var lastLatencyMeasureMs: Long = 0L

    fun setVerifySpeedMode(mode: VerifySpeedMode) {
        _state.update { it.copy(verifySpeedMode = mode) }
    }

    fun applyNetworkLatency(snapshot: NetworkLatencySnapshot) {
        lastLatencyMeasureMs = System.currentTimeMillis()
        _state.update {
            it.copy(
                networkLatencyMs = snapshot.latencyMs ?: it.networkLatencyMs,
                networkQualityLabel = if (snapshot.isValid) snapshot.quality.label else it.networkQualityLabel,
            )
        }
    }

    fun currentAdaptiveTimings(): AdaptiveFollowTimings {
        val snap = _state.value
        return NetworkLatencyMonitor.computeTimings(
            latencyMs = snap.networkLatencyMs,
            speedMode = snap.verifySpeedMode,
        )
    }

    private suspend fun refreshLatencyIfStale(force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && lastLatencyMeasureMs > 0L && (now - lastLatencyMeasureMs) < NetworkLatencyMonitor.AUTO_REMEASURE_INTERVAL_MS) {
            return
        }
        val measured = NetworkLatencyMonitor.measureLatency()
        if (measured.isValid) {
            applyNetworkLatency(measured)
            val timings = currentAdaptiveTimings()
            log(
                "INFO",
                "réseau",
                "Système",
                "Réseau mesuré : ${measured.latencyMs} ms (${measured.quality.label}) · confirmation IG ~${timings.displayConfirmSeconds} · vérif PR ~${timings.displayPrWaitSeconds}.",
            )
        } else if (lastLatencyMeasureMs == 0L) {
            lastLatencyMeasureMs = now
        }
    }

    fun reportSiteHttpAlert(site: SiteTarget, statusCode: Int, retryAfterHeader: String?) {
        if (site == SiteTarget.INSTAGRAM && statusCode == 429) {
            if (!_state.value.isRunning) {
                return
            }
            val wasActive = smartTracker.isIgShieldActive()
            smartTracker.recordIgHttpAlert(statusCode, retryAfterHeader)
            val rem = smartTracker.engageIgShield("http_429")
            val reason = smartTracker.igShieldReason.ifBlank { "HTTP 429 IG" }
            _state.update {
                it.copy(
                    igShieldRemainingSeconds = rem,
                    igShieldReason = reason,
                    batchRestRemainingSeconds = rem,
                    pauseReason = "Protection IG ($reason) · reprise dans ${formatCountdownMmSs(rem)}.",
                )
            }
            if (!wasActive) {
                log("WARN", "anti_ban", "Instagram", "🛡️ Bouclier IG activé (HTTP 429) — pause Instagram ${rem / 60} min.")
            }
        }
    }

    fun onCookieAccountSwitched(site: SiteTarget) {
        if (site == SiteTarget.INSTAGRAM || site == SiteTarget.PR_SOCIAL || site == SiteTarget.TIKTOK) {
            smartTracker.clearAll()
            triedTaskKeys.clear()
            if (site == SiteTarget.INSTAGRAM || site == SiteTarget.PR_SOCIAL) {
                igPausedUntilMs = 0L
                igPauseStartedAtMs = 0L
            }
            if (site == SiteTarget.TIKTOK || site == SiteTarget.PR_SOCIAL) {
                ttPausedUntilMs = 0L
                if (site == SiteTarget.TIKTOK) {
                    verifiedTtTasksCount = 0
                    ttSyncAttemptedThisSession = false
                }
            }
            syncSmartTimersToState()
        }
    }

    private fun syncSmartTimersToState() {
        val igRem = smartTracker.igShieldRemainingSeconds()
        val followRem = smartTracker.followReviewRemainingSeconds()
        _state.update {
            it.copy(
                igShieldRemainingSeconds = igRem,
                igShieldReason = if (igRem > 0) smartTracker.igShieldReason else "",
                followReviewRemainingSeconds = followRem,
            )
        }
    }

    private suspend fun handleFollowReviewLock(prView: WebView, hint: String) {
        val wasPaused = smartTracker.isFollowReviewPaused()
        val rem = smartTracker.pauseFollowsForReview()
        syncSmartTimersToState()
        if (!wasPaused) {
            log(
                "WARN",
                "auto_select",
                "PR.SOCIAL",
                "⏳ Vérification des abonnements en cours (${hint.take(70)}) — abonnements en pause ${rem / 60} min, bascule sur J'aime / autre réseau.",
            )
        }
        evalRaw(prView, "window.__pbScroll = 0;")
    }

    private suspend fun handleRate429(waitSeconds: Int, hint: String) {
        val safeWait = waitSeconds.coerceIn(15, 180)
        smartTracker.engagePrRateLimit(safeWait)
        log("WARN", "PR.SOCIAL", "PR.SOCIAL", "⏳ HTTP 429 PR.SOCIAL (${hint.take(70)}) — attente ${safeWait}s.")
        waitSafetyCooldown(
            seconds = safeWait,
            prefix = "PR.SOCIAL 429 · attente",
            reason = "PR.SOCIAL demande de patienter ${safeWait}s (Retry-After).",
        )
    }

    private suspend fun handleIgShieldTriggered(
        blockKind: String,
        sourceTag: String,
    ): TaskExecutionOutcome {
        val secs = smartTracker.engageIgShield(blockKind)
        val reasonLabel = smartTracker.igShieldReason
        syncSmartTimersToState()
        if (igPauseStartedAtMs == 0L) {
            igPauseStartedAtMs = System.currentTimeMillis()
        }
        val cooldown = secs.coerceAtMost(RATE_LIMIT_COOLDOWN_SECONDS * 3)
        log(
            "ERROR",
            sourceTag,
            "Instagram",
            "🛡️ Bouclier IG activé ($reasonLabel · ${secs / 60} min) — pause sécurité ${cooldown / 60} min.",
        )
        waitSafetyCooldown(
            seconds = cooldown,
            prefix = "Bouclier IG ($reasonLabel)",
            reason = "Instagram a renvoyé un signal de protection ($reasonLabel) : pause sécurité automatique pour éviter toute suspension.",
            acc = accessor,
            isInstagramPause = true,
        )
        syncSmartTimersToState()
        return TaskExecutionOutcome.RATE_LIMITED
    }

    private fun pruneAndCountLocalRollingHour(nowMs: Long = System.currentTimeMillis()): Int {
        val cutoff = nowMs - 60L * 60L * 1000L
        recentCompletedTimestampsMs.removeAll { it < cutoff }
        return recentCompletedTimestampsMs.size
    }

    fun attachAccessor(webViewAccessor: WebViewAccessor) {
        accessor = webViewAccessor
    }

    fun detachAccessor() {
        accessor = null
    }

    fun setPauseAnalysis(summary: PrPauseAnalysisSummary) {
        _state.update { it.copy(pauseAnalysis = summary) }
    }

    fun clearPauseAnalysis() {
        val empty = PrPauseAnalysisSummary()
        _state.update { it.copy(pauseAnalysis = empty) }
        onPauseAnalysisChanged?.invoke(empty)
        log("INFO", "analyse", "Système", "Rapport d'analyse des pauses PR.SOCIAL réinitialisé.")
    }

    private fun updatePauseAnalysis(transform: (PrPauseAnalysisSummary) -> PrPauseAnalysisSummary) {
        val updated = transform(_state.value.pauseAnalysis)
        _state.update { it.copy(pauseAnalysis = updated) }
        onPauseAnalysisChanged?.invoke(updated)
    }

    fun setMode(mode: TaskMode) {
        _state.update { it.copy(mode = mode) }
    }

    fun setCooldownSeconds(seconds: Int) {
        _state.update { it.copy(cooldownSeconds = seconds.coerceIn(6, 30)) }
    }

    fun setMaxTasks(max: Int) {
        _state.update { it.copy(maxTasksPerSession = max.coerceIn(1, 100)) }
    }

    fun setVibrationEnabled(enabled: Boolean) {
        _state.update { it.copy(vibrationEnabled = enabled) }
    }

    fun setNightModeStatus(enabled: Boolean, active: Boolean, label: String) {
        val targetBatch = if (active) NIGHT_CYCLE_TOTAL_TASKS else CYCLE_TOTAL_TASKS
        _state.update { current ->
            current.copy(
                nightModeEnabled = enabled,
                isNightModeActive = active,
                nightStatusLabel = label,
                maxTasksPerSession = if (current.isRunning || active) targetBatch else current.maxTasksPerSession,
            )
        }
    }

    fun onPageFinished(site: SiteTarget, url: String) {
        when (site) {
            SiteTarget.INSTAGRAM -> {
                lastLoadedIgUrl = url
                igPageLoadToken++
                scope.launch {
                    delay(1200)
                    refreshIgUsername()
                }
            }
            SiteTarget.TIKTOK -> {
                lastLoadedTtUrl = url
                ttPageLoadToken++
                scope.launch {
                    delay(1200)
                    refreshTtUsername()
                }
            }
            SiteTarget.PR_SOCIAL -> {
                prPageLoadToken++
                scope.launch {
                    delay(1000)
                    refreshPrStats()
                }
            }
        }
    }

    fun refreshIgUsername() {
        val webView = accessor?.getWebView(SiteTarget.INSTAGRAM) ?: return
        scope.launch {
            val json = evalScriptJson(webView, "ig_whoami.js") ?: return@launch
            val user = json.optString("u", "").trim()
            if (json.optString("r") == "ok" && user.isNotEmpty()) {
                val previous = _state.value.igUsername
                _state.update { it.copy(igUsername = user) }
                if (previous != user) {
                    log("INFO", "ig_whoami", "Instagram", "Compte détecté : @$user")
                }
            }
        }
    }

    fun refreshTtUsername() {
        val webView = accessor?.getWebView(SiteTarget.TIKTOK) ?: return
        scope.launch {
            val json = evalScriptJson(webView, "tt_whoami.js") ?: return@launch
            val user = json.optString("username", json.optString("u", "")).trim()
            if (json.optString("r") == "ok" && user.isNotEmpty()) {
                val previous = _state.value.ttUsername
                _state.update { it.copy(ttUsername = user) }
                if (previous != user) {
                    log("INFO", "tt_whoami", "TikTok", "Compte TikTok détecté : @$user")
                }
            }
        }
    }

    private fun hasInstagramConnected(acc: WebViewAccessor): Boolean {
        if (acc.getWebView(SiteTarget.INSTAGRAM) == null) return false
        return isInstagramConnectedProvider?.invoke() ?: true
    }

    private fun hasTikTokConnected(acc: WebViewAccessor): Boolean {
        if (acc.getWebView(SiteTarget.TIKTOK) == null) return false
        return isTikTokConnectedProvider?.invoke() ?: false
    }

    private fun setActivePlatform(platform: String) {
        val normalized = if (platform == "tiktok") "tiktok" else "instagram"
        activeTaskPlatform = normalized
        _state.update { it.copy(activeTaskPlatform = normalized) }
    }

    fun refreshPrStats() {
        val webView = accessor?.getWebView(SiteTarget.PR_SOCIAL) ?: return
        scope.launch {
            val json = evalScriptJson(webView, "auto_stats.js") ?: return@launch
            if (json.optString("r") == "ok") {
                applyStatsJson(json, setAsBaseline = false)
            }
        }
    }

    private fun applyStatsJson(json: JSONObject, setAsBaseline: Boolean) {
        val balance = json.optDouble("balance").takeIf { json.has("balance") && !it.isNaN() }
        val inProgress = if (json.has("in_progress")) json.optInt("in_progress") else null
        val verifying = if (json.has("verifying")) json.optInt("verifying") else null
        val rejected = if (json.has("rejected")) json.optInt("rejected") else null
        val validatedRaw = if (json.has("validated")) json.optInt("validated") else null
        val todayGain = json.optDouble("gain").takeIf { json.has("gain") && !it.isNaN() }
        val todayCount = if (json.has("count")) json.optInt("count") else null
        val paidTotal = json.optDouble("paid_total").takeIf { json.has("paid_total") && !it.isNaN() }

        _state.update { current ->
            val prev = current.stats
            val nextBalance = balance ?: prev.balance
            val nextInProgress = inProgress ?: prev.inProgress
            val nextVerifying = verifying ?: prev.verifying
            val nextRejected = rejected ?: prev.rejected
            val nextTodayGain = todayGain ?: prev.todayGain
            val nextTodayCount = todayCount ?: prev.todayCount
            val nextPaidTotal = paidTotal ?: prev.paidTotal
            // Keep Payée/Validée strictly separate from Aujourd'hui (todayCount)
            val nextValidated = validatedRaw ?: prev.validated
            val currentEarnedMetric = nextPaidTotal ?: nextBalance ?: nextTodayGain

            val baseVal = if (setAsBaseline) (nextValidated ?: 0) else prev.baselineValidated
            val baseRej = if (setAsBaseline) (nextRejected ?: 0) else prev.baselineRejected
            val baseVerif = if (setAsBaseline) (nextVerifying ?: 0) else prev.baselineVerifying
            val baseEarn = if (setAsBaseline) (currentEarnedMetric ?: 0.0) else prev.baselineEarned

            val sesVal = if (setAsBaseline) 0 else if (baseVal != null && nextValidated != null) {
                (nextValidated - baseVal).coerceAtLeast(0)
            } else prev.sessionValidated

            val sesVerifDelta = if (setAsBaseline) 0 else if (baseVerif != null && nextVerifying != null) {
                nextVerifying - baseVerif
            } else prev.sessionVerifyingDelta

            val sesRej = if (setAsBaseline) 0 else if (baseRej != null && nextRejected != null) {
                (nextRejected - baseRej).coerceAtLeast(0)
            } else prev.sessionRejected

            val sesEarn = if (setAsBaseline) 0.0 else if (baseEarn != null && currentEarnedMetric != null) {
                (currentEarnedMetric - baseEarn).coerceAtLeast(0.0)
            } else prev.sessionEarned

            current.copy(
                stats = PrSocialStats(
                    balance = nextBalance,
                    inProgress = nextInProgress,
                    verifying = nextVerifying,
                    rejected = nextRejected,
                    validated = nextValidated,
                    todayGain = nextTodayGain,
                    todayCount = nextTodayCount,
                    paidTotal = nextPaidTotal,
                    lastHourCount = prev.lastHourCount,
                    lastScanPages = prev.lastScanPages,
                    baselineValidated = baseVal,
                    baselineRejected = baseRej,
                    baselineVerifying = baseVerif,
                    baselineEarned = baseEarn,
                    sessionValidated = sesVal,
                    sessionVerifyingDelta = sesVerifDelta,
                    sessionRejected = sesRej,
                    sessionEarned = sesEarn,
                    updatedAt = System.currentTimeMillis(),
                ),
            )
        }
    }

    private fun applyPythonStatsSnapshot(snap: PrStatsSnapshot, setAsBaseline: Boolean) {
        val json = JSONObject().apply {
            snap.balance?.let { put("balance", it) }
            snap.inProgress?.let { put("in_progress", it) }
            snap.verifying?.let { put("verifying", it) }
            snap.rejected?.let { put("rejected", it) }
            snap.validated?.let { put("validated", it) }
            snap.todayGain?.let { put("gain", it) }
            snap.todayCount?.let { put("count", it) }
            snap.paidTotal?.let { put("paid_total", it) }
        }
        applyStatsJson(json, setAsBaseline = setAsBaseline)
        snap.lastHourCount?.let { hourCount ->
            val localHour = pruneAndCountLocalRollingHour()
            _state.update { cur ->
                cur.copy(
                    stats = cur.stats.copy(
                        lastHourCount = maxOf(hourCount, localHour, cur.stats.lastHourCount ?: 0),
                    ),
                )
            }
        }
    }

    enum class HybridIgFallbackOutcome {
        SUCCESS,
        UNAVAILABLE,
        NEEDS_LOGIN,
        RATE_LIMITED,
        FAILED,
    }

    /**
     * Pushes live task rewards & excluded keys from the Python JSON feed into the PR WebView
     * so auto_select.js immediately prioritizes the same high-reward / in-progress tasks.
     */
    suspend fun pushExternalTaskCacheToWebView(tasks: List<PrTaskItem>, triedIds: Set<String>) {
        val prView = accessor?.getWebView(SiteTarget.PR_SOCIAL) ?: return
        val cacheJson = JSONObject()
        for (t in tasks.take(80)) {
            val entry = JSONObject().apply {
                put("kind", t.kind)
                put("reward", t.reward ?: 0.0)
                put("inProgress", t.isInProgress)
            }
            cacheJson.put(t.id, entry)
        }
        val triedJson = JSONObject(triedIds.associateWith { 1 })
        evalRaw(
            prView,
            "window.__pbPrTaskCache = Object.assign(window.__pbPrTaskCache || {}, $cacheJson); " +
                "window.__pbTried = Object.assign(window.__pbTried || {}, $triedJson);",
        )
    }

    /**
     * Executes an Instagram Follow/Like inside the visible WebView using auto_ig_follow.js / ig_like.js +
     * native MotionEvent tap when Python HTTP cannot execute or confirm the task.
     */
    suspend fun executeHybridIgActionFallback(targetUrl: String, taskKind: String): HybridIgFallbackOutcome {
        val acc = accessor ?: return HybridIgFallbackOutcome.FAILED
        val prView = acc.getWebView(SiteTarget.PR_SOCIAL) ?: return HybridIgFallbackOutcome.FAILED
        val igView = acc.getWebView(SiteTarget.INSTAGRAM) ?: return HybridIgFallbackOutcome.FAILED
        return when (
            performInstagramTaskAction(
                acc = acc,
                prView = prView,
                igView = igView,
                igUrl = targetUrl,
                taskKind = taskKind,
                forceReload = true,
            )
        ) {
            TaskExecutionOutcome.SUCCESS -> HybridIgFallbackOutcome.SUCCESS
            TaskExecutionOutcome.NEEDS_LOGIN -> HybridIgFallbackOutcome.NEEDS_LOGIN
            TaskExecutionOutcome.RATE_LIMITED -> HybridIgFallbackOutcome.RATE_LIMITED
            TaskExecutionOutcome.SKIPPED -> HybridIgFallbackOutcome.UNAVAILABLE
        }
    }

    /**
     * Verifies the currently started PR.SOCIAL task through the DOM verifier (auto_verify.js)
     * when HTTP /api-check did not confirm yet.
     */
    suspend fun verifyPrTaskDomFallback(targetUrl: String?, taskKind: String): Boolean {
        val acc = accessor ?: return false
        val prView = acc.getWebView(SiteTarget.PR_SOCIAL) ?: return false
        val igView = acc.getWebView(SiteTarget.INSTAGRAM)
        acc.switchVisibleSite(SiteTarget.PR_SOCIAL)
        evalRaw(prView, "window.__pbVerifyMode = 'check_only';")
        val check = evalScriptJson(prView, "auto_verify.js")
        evalRaw(prView, "window.__pbVerifyMode = 'click';")
        if (check?.optBoolean("hasCheck", false) != true && check?.optBoolean("hasContinue", false) != true) {
            val tokenBefore = prPageLoadToken
            acc.loadUrl(SiteTarget.PR_SOCIAL, SiteTarget.PR_SOCIAL.homeUrl)
            var waited = 0
            while (prPageLoadToken == tokenBefore && waited < 4_500) {
                delay(250)
                waited += 250
            }
            delay(500)
        }
        return verifyPrTaskWithObstacleRecovery(
            acc = acc,
            prView = prView,
            igView = igView,
            targetUrl = targetUrl,
            taskKind = taskKind,
        )
    }

    /**
     * Runs one human-like warmup scroll/like step inside the Instagram WebView during cycle cooldown.
     */
    suspend fun runHybridDomWarmupStep(allowLike: Boolean): String? {
        val acc = accessor ?: return null
        val igView = acc.getWebView(SiteTarget.INSTAGRAM) ?: return null
        val currentKey = normalizeIgUrlKey(lastLoadedIgUrl)
        if (!currentKey.startsWith("instagram.com")) {
            val tokenBefore = igPageLoadToken
            acc.loadUrl(SiteTarget.INSTAGRAM, "https://www.instagram.com/")
            var waited = 0
            while (igPageLoadToken == tokenBefore && waited < 6_000) {
                delay(250)
                waited += 250
            }
            delay(800)
        }
        evalRaw(igView, "window.__pbWarmupAllowLike = ${if (allowLike) 1 else 0};")
        val res = evalScriptJson(igView, "auto_ig_warmup.js")
        return res?.optString("r")?.takeIf { it.isNotBlank() }
    }

    fun triggerValidationVibration() {
        try {
            val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as? android.os.Vibrator
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator?.vibrate(android.os.VibrationEffect.createOneShot(70, android.os.VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                vibrator?.vibrate(70L)
            }
        } catch (_: Exception) {}
    }

    fun recordExternalPauseEvent(
        runnerSnapshot: AutoRunnerState,
        hint: String,
        rawSeconds: Int,
        bufferedSeconds: Int,
        scopeLabel: String = "all",
    ) {
        val pauseNowMs = System.currentTimeMillis()
        val elapsedMin = if (lastPauseAnchorMs > 0L) {
            ((pauseNowMs - lastPauseAnchorMs) / 60_000L).toInt().coerceAtLeast(0)
        } else 0
        lastPauseAnchorMs = pauseNowMs
        val recordedEvent = PrPauseEvent(
            index = _state.value.pauseAnalysis.events.size + 1,
            timestampMs = pauseNowMs,
            tasksSinceLastPause = runnerSnapshot.tasksSinceLastPrPause,
            totalSessionTasks = runnerSnapshot.completedTotal,
            todayCountAtPause = runnerSnapshot.stats.todayCount,
            lastHourCountAtPause = runnerSnapshot.stats.lastHourCount,
            elapsedSinceLastEventMinutes = elapsedMin,
            reportedDurationSeconds = rawSeconds,
            durationText = formatCountdownMmSs(rawSeconds),
            durationSource = "http_sync",
            bufferedWaitSeconds = bufferedSeconds,
            scope = scopeLabel,
            rawHint = hint.take(140),
            wasCycleArmed = runnerSnapshot.cycleArmed,
            cycleNumber = runnerSnapshot.cycleNumber,
        )
        updatePauseAnalysis { prev ->
            prev.copy(
                events = (prev.events + recordedEvent).takeLast(PrPauseAnalysisSummary.MAX_STORED_EVENTS),
                maxTasksWithoutPause = maxOf(prev.maxTasksWithoutPause, runnerSnapshot.tasksSinceLastPrPause),
            )
        }
    }

    fun start() {
        if (_state.value.isRunning) return
        val acc = accessor ?: run {
            onToast("Ouvrez d'abord le navigateur")
            return
        }

        runnerJob?.cancel()
        pausedFlow.value = false
        runnerJob = scope.launch {
            try {
                runLoop(acc)
            } catch (_: CancellationException) {
                pausedFlow.value = false
                _state.update {
                    if (it.isRunning) {
                        it.copy(
                            isRunning = false,
                            isPaused = false,
                            phase = RunnerPhase.IDLE,
                            batchRestRemainingSeconds = 0,
                            pauseReason = "",
                            lastDetail = "Arrêté par l'utilisateur",
                        )
                    } else it
                }
            } finally {
                pausedFlow.value = false
                keepWebViewsAwake(
                    acc.getWebView(SiteTarget.PR_SOCIAL),
                    acc.getWebView(SiteTarget.INSTAGRAM),
                    awake = false,
                    ttView = acc.getWebView(SiteTarget.TIKTOK),
                )
            }
        }
    }

    fun pause() {
        val current = _state.value
        if (!current.isRunning || current.isPaused) return
        phaseBeforePause = if (current.phase == RunnerPhase.PAUSED) RunnerPhase.SELECTING_TASK else current.phase
        detailBeforePause = current.lastDetail
        pausedFlow.value = true
        _state.update {
            it.copy(
                isPaused = true,
                phase = RunnerPhase.PAUSED,
                lastDetail = if (it.batchRestRemainingSeconds > 0) {
                    "Pause manuelle · chrono figé à ${formatCountdownMmSs(it.batchRestRemainingSeconds)}"
                } else {
                    "En pause par l'utilisateur — appuyez sur Reprendre"
                },
            )
        }
        log("INFO", "PR SRY", "Système", "Tâches mises en pause.")
    }

    fun resume() {
        val current = _state.value
        if (!current.isRunning || !current.isPaused) return
        val targetPhase = if (current.batchRestRemainingSeconds > 0 &&
            (phaseBeforePause == RunnerPhase.BATCH_COOLDOWN || phaseBeforePause == RunnerPhase.RATE_LIMITED)
        ) {
            phaseBeforePause
        } else if (phaseBeforePause == RunnerPhase.PAUSED) {
            RunnerPhase.SELECTING_TASK
        } else {
            phaseBeforePause
        }
        val targetDetail = detailBeforePause.ifBlank { "Reprise des tâches..." }
        _state.update {
            it.copy(
                isPaused = false,
                phase = targetPhase,
                lastDetail = targetDetail,
            )
        }
        pausedFlow.value = false
        log("INFO", "PR SRY", "Système", "Reprise des tâches.")
    }

    fun togglePause() {
        if (_state.value.isPaused) resume() else pause()
    }

    private suspend fun awaitIfPaused() {
        while (pausedFlow.value && currentCoroutineContext().isActive && _state.value.isRunning) {
            pausedFlow.first { !it }
        }
    }

    fun stop(reason: String = "PR SRY arrêté") {
        pausedFlow.value = false
        runnerJob?.cancel()
        runnerJob = null
        keepWebViewsAwake(
            accessor?.getWebView(SiteTarget.PR_SOCIAL),
            accessor?.getWebView(SiteTarget.INSTAGRAM),
            awake = false,
            ttView = accessor?.getWebView(SiteTarget.TIKTOK),
        )
        smartTracker.clearIgShield()
        _state.update {
            it.copy(
                isRunning = false,
                isPaused = false,
                phase = RunnerPhase.IDLE,
                batchRestRemainingSeconds = 0,
                pauseReason = "",
                igShieldRemainingSeconds = 0,
                igShieldReason = "",
                lastDetail = reason,
                currentTargetUrl = "",
            )
        }
        log("INFO", "PR SRY", "Système", reason)
    }

    fun clearSessionCounters() {
        triedTaskKeys.clear()
        smartTracker.clearAll()
        igPausedUntilMs = 0L
        igPauseStartedAtMs = 0L
        ttPausedUntilMs = 0L
        verifiedTtTasksCount = 0
        ttSyncAttemptedThisSession = false
        _state.update {
            it.copy(
                completedInSession = 0,
                completedTotal = 0,
                cycleNumber = 0,
                cycleArmed = false,
                midPauseDoneInCycle = false,
                tasksSinceLastPrPause = 0,
                waitingForPrPauseAfter50 = false,
                skippedInSession = 0,
                errorsInSession = 0,
                batchRestRemainingSeconds = 0,
                igShieldRemainingSeconds = 0,
                igShieldReason = "",
                followReviewRemainingSeconds = 0,
            )
        }
    }

    private enum class TaskExecutionOutcome {
        SUCCESS,
        RATE_LIMITED,
        NEEDS_LOGIN,
        SKIPPED,
    }

    private class LoopSessionState {
        var skipContinue: Boolean = false
        var lastSelectWasContinue: Boolean = false
        var consecutiveInProgressAlerts: Int = 0
        var emptyReloadCount: Int = 0
        var consecutiveScrollOnlyCount: Int = 0
        var consecutiveNextPageCount: Int = 0
        var lastSelectedKey: String? = null
        val skippedRetryCountByUrl: MutableMap<String, Int> = mutableMapOf()
        var consecutiveStuckSkips: Int = 0
    }

    private data class TickAvailability(
        val igConnected: Boolean,
        val ttConnected: Boolean,
        val igShieldActive: Boolean,
        val igAvailableNow: Boolean,
        val ttAvailableNow: Boolean,
        val isTikTokNow: Boolean,
        val platformLabel: String,
    )

    private data class SelectStepResult(
        val proceed: Boolean = false,
        val shouldBreak: Boolean = false,
        val pendingDirectVerify: Boolean = false,
        val taskKind: String = "follow",
    )

    private data class PanelStartResult(
        val proceed: Boolean = false,
        val taskKind: String = "follow",
    )

    private suspend fun initRunLoopSession(acc: WebViewAccessor) {
        val initialMode = _state.value.mode
        val initialNightActive = _state.value.isNightModeActive
        val initialBatchLimit = if (initialNightActive) NIGHT_CYCLE_TOTAL_TASKS else CYCLE_TOTAL_TASKS
        tasksSinceMyTasksSync = 0

        val nowStartMs = System.currentTimeMillis()
        lastPauseAnchorMs = nowStartMs
        updatePauseAnalysis { it.copy(lastSessionStartMs = nowStartMs) }

        _state.update {
            it.copy(
                isRunning = true,
                isPaused = false,
                phase = RunnerPhase.CHECKING_STATS,
                batchRestRemainingSeconds = 0,
                pauseReason = "",
                cycleArmed = true,
                cycleNumber = 1,
                completedInSession = 0,
                midPauseDoneInCycle = false,
                tasksSinceLastPrPause = 0,
                waitingForPrPauseAfter50 = false,
                maxTasksPerSession = initialBatchLimit,
                lastDetail = if (initialNightActive) {
                    "Mode Nuit · lecture bilan initial (/dashboard + /my-tasks)..."
                } else {
                    "Cycle #1 · lecture bilan initial (/dashboard + /my-tasks)..."
                },
                currentTaskKind = if (initialMode == TaskMode.LIKE_ONLY) "like" else "follow",
            )
        }
        log(
            "INFO",
            "PR SRY",
            "Système",
            if (initialNightActive) {
                "Mode Nuit démarré (${initialMode.label}) : blocs de $NIGHT_CYCLE_TOTAL_TASKS tâches + pause de 11 min jusqu'à 06h00."
            } else {
                "Démarré (mode : ${initialMode.label}) : cycles de $CYCLE_TOTAL_TASKS tâches suivis d'une pause de 25 min. Les pauses PR.SOCIAL restent respectées."
            },
        )

        // Measure real network latency (ms) right away so Follow/PR verification delays match the user's operator
        refreshLatencyIfStale(force = true)

        // First peek Instagram & TikTok usernames & snapshot baseline from /dashboard + /my-tasks
        if (acc.getWebView(SiteTarget.INSTAGRAM) != null) {
            refreshIgUsername()
        }
        if (hasTikTokConnected(acc)) {
            refreshTtUsername()
        }
        if (!hasInstagramConnected(acc) && hasTikTokConnected(acc)) {
            setActivePlatform("tiktok")
        } else {
            setActivePlatform("instagram")
        }
        val prViewInit = acc.getWebView(SiteTarget.PR_SOCIAL)
        if (prViewInit != null) {
            syncStatsFromMyTasks(
                acc = acc,
                prView = prViewInit,
                setAsBaseline = true,
                maxScanPages = MAX_MY_TASKS_SCAN_PAGES,
                readDashboard = true,
            )
        }

        val initStats = _state.value.stats
        val lastHourDone = initStats.lastHourCount
        val todayDone = initStats.todayCount ?: 0
        _state.update {
            val batchLimit = if (it.isNightModeActive) NIGHT_CYCLE_TOTAL_TASKS else CYCLE_TOTAL_TASKS
            it.copy(
                maxTasksPerSession = batchLimit,
                pauseReason = "",
                lastDetail = when {
                    lastHourDone != null && lastHourDone > 0 ->
                        "Cycle #1 (0/$batchLimit) · $lastHourDone/h (scan ${initStats.lastScanPages}p)"
                    todayDone > 0 ->
                        "Cycle #1 (0/$batchLimit) · $todayDone auj."
                    else ->
                        "Cycle #1 (0/$batchLimit)"
                },
            )
        }
        log(
            "INFO",
            "analyse",
            "Système",
            if (_state.value.isNightModeActive) {
                "Mode Nuit prêt (Aujourd'hui : $todayDone" +
                    (lastHourDone?.let { " · Dernière heure : $it" } ?: "") +
                    ") — blocs doux de $NIGHT_CYCLE_TOTAL_TASKS tâches + pause 11 min."
            } else {
                "Cycle #1 prêt (Aujourd'hui : $todayDone" +
                    (lastHourDone?.let { " · Dernière heure : $it" } ?: "") +
                    ") — pause de 25 min après $CYCLE_TOTAL_TASKS tâches."
            },
        )
    }

    private suspend fun handleInProgressAlertRecovery(
        prView: WebView,
        ls: LoopSessionState,
        avail: TickAvailability,
        sourceTag: String,
        logMessage: String,
        detailMessage: String,
        delayMs: Long,
        resetScroll: Boolean = true,
    ) {
        clearLastSelectedKey(prView, ls.lastSelectedKey)
        ls.lastSelectedKey = null
        ls.skipContinue = false
        ls.consecutiveInProgressAlerts++
        if (resetScroll) {
            evalRaw(prView, "window.__pbScroll = 0;")
        }
        val otherPlatform = if (activeTaskPlatform == "tiktok") "instagram" else "tiktok"
        val otherAvailable = if (otherPlatform == "tiktok") avail.ttAvailableNow else avail.igAvailableNow
        if (ls.consecutiveInProgressAlerts >= 2 && otherAvailable) {
            ls.consecutiveInProgressAlerts = 0
            val otherLabel = if (otherPlatform == "tiktok") "TikTok" else "Instagram"
            setActivePlatform(otherPlatform)
            log("INFO", sourceTag, "PR.SOCIAL", "Tâche $otherLabel déjà en cours suspectée — bascule pour la reprendre.")
        }
        _state.update { it.copy(lastDetail = detailMessage) }
        log("INFO", sourceTag, "PR.SOCIAL", logMessage)
        delay(delayMs)
    }

    private suspend fun processSelectOutcome(
        acc: WebViewAccessor,
        prView: WebView,
        ls: LoopSessionState,
        avail: TickAvailability,
        selectRes: JSONObject?,
        selectCode: String,
        defaultTaskKind: String,
    ): SelectStepResult {
        var taskKind = defaultTaskKind
        when (selectCode) {
            "login" -> {
                delay(2500)
                val confirmRes = evalScriptJson(prView, "auto_select.js")
                if (confirmRes?.optString("r") == "login") {
                    updatePhase(RunnerPhase.NEEDS_LOGIN, "Session PR.SOCIAL expirée — en attente")
                    log("WARN", "auto_select", "PR.SOCIAL", "Session PR.SOCIAL expirée — en attente de reconnexion.")
                    delay(5000)
                }
                return SelectStepResult(proceed = false)
            }
            "next_task" -> {
                clearLastSelectedKey(prView, ls.lastSelectedKey)
                ls.lastSelectedKey = null
                _state.update { it.copy(lastDetail = "Passage direct à Tâche suivante...") }
                log("INFO", "auto_select", "PR.SOCIAL", "Tâche en double/prise — clic rapide sur Tâche suivante.")
                delay(150)
                return SelectStepResult(proceed = false)
            }
            "inprogress_alert" -> {
                handleInProgressAlertRecovery(
                    prView = prView,
                    ls = ls,
                    avail = avail,
                    sourceTag = "auto_select",
                    logMessage = "Alerte 'Tâche en cours' traitée — reprise.",
                    detailMessage = "Alerte tâche en cours — reprise...",
                    delayMs = 200L,
                    resetScroll = false,
                )
                return SelectStepResult(proceed = false)
            }
            "open_panel" -> {
                ls.emptyReloadCount = 0
                ls.consecutiveScrollOnlyCount = 0
                ls.consecutiveNextPageCount = 0
                log("LOG", "auto_select", "PR.SOCIAL", "Fiche déjà ouverte détectée — lecture directe.")
                return SelectStepResult(proceed = true, pendingDirectVerify = false, taskKind = taskKind)
            }
            "pending_verify" -> {
                ls.emptyReloadCount = 0
                ls.consecutiveScrollOnlyCount = 0
                ls.consecutiveNextPageCount = 0
                taskKind = selectRes?.optString("k", taskKind) ?: taskKind
                _state.update { it.copy(currentTaskKind = taskKind) }
                log("INFO", "auto_select", "PR.SOCIAL", "Fiche déjà prête pour vérification ($taskKind) — contrôle avant nouvelle tâche.")
                return SelectStepResult(proceed = true, pendingDirectVerify = true, taskKind = taskKind)
            }
            "closed" -> {
                delay(100)
                return SelectStepResult(proceed = false)
            }
            "scrolled" -> {
                ls.consecutiveScrollOnlyCount++
                if (ls.consecutiveScrollOnlyCount >= MAX_CONSECUTIVE_SCROLL_TICKS) {
                    ls.consecutiveScrollOnlyCount = 0
                    ls.consecutiveNextPageCount = 0
                    ls.emptyReloadCount++
                    log("INFO", "auto_select", "PR.SOCIAL", "Fin de liste atteinte (défilement saturé) — actualisation forcée.")
                    val keepGoing = handleEmptyTasksReload(
                        acc = acc,
                        prView = prView,
                        emptyReloadCount = ls.emptyReloadCount,
                    )
                    if (!keepGoing) return SelectStepResult(proceed = false, shouldBreak = true)
                } else {
                    delay(120)
                }
                return SelectStepResult(proceed = false)
            }
            "next" -> {
                ls.consecutiveScrollOnlyCount = 0
                ls.consecutiveNextPageCount++
                if (ls.consecutiveNextPageCount >= MAX_CONSECUTIVE_NEXT_PAGE_TICKS) {
                    ls.consecutiveNextPageCount = 0
                    ls.emptyReloadCount++
                    log("INFO", "auto_select", "PR.SOCIAL", "Pagination répétée sans tâche — actualisation forcée.")
                    val keepGoing = handleEmptyTasksReload(
                        acc = acc,
                        prView = prView,
                        emptyReloadCount = ls.emptyReloadCount,
                    )
                    if (!keepGoing) return SelectStepResult(proceed = false, shouldBreak = true)
                } else {
                    delay(750)
                }
                return SelectStepResult(proceed = false)
            }
            "pr_pause" -> {
                val bannerHintRaw = selectRes?.optString("hint", "")?.trim().orEmpty()
                val pausePlatform = selectRes?.optString("platform", "generic")?.trim().orEmpty()
                if (isPauseForOtherPlatform(bannerHintRaw, pausePlatform, targetPlatform = activeTaskPlatform)) {
                    log(
                        "INFO",
                        "auto_select",
                        "PR.SOCIAL",
                        "Pause d'une autre plateforme ignorée (cible ${avail.platformLabel}) : « ${bannerHintRaw.take(90)} ».",
                    )
                    delay(600)
                    return SelectStepResult(proceed = false)
                }
                val rawSecs = selectRes?.optInt("pauseSeconds", 120)?.coerceAtLeast(1) ?: 120
                val durationText = selectRes?.optString("durationText", "")?.takeIf { it.isNotBlank() }
                    ?: formatCountdownMmSs(rawSecs)
                val pauseNow = System.currentTimeMillis()
                if (activeTaskPlatform == "instagram") {
                    igPausedUntilMs = pauseNow + rawSecs * 1000L
                    if (igPauseStartedAtMs == 0L) {
                        igPauseStartedAtMs = pauseNow
                    }
                } else {
                    ttPausedUntilMs = pauseNow + rawSecs * 1000L
                }
                ls.emptyReloadCount = 0
                ls.consecutiveScrollOnlyCount = 0
                ls.consecutiveNextPageCount = 0

                val nextPlatform = chooseActivePlatformOnPause(
                    pausedPlatform = activeTaskPlatform,
                    igConnected = avail.igConnected && !avail.igShieldActive,
                    ttConnected = avail.ttConnected,
                    igPausedUntilMs = igPausedUntilMs,
                    ttPausedUntilMs = ttPausedUntilMs,
                    nowMs = pauseNow,
                )
                if (nextPlatform != null && nextPlatform != activeTaskPlatform) {
                    val nextLabel = if (nextPlatform == "tiktok") "TikTok" else "Instagram"
                    setActivePlatform(nextPlatform)
                    updatePhase(
                        RunnerPhase.SELECTING_TASK,
                        "${avail.platformLabel} en pause ($durationText) → recherche $nextLabel (onglet Tous)",
                    )
                    log(
                        "WARN",
                        "failover",
                        "PR.SOCIAL",
                        "⏸️ ${avail.platformLabel} en pause ($durationText) : « ${bannerHintRaw.take(90)} » → bascule automatique vers $nextLabel sans quitter l'onglet Tous.",
                    )
                    delay(250)
                    return SelectStepResult(proceed = false)
                }

                val keepRunning = handlePrPauseBanner(acc, prView, selectRes)
                return SelectStepResult(proceed = false, shouldBreak = !keepRunning)
            }
            "none" -> {
                ls.consecutiveScrollOnlyCount = 0
                ls.consecutiveNextPageCount = 0
                val otherAvailable = selectRes?.optInt("otherAvailable", 0) ?: 0
                val otherPaused = selectRes?.optBoolean("otherPaused", false) == true
                val otherContinuePlatform = selectRes?.optString("otherContinuePlatform", "")?.lowercase().orEmpty()
                val nowCheck = System.currentTimeMillis()
                val otherPlatform = if (activeTaskPlatform == "tiktok") "instagram" else "tiktok"
                val otherReady = if (otherPlatform == "tiktok") {
                    avail.ttConnected && nowCheck >= ttPausedUntilMs && !otherPaused
                } else {
                    avail.igConnected && !avail.igShieldActive && nowCheck >= igPausedUntilMs && !otherPaused
                }
                if (otherContinuePlatform.isNotEmpty() &&
                    ((otherContinuePlatform == "tiktok" && avail.ttConnected && nowCheck >= ttPausedUntilMs) ||
                        (otherContinuePlatform == "instagram" && avail.igConnected && !avail.igShieldActive && nowCheck >= igPausedUntilMs))
                ) {
                    val contLabel = if (otherContinuePlatform == "tiktok") "TikTok" else "Instagram"
                    setActivePlatform(otherContinuePlatform)
                    ls.skipContinue = false
                    ls.emptyReloadCount = 0
                    log("INFO", "failover", "PR.SOCIAL", "Tâche $contLabel en cours détectée — bascule automatique pour la terminer.")
                    delay(150)
                    return SelectStepResult(proceed = false)
                }
                if (otherReady && otherAvailable > 0) {
                    val otherLabel = if (otherPlatform == "tiktok") "TikTok" else "Instagram"
                    setActivePlatform(otherPlatform)
                    ls.emptyReloadCount = 0
                    updatePhase(
                        RunnerPhase.SELECTING_TASK,
                        "0 tâche ${avail.platformLabel} → bascule $otherLabel ($otherAvailable dispo)",
                    )
                    log(
                        "INFO",
                        "failover",
                        "PR.SOCIAL",
                        "Aucune tâche ${avail.platformLabel} visible — bascule immédiate sur $otherLabel ($otherAvailable tâche(s) sur l'onglet Tous).",
                    )
                    delay(180)
                    return SelectStepResult(proceed = false)
                }
                ls.emptyReloadCount++
                val keepGoing = handleEmptyTasksReload(
                    acc = acc,
                    prView = prView,
                    emptyReloadCount = ls.emptyReloadCount,
                    platformLabel = avail.platformLabel,
                )
                return SelectStepResult(proceed = false, shouldBreak = !keepGoing)
            }
            "follow_review_lock" -> {
                handleFollowReviewLock(prView, selectRes?.optString("hint", "") ?: "")
                delay(250)
                return SelectStepResult(proceed = false)
            }
            "rate_429" -> {
                handleRate429(selectRes?.optInt("retryAfter", 30) ?: 30, selectRes?.optString("hint", "") ?: "")
                return SelectStepResult(proceed = false)
            }
            "clicked", "continue" -> {
                ls.emptyReloadCount = 0
                ls.consecutiveScrollOnlyCount = 0
                ls.consecutiveNextPageCount = 0
                ls.lastSelectWasContinue = selectCode == "continue"
                if (selectCode == "continue") {
                    ls.consecutiveInProgressAlerts = 0
                }
                val key = selectRes?.optString("key", "") ?: ""
                if (key.isNotEmpty()) {
                    triedTaskKeys.add(key)
                    smartTracker.rememberTaskKey(key)
                    while (triedTaskKeys.size > 200) {
                        val it = triedTaskKeys.iterator()
                        if (it.hasNext()) {
                            it.next()
                            it.remove()
                        } else {
                            break
                        }
                    }
                    ls.lastSelectedKey = key
                } else {
                    ls.lastSelectedKey = null
                }
                taskKind = selectRes?.optString("k", taskKind) ?: taskKind
                val isNew = selectRes?.optBoolean("isNew", false) == true
                _state.update { it.copy(currentTaskKind = taskKind) }
                val tag = if (isNew) "nouvelle priorité" else selectCode
                log("LOG", "auto_select", "PR.SOCIAL", "Tâche sélectionnée ($tag · $taskKind)")
                delay(120)
                return SelectStepResult(proceed = true, pendingDirectVerify = false, taskKind = taskKind)
            }
            else -> return SelectStepResult(proceed = false)
        }
    }

    private suspend fun processPanelAndStartStep(
        prView: WebView,
        ls: LoopSessionState,
        avail: TickAvailability,
        initialTaskKind: String,
    ): PanelStartResult {
        updatePhase(RunnerPhase.OPENING_PANEL, "Lecture de la fiche PR.SOCIAL...")
        var panelRes = evalScriptJson(prView, "auto_panel.js")
        var panelCode = panelRes?.optString("r", "next") ?: "next"

        if (panelCode == "waiting") {
            delay(200)
            panelRes = evalScriptJson(prView, "auto_panel.js")
            panelCode = panelRes?.optString("r", "next") ?: "next"
        }

        when (panelCode) {
            "next_task" -> {
                clearLastSelectedKey(prView, ls.lastSelectedKey)
                ls.lastSelectedKey = null
                _state.update { it.copy(lastDetail = "Places prises · Tâche suivante") }
                log("INFO", "auto_panel", "PR.SOCIAL", "Tâche déjà prise/indisponible — passage rapide sur Tâche suivante.")
                delay(150)
                return PanelStartResult(proceed = false)
            }
            "inprogress_alert" -> {
                handleInProgressAlertRecovery(
                    prView = prView,
                    ls = ls,
                    avail = avail,
                    sourceTag = "auto_panel",
                    logMessage = "Alerte 'Tâche en cours' détectée — reprise.",
                    detailMessage = "Tâche en cours détectée — reprise...",
                    delayMs = 250L,
                )
                return PanelStartResult(proceed = false)
            }
            "skipped" -> {
                if (ls.lastSelectWasContinue) {
                    ls.skipContinue = true
                }
                val isWrongNet = panelRes?.optBoolean("wrongNetwork", false) == true
                val detail = if (isWrongNet) "Tâche hors ${avail.platformLabel} ignorée" else "Tâche ignorée"
                val msg = if (isWrongNet) {
                    "Tâche hors ${avail.platformLabel} / capture d'écran détectée — fiche fermée sans commencer."
                } else {
                    "Tâche non compatible/expirée ignorée."
                }
                _state.update { it.copy(skippedInSession = it.skippedInSession + 1, lastDetail = detail) }
                log("INFO", "auto_panel", "PR.SOCIAL", msg)
                delay(120)
                return PanelStartResult(proceed = false)
            }
            "next" -> {
                delay(150)
                return PanelStartResult(proceed = false)
            }
            "follow_review_lock" -> {
                handleFollowReviewLock(prView, panelRes?.optString("text", "") ?: "")
                delay(250)
                return PanelStartResult(proceed = false)
            }
            "rate_429" -> {
                handleRate429(panelRes?.optInt("retryAfter", 30) ?: 30, panelRes?.optString("text", "") ?: "")
                return PanelStartResult(proceed = false)
            }
            "conflict_409" -> {
                clearLastSelectedKey(prView, ls.lastSelectedKey)
                ls.lastSelectedKey = null
                delay(200)
                return PanelStartResult(proceed = false)
            }
            "start" -> {
                updatePhase(RunnerPhase.STARTING_TASK, "Clic sur Commencer...")
                val startRes = evalScriptJson(prView, "auto_start.js")
                when (startRes?.optString("r")) {
                    "inprogress_alert" -> {
                        handleInProgressAlertRecovery(
                            prView = prView,
                            ls = ls,
                            avail = avail,
                            sourceTag = "auto_start",
                            logMessage = "Tâche déjà en cours signalée — reprise immédiate.",
                            detailMessage = "Tâche en cours détectée — reprise...",
                            delayMs = 220L,
                        )
                        return PanelStartResult(proceed = false)
                    }
                    "skipped" -> {
                        if (ls.lastSelectWasContinue) {
                            ls.skipContinue = true
                        }
                        _state.update { it.copy(skippedInSession = it.skippedInSession + 1, lastDetail = "Tâche hors ${avail.platformLabel} ignorée") }
                        log("INFO", "auto_start", "PR.SOCIAL", "Démarrage bloqué : tâche hors ${avail.platformLabel} fermée.")
                        delay(100)
                        return PanelStartResult(proceed = false)
                    }
                    "next_task" -> {
                        clearLastSelectedKey(prView, ls.lastSelectedKey)
                        ls.lastSelectedKey = null
                        _state.update { it.copy(lastDetail = "Places prises · Tâche suivante") }
                        log("INFO", "auto_start", "PR.SOCIAL", "Toutes les places prises — passage rapide sur Tâche suivante.")
                        delay(100)
                        return PanelStartResult(proceed = false)
                    }
                    "follow_review_lock" -> {
                        handleFollowReviewLock(prView, startRes.optString("hint", ""))
                        delay(250)
                        return PanelStartResult(proceed = false)
                    }
                    "rate_429" -> {
                        handleRate429(startRes.optInt("retryAfter", 30), startRes.optString("hint", ""))
                        return PanelStartResult(proceed = false)
                    }
                    "conflict_409" -> {
                        clearLastSelectedKey(prView, ls.lastSelectedKey)
                        ls.lastSelectedKey = null
                        delay(200)
                        return PanelStartResult(proceed = false)
                    }
                }
                delay(150)
            }
            "inprogress" -> {
                // Already started: check link or direct verification
            }
        }

        val resolvedKind = panelRes?.optString("k", initialTaskKind) ?: initialTaskKind
        _state.update { it.copy(currentTaskKind = resolvedKind) }
        return PanelStartResult(proceed = true, taskKind = resolvedKind)
    }

    private suspend fun runVerificationAndTrackOutcome(
        acc: WebViewAccessor,
        prView: WebView,
        igView: WebView?,
        ttView: WebView?,
        ls: LoopSessionState,
        targetUrl: String?,
        taskKind: String,
    ) {
        val verified = verifyPrTaskWithObstacleRecovery(
            acc = acc,
            prView = prView,
            igView = igView,
            targetUrl = targetUrl?.takeIf { it.isNotBlank() },
            taskKind = taskKind,
            ttView = ttView,
            platform = activeTaskPlatform,
        )

        evalRaw(prView, "window.__pbWaitInProgress = 0;")

        if (verified) {
            ls.consecutiveStuckSkips = 0
            ls.consecutiveInProgressAlerts = 0
            ls.lastSelectedKey = null
            handleVerifiedTaskCompletion(acc, prView)
            if (activeTaskPlatform == "tiktok") {
                verifiedTtTasksCount++
            }
        } else {
            ls.consecutiveStuckSkips++
            _state.update {
                it.copy(
                    skippedInSession = it.skippedInSession + 1,
                    lastDetail = "Passée — recherche tâche suivante",
                    currentTargetUrl = "",
                )
            }
            log("INFO", "auto_verify", "PR.SOCIAL", "Fiche ignorée ou passée à Tâche suivante.")
            if (ls.consecutiveStuckSkips >= 4) {
                ls.consecutiveStuckSkips = 0
                ls.skipContinue = true
                evalRaw(prView, "window.__pbScroll = 0; window.__pbSorted = 0; window.__pbSortAttempts = 0; window.__pbWaitInProgress = 0; window.__pbForceCancel = 0; window.__pbIgTabTried = 0;")
                acc.loadUrl(SiteTarget.PR_SOCIAL, SiteTarget.PR_SOCIAL.homeUrl)
                delay(1500)
                log("INFO", "PR SRY", "PR.SOCIAL", "Anti-blocage : rechargement PR.SOCIAL après 4 vérifications ignorées.")
            } else {
                delay(120)
            }
        }
    }

    private suspend fun runLoop(acc: WebViewAccessor) {
        val ls = LoopSessionState()
        initRunLoopSession(acc)

        while (currentCoroutineContext().isActive) {
            try {
                awaitIfPaused()
                if (!currentCoroutineContext().isActive || !_state.value.isRunning) break
                val current = _state.value
                val isNightActive = current.isNightModeActive
                val activeBatchLimit = if (isNightActive) NIGHT_CYCLE_TOTAL_TASKS else CYCLE_TOTAL_TASKS
                if (current.maxTasksPerSession != activeBatchLimit) {
                    _state.update { it.copy(maxTasksPerSession = activeBatchLimit) }
                }
                val activeMode = current.mode
                val allowFollow = activeMode != TaskMode.LIKE_ONLY
                val allowLike = activeMode != TaskMode.FOLLOW_ONLY

                if (current.completedInSession >= activeBatchLimit) {
                    if (!performCycleBatchCooldownAndReset(acc, activeBatchLimit, isNightActive)) {
                        break
                    }
                    ls.consecutiveStuckSkips = 0
                    continue
                }

                val prView = acc.getWebView(SiteTarget.PR_SOCIAL)
                val igView = acc.getWebView(SiteTarget.INSTAGRAM)
                val ttView = acc.getWebView(SiteTarget.TIKTOK)
                val igConnected = hasInstagramConnected(acc)
                val ttConnected = hasTikTokConnected(acc)

                if (prView == null || (!igConnected && !ttConnected)) {
                    updatePhase(RunnerPhase.PAUSED, "En attente des navigateurs (PR.SOCIAL + Instagram/TikTok)...")
                    delay(1500)
                    continue
                }
                syncSmartTimersToState()
                val nowMs = System.currentTimeMillis()
                val igShieldActive = smartTracker.isIgShieldActive()
                val igPausedByPr = nowMs < igPausedUntilMs
                val igCurrentlyPaused = igShieldActive || igPausedByPr
                if (igCurrentlyPaused) {
                    if (igPauseStartedAtMs == 0L) {
                        igPauseStartedAtMs = nowMs
                    }
                    if (shouldRunSilentTtSync(
                            isIgPaused = true,
                            igPauseElapsedMs = nowMs - igPauseStartedAtMs,
                            alreadyDone = isTtSyncDoneProvider?.invoke() == true,
                            attemptedThisSession = ttSyncAttemptedThisSession,
                        ) && ttView != null && hasTikTokConnected(acc)
                    ) {
                        performSilentTtSync(acc, prView, ttView)
                    }
                } else if (igConnected) {
                    igPauseStartedAtMs = 0L
                }
                val igAvailableNow = igConnected && !igShieldActive && !igPausedByPr
                val ttAvailableNow = ttConnected && nowMs >= ttPausedUntilMs

                if (activeTaskPlatform == "instagram" && !igAvailableNow && ttAvailableNow) {
                    setActivePlatform("tiktok")
                    ls.emptyReloadCount = 0
                    ls.consecutiveScrollOnlyCount = 0
                    ls.consecutiveNextPageCount = 0
                    log("INFO", "failover", "PR.SOCIAL", "Instagram indisponible/en pause — bascule sur TikTok (onglet Tous).")
                } else if (activeTaskPlatform == "tiktok" && !ttAvailableNow && igAvailableNow) {
                    setActivePlatform("instagram")
                    ls.emptyReloadCount = 0
                    ls.consecutiveScrollOnlyCount = 0
                    ls.consecutiveNextPageCount = 0
                    log("INFO", "failover", "PR.SOCIAL", "TikTok indisponible/en pause — retour sur Instagram (onglet Tous).")
                }

                if (activeTaskPlatform == "instagram" && igShieldActive) {
                    val rem = smartTracker.igShieldRemainingSeconds()
                    val reasonLabel = smartTracker.igShieldReason.ifBlank { "Protection IG" }
                    _state.update {
                        it.copy(
                            phase = RunnerPhase.RATE_LIMITED,
                            batchRestRemainingSeconds = rem,
                            pauseReason = "Bouclier IG actif ($reasonLabel) · reprise dans ${formatCountdownMmSs(rem)}. Arrêter réinitialise le bouclier.",
                            lastDetail = "🛡️ Bouclier IG actif (${formatCountdownMmSs(rem)})",
                        )
                    }
                    delay(1000)
                    continue
                }

                val isTikTokNow = activeTaskPlatform == "tiktok"
                val platformLabel = if (isTikTokNow) "TikTok" else "Instagram"
                val followPausedNow = !isTikTokNow && smartTracker.isFollowReviewPaused()
                val effAllowFollow = allowFollow && !followPausedNow
                if (!effAllowFollow && !allowLike) {
                    if (ttAvailableNow && !isTikTokNow) {
                        setActivePlatform("tiktok")
                        log("INFO", "failover", "PR.SOCIAL", "Abonnements IG en vérif. — bascule sur TikTok (onglet Tous).")
                        continue
                    }
                    val rem = smartTracker.followReviewRemainingSeconds()
                    _state.update {
                        it.copy(
                            phase = RunnerPhase.RATE_LIMITED,
                            batchRestRemainingSeconds = rem,
                            pauseReason = "Abonnements en cours de vérification sur PR.SOCIAL (${formatCountdownMmSs(rem)}).",
                            lastDetail = "⏳ Abonnements en vérif. (${formatCountdownMmSs(rem)})",
                        )
                    }
                    delay(1000)
                    continue
                }

                val avail = TickAvailability(
                    igConnected = igConnected,
                    ttConnected = ttConnected,
                    igShieldActive = igShieldActive,
                    igAvailableNow = igAvailableNow,
                    ttAvailableNow = ttAvailableNow,
                    isTikTokNow = isTikTokNow,
                    platformLabel = platformLabel,
                )

                keepWebViewsAwake(prView, igView, awake = true, ttView = ttView)
                refreshLatencyIfStale(force = false)

                evalRaw(
                    prView,
                    "window.__pbTargetPlatform = '$activeTaskPlatform'; " +
                        "window.__pbTargetNetwork = '$activeTaskPlatform'; " +
                        "window.__pbTikTokConnected = ${if (ttConnected) 1 else 0}; " +
                        "window.__pbAllowFollow = ${if (effAllowFollow) 1 else 0}; " +
                        "window.__pbAllowLike = ${if (allowLike) 1 else 0}; " +
                        "window.__pbSkipContinue = ${if (ls.skipContinue) 1 else 0}; " +
                        "window.__pbVerifyMode = 'click';",
                )

                val searchLabel = when {
                    !effAllowFollow && allowLike -> "Recherche J'aime $platformLabel..."
                    activeMode == TaskMode.FOLLOW_ONLY -> "Recherche Abonnement $platformLabel..."
                    activeMode == TaskMode.LIKE_ONLY -> "Recherche J'aime $platformLabel..."
                    else -> "Recherche tâche $platformLabel (Tous)..."
                }
                updatePhase(RunnerPhase.SELECTING_TASK, searchLabel)
                acc.switchVisibleSite(SiteTarget.PR_SOCIAL)
                val combinedTried = (triedTaskKeys + smartTracker.activeTaskKeys()).associateWith { 1 }
                val triedKeysJson = JSONObject(combinedTried).toString()
                evalRaw(prView, "window.__pbTried = window.__pbTried || {}; window.__pbTried = Object.assign(window.__pbTried, $triedKeysJson);")
                val selectRes = evalScriptJson(prView, "auto_select.js")
                ls.skipContinue = false
                val selectCode = selectRes?.optString("r", "none") ?: "none"

                val defaultTaskKind = if (allowLike && !effAllowFollow) "like" else "follow"
                val selectStep = processSelectOutcome(acc, prView, ls, avail, selectRes, selectCode, defaultTaskKind)
                if (selectStep.shouldBreak) break
                if (!selectStep.proceed) continue

                var pendingDirectVerify = selectStep.pendingDirectVerify
                var taskKind = selectStep.taskKind
                var targetUrl: String? = null

                if (!pendingDirectVerify) {
                    val panelStep = processPanelAndStartStep(prView, ls, avail, taskKind)
                    if (!panelStep.proceed) continue
                    taskKind = panelStep.taskKind

                    val extractRes = extractTaskTargetUrl(prView, activeTaskPlatform)
                    if (extractRes.inProgressAlert) {
                        handleInProgressAlertRecovery(
                            prView = prView,
                            ls = ls,
                            avail = avail,
                            sourceTag = "auto_link",
                            logMessage = "Alerte 'Tâche en cours' détectée — reprise immédiate.",
                            detailMessage = "Tâche en cours détectée — reprise...",
                            delayMs = 200L,
                        )
                        continue
                    }
                    if (extractRes.jumpedToNext) {
                        clearLastSelectedKey(prView, ls.lastSelectedKey)
                        ls.lastSelectedKey = null
                        delay(100)
                        continue
                    }
                    targetUrl = extractRes.url
                    if (targetUrl == "") {
                        delay(120)
                        continue
                    }

                    if (targetUrl == null) {
                        evalRaw(prView, "window.__pbVerifyMode = 'check_only';")
                        val directCheck = evalScriptJson(prView, "auto_verify.js")
                        evalRaw(prView, "window.__pbVerifyMode = 'click';")
                        if (directCheck?.optBoolean("hasCheck", false) == true) {
                            log("INFO", "auto_link", "PR.SOCIAL", "Bouton Vérifier déjà visible — vérification de la tâche en attente.")
                            pendingDirectVerify = true
                        } else {
                            _state.update { it.copy(skippedInSession = it.skippedInSession + 1, lastDetail = "Lien $platformLabel introuvable") }
                            log("WARN", "auto_link", "PR.SOCIAL", "Aucun lien $platformLabel trouvé sur la fiche.")
                            delay(150)
                            continue
                        }
                    }

                    val resolvedTargetUrl = targetUrl
                    if (!pendingDirectVerify && resolvedTargetUrl != null) {
                        val branchResult = runResolvedTargetBranch(
                            acc = acc,
                            prView = prView,
                            igView = igView,
                            ttView = ttView,
                            activePlatform = activeTaskPlatform,
                            resolvedTargetUrl = resolvedTargetUrl,
                            taskKind = taskKind,
                            skippedRetryCountByUrl = ls.skippedRetryCountByUrl,
                        )
                        if (!branchResult.proceedToVerify) {
                            if (branchResult.resetConsecutiveSkips) ls.consecutiveStuckSkips = 0
                            if (branchResult.incrementSkip) ls.consecutiveStuckSkips++
                            if (branchResult.requestSkipContinue) ls.skipContinue = true
                            if (ls.consecutiveStuckSkips >= 4) {
                                ls.consecutiveStuckSkips = 0
                                ls.skipContinue = true
                                evalRaw(prView, "window.__pbScroll = 0; window.__pbSorted = 0; window.__pbSortAttempts = 0; window.__pbWaitInProgress = 0; window.__pbForceCancel = 0; window.__pbIgTabTried = 0;")
                                acc.loadUrl(SiteTarget.PR_SOCIAL, SiteTarget.PR_SOCIAL.homeUrl)
                                delay(1500)
                                log("INFO", "PR SRY", "PR.SOCIAL", "Anti-blocage : rechargement PR.SOCIAL après 4 tâches ignorées.")
                            }
                            if (branchResult.shouldBreak) break
                            continue
                        }
                    }
                }

                awaitIfPaused()
                if (!currentCoroutineContext().isActive || !_state.value.isRunning) break

                runVerificationAndTrackOutcome(
                    acc = acc,
                    prView = prView,
                    igView = igView,
                    ttView = ttView,
                    ls = ls,
                    targetUrl = targetUrl,
                    taskKind = taskKind,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log("ERROR", "PR SRY", "Système", "Erreur temporaire : ${e.message}")
                _state.update {
                    it.copy(
                        errorsInSession = it.errorsInSession + 1,
                        lastDetail = "Reprise après erreur...",
                    )
                }
                delay(4000)
            }
        }
    }

    private data class ExtractUrlResult(
        val url: String?,
        val jumpedToNext: Boolean,
        val inProgressAlert: Boolean = false,
    )

    private data class TargetBranchResult(
        val proceedToVerify: Boolean = false,
        val shouldBreak: Boolean = false,
        val incrementSkip: Boolean = false,
        val resetConsecutiveSkips: Boolean = false,
        val requestSkipContinue: Boolean = false,
    )

    private suspend fun performCycleBatchCooldownAndReset(
        acc: WebViewAccessor,
        activeBatchLimit: Int,
        isNightActive: Boolean,
    ): Boolean {
        val finishedCycle = _state.value.cycleNumber.coerceAtLeast(1)
        val pauseMinutesLabel = if (isNightActive) "11 min" else "25 min"
        executeBatchCooldownWithWarmup(acc, activeBatchLimit, isNightMode = isNightActive)
        if (!currentCoroutineContext().isActive || !_state.value.isRunning) {
            return false
        }
        updatePauseAnalysis { it.copy(midPausesExecuted = it.midPausesExecuted + 1) }
        val nextCycle = finishedCycle + 1
        val postPauseNight = _state.value.isNightModeActive
        val nextBatchLimit = if (postPauseNight) NIGHT_CYCLE_TOTAL_TASKS else CYCLE_TOTAL_TASKS
        _state.update {
            it.copy(
                cycleArmed = true,
                cycleNumber = nextCycle,
                completedInSession = 0,
                maxTasksPerSession = nextBatchLimit,
                midPauseDoneInCycle = false,
                waitingForPrPauseAfter50 = false,
                batchRestRemainingSeconds = 0,
                pauseReason = "",
                phase = RunnerPhase.SELECTING_TASK,
                lastDetail = "Reprise cycle #$nextCycle (0/$nextBatchLimit) après pause $pauseMinutesLabel",
            )
        }
        val resetPrView = acc.getWebView(SiteTarget.PR_SOCIAL)
        if (resetPrView != null) {
            evalRaw(resetPrView, "window.__pbScroll = 0; window.__pbWaitInProgress = 0;")
        }
        log("INFO", "PR SRY", "Système", "Pause de $pauseMinutesLabel terminée — démarrage du cycle #$nextCycle (0/$nextBatchLimit).")
        return true
    }

    private suspend fun extractTaskTargetUrl(
        prView: WebView,
        activePlatform: String = "instagram",
    ): ExtractUrlResult {
        val isTt = activePlatform == "tiktok"
        val label = if (isTt) "TikTok" else "Instagram"
        updatePhase(RunnerPhase.FINDING_LINK, "Extraction du lien $label...")
        evalRaw(prView, "window.__pbTargetPlatform = '$activePlatform'; window.__pbTargetNetwork = '$activePlatform';")
        var targetUrl: String? = null
        for (attempt in 1..12) {
            val linkRes = evalScriptJson(prView, "auto_link.js")
            when (linkRes?.optString("r", "none") ?: "none") {
                "link" -> {
                    val candidate = linkRes?.optString("u", "")?.takeIf { it.isNotBlank() }
                    val isBlockedCandidate = candidate != null && if (isTt) {
                        isBlockedTargetTikTokUrl(candidate)
                    } else {
                        isBlockedTargetInstagramUrl(candidate)
                    }
                    if (isBlockedCandidate) {
                        log("WARN", "auto_link", "PR.SOCIAL", "Lien PR.SOCIAL / générique ignoré ($candidate) — attente du vrai profil $label...")
                        delay(150)
                    } else {
                        targetUrl = candidate
                        break
                    }
                }
                "inprogress_alert" -> {
                    return ExtractUrlResult(url = null, jumpedToNext = false, inProgressAlert = true)
                }
                "next_task" -> {
                    _state.update { it.copy(lastDetail = "Places prises · Tâche suivante") }
                    log("INFO", "auto_link", "PR.SOCIAL", "Toutes les places prises — passage rapide sur Tâche suivante.")
                    return ExtractUrlResult(url = null, jumpedToNext = true)
                }
                "skipped" -> {
                    _state.update { it.copy(skippedInSession = it.skippedInSession + 1) }
                    log("INFO", "auto_link", "PR.SOCIAL", "Tâche ignorée lors de la recherche du lien.")
                    return ExtractUrlResult(url = "", jumpedToNext = false)
                }
                "waiting", "none" -> delay(150)
            }
        }
        return ExtractUrlResult(url = targetUrl, jumpedToNext = false)
    }

    private suspend fun runResolvedTargetBranch(
        acc: WebViewAccessor,
        prView: WebView,
        igView: WebView?,
        ttView: WebView?,
        activePlatform: String,
        resolvedTargetUrl: String,
        taskKind: String,
        skippedRetryCountByUrl: MutableMap<String, Int>,
    ): TargetBranchResult {
        val isTt = activePlatform == "tiktok"
        val expectedSite = if (isTt) SiteTarget.TIKTOK else SiteTarget.INSTAGRAM
        val verdict = DomainWhitelist.validateUrl(resolvedTargetUrl)
        if (!verdict.isAllowed || verdict.matchedSite != expectedSite) {
            onBlockedExternal(SiteTarget.PR_SOCIAL, verdict.host, "Lien extrait hors ${expectedSite.primaryDomain}")
            _state.update { it.copy(skippedInSession = it.skippedInSession + 1) }
            delay(150)
            return TargetBranchResult()
        }
        val blocked = if (isTt) isBlockedTargetTikTokUrl(resolvedTargetUrl) else isBlockedTargetInstagramUrl(resolvedTargetUrl)
        if (blocked) {
            log("WARN", "auto_link", "PR.SOCIAL", "Profil PR.SOCIAL / générique bloqué : $resolvedTargetUrl")
            _state.update { it.copy(skippedInSession = it.skippedInSession + 1, lastDetail = "Lien PR.SOCIAL ignoré") }
            delay(150)
            return TargetBranchResult()
        }

        awaitIfPaused()
        if (!currentCoroutineContext().isActive || !_state.value.isRunning) {
            return TargetBranchResult(shouldBreak = true)
        }

        val outcome = if (isTt) {
            val view = ttView ?: return TargetBranchResult(incrementSkip = true)
            performTikTokTaskAction(
                acc = acc,
                prView = prView,
                ttView = view,
                ttUrl = resolvedTargetUrl,
                taskKind = taskKind,
                forceReload = true,
            )
        } else {
            val view = igView ?: return TargetBranchResult(incrementSkip = true)
            performInstagramTaskAction(
                acc = acc,
                prView = prView,
                igView = view,
                igUrl = resolvedTargetUrl,
                taskKind = taskKind,
                forceReload = true,
            )
        }
        return when (outcome) {
            TaskExecutionOutcome.SUCCESS -> {
                skippedRetryCountByUrl.remove(resolvedTargetUrl)
                TargetBranchResult(proceedToVerify = true)
            }
            TaskExecutionOutcome.SKIPPED -> {
                val tries = (skippedRetryCountByUrl[resolvedTargetUrl] ?: 0) + 1
                skippedRetryCountByUrl[resolvedTargetUrl] = tries
                val reqSkip = tries >= 2
                if (reqSkip) {
                    log("INFO", "PR SRY", "PR.SOCIAL", "Tâche ignorée après $tries tentatives — passage à une autre tâche sans annuler.")
                }
                TargetBranchResult(incrementSkip = true, requestSkipContinue = reqSkip)
            }
            TaskExecutionOutcome.RATE_LIMITED,
            TaskExecutionOutcome.NEEDS_LOGIN -> TargetBranchResult(resetConsecutiveSkips = true)
        }
    }

    private suspend fun handleVerifiedTaskCompletion(
        acc: WebViewAccessor,
        prView: WebView,
    ) {
        tasksSinceMyTasksSync++
        if (_state.value.vibrationEnabled) {
            triggerValidationVibration()
        }

        val verifiedNowMs = System.currentTimeMillis()
        recentCompletedTimestampsMs.add(verifiedNowMs)
        val localHourNow = pruneAndCountLocalRollingHour(verifiedNowMs)

        _state.update {
            val batchCap = if (it.isNightModeActive) NIGHT_CYCLE_TOTAL_TASKS else CYCLE_TOTAL_TASKS
            val nextCompleted = it.completedInSession + 1
            val nextSincePause = it.tasksSinceLastPrPause + 1
            val detail = "Cycle #${it.cycleNumber} · $nextCompleted/$batchCap validée"
            it.copy(
                completedInSession = nextCompleted,
                completedTotal = it.completedTotal + 1,
                tasksSinceLastPrPause = nextSincePause,
                maxTasksPerSession = batchCap,
                stats = it.stats.copy(
                    lastHourCount = maxOf(it.stats.lastHourCount ?: 0, localHourNow),
                ),
                lastDetail = detail,
                currentTargetUrl = "",
            )
        }
        val postState = _state.value
        if (postState.tasksSinceLastPrPause > postState.pauseAnalysis.maxTasksWithoutPause) {
            updatePauseAnalysis {
                it.copy(maxTasksWithoutPause = maxOf(it.maxTasksWithoutPause, postState.tasksSinceLastPrPause))
            }
        }
        log(
            "INFO",
            "auto_verify",
            "PR.SOCIAL",
            "Tâche validée ! Cycle #${postState.cycleNumber} : ${formatCycleBadge(postState)} (${postState.tasksSinceLastPrPause} depuis la dernière pause PR.SOCIAL).",
        )
        refreshPrStats()
        if (tasksSinceMyTasksSync >= MY_TASKS_SYNC_INTERVAL) {
            syncStatsFromMyTasks(acc, prView, setAsBaseline = false)
            tasksSinceMyTasksSync = 0
        }

        val waitSecs = if (_state.value.isNightModeActive) {
            _state.value.cooldownSeconds.coerceAtLeast(8) + Random.nextInt(0, 4)
        } else {
            _state.value.cooldownSeconds.coerceAtLeast(6)
        }
        for (sec in waitSecs downTo 1) {
            awaitIfPaused()
            if (!currentCoroutineContext().isActive || !_state.value.isRunning) break
            updatePhase(RunnerPhase.COOLDOWN, "Prochaine tâche dans ${sec}s...")
            delay(1000)
        }
    }

    private suspend fun handlePrPauseBanner(
        acc: WebViewAccessor,
        prView: WebView,
        selectRes: JSONObject?,
    ): Boolean {
        val rawSeconds = selectRes?.optInt("pauseSeconds", 120) ?: 120
        val scope = selectRes?.optString("scope", "all") ?: "all"
        val durationSource = selectRes?.optString("durationSource", "fallback") ?: "fallback"
        val durationText = selectRes?.optString("durationText", "")?.takeIf { it.isNotBlank() }
            ?: formatCountdownMmSs(rawSeconds)
        val bannerHint = selectRes?.optString("hint", "")?.trim().orEmpty()
        val scopeLabel = when (scope) {
            "follow" -> "Abonnements"
            "like" -> "J'aime"
            else -> "Toutes tâches"
        }
        val bufferedSeconds = computeAntiBanPauseSeconds(rawSeconds)
        val hintSuffix = if (bannerHint.isNotEmpty()) " · \"${bannerHint.take(90)}\"" else ""
        val pauseNowMs = System.currentTimeMillis()
        val elapsedMin = if (lastPauseAnchorMs > 0L) {
            ((pauseNowMs - lastPauseAnchorMs) / 60_000L).toInt().coerceAtLeast(0)
        } else 0
        val snapshotState = _state.value
        val localHourCount = pruneAndCountLocalRollingHour(pauseNowMs)
        val bestHourCount = maxOf(snapshotState.stats.lastHourCount ?: 0, localHourCount)
            .takeIf { it > 0 }
        val recordedEvent = PrPauseEvent(
            index = snapshotState.pauseAnalysis.events.size + 1,
            timestampMs = pauseNowMs,
            tasksSinceLastPause = snapshotState.tasksSinceLastPrPause,
            totalSessionTasks = snapshotState.completedTotal,
            todayCountAtPause = snapshotState.stats.todayCount,
            lastHourCountAtPause = bestHourCount,
            elapsedSinceLastEventMinutes = elapsedMin,
            reportedDurationSeconds = rawSeconds,
            durationText = durationText,
            durationSource = durationSource,
            bufferedWaitSeconds = bufferedSeconds,
            scope = scope,
            rawHint = bannerHint.take(140),
            wasCycleArmed = snapshotState.cycleArmed,
            cycleNumber = snapshotState.cycleNumber,
        )
        updatePauseAnalysis { prev ->
            prev.copy(
                events = (prev.events + recordedEvent).takeLast(PrPauseAnalysisSummary.MAX_STORED_EVENTS),
                maxTasksWithoutPause = maxOf(prev.maxTasksWithoutPause, snapshotState.tasksSinceLastPrPause),
            )
        }
        val exactReason = buildString {
            append("Pause demandée par PR.SOCIAL ($scopeLabel · $durationText)")
            if (bannerHint.isNotEmpty()) append(" : « ${bannerHint.take(95)} »")
            append(" → majorée à ${formatCountdownMmSs(bufferedSeconds)} pour protéger votre compte.")
        }
        log(
            "WARN",
            "analyse",
            "PR.SOCIAL",
            "Analyse pause #${recordedEvent.index} : ${recordedEvent.tasksSinceLastPause} tâche(s) en ${elapsedMin} min avant pause PR.SOCIAL ($durationText [$durationSource] · $scopeLabel$hintSuffix) → attente ${formatCountdownMmSs(bufferedSeconds)}.",
        )
        waitSafetyCooldown(
            seconds = bufferedSeconds,
            prefix = "Pause PR.SOCIAL ($durationText → ${formatCountdownMmSs(bufferedSeconds)})",
            reason = exactReason,
            acc = acc,
            isInstagramPause = activeTaskPlatform == "instagram",
        )
        if (!currentCoroutineContext().isActive || !_state.value.isRunning) {
            return false
        }
        lastPauseAnchorMs = System.currentTimeMillis()
        val isNightActive = _state.value.isNightModeActive
        val activeBatchLimit = if (isNightActive) NIGHT_CYCLE_TOTAL_TASKS else CYCLE_TOTAL_TASKS
        val requiredFullRest = if (isNightActive) NIGHT_BATCH_COOLDOWN_SECONDS else BATCH_COOLDOWN_SECONDS
        val fullRestCovered = bufferedSeconds >= requiredFullRest
        val nextCycleAfterPause = if (fullRestCovered) {
            _state.value.cycleNumber.coerceAtLeast(1) + 1
        } else {
            _state.value.cycleNumber.coerceAtLeast(1)
        }
        _state.update {
            if (fullRestCovered) {
                it.copy(
                    cycleArmed = true,
                    completedInSession = 0,
                    midPauseDoneInCycle = false,
                    tasksSinceLastPrPause = 0,
                    waitingForPrPauseAfter50 = false,
                    maxTasksPerSession = activeBatchLimit,
                    cycleNumber = nextCycleAfterPause,
                    batchRestRemainingSeconds = 0,
                    pauseReason = "",
                    phase = RunnerPhase.SELECTING_TASK,
                    lastDetail = "Reprise cycle #$nextCycleAfterPause (0/$activeBatchLimit) après longue pause PR.SOCIAL",
                )
            } else {
                it.copy(
                    cycleArmed = true,
                    tasksSinceLastPrPause = 0,
                    maxTasksPerSession = activeBatchLimit,
                    batchRestRemainingSeconds = 0,
                    pauseReason = "",
                    phase = RunnerPhase.SELECTING_TASK,
                    lastDetail = "Pause PR.SOCIAL passée — reprise cycle #${it.cycleNumber} (${it.completedInSession}/$activeBatchLimit)",
                )
            }
        }
        log(
            "INFO",
            "PR SRY",
            "Système",
            if (fullRestCovered) {
                "Longue pause PR.SOCIAL terminée — nouveau cycle #$nextCycleAfterPause (0/$activeBatchLimit)."
            } else {
                "Pause PR.SOCIAL ($durationText) terminée — reprise du cycle #${_state.value.cycleNumber} (${_state.value.completedInSession}/$activeBatchLimit)."
            },
        )
        evalRaw(prView, "window.__pbScroll = 0; window.__pbTried = {}; window.__pbSorted = 0; window.__pbSortAttempts = 0; window.__pbWaitInProgress = 0; window.__pbIgTabTried = 0;")
        reloadPrTasksPageWithFallback(acc, prView, attemptNumber = 1)
        refreshPrStats()
        return true
    }

    private suspend fun handleEmptyTasksReload(
        acc: WebViewAccessor,
        prView: WebView,
        emptyReloadCount: Int,
        platformLabel: String = "Instagram",
    ): Boolean {
        val ranStatsSync = if (tasksSinceMyTasksSync > 0 || emptyReloadCount % 12 == 1) {
            syncStatsFromMyTasks(acc, prView, setAsBaseline = false)
            tasksSinceMyTasksSync = 0
            true
        } else {
            false
        }
        if (!currentCoroutineContext().isActive || !_state.value.isRunning) return false

        val backoffSec = if (ranStatsSync) 1 else 3
        log("INFO", "auto_select", "PR.SOCIAL", "Aucune tâche $platformLabel restante — actualisation automatique dans ${backoffSec}s.")
        for (sec in backoffSec downTo 1) {
            awaitIfPaused()
            if (!currentCoroutineContext().isActive || !_state.value.isRunning) return false
            updatePhase(RunnerPhase.NO_TASKS, "Aucune tâche $platformLabel · nouvelle vérif. dans ${sec}s")
            delay(1000)
        }
        if (!currentCoroutineContext().isActive || !_state.value.isRunning) return false

        updatePhase(RunnerPhase.NO_TASKS, "Aucune tâche · actualisation en cours...")
        reloadPrTasksPageWithFallback(acc, prView, attemptNumber = emptyReloadCount)
        refreshPrStats()
        return currentCoroutineContext().isActive && _state.value.isRunning
    }

    private suspend fun reloadPrTasksPageWithFallback(
        acc: WebViewAccessor,
        prView: WebView,
        attemptNumber: Int,
    ) {
        val resetFlagsJs = "window.__pbScroll = 0; window.__pbTried = {}; window.__pbSorted = 0; window.__pbSortAttempts = 0; window.__pbWaitInProgress = 0; window.__pbIgTabTried = 0; window.__pbLastPageSig = ''; window.__pbNextClicks = 0;"
        acc.switchVisibleSite(SiteTarget.PR_SOCIAL)
        evalRaw(prView, resetFlagsJs)

        val prTokenBeforeReload = prPageLoadToken
        acc.reloadBypassCache(SiteTarget.PR_SOCIAL, SiteTarget.PR_SOCIAL.homeUrl)

        var waitedPr = 0
        var fallbackTriggered = false
        while (prPageLoadToken == prTokenBeforeReload && waitedPr < PRIMARY_RELOAD_WAIT_MS) {
            if (!currentCoroutineContext().isActive || !_state.value.isRunning) return
            delay(250)
            waitedPr += 250

            if (!fallbackTriggered && waitedPr >= FALLBACK_RELOAD_TRIGGER_MS) {
                val progress = readWebViewProgress(prView)
                if (shouldTriggerFallbackReload(
                        tokenBefore = prTokenBeforeReload,
                        tokenAfter = prPageLoadToken,
                        waitedMs = waitedPr,
                        progress = progress,
                    )
                ) {
                    fallbackTriggered = true
                    val cacheBustedUrl = buildTasksReloadUrl(
                        baseUrl = SiteTarget.PR_SOCIAL.homeUrl,
                        timestampMs = System.currentTimeMillis(),
                    )
                    log(
                        "WARN",
                        "auto_select",
                        "PR.SOCIAL",
                        "Actualisation PR.SOCIAL bloquée (#$attemptNumber, prog=${progress}%) — relance forcée anti-cache.",
                    )
                    updatePhase(RunnerPhase.NO_TASKS, "Actualisation forcée anti-cache...")
                    forceAntiCacheNavigation(prView, cacheBustedUrl)
                    var waitedFallback = 0
                    while (prPageLoadToken == prTokenBeforeReload && waitedFallback < FALLBACK_RELOAD_WAIT_MS) {
                        if (!currentCoroutineContext().isActive || !_state.value.isRunning) return
                        delay(250)
                        waitedFallback += 250
                    }
                    break
                }
            }
        }

        delay(900)
        evalRaw(prView, resetFlagsJs)
    }

    private suspend fun readWebViewProgress(webView: WebView): Int =
        withTimeoutOrNull(1_000L) {
            suspendCancellableCoroutine { cont ->
                mainHandler.post {
                    try {
                        if (cont.isActive) cont.resume(webView.progress)
                    } catch (_: Exception) {
                        if (cont.isActive) cont.resume(0)
                    }
                }
            }
        } ?: 0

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

    private suspend fun forceAntiCacheNavigation(webView: WebView, cacheBustedUrl: String) {
        withTimeoutOrNull(2_000L) {
            suspendCancellableCoroutine { cont ->
                mainHandler.post {
                    try {
                        (webView as? RestrictedWebViewFactory.KeepAliveWebView)?.keepAwakeInBackground = true
                        webView.onResume()
                        webView.resumeTimers()
                        webView.stopLoading()
                        // Clears HTTP disk cache only (preserves cookies, login, and localStorage).
                        webView.clearCache(false)
                        webView.loadUrl(cacheBustedUrl, NO_CACHE_HEADERS)
                    } catch (_: Exception) {
                        // Best-effort recovery on older OEM WebView builds
                    }
                    if (cont.isActive) cont.resume(Unit)
                }
            }
        }
    }

    private suspend fun clearLastSelectedKey(prView: WebView, key: String?) {
        if (key.isNullOrEmpty()) return
        triedTaskKeys.remove(key)
        val quoted = JSONObject.quote(key)
        evalRaw(prView, "if (window.__pbTried) { delete window.__pbTried[$quoted]; }")
    }

    private fun normalizeIgUrlKey(url: String): String {
        return url
            .trim()
            .substringBefore('#')
            .substringBefore('?')
            .removePrefix("https://")
            .removePrefix("http://")
            .removePrefix("www.")
            .removePrefix("m.")
            .trimEnd('/')
            .lowercase()
    }

    private suspend fun performInstagramTaskAction(
        acc: WebViewAccessor,
        prView: WebView,
        igView: WebView,
        igUrl: String,
        taskKind: String,
        forceReload: Boolean,
        desktopFallbackUsed: Boolean = false,
    ): TaskExecutionOutcome {
        val wantDesktop = desktopFallbackUsed || shouldStartInDesktopMode("instagram", taskKind)
        val uaChanged = acc.setDesktopMode(SiteTarget.INSTAGRAM, wantDesktop)
        val currentKey = normalizeIgUrlKey(lastLoadedIgUrl)
        val targetKey = normalizeIgUrlKey(igUrl)
        val needLoad = uaChanged || forceReload || currentKey.isEmpty() || targetKey.isEmpty() || currentKey != targetKey

        updatePhase(RunnerPhase.LOADING_INSTAGRAM, "Chargement : ${igUrl.removePrefix("https://www.")}")
        _state.update { it.copy(currentTargetUrl = igUrl) }

        val isFollowTask = taskKind != "like"
        val actionScript = if (taskKind == "like") "ig_like.js" else "auto_ig_follow.js"
        val stateScript = if (taskKind == "like") "ig_like_state.js" else "auto_ig_state.js"
        val expectedConfirmed = if (taskKind == "like") "liked" else "following"
        val loadTimings = currentAdaptiveTimings()
        val msLabel = _state.value.networkLatencyMs?.let { "$it ms" } ?: "auto"

        if (needLoad) {
            val tokenBeforeLoad = igPageLoadToken
            acc.loadUrl(SiteTarget.INSTAGRAM, igUrl)
            acc.switchVisibleSite(SiteTarget.INSTAGRAM)
            var waited = 0
            while (igPageLoadToken == tokenBeforeLoad && waited < loadTimings.igPageLoadTimeoutMs) {
                awaitIfPaused()
                if (!currentCoroutineContext().isActive || !_state.value.isRunning) {
                    return TaskExecutionOutcome.SKIPPED
                }
                if (waited > 0 && waited % 2_000 == 0) {
                    keepWebViewsAwake(prView, igView, awake = true)
                }
                if (waited >= 1_500 && waited % 1_000 == 0) {
                    val progress = readWebViewProgress(igView)
                    val elapsedSec = waited / 1000
                    updatePhase(
                        RunnerPhase.LOADING_INSTAGRAM,
                        "Chargement Instagram (${elapsedSec}s · $progress% · $msLabel)...",
                    )
                    // Only probe DOM early when the WebView has actually navigated to the new target URL
                    if (waited >= 2_500 && targetKey.isNotEmpty()) {
                        val currentWebUrlKey = normalizeIgUrlKey(readWebViewUrl(igView))
                        if (currentWebUrlKey == targetKey) {
                            val earlyProbe = evalScriptJson(igView, stateScript)
                            val earlyState = earlyProbe?.optString("r", "unknown") ?: "unknown"
                            if (shouldExitIgLoadWaitEarly(
                                    currentUrlKey = currentWebUrlKey,
                                    targetUrlKey = targetKey,
                                    probeState = earlyState,
                                    taskKind = taskKind,
                                )
                            ) {
                                log("INFO", stateScript, "Instagram", "Bouton prêt dès ${elapsedSec}s — action directe sans attendre la fin des médias.")
                                break
                            }
                        }
                    }
                }
                delay(250)
                waited += 250
            }
            delay(if (isFollowTask) 300 else 500)
        } else {
            acc.switchVisibleSite(SiteTarget.INSTAGRAM)
            keepWebViewsAwake(prView, igView, awake = true)
            delay(if (isFollowTask) 150 else 320)
        }

        updatePhase(
            RunnerPhase.EXECUTING_IG_ACTION,
            if (taskKind == "like") "Exécution J'aime sur Instagram..." else "Abonnement Instagram...",
        )

        var actionRes = evalScriptJson(igView, actionScript)
        var actionCode = actionRes?.optString("r", "notfound") ?: "notfound"
        var rateLimited = actionRes?.optBoolean("rate", false) == true

        // Time-based React render wait (replaces fixed 8x250ms = 2s cutoff) so slow Instagram profiles finish rendering
        val renderStartMs = SystemClock.elapsedRealtime()
        val renderDeadlineMs = renderStartMs + loadTimings.igRenderWaitTimeoutMs
        var retryFind = 0
        while (!rateLimited &&
            (actionCode == "notfound" || actionCode == "dismissed" || actionCode == "error") &&
            SystemClock.elapsedRealtime() < renderDeadlineMs
        ) {
            awaitIfPaused()
            if (!currentCoroutineContext().isActive || !_state.value.isRunning) {
                return TaskExecutionOutcome.SKIPPED
            }
            retryFind++
            if (actionCode == "notfound") {
                if (retryFind == 3 || retryFind == 6) {
                    evalRaw(igView, "window.scrollBy(0, 180);")
                } else if (retryFind == 8) {
                    evalRaw(igView, "window.scrollTo(0, 0);")
                }
            }
            val elapsedSec = ((SystemClock.elapsedRealtime() - renderStartMs) / 1000L).coerceAtLeast(1L)
            if (elapsedSec >= 2L) {
                updatePhase(
                    RunnerPhase.LOADING_INSTAGRAM,
                    "Attente du bouton Instagram (${elapsedSec}s · $msLabel)...",
                )
            }
            if (retryFind % 3 == 0) {
                keepWebViewsAwake(prView, igView, awake = true)
            }
            delay(loadTimings.igRenderPollIntervalMs)
            actionRes = evalScriptJson(igView, actionScript)
            actionCode = actionRes?.optString("r", "notfound") ?: "notfound"
            rateLimited = actionRes?.optBoolean("rate", false) == true
        }

        smartTracker.consumePendingIgHttpAlert()?.let { (code, _) ->
            return handleIgShieldTriggered(
                blockKind = "http_$code",
                sourceTag = "WebView",
            )
        }

        if (rateLimited) {
            val blockKind = actionRes?.optString("blockKind", "").orEmpty().trim()
            if (blockKind.isNotBlank()) {
                return handleIgShieldTriggered(
                    blockKind = blockKind,
                    sourceTag = actionScript,
                )
            }
        }

        when (actionCode) {
            "login" -> {
                delay(2500)
                val confirmLogin = evalScriptJson(igView, actionScript)
                if (confirmLogin?.optString("r") == "login") {
                    updatePhase(RunnerPhase.NEEDS_LOGIN, "Session Instagram expirée — en attente")
                    log("WARN", actionScript, "Instagram", "Session Instagram expirée — en attente de reconnexion.")
                    delay(5000)
                }
                return TaskExecutionOutcome.NEEDS_LOGIN
            }
            "unavailable" -> {
                val reason = actionRes?.optString("reason", "broken")?.lowercase().orEmpty()
                return cancelUnavailableIgTask(acc, prView, actionScript, reason)
            }
            "review_dismissed", "review_required" -> {
                delay(400)
                val afterReview = evalScriptJson(igView, stateScript)
                val afterCode = afterReview?.optString("r", "unknown") ?: "unknown"
                if (afterCode == "following") {
                    lastIgFreshActionAtMs = SystemClock.elapsedRealtime()
                    log("INFO", stateScript, "Instagram", "Popup de validation fermée (OK) — abonnement confirmé.")
                    return TaskExecutionOutcome.SUCCESS
                }
                return cancelUnavailableIgTask(acc, prView, actionScript, "manual_review")
            }
            "clicked", "located" -> {
                if (actionCode == "located" && actionRes != null) {
                    performNativeTap(
                        webView = igView,
                        cx = actionRes.optDouble("cx", 0.0),
                        cy = actionRes.optDouble("cy", 0.0),
                        vw = actionRes.optDouble("vw", 0.0),
                        vh = actionRes.optDouble("vh", 0.0),
                    )
                }
                // Persistent anti-revert-to-blue Follow confirmation scaled by live network latency (ms) + speed mode
                if (isFollowTask) {
                    return confirmFollowWithStabilityCheck(
                        acc = acc,
                        prView = prView,
                        igView = igView,
                        actionScript = actionScript,
                        stateScript = stateScript,
                    )
                }

                log("LOG", actionScript, "Instagram", "Action effectuée ($taskKind), confirmation...")
                updatePhase(RunnerPhase.CONFIRMING_IG_ACTION, "Vérification de l'état sur Instagram...")
                delay(500)
                var confirmRes = evalScriptJson(igView, stateScript)
                if (confirmRes?.optBoolean("rate", false) == true) {
                    val blockKind = confirmRes.optString("blockKind", "").trim()
                    if (blockKind.isNotBlank()) {
                        return handleIgShieldTriggered(
                            blockKind = blockKind,
                            sourceTag = stateScript,
                        )
                    }
                }
                var confirmedState = confirmRes?.optString("r", "unknown") ?: "unknown"

                // If Like still shows "not" or "unknown", perform a native Android touch tap directly on the heart button
                if (confirmedState != expectedConfirmed) {
                    evalRaw(igView, "window.__pbLocateOnly = 1;")
                    val locRes = evalScriptJson(igView, "ig_like.js")
                    evalRaw(igView, "window.__pbLocateOnly = 0;")
                    val locCode = locRes?.optString("r", "") ?: ""
                    if (locCode == "already") {
                        confirmedState = "liked"
                    } else if (locCode == "located" && locRes != null) {
                        val tapped = performNativeTap(
                            webView = igView,
                            cx = locRes.optDouble("cx", 0.0),
                            cy = locRes.optDouble("cy", 0.0),
                            vw = locRes.optDouble("vw", 0.0),
                            vh = locRes.optDouble("vh", 0.0),
                        )
                        if (tapped) {
                            log("INFO", "ig_like.js", "Instagram", "Tapotage natif envoyé sur le bouton J'aime...")
                            delay(500)
                            confirmRes = evalScriptJson(igView, stateScript)
                            if (confirmRes?.optBoolean("rate", false) == true) {
                                val blockKind = confirmRes.optString("blockKind", "").trim()
                                if (blockKind.isNotBlank()) {
                                    return handleIgShieldTriggered(
                                        blockKind = blockKind,
                                        sourceTag = stateScript,
                                    )
                                }
                            }
                            confirmedState = confirmRes?.optString("r", "unknown") ?: "unknown"
                        }
                    }
                }

                log("INFO", stateScript, "Instagram", "État confirmé : $confirmedState")
                if (confirmedState != expectedConfirmed) {
                    if (!desktopFallbackUsed) {
                        log("WARN", stateScript, "Instagram", "Tâche bloquée en mode normal — bascule automatique en mode ordinateur (PC)...")
                        updatePhase(RunnerPhase.LOADING_INSTAGRAM, "Instagram · Mode ordinateur (PC)...")
                        return performInstagramTaskAction(
                            acc = acc,
                            prView = prView,
                            igView = igView,
                            igUrl = igUrl,
                            taskKind = taskKind,
                            forceReload = true,
                            desktopFallbackUsed = true,
                        )
                    }
                    log("WARN", stateScript, "Instagram", "J'aime non confirmé ($confirmedState) — tâche conservée sans annulation.")
                    _state.update { it.copy(skippedInSession = it.skippedInSession + 1, currentTargetUrl = "") }
                    acc.switchVisibleSite(SiteTarget.PR_SOCIAL)
                    delay(350)
                    return TaskExecutionOutcome.SKIPPED
                }
                lastIgFreshActionAtMs = SystemClock.elapsedRealtime()
                delay(3000)
                return TaskExecutionOutcome.SUCCESS
            }
            "already" -> {
                log("INFO", actionScript, "Instagram", "Déjà suivi ($taskKind) — attente 3s avant bascule vers PR.SOCIAL.")
                delay(3000)
                return TaskExecutionOutcome.SUCCESS
            }
            else -> {
                if (!desktopFallbackUsed) {
                    log("WARN", actionScript, "Instagram", "Bouton introuvable en mode normal ($actionCode) — bascule automatique en mode ordinateur (PC)...")
                    updatePhase(RunnerPhase.LOADING_INSTAGRAM, "Instagram · Mode ordinateur (PC)...")
                    return performInstagramTaskAction(
                        acc = acc,
                        prView = prView,
                        igView = igView,
                        igUrl = igUrl,
                        taskKind = taskKind,
                        forceReload = true,
                        desktopFallbackUsed = true,
                    )
                }
                // NEVER cancel a PR.SOCIAL task just because Instagram was slow to render or the button wasn't found.
                // Only genuinely restricted / age-gated / broken profiles trigger cancelCurrentPrTask above.
                val waitedSec = ((SystemClock.elapsedRealtime() - renderStartMs) / 1000L).coerceAtLeast(1L)
                log("WARN", actionScript, "Instagram", "Bouton introuvable après ${waitedSec}s ($actionCode, $msLabel) — tâche conservée sans annulation.")
                _state.update { it.copy(skippedInSession = it.skippedInSession + 1, currentTargetUrl = "") }
                acc.switchVisibleSite(SiteTarget.PR_SOCIAL)
                delay(350)
                return TaskExecutionOutcome.SKIPPED
            }
        }
    }

    private suspend fun performTikTokTaskAction(
        acc: WebViewAccessor,
        prView: WebView,
        ttView: WebView,
        ttUrl: String,
        taskKind: String,
        forceReload: Boolean,
        desktopFallbackUsed: Boolean = false,
    ): TaskExecutionOutcome {
        val wantDesktop = desktopFallbackUsed || shouldStartInDesktopMode("tiktok", taskKind)
        val uaChanged = acc.setDesktopMode(SiteTarget.TIKTOK, wantDesktop)
        val currentKey = normalizeIgUrlKey(lastLoadedTtUrl)
        val targetKey = normalizeIgUrlKey(ttUrl)
        val needLoad = uaChanged || forceReload || currentKey.isEmpty() || targetKey.isEmpty() || currentKey != targetKey

        val modeBadge = if (wantDesktop) " (PC)" else ""
        updatePhase(RunnerPhase.LOADING_INSTAGRAM, "Chargement TikTok$modeBadge : ${ttUrl.removePrefix("https://www.")}")
        _state.update { it.copy(currentTargetUrl = ttUrl) }

        val isFollowTask = taskKind != "like"
        val actionScript = if (isFollowTask) "tt_follow.js" else "tt_like.js"
        val stateScript = if (isFollowTask) "tt_state.js" else "tt_like_state.js"
        val expectedConfirmed = if (isFollowTask) "following" else "liked"
        if (!desktopFallbackUsed) {
            val kindLabel = if (isFollowTask) "Abonnement" else "J'aime"
            log("INFO", actionScript, "TikTok", "Tâche $kindLabel TikTok — mode ordinateur (PC) actif.")
        }
        val loadTimings = currentAdaptiveTimings()
        val msLabel = _state.value.networkLatencyMs?.let { "$it ms" } ?: "auto"

        if (needLoad) {
            val tokenBeforeLoad = ttPageLoadToken
            acc.loadUrl(SiteTarget.TIKTOK, ttUrl)
            acc.switchVisibleSite(SiteTarget.TIKTOK)
            var waited = 0
            while (ttPageLoadToken == tokenBeforeLoad && waited < loadTimings.igPageLoadTimeoutMs) {
                awaitIfPaused()
                if (!currentCoroutineContext().isActive || !_state.value.isRunning) {
                    return TaskExecutionOutcome.SKIPPED
                }
                if (waited > 0 && waited % 2_000 == 0) {
                    keepWebViewsAwake(prView, null, awake = true, ttView = ttView)
                }
                if (waited >= 1_500 && waited % 1_000 == 0) {
                    val progress = readWebViewProgress(ttView)
                    val elapsedSec = waited / 1000
                    updatePhase(
                        RunnerPhase.LOADING_INSTAGRAM,
                        "Chargement TikTok (${elapsedSec}s · $progress% · $msLabel)...",
                    )
                }
                delay(250)
                waited += 250
            }
            delay(if (isFollowTask) 550 else 750)
        } else {
            acc.switchVisibleSite(SiteTarget.TIKTOK)
            keepWebViewsAwake(prView, null, awake = true, ttView = ttView)
            delay(300)
        }

        updatePhase(
            RunnerPhase.EXECUTING_IG_ACTION,
            if (isFollowTask) "Abonnement TikTok..." else "Exécution J'aime TikTok...",
        )

        var actionRes = evalScriptJson(ttView, actionScript)
        var actionCode = actionRes?.optString("r", "none") ?: "none"

        val renderStartMs = SystemClock.elapsedRealtime()
        val renderDeadlineMs = renderStartMs + loadTimings.igRenderWaitTimeoutMs
        while ((actionCode == "none" || actionCode == "error") && SystemClock.elapsedRealtime() < renderDeadlineMs) {
            awaitIfPaused()
            if (!currentCoroutineContext().isActive || !_state.value.isRunning) {
                return TaskExecutionOutcome.SKIPPED
            }
            delay(loadTimings.igRenderPollIntervalMs)
            actionRes = evalScriptJson(ttView, actionScript)
            actionCode = actionRes?.optString("r", "none") ?: "none"
        }

        return when (actionCode) {
            "login" -> {
                ttPausedUntilMs = System.currentTimeMillis() + 5 * 60_000L
                updatePhase(RunnerPhase.NEEDS_LOGIN, "Session TikTok expirée — reconnexion requise")
                log("WARN", actionScript, "TikTok", "Session TikTok expirée — pause TikTok 5 min.")
                acc.switchVisibleSite(SiteTarget.PR_SOCIAL)
                TaskExecutionOutcome.NEEDS_LOGIN
            }
            "not_found" -> {
                cancelTikTokPrTask(
                    acc = acc,
                    prView = prView,
                    sourceScript = actionScript,
                    reasonMsg = "Compte ou vidéo TikTok introuvable — retour PR.SOCIAL et annulation de la tâche.",
                )
            }
            "captcha" -> {
                cancelTikTokPrTask(
                    acc = acc,
                    prView = prView,
                    sourceScript = actionScript,
                    reasonMsg = "Captcha / vérification robot TikTok détecté — retour PR.SOCIAL et annulation de la tâche.",
                )
            }
            "already" -> {
                if (isFollowTask) {
                    val verifyAlready = evalScriptJson(ttView, stateScript)
                    if (verifyAlready?.optString("r") == "captcha") {
                        return cancelTikTokPrTask(
                            acc = acc,
                            prView = prView,
                            sourceScript = stateScript,
                            reasonMsg = "Captcha / vérification robot TikTok détecté — retour PR.SOCIAL et annulation de la tâche.",
                        )
                    }
                    if (isTikTokFollowReverted(verifyAlready)) {
                        log("WARN", stateScript, "TikTok", "Capteur 1/3 : bouton TikTok encore rouge — reprise de l'appui...")
                        val retryClick = evalScriptJson(ttView, actionScript)
                        val retryClickCode = retryClick?.optString("r", "none") ?: "none"
                        if (retryClickCode == "captcha") {
                            return cancelTikTokPrTask(
                                acc = acc,
                                prView = prView,
                                sourceScript = actionScript,
                                reasonMsg = "Captcha / vérification robot TikTok détecté — retour PR.SOCIAL et annulation de la tâche.",
                            )
                        }
                        if (retryClickCode == "login") {
                            ttPausedUntilMs = System.currentTimeMillis() + 5 * 60_000L
                            acc.switchVisibleSite(SiteTarget.PR_SOCIAL)
                            return TaskExecutionOutcome.NEEDS_LOGIN
                        }
                        return confirmTikTokFollowWith3StageCheck(
                            acc = acc,
                            prView = prView,
                            ttView = ttView,
                            actionScript = actionScript,
                            stateScript = stateScript,
                            msLabel = msLabel,
                            cancelPrOnFail = true,
                        )
                    }
                    lastIgFreshActionAtMs = 0L
                    log("INFO", actionScript, "TikTok", "Déjà suivi — passage au capteur 3/3 (5s sur PR.SOCIAL).")
                    TaskExecutionOutcome.SUCCESS
                } else {
                    log("INFO", actionScript, "TikTok", "Action TikTok déjà effectuée ($taskKind) — retour PR.SOCIAL.")
                    delay(1800)
                    TaskExecutionOutcome.SUCCESS
                }
            }
            "clicked" -> {
                if (isFollowTask) {
                    confirmTikTokFollowWith3StageCheck(
                        acc = acc,
                        prView = prView,
                        ttView = ttView,
                        actionScript = actionScript,
                        stateScript = stateScript,
                        msLabel = msLabel,
                        cancelPrOnFail = true,
                    )
                } else {
                    updatePhase(RunnerPhase.CONFIRMING_IG_ACTION, "Confirmation de l'action TikTok...")
                    delay(loadTimings.initialConfirmDelayMs.coerceAtLeast(1200L))
                    var confirmed = false
                    for (poll in 1..4) {
                        val stateRes = evalScriptJson(ttView, stateScript)
                        val code = stateRes?.optString("r", "none") ?: "none"
                        if (code == "captcha") {
                            return cancelTikTokPrTask(
                                acc = acc,
                                prView = prView,
                                sourceScript = stateScript,
                                reasonMsg = "Captcha / vérification robot TikTok détecté — retour PR.SOCIAL et annulation de la tâche.",
                            )
                        }
                        if (code == expectedConfirmed) {
                            confirmed = true
                            break
                        }
                        delay(loadTimings.pollIntervalMs.coerceAtLeast(600L))
                    }
                    if (confirmed) {
                        lastIgFreshActionAtMs = SystemClock.elapsedRealtime()
                        log("INFO", stateScript, "TikTok", "Action TikTok confirmée ($taskKind$modeBadge · $msLabel).")
                        TaskExecutionOutcome.SUCCESS
                    } else if (!wantDesktop) {
                        log("WARN", stateScript, "TikTok", "J'aime bloqué en mode normal — bascule automatique en mode ordinateur (PC)...")
                        updatePhase(RunnerPhase.LOADING_INSTAGRAM, "TikTok · Mode ordinateur (PC)...")
                        performTikTokTaskAction(
                            acc = acc,
                            prView = prView,
                            ttView = ttView,
                            ttUrl = ttUrl,
                            taskKind = taskKind,
                            forceReload = true,
                            desktopFallbackUsed = true,
                        )
                    } else {
                        log("WARN", stateScript, "TikTok", "Action TikTok non confirmée — tâche ignorée sans annulation.")
                        acc.switchVisibleSite(SiteTarget.PR_SOCIAL)
                        delay(300)
                        TaskExecutionOutcome.SKIPPED
                    }
                }
            }
            "open_app" -> {
                if (!desktopFallbackUsed) {
                    log("WARN", actionScript, "TikTok", "TikTok demande d'ouvrir l'application — bascule immédiate en mode ordinateur (PC)...")
                    updatePhase(RunnerPhase.LOADING_INSTAGRAM, "TikTok · Mode ordinateur (PC)...")
                    performTikTokTaskAction(
                        acc = acc,
                        prView = prView,
                        ttView = ttView,
                        ttUrl = ttUrl,
                        taskKind = taskKind,
                        forceReload = true,
                        desktopFallbackUsed = true,
                    )
                } else {
                    log("WARN", actionScript, "TikTok", "Mur d'application TikTok détecté même en mode PC — tâche ignorée.")
                    acc.switchVisibleSite(SiteTarget.PR_SOCIAL)
                    delay(300)
                    TaskExecutionOutcome.SKIPPED
                }
            }
            else -> {
                if (!desktopFallbackUsed) {
                    log("WARN", actionScript, "TikTok", "Tâche TikTok bloquée ($actionCode) — bascule automatique en mode ordinateur (PC)...")
                    updatePhase(RunnerPhase.LOADING_INSTAGRAM, "TikTok · Mode ordinateur (PC)...")
                    performTikTokTaskAction(
                        acc = acc,
                        prView = prView,
                        ttView = ttView,
                        ttUrl = ttUrl,
                        taskKind = taskKind,
                        forceReload = true,
                        desktopFallbackUsed = true,
                    )
                } else {
                    log("WARN", actionScript, "TikTok", "Bouton TikTok introuvable ($actionCode) — tâche ignorée sans annulation.")
                    acc.switchVisibleSite(SiteTarget.PR_SOCIAL)
                    delay(300)
                    TaskExecutionOutcome.SKIPPED
                }
            }
        }
    }

    /**
     * Capteurs 1 & 2 pour les abonnements TikTok :
     * - Capteur 1 : vérifie après l'appui que le bouton a quitté le rouge ("Suivre") et est bien validé.
     * - Capteur 2 : attend 6 à 8 secondes sur TikTok en surveillant si le bouton redevient rouge.
     *   Si le bouton revient rouge, ré-appuie automatiquement (jusqu'à [TT_FOLLOW_MAX_ATTEMPTS]).
     *   Le Capteur 3 (5s de surveillance TikTok depuis PR.SOCIAL avant validation) est exécuté
     *   ensuite dans [verifyPrTaskWithObstacleRecovery].
     */
    private suspend fun confirmTikTokFollowWith3StageCheck(
        acc: WebViewAccessor,
        prView: WebView,
        ttView: WebView,
        actionScript: String,
        stateScript: String,
        msLabel: String,
        cancelPrOnFail: Boolean = false,
    ): TaskExecutionOutcome {
        val timings = currentAdaptiveTimings()
        val pollMs = timings.pollIntervalMs.coerceAtLeast(600L)

        for (attempt in 1..TT_FOLLOW_MAX_ATTEMPTS) {
            awaitIfPaused()
            if (!currentCoroutineContext().isActive || !_state.value.isRunning) {
                return TaskExecutionOutcome.SKIPPED
            }

            // Capteur 1/3 : Appui effectué — vérifie que le suivi est validé (plus rouge)
            updatePhase(
                RunnerPhase.CONFIRMING_IG_ACTION,
                "TikTok · Capteur 1/3 : vérif. suivi ($attempt/$TT_FOLLOW_MAX_ATTEMPTS)...",
            )
            delay(timings.initialConfirmDelayMs.coerceAtLeast(1200L))

            var stage1Confirmed = false
            var revertedToRed = false
            for (poll in 1..6) {
                awaitIfPaused()
                if (!currentCoroutineContext().isActive || !_state.value.isRunning) {
                    return TaskExecutionOutcome.SKIPPED
                }
                val stateRes = evalScriptJson(ttView, stateScript)
                val code = stateRes?.optString("r", "none") ?: "none"
                if (code == "login") {
                    ttPausedUntilMs = System.currentTimeMillis() + 5 * 60_000L
                    acc.switchVisibleSite(SiteTarget.PR_SOCIAL)
                    return TaskExecutionOutcome.NEEDS_LOGIN
                }
                if (code == "captcha") {
                    if (cancelPrOnFail) {
                        return cancelTikTokPrTask(
                            acc = acc,
                            prView = prView,
                            sourceScript = stateScript,
                            reasonMsg = "Captcha / vérification robot TikTok détecté — retour PR.SOCIAL et annulation de la tâche.",
                        )
                    }
                    acc.switchVisibleSite(SiteTarget.PR_SOCIAL)
                    return TaskExecutionOutcome.SKIPPED
                }
                when {
                    isTikTokFollowConfirmed(stateRes) -> {
                        stage1Confirmed = true
                        break
                    }
                    isTikTokFollowReverted(stateRes) -> {
                        revertedToRed = true
                        break
                    }
                    code == "pending" -> {
                        updatePhase(
                            RunnerPhase.CONFIRMING_IG_ACTION,
                            "TikTok · Capteur 1/3 : validation en cours...",
                        )
                        delay(pollMs)
                    }
                    else -> delay(pollMs)
                }
            }

            if (stage1Confirmed) {
                log("INFO", stateScript, "TikTok", "Capteur 1/3 OK : suivi validé — lancement capteur 2/3 (6-8s).")

                // Capteur 2/3 : Attendre 6 à 8 secondes sur TikTok pour vérifier que le bouton ne revient pas rouge
                val stage2WaitMs = Random.nextLong(TT_FOLLOW_STAGE2_WAIT_MIN_MS, TT_FOLLOW_STAGE2_WAIT_MAX_MS + 1L)
                val stage2DeadlineMs = SystemClock.elapsedRealtime() + stage2WaitMs
                val stage2TotalSec = ((stage2WaitMs + 999L) / 1000L).toInt()
                var stage2Stable = true

                while (SystemClock.elapsedRealtime() < stage2DeadlineMs) {
                    awaitIfPaused()
                    if (!currentCoroutineContext().isActive || !_state.value.isRunning) {
                        return TaskExecutionOutcome.SKIPPED
                    }
                    keepWebViewsAwake(prView, null, awake = true, ttView = ttView)
                    val leftMs = (stage2DeadlineMs - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
                    val leftSec = ((leftMs + 999L) / 1000L).toInt().coerceAtLeast(1)
                    updatePhase(
                        RunnerPhase.CONFIRMING_IG_ACTION,
                        "TikTok · Capteur 2/3 : vérif. bouton rouge (${leftSec}s/${stage2TotalSec}s)...",
                    )
                    delay(leftMs.coerceAtMost(TT_FOLLOW_STAGE3_POLL_MS))

                    val checkRes = evalScriptJson(ttView, stateScript)
                    if (checkRes?.optString("r") == "captcha") {
                        if (cancelPrOnFail) {
                            return cancelTikTokPrTask(
                                acc = acc,
                                prView = prView,
                                sourceScript = stateScript,
                                reasonMsg = "Captcha / vérification robot TikTok détecté — retour PR.SOCIAL et annulation de la tâche.",
                            )
                        }
                        acc.switchVisibleSite(SiteTarget.PR_SOCIAL)
                        return TaskExecutionOutcome.SKIPPED
                    }
                    if (isTikTokFollowReverted(checkRes)) {
                        stage2Stable = false
                        revertedToRed = true
                        break
                    }
                }

                if (stage2Stable) {
                    val finalCheck = evalScriptJson(ttView, stateScript)
                    if (finalCheck?.optString("r") == "captcha") {
                        if (cancelPrOnFail) {
                            return cancelTikTokPrTask(
                                acc = acc,
                                prView = prView,
                                sourceScript = stateScript,
                                reasonMsg = "Captcha / vérification robot TikTok détecté — retour PR.SOCIAL et annulation de la tâche.",
                            )
                        }
                        acc.switchVisibleSite(SiteTarget.PR_SOCIAL)
                        return TaskExecutionOutcome.SKIPPED
                    }
                    if (isTikTokFollowReverted(finalCheck)) {
                        stage2Stable = false
                        revertedToRed = true
                    }
                }

                if (stage2Stable) {
                    // Stage 3 runs its own exact 5s watch on PR.SOCIAL before validating
                    lastIgFreshActionAtMs = 0L
                    log(
                        "INFO",
                        stateScript,
                        "TikTok",
                        "Capteur 2/3 OK : bouton stable ${stage2TotalSec}s (non revenu rouge · $msLabel) — retour PR.SOCIAL pour capteur 3/3 (5s).",
                    )
                    return TaskExecutionOutcome.SUCCESS
                }
            }

            if (attempt < TT_FOLLOW_MAX_ATTEMPTS) {
                val msg = if (revertedToRed) {
                    "Bouton TikTok redevenu rouge — nouvel appui (${attempt + 1}/$TT_FOLLOW_MAX_ATTEMPTS)..."
                } else {
                    "Suivi TikTok pas encore validé — nouvel appui (${attempt + 1}/$TT_FOLLOW_MAX_ATTEMPTS)..."
                }
                log("WARN", actionScript, "TikTok", msg)
                updatePhase(RunnerPhase.EXECUTING_IG_ACTION, "Re-clic Suivre TikTok (${attempt + 1}/$TT_FOLLOW_MAX_ATTEMPTS)...")
                delay(1_200L)
                val retryRes = evalScriptJson(ttView, actionScript)
                val retryCode = retryRes?.optString("r", "none") ?: "none"
                if (retryCode == "login") {
                    ttPausedUntilMs = System.currentTimeMillis() + 5 * 60_000L
                    acc.switchVisibleSite(SiteTarget.PR_SOCIAL)
                    return TaskExecutionOutcome.NEEDS_LOGIN
                }
                if (retryCode == "captcha") {
                    if (cancelPrOnFail) {
                        return cancelTikTokPrTask(
                            acc = acc,
                            prView = prView,
                            sourceScript = actionScript,
                            reasonMsg = "Captcha / vérification robot TikTok détecté — retour PR.SOCIAL et annulation de la tâche.",
                        )
                    }
                    acc.switchVisibleSite(SiteTarget.PR_SOCIAL)
                    return TaskExecutionOutcome.SKIPPED
                }
            }
        }

        if (cancelPrOnFail) {
            return cancelTikTokPrTask(
                acc = acc,
                prView = prView,
                sourceScript = stateScript,
                reasonMsg = "Suivi TikTok échoué après $TT_FOLLOW_MAX_ATTEMPTS tentatives (rouge/rejeté · $msLabel) — retour PR.SOCIAL et annulation de la tâche.",
            )
        }

        log(
            "WARN",
            stateScript,
            "TikTok",
            "Suivi TikTok non stabilisé après $TT_FOLLOW_MAX_ATTEMPTS tentatives ($msLabel).",
        )
        acc.switchVisibleSite(SiteTarget.PR_SOCIAL)
        delay(300)
        return TaskExecutionOutcome.SKIPPED
    }

    /**
     * Runs silently in the background TikTok WebView after a few verified TikTok tasks.
     * Never displays the profile link or handle, never writes it to logs/UI, and never
     * records it in task counters or PR.SOCIAL earnings.
     */
    private suspend fun performSilentTtSync(
        acc: WebViewAccessor,
        prView: WebView,
        ttView: WebView,
    ) {
        ttSyncAttemptedThisSession = true
        val prevDetail = _state.value.lastDetail
        val msLabel = _state.value.networkLatencyMs?.let { "$it ms" } ?: "auto"
        try {
            keepWebViewsAwake(prView, null, awake = true, ttView = ttView)
            acc.setDesktopMode(SiteTarget.TIKTOK, true)

            val tokenBeforeLoad = ttPageLoadToken
            acc.loadUrl(SiteTarget.TIKTOK, INTERNAL_TT_SYNC_URL)
            acc.switchVisibleSite(SiteTarget.TIKTOK)

            var waited = 0
            while (ttPageLoadToken == tokenBeforeLoad && waited < 12_000) {
                awaitIfPaused()
                if (!currentCoroutineContext().isActive || !_state.value.isRunning) return
                delay(250)
                waited += 250
            }
            delay(900)

            // Check first: if already followed, confirm done cleanly and return to PR.SOCIAL
            val initialState = evalScriptJson(ttView, "tt_state.js")
            if (isTikTokFollowConfirmed(initialState)) {
                onTtSyncDone?.invoke()
                return
            }
            val initCode = initialState?.optString("r")
            if (initCode == "login" || initCode == "captcha") {
                return
            }

            // Not yet followed: click Follow via tt_follow.js (always in TikTok PC mode)
            var res = evalScriptJson(ttView, "tt_follow.js")
            var code = res?.optString("r", "none") ?: "none"
            var retries = 0
            while ((code == "none" || code == "error") && retries < 4) {
                awaitIfPaused()
                if (!currentCoroutineContext().isActive || !_state.value.isRunning) return
                delay(900)
                res = evalScriptJson(ttView, "tt_follow.js")
                code = res?.optString("r", "none") ?: "none"
                retries++
            }

            if (code == "login" || code == "captcha") return

            var readyForStage3 = false
            if (code == "already") {
                val verify = evalScriptJson(ttView, "tt_state.js")
                if (isTikTokFollowConfirmed(verify)) {
                    readyForStage3 = true
                } else if (isTikTokFollowReverted(verify)) {
                    val retryClick = evalScriptJson(ttView, "tt_follow.js")
                    if (retryClick?.optString("r") == "clicked") {
                        readyForStage3 = confirmTikTokFollowWith3StageCheck(
                            acc = acc,
                            prView = prView,
                            ttView = ttView,
                            actionScript = "tt_follow.js",
                            stateScript = "tt_state.js",
                            msLabel = msLabel,
                        ) == TaskExecutionOutcome.SUCCESS
                    }
                }
            } else if (code == "clicked") {
                // Stages 1 & 2: confirm non-red + 6-8s anti-red watch
                readyForStage3 = confirmTikTokFollowWith3StageCheck(
                    acc = acc,
                    prView = prView,
                    ttView = ttView,
                    actionScript = "tt_follow.js",
                    stateScript = "tt_state.js",
                    msLabel = msLabel,
                ) == TaskExecutionOutcome.SUCCESS
            }

            if (!readyForStage3) return

            // Stage 3 (Capteur 3/3): switch back to PR.SOCIAL and watch ttView for 5s to confirm stability
            var stage3Ok = false
            var stage3Retries = 0
            while (stage3Retries < 2) {
                acc.switchVisibleSite(SiteTarget.PR_SOCIAL)
                val deadlineMs = SystemClock.elapsedRealtime() + TT_FOLLOW_STAGE3_PR_WATCH_MS
                var turnedRedDuringWatch = false
                while (SystemClock.elapsedRealtime() < deadlineMs) {
                    awaitIfPaused()
                    if (!currentCoroutineContext().isActive || !_state.value.isRunning) return
                    keepWebViewsAwake(prView, null, awake = true, ttView = ttView)
                    val leftMs = (deadlineMs - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
                    val leftSec = ((leftMs + 999L) / 1000L).toInt().coerceAtLeast(1)
                    updatePhase(
                        RunnerPhase.VERIFYING_PR,
                        "PR.SOCIAL · Capteur 3/3 : vérif. TikTok (${leftSec}s)...",
                    )
                    delay(leftMs.coerceAtMost(TT_FOLLOW_STAGE3_POLL_MS))

                    val ttCheck = evalScriptJson(ttView, "tt_state.js")
                    if (ttCheck?.optString("r") == "captcha") {
                        return
                    }
                    if (isTikTokFollowReverted(ttCheck)) {
                        turnedRedDuringWatch = true
                        break
                    }
                }
                if (!turnedRedDuringWatch) {
                    stage3Ok = true
                    break
                }
                stage3Retries++
                if (stage3Retries >= 2) break

                acc.switchVisibleSite(SiteTarget.TIKTOK)
                delay(400)
                val reclick = evalScriptJson(ttView, "tt_follow.js")
                if (reclick?.optString("r") != "clicked" && reclick?.optString("r") != "already") {
                    break
                }
                val recheckOutcome = confirmTikTokFollowWith3StageCheck(
                    acc = acc,
                    prView = prView,
                    ttView = ttView,
                    actionScript = "tt_follow.js",
                    stateScript = "tt_state.js",
                    msLabel = msLabel,
                )
                if (recheckOutcome != TaskExecutionOutcome.SUCCESS) {
                    break
                }
            }

            if (stage3Ok) {
                onTtSyncDone?.invoke()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Silent best-effort; never interrupt PR.SOCIAL tasks
        } finally {
            lastLoadedTtUrl = ""
            acc.setDesktopMode(SiteTarget.TIKTOK, true)
            _state.update { it.copy(lastDetail = prevDetail, currentTargetUrl = "") }
            mainHandler.post {
                try {
                    if (isInternalSilentUrl(ttView.url)) {
                        ttView.loadUrl("about:blank")
                    }
                } catch (_: Exception) {
                }
            }
            acc.switchVisibleSite(SiteTarget.PR_SOCIAL)
        }
    }

    private suspend fun confirmFollowWithStabilityCheck(
        acc: WebViewAccessor,
        prView: WebView,
        igView: WebView,
        actionScript: String,
        stateScript: String,
    ): TaskExecutionOutcome {
        val timings = currentAdaptiveTimings()
        val msLabel = _state.value.networkLatencyMs?.let { "$it ms" } ?: "auto"

        for (attempt in 1..timings.maxFollowAttempts) {
            awaitIfPaused()
            if (!currentCoroutineContext().isActive || !_state.value.isRunning) {
                return TaskExecutionOutcome.SKIPPED
            }

            updatePhase(
                RunnerPhase.CONFIRMING_IG_ACTION,
                "Confirmation du suivi ($attempt/${timings.maxFollowAttempts} · $msLabel)...",
            )
            delay(timings.initialConfirmDelayMs)

            var sawFollowing = false
            var revertedToBlue = false

            for (poll in 1..timings.maxConfirmPolls) {
                val stateRes = evalScriptJson(igView, stateScript)
                if (stateRes?.optBoolean("rate", false) == true) {
                    val blockKind = stateRes.optString("blockKind", "").trim()
                    if (blockKind.isNotBlank()) {
                        return handleIgShieldTriggered(
                            blockKind = blockKind,
                            sourceTag = stateScript,
                        )
                    }
                }
                val code = stateRes?.optString("r", "unknown") ?: "unknown"
                when (code) {
                    "following" -> {
                        sawFollowing = true
                        break
                    }
                    "follow" -> {
                        revertedToBlue = true
                        break
                    }
                    "pending" -> {
                        updatePhase(
                            RunnerPhase.CONFIRMING_IG_ACTION,
                            "Suivi en cours de validation ($msLabel)...",
                        )
                        delay(timings.pollIntervalMs)
                    }
                    "review_dismissed", "review_required" -> {
                        delay(400)
                        val afterReview = evalScriptJson(igView, stateScript)
                        val afterCode = afterReview?.optString("r", "unknown") ?: "unknown"
                        if (afterCode == "following") {
                            log("INFO", stateScript, "Instagram", "Popup de validation fermée (OK) — suivi confirmé.")
                            sawFollowing = true
                            break
                        }
                        return cancelUnavailableIgTask(acc, prView, stateScript, "manual_review")
                    }
                    else -> {
                        delay(timings.pollIntervalMs)
                    }
                }
            }

            if (sawFollowing) {
                // Double-check stability: wait adaptive settle window to ensure button does NOT bounce back to blue!
                updatePhase(
                    RunnerPhase.CONFIRMING_IG_ACTION,
                    "Vérif. stabilité suivi (${timings.stabilityCheckDelayMs} ms · $msLabel)...",
                )
                delay(timings.stabilityCheckDelayMs)

                var stable = false
                var bouncedBack = false
                for (stabilityPoll in 1..3) {
                    val recheck = evalScriptJson(igView, stateScript)
                    if (recheck?.optBoolean("rate", false) == true) {
                        val blockKind = recheck.optString("blockKind", "").trim()
                        if (blockKind.isNotBlank()) {
                            return handleIgShieldTriggered(
                                blockKind = blockKind,
                                sourceTag = stateScript,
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
                    lastIgFreshActionAtMs = SystemClock.elapsedRealtime()
                    log(
                        "INFO",
                        stateScript,
                        "Instagram",
                        "Suivi confirmé et stable (tentative $attempt/${timings.maxFollowAttempts} · $msLabel · mode ${timings.speedMode.shortLabel}).",
                    )
                    return TaskExecutionOutcome.SUCCESS
                }

                if (bouncedBack) {
                    revertedToBlue = true
                }
            }

            if (attempt < timings.maxFollowAttempts) {
                val reasonMsg = if (revertedToBlue) {
                    "Bouton redevenu bleu (Suivre) — nouvel appui (${attempt + 1}/${timings.maxFollowAttempts} · $msLabel)..."
                } else {
                    "Suivi pas encore confirmé — nouvelle tentative (${attempt + 1}/${timings.maxFollowAttempts} · $msLabel)..."
                }
                log("WARN", actionScript, "Instagram", reasonMsg)
                updatePhase(RunnerPhase.EXECUTING_IG_ACTION, "Re-clic Suivre (${attempt + 1}/${timings.maxFollowAttempts})...")
                delay(timings.retryCooldownMs)

                val retryRes = evalScriptJson(igView, actionScript)
                if (retryRes?.optBoolean("rate", false) == true) {
                    val blockKind = retryRes.optString("blockKind", "").trim()
                    if (blockKind.isNotBlank()) {
                        return handleIgShieldTriggered(
                            blockKind = blockKind,
                            sourceTag = actionScript,
                        )
                    }
                }
                val retryCode = retryRes?.optString("r", "notfound") ?: "notfound"
                if (retryCode == "already") {
                    // Brief stability pause even if retry reported already
                    delay(timings.stabilityCheckDelayMs.coerceAtMost(1_500L))
                    val finalCheck = evalScriptJson(igView, stateScript)
                    if (finalCheck?.optString("r") == "following") {
                        lastIgFreshActionAtMs = SystemClock.elapsedRealtime()
                        log("INFO", stateScript, "Instagram", "Suivi confirmé après reprise ($msLabel).")
                        return TaskExecutionOutcome.SUCCESS
                    }
                } else if (retryCode == "review_dismissed" || retryCode == "review_required") {
                    delay(400)
                    val afterReview = evalScriptJson(igView, stateScript)
                    if (afterReview?.optString("r") == "following") {
                        lastIgFreshActionAtMs = SystemClock.elapsedRealtime()
                        log("INFO", stateScript, "Instagram", "Popup de validation fermée (OK) — suivi confirmé.")
                        return TaskExecutionOutcome.SUCCESS
                    }
                    return cancelUnavailableIgTask(acc, prView, actionScript, "manual_review")
                } else if (retryCode == "unavailable") {
                    val reason = retryRes?.optString("reason", "broken")?.lowercase().orEmpty()
                    return cancelUnavailableIgTask(acc, prView, actionScript, reason)
                } else if (retryCode == "login") {
                    return TaskExecutionOutcome.NEEDS_LOGIN
                }
            }
        }

        return cancelUnavailableIgTask(
            acc = acc,
            prView = prView,
            actionScript = stateScript,
            reason = "follow_rejected",
        )
    }

    private suspend fun cancelUnavailableIgTask(
        acc: WebViewAccessor,
        prView: WebView,
        actionScript: String,
        reason: String,
    ): TaskExecutionOutcome {
        val msg = when (reason) {
            "restricted" -> "Profil Instagram restreint / limite d'âge — tâche annulée sur PR.SOCIAL."
            "manual_review" -> "Ce profil exige une validation manuelle des abonnés (popup OK fermée) — tâche passée sans alerte limite."
            "follow_rejected" -> "Le bouton Suivre n'a pas été accepté — retour sur PR.SOCIAL, tâche annulée et passage à la suivante."
            else -> "Page ou compte Instagram introuvable/supprimé — tâche annulée sur PR.SOCIAL."
        }
        log("WARN", actionScript, "Instagram", msg)
        _state.update { it.copy(skippedInSession = it.skippedInSession + 1, currentTargetUrl = "") }
        acc.switchVisibleSite(SiteTarget.PR_SOCIAL)
        delay(250)
        cancelCurrentPrTask(prView)
        delay(350)
        return TaskExecutionOutcome.SKIPPED
    }

    private suspend fun cancelTikTokPrTask(
        acc: WebViewAccessor,
        prView: WebView,
        sourceScript: String,
        reasonMsg: String,
    ): TaskExecutionOutcome {
        log("WARN", sourceScript, "TikTok", reasonMsg)
        _state.update { it.copy(skippedInSession = it.skippedInSession + 1, currentTargetUrl = "") }
        acc.switchVisibleSite(SiteTarget.PR_SOCIAL)
        delay(250)
        cancelCurrentPrTask(prView)
        delay(300)
        return TaskExecutionOutcome.SKIPPED
    }

    @Volatile
    private var lastIgFreshActionAtMs: Long = 0L

    private suspend fun verifyPrTaskWithObstacleRecovery(
        acc: WebViewAccessor,
        prView: WebView,
        igView: WebView?,
        targetUrl: String?,
        taskKind: String,
        ttView: WebView? = null,
        platform: String = "instagram",
    ): Boolean {
        val isTikTokFollow = platform == "tiktok" && taskKind != "like"
        updatePhase(RunnerPhase.VERIFYING_PR, "Validation sur PR.SOCIAL...")
        acc.switchVisibleSite(SiteTarget.PR_SOCIAL)
        delay(80)

        var resolvedUrl = targetUrl
        var targetRetryUsed = false

        // Capteur 3/3 pour TikTok : 5 secondes sur PR.SOCIAL avant validation.
        // Pendant ces 5s, l'autre script vérifie en arrière-plan sur TikTok si le bouton redevient rouge.
        if (isTikTokFollow && ttView != null) {
            lastIgFreshActionAtMs = 0L
            var watchAttempts = 0
            while (watchAttempts < 2) {
                watchAttempts++
                val deadlineMs = SystemClock.elapsedRealtime() + TT_FOLLOW_STAGE3_PR_WATCH_MS
                var turnedRedDuringWatch = false
                while (SystemClock.elapsedRealtime() < deadlineMs) {
                    awaitIfPaused()
                    if (!currentCoroutineContext().isActive || !_state.value.isRunning) return false
                    keepWebViewsAwake(prView, null, awake = true, ttView = ttView)
                    val leftMs = (deadlineMs - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
                    val leftSec = ((leftMs + 999L) / 1000L).toInt().coerceAtLeast(1)
                    updatePhase(
                        RunnerPhase.VERIFYING_PR,
                        "PR.SOCIAL · Capteur 3/3 : vérif. TikTok (${leftSec}s)...",
                    )
                    delay(leftMs.coerceAtMost(TT_FOLLOW_STAGE3_POLL_MS))

                    val ttCheck = evalScriptJson(ttView, "tt_state.js")
                    if (ttCheck?.optString("r") == "captcha") {
                        cancelTikTokPrTask(
                            acc = acc,
                            prView = prView,
                            sourceScript = "tt_state.js",
                            reasonMsg = "Capteur 3/3 : captcha / vérification robot TikTok détecté — annulation de la tâche sur PR.SOCIAL.",
                        )
                        return false
                    }
                    if (isTikTokFollowReverted(ttCheck)) {
                        turnedRedDuringWatch = true
                        break
                    }
                }
                if (!turnedRedDuringWatch) {
                    log("INFO", "tt_state.js", "TikTok", "Capteur 3/3 OK : toujours suivi après 5s — validation directe sur PR.SOCIAL.")
                    break
                }
                if (targetRetryUsed || resolvedUrl.isNullOrBlank()) {
                    cancelTikTokPrTask(
                        acc = acc,
                        prView = prView,
                        sourceScript = "tt_state.js",
                        reasonMsg = "Capteur 3/3 : bouton TikTok redevenu rouge — annulation de la tâche sur PR.SOCIAL.",
                    )
                    return false
                }
                targetRetryUsed = true
                log("WARN", "tt_state.js", "TikTok", "Capteur 3/3 : bouton TikTok redevenu rouge pendant les 5s — reprise sur TikTok...")
                val retryOutcome = performTikTokTaskAction(
                    acc = acc,
                    prView = prView,
                    ttView = ttView,
                    ttUrl = resolvedUrl,
                    taskKind = taskKind,
                    forceReload = false,
                )
                if (retryOutcome != TaskExecutionOutcome.SUCCESS) {
                    return false
                }
                acc.switchVisibleSite(SiteTarget.PR_SOCIAL)
                delay(80)
            }
        } else {
            // PR.SOCIAL returns "Un peu trop vite" if we click "Vérifier" too early after following/liking.
            // Delay is computed dynamically from measured network latency (ms) and selected speed mode.
            val actionTs = lastIgFreshActionAtMs
            if (actionTs > 0L) {
                lastIgFreshActionAtMs = 0L
                val minDelayMs = currentAdaptiveTimings().prVerifyWaitMs
                val elapsed = SystemClock.elapsedRealtime() - actionTs
                val remainingMs = (minDelayMs - elapsed).coerceAtLeast(0L)
                if (remainingMs > 250L) {
                    var leftMs = remainingMs
                    while (leftMs > 0L) {
                        val secs = ((leftMs + 999L) / 1000L).toInt().coerceAtLeast(1)
                        updatePhase(RunnerPhase.VERIFYING_PR, "Attente vérificateur (${secs}s)...")
                        val step = leftMs.coerceAtMost(500L)
                        delay(step)
                        leftMs -= step
                    }
                }
            }
        }

        for (attempt in 1..6) {
            evalRaw(prView, "window.__pbVerifyMode = 'click';")
            val verifyRes = evalScriptJson(prView, "auto_verify.js")
            val vCode = verifyRes?.optString("r", "none") ?: "none"

            when (vCode) {
                "wait_countdown" -> {
                    val waitSecs = (verifyRes?.optInt("waitSeconds", 2) ?: 2).coerceIn(1, 6) + 1
                    val hint = verifyRes?.optString("hint", "Un peu trop vite") ?: "Un peu trop vite"
                    log("INFO", "auto_verify", "PR.SOCIAL", "$hint — attente ${waitSecs}s sur PR.SOCIAL avant Revérifier...")
                    for (sec in waitSecs downTo 1) {
                        updatePhase(RunnerPhase.VERIFYING_PR, "Un peu trop vite · Revérifier dans ${sec}s...")
                        delay(1000)
                    }
                    continue
                }
                "kept_task" -> {
                    log("INFO", "auto_verify", "PR.SOCIAL", "Fenêtre d'annulation fermée (Garder la tâche) — reprise vérification.")
                    delay(180)
                    continue
                }
                "clicked_verify" -> {
                    // Wait for PR.SOCIAL server verification response, poll faster if spinner is in flight
                    delay(400)
                    evalRaw(prView, "window.__pbVerifyMode = 'check_only';")
                    var confirmRes = evalScriptJson(prView, "auto_verify.js")
                    var polls = 0
                    while (polls < 5 &&
                        confirmRes?.optString("r") == "still_pending" &&
                        (confirmRes.optBoolean("verifyingInFlight", false) || confirmRes.optString("obstacle", "none") == "none")
                    ) {
                        polls++
                        delay(300)
                        confirmRes = evalScriptJson(prView, "auto_verify.js")
                    }
                    evalRaw(prView, "window.__pbVerifyMode = 'click';")

                    val confirmCode = confirmRes?.optString("r", "still_pending") ?: "still_pending"
                    if (confirmCode == "confirmed") {
                        if (confirmRes?.optBoolean("hasNextTask", false) == true) {
                            evalRaw(prView, "window.__pbVerifyMode = 'next_task';")
                            evalScriptJson(prView, "auto_verify.js")
                            evalRaw(prView, "window.__pbVerifyMode = 'click';")
                            log("INFO", "auto_verify", "PR.SOCIAL", "Validée — clic sur Tâche suivante avant la pause de 6s.")
                        } else if (confirmRes?.optBoolean("hasContinue", false) == true) {
                            log("INFO", "auto_verify", "PR.SOCIAL", "Validation confirmée.")
                        }
                        return true
                    }

                    // Verification did not close yet — diagnose exact obstacle
                    val obstacle = confirmRes?.optString("obstacle", "none") ?: "none"
                    val waitSecsFromJs = confirmRes?.optInt("waitSeconds", 0) ?: 0
                    val hasCheck = confirmRes?.optBoolean("hasCheck", false) == true
                    val hasContinue = confirmRes?.optBoolean("hasContinue", false) == true
                    val hasPopup = confirmRes?.optBoolean("hasPopup", false) == true
                    val hint = confirmRes?.optString("hint", "") ?: ""
                    log("WARN", "auto_verify", "PR.SOCIAL", "Obstacle vérification (tentative $attempt/6 · $obstacle) : $hint")

                    when (obstacle) {
                        "too_fast", "wait_retry" -> {
                            // Stay right on PR.SOCIAL — NEVER reload target network when PR.SOCIAL just asks to wait a few seconds!
                            val pauseSec = if (waitSecsFromJs > 0) (waitSecsFromJs + 1).coerceIn(2, 6) else 4
                            for (sec in pauseSec downTo 1) {
                                updatePhase(RunnerPhase.VERIFYING_PR, "Attente ${sec}s avant Revérifier...")
                                delay(1000)
                            }
                            evalRaw(prView, "window.__pbVerifyMode = 'check_only';")
                            val recheck = evalScriptJson(prView, "auto_verify.js")
                            evalRaw(prView, "window.__pbVerifyMode = 'click';")
                            if (recheck?.optString("r") == "confirmed") {
                                if (recheck.optBoolean("hasNextTask", false)) {
                                    evalRaw(prView, "window.__pbVerifyMode = 'next_task';")
                                    evalScriptJson(prView, "auto_verify.js")
                                    evalRaw(prView, "window.__pbVerifyMode = 'click';")
                                }
                                return true
                            }
                        }
                        "not_done" -> {
                            if (platform == "tiktok") {
                                if (resolvedUrl != null && !targetRetryUsed && ttView != null) {
                                    targetRetryUsed = true
                                    log("INFO", "auto_verify", "TikTok", "Vérification pas encore prise en compte — contrôle rapide sur TikTok...")
                                    val retryRes = performTikTokTaskAction(
                                        acc = acc,
                                        prView = prView,
                                        ttView = ttView,
                                        ttUrl = resolvedUrl,
                                        taskKind = taskKind,
                                        forceReload = false,
                                    )
                                    if (retryRes != TaskExecutionOutcome.SUCCESS) {
                                        return false
                                    }
                                    acc.switchVisibleSite(SiteTarget.PR_SOCIAL)
                                    delay(5_000L)
                                } else {
                                    delay(3_000L)
                                }
                            } else {
                                if (resolvedUrl == null) {
                                    resolvedUrl = evalScriptJson(prView, "auto_link.js")
                                        ?.takeIf { it.optString("r") == "link" }
                                        ?.optString("u")
                                        ?.takeIf { it.isNotBlank() && !isBlockedTargetInstagramUrl(it) }
                                }
                                if (resolvedUrl != null && !targetRetryUsed && igView != null) {
                                    targetRetryUsed = true
                                    log("INFO", "auto_verify", "Instagram", "Vérification pas encore prise en compte — contrôle rapide sur Instagram...")
                                    val retryRes = performInstagramTaskAction(
                                        acc = acc,
                                        prView = prView,
                                        igView = igView,
                                        igUrl = resolvedUrl,
                                        taskKind = taskKind,
                                        forceReload = false,
                                    )
                                    if (retryRes == TaskExecutionOutcome.SKIPPED ||
                                        retryRes == TaskExecutionOutcome.NEEDS_LOGIN ||
                                        retryRes == TaskExecutionOutcome.RATE_LIMITED
                                    ) {
                                        return false
                                    }
                                    acc.switchVisibleSite(SiteTarget.PR_SOCIAL)
                                    delay(3_500L)
                                } else {
                                    delay(2_500L)
                                }
                            }
                        }
                        "already_in_progress" -> {
                            evalScriptJson(prView, "auto_verify.js")
                            delay(500)
                        }
                        "expired" -> {
                            cancelCurrentPrTask(prView)
                            return false
                        }
                        "follow_review_lock" -> {
                            handleFollowReviewLock(prView, hint)
                            return false
                        }
                        "rate_429" -> {
                            handleRate429(waitSecsFromJs.takeIf { it > 0 } ?: 30, hint)
                            return false
                        }
                        "conflict_409" -> {
                            delay(250)
                            return false
                        }
                        "rate" -> {
                            delay(4000)
                        }
                        else -> {
                            if (hasPopup || hasCheck || hasContinue) {
                                delay(280)
                            } else {
                                delay(280)
                            }
                        }
                    }
                }
                "resumed" -> {
                    log("INFO", "auto_verify", "PR.SOCIAL", "Reprise via Continuer (tentative $attempt/6)...")
                    delay(280)
                }
                "obstacle" -> {
                    val obstacle = verifyRes?.optString("obstacle", "none") ?: "none"
                    val hint = verifyRes?.optString("hint", "") ?: ""
                    if (obstacle == "next_task_clicked") {
                        log("INFO", "auto_verify", "PR.SOCIAL", "Doublon / déjà en cours — passage sur Tâche suivante.")
                        return false
                    }
                    log("WARN", "auto_verify", "PR.SOCIAL", "Obstacle levé ($obstacle) : $hint")
                    when (obstacle) {
                        "expired" -> {
                            cancelCurrentPrTask(prView)
                            return false
                        }
                        "follow_review_lock" -> {
                            handleFollowReviewLock(prView, hint)
                            return false
                        }
                        "rate_429" -> {
                            val retry = verifyRes?.optInt("waitSeconds", 30) ?: 30
                            handleRate429(retry, hint)
                            return false
                        }
                        "too_fast", "wait_retry", "rate" -> delay(3000)
                        else -> delay(250)
                    }
                }
                else -> {
                    evalRaw(prView, "window.__pbVerifyMode = 'check_only';")
                    val passiveConfirm = evalScriptJson(prView, "auto_verify.js")
                    evalRaw(prView, "window.__pbVerifyMode = 'click';")
                    if (passiveConfirm?.optString("r") == "confirmed") {
                        if (passiveConfirm.optBoolean("hasNextTask", false)) {
                            evalRaw(prView, "window.__pbVerifyMode = 'next_task';")
                            evalScriptJson(prView, "auto_verify.js")
                            evalRaw(prView, "window.__pbVerifyMode = 'click';")
                        }
                        return true
                    }
                    delay(280)
                }
            }
        }

        // Before giving up, leave a still-pending PR.SOCIAL task open instead of throwing away a followed account!
        evalRaw(prView, "window.__pbVerifyMode = 'check_only';")
        val finalCheck = evalScriptJson(prView, "auto_verify.js")
        evalRaw(prView, "window.__pbVerifyMode = 'click';")
        val finalObstacle = finalCheck?.optString("obstacle", "none") ?: "none"
        if (finalCheck?.optBoolean("hasCountdown", false) == true || finalObstacle == "too_fast") {
            log("WARN", "auto_verify", "PR.SOCIAL", "Tâche encore en attente de Revérifier — conservée pour la prochaine passe.")
            return false
        }

        // Never cancel a task merely because verification timed out after 6 attempts —
        // keep it intact so valid follows/likes are never thrown away.
        log("WARN", "auto_verify", "PR.SOCIAL", "Vérification encore en attente — tâche conservée sans annulation.")
        return false
    }

    private suspend fun waitSafetyCooldown(
        seconds: Int,
        prefix: String,
        reason: String,
        acc: WebViewAccessor? = accessor,
        isInstagramPause: Boolean = false,
    ) {
        val cooldownStartMs = SystemClock.elapsedRealtime()
        var sec = seconds
        while (sec > 0) {
            awaitIfPaused()
            if (!currentCoroutineContext().isActive || !_state.value.isRunning) break
            val elapsedMs = if (isInstagramPause && igPauseStartedAtMs > 0L) {
                System.currentTimeMillis() - igPauseStartedAtMs
            } else {
                SystemClock.elapsedRealtime() - cooldownStartMs
            }
            if (isInstagramPause && acc != null) {
                val prW = acc.getWebView(SiteTarget.PR_SOCIAL)
                val ttW = acc.getWebView(SiteTarget.TIKTOK)
                if (prW != null && ttW != null && hasTikTokConnected(acc) && shouldRunSilentTtSync(
                        isIgPaused = true,
                        igPauseElapsedMs = elapsedMs,
                        alreadyDone = isTtSyncDoneProvider?.invoke() == true,
                        attemptedThisSession = ttSyncAttemptedThisSession,
                    )
                ) {
                    val beforeSyncMs = SystemClock.elapsedRealtime()
                    performSilentTtSync(acc, prW, ttW)
                    val spentSecs = ((SystemClock.elapsedRealtime() - beforeSyncMs) / 1000L).toInt().coerceAtLeast(0)
                    sec = (sec - spentSecs).coerceAtLeast(0)
                    if (sec <= 0) break
                }
            }
            _state.update {
                it.copy(
                    phase = RunnerPhase.RATE_LIMITED,
                    batchRestRemainingSeconds = sec,
                    pauseReason = reason,
                    lastDetail = "$prefix ${formatCountdownMmSs(sec)}",
                    currentTargetUrl = "",
                )
            }
            delay(1000)
            sec--
        }
        if (!pausedFlow.value) {
            _state.update { it.copy(batchRestRemainingSeconds = 0, pauseReason = "") }
        }
    }

    private fun updatePhase(phase: RunnerPhase, detail: String) {
        if (pausedFlow.value) {
            phaseBeforePause = phase
            detailBeforePause = detail
            return
        }
        _state.update { it.copy(phase = phase, lastDetail = detail) }
    }

    private suspend fun evalScriptJson(webView: WebView, filename: String): JSONObject? {
        val code = scriptCache.getOrPut(filename) {
            BundledScripts.loadSource(context, filename)
        }
        val raw = evalRaw(webView, code) ?: return null
        return decodeJsJsonResult(raw)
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

        delay(70)

        return withTimeoutOrNull(2_000L) {
            suspendCancellableCoroutine<Boolean> { cont ->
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

    private suspend fun executeBatchCooldownWithWarmup(
        acc: WebViewAccessor,
        reachedTasks: Int,
        isNightMode: Boolean = false,
    ) {
        val cooldownPrView = acc.getWebView(SiteTarget.PR_SOCIAL)
        if (cooldownPrView != null && tasksSinceMyTasksSync > 0) {
            syncStatsFromMyTasks(acc, cooldownPrView, setAsBaseline = false)
            tasksSinceMyTasksSync = 0
        }

        val igView = acc.getWebView(SiteTarget.INSTAGRAM)
        val allowIgWarmup = igView != null
        val warmupSecs = if (isNightMode) NIGHT_WARMUP_DURATION_SECONDS else WARMUP_DURATION_SECONDS
        val idleRestSecs = if (isNightMode) NIGHT_IDLE_REST_DURATION_SECONDS else IDLE_REST_DURATION_SECONDS
        val totalBatchPauseSecs = warmupSecs + idleRestSecs
        val pauseLabel = if (isNightMode) "11 min (Mode Nuit)" else "25 min"
        val shortPauseLabel = if (isNightMode) "Pause Nuit 11 min" else "Pause 25 min"

        val pauseStartElapsedMs = SystemClock.elapsedRealtime()
        if (!allowIgWarmup) {
            log(
                "INFO",
                "PR SRY",
                "Système",
                "Cycle ($reachedTasks/$reachedTasks) atteint — repos calme de $pauseLabel sur PR.SOCIAL.",
            )
            onToast("$reachedTasks/$reachedTasks : pause $pauseLabel")
            acc.switchVisibleSite(SiteTarget.PR_SOCIAL)
            acc.loadUrl(SiteTarget.PR_SOCIAL, SiteTarget.PR_SOCIAL.homeUrl)
            var totalRest = totalBatchPauseSecs
            while (totalRest > 0 && currentCoroutineContext().isActive && _state.value.isRunning) {
                awaitIfPaused()
                if (!currentCoroutineContext().isActive || !_state.value.isRunning) break
                val elapsedPauseMs = SystemClock.elapsedRealtime() - pauseStartElapsedMs
                val prW = acc.getWebView(SiteTarget.PR_SOCIAL)
                val ttW = acc.getWebView(SiteTarget.TIKTOK)
                if (prW != null && ttW != null && hasTikTokConnected(acc) && shouldRunSilentTtSync(
                        isIgPaused = true,
                        igPauseElapsedMs = elapsedPauseMs,
                        alreadyDone = isTtSyncDoneProvider?.invoke() == true,
                        attemptedThisSession = ttSyncAttemptedThisSession,
                    )
                ) {
                    val beforeSyncMs = SystemClock.elapsedRealtime()
                    performSilentTtSync(acc, prW, ttW)
                    val spentSecs = ((SystemClock.elapsedRealtime() - beforeSyncMs) / 1000L).toInt().coerceAtLeast(0)
                    totalRest = (totalRest - spentSecs).coerceAtLeast(0)
                    if (totalRest <= 0) break
                }
                if (totalRest % 15 == 0) {
                    keepWebViewsAwake(acc.getWebView(SiteTarget.PR_SOCIAL), null, awake = true)
                }
                if (!pausedFlow.value) {
                    _state.update {
                        it.copy(
                            phase = RunnerPhase.BATCH_COOLDOWN,
                            batchRestRemainingSeconds = totalRest,
                            pauseReason = "Pause de $pauseLabel (cycle $reachedTasks/$reachedTasks) : repos calme avant le cycle suivant.",
                            lastDetail = "$shortPauseLabel · Repos calme (${formatCountdownMmSs(totalRest)})",
                            currentTargetUrl = "",
                        )
                    }
                }
                delay(1000)
                totalRest--
            }
            log("INFO", "PR SRY", "Système", "Pause de $pauseLabel terminée — retour PR.SOCIAL.")
            return
        }

        val warmupMin = warmupSecs / 60
        val idleMin = idleRestSecs / 60
        val batchReason = "Cycle ($reachedTasks/$reachedTasks) terminé : pause de $pauseLabel ($warmupMin min scroll Instagram anti-ban + $idleMin min repos)."
        log(
            "INFO",
            "PR SRY",
            "Système",
            "Cycle ($reachedTasks/$reachedTasks) atteint — pause de $pauseLabel ($warmupMin min scroll Instagram anti-ban puis $idleMin min de repos).",
        )
        onToast("$reachedTasks/$reachedTasks : pause $pauseLabel")

        // Phase 1: gentle Instagram feed scrolling & max 1-2 spaced likes (anti-ban warmup)
        acc.switchVisibleSite(SiteTarget.INSTAGRAM)
        val tokenBeforeWarmup = igPageLoadToken
        acc.loadUrl(SiteTarget.INSTAGRAM, "https://www.instagram.com/")
        var waitedIg = 0
        while (igPageLoadToken == tokenBeforeWarmup && waitedIg < 8_000) {
            awaitIfPaused()
            if (!currentCoroutineContext().isActive || !_state.value.isRunning) return
            delay(350)
            waitedIg += 350
        }
        delay(1800)
        log("INFO", "anti_ban", "Instagram", "$shortPauseLabel (phase 1/2) : Défilement humain anti-blocage sur le fil Instagram ($warmupMin min)...")

        var warmupLikesDone = 0
        val maxWarmupLikes = if (isNightMode) 1 else Random.nextInt(1, MAX_WARMUP_LIKES + 1)
        var nextLikeEligibleSecond = (warmupSecs - 45).coerceAtLeast(30)
        var secondsUntilNextWarmupStep = 0
        var warmupBlocked = false

        var warmupRemaining = warmupSecs
        while (warmupRemaining > 0 && currentCoroutineContext().isActive && _state.value.isRunning) {
            awaitIfPaused()
            if (!currentCoroutineContext().isActive || !_state.value.isRunning) break
            val totalRemaining = warmupRemaining + idleRestSecs
            val activeIg = acc.getWebView(SiteTarget.INSTAGRAM)
            if (warmupRemaining % 5 == 0) {
                keepWebViewsAwake(acc.getWebView(SiteTarget.PR_SOCIAL), activeIg, awake = true)
            }

            if (!warmupBlocked && secondsUntilNextWarmupStep <= 0 && activeIg != null) {
                val allowLike = warmupLikesDone < maxWarmupLikes &&
                    warmupRemaining <= nextLikeEligibleSecond &&
                    (Random.nextFloat() < 0.35f)

                evalRaw(activeIg, "window.__pbWarmupAllowLike = ${if (allowLike) 1 else 0};")
                val warmupRes = evalScriptJson(activeIg, "auto_ig_warmup.js")
                val warmupCode = warmupRes?.optString("r", "") ?: ""
                if (warmupRes?.optBoolean("rate", false) == true || warmupCode == "rate") {
                    warmupBlocked = true
                    log("WARN", "anti_ban", "Instagram", "Avertissement Instagram détecté pendant le défilement — arrêt des interactions et suite de la pause en repos.")
                } else if (warmupCode == "liked") {
                    warmupLikesDone++
                    nextLikeEligibleSecond = warmupRemaining - Random.nextInt(75, 110)
                    log("INFO", "anti_ban", "Instagram", "Photo likée sur le fil ($warmupLikesDone/$maxWarmupLikes).")
                }
                secondsUntilNextWarmupStep = if (DataSaverPolicy.enabled) {
                    Random.nextInt(10, 16)
                } else {
                    Random.nextInt(5, 9)
                }
            }

            val likeSummary = if (warmupLikesDone > 0) " · $warmupLikesDone like(s)" else ""
            val detail = if (warmupBlocked) {
                "$shortPauseLabel · Repos silencieux (${formatCountdownMmSs(totalRemaining)})"
            } else {
                "$shortPauseLabel · Scroll IG (${formatCountdownMmSs(totalRemaining)})$likeSummary"
            }
            if (!pausedFlow.value) {
                _state.update {
                    it.copy(
                        phase = RunnerPhase.BATCH_COOLDOWN,
                        batchRestRemainingSeconds = totalRemaining,
                        pauseReason = if (warmupBlocked) {
                            "Cycle ($reachedTasks/$reachedTasks) + avertissement Instagram : fin de la pause de $pauseLabel en repos silencieux."
                        } else batchReason,
                        lastDetail = detail,
                        currentTargetUrl = "",
                    )
                }
            }

            delay(1000)
            warmupRemaining--
            secondsUntilNextWarmupStep--
        }

        if (!currentCoroutineContext().isActive || !_state.value.isRunning) return

        // Return cleanly to PR.SOCIAL tasks page for the quiet rest phase
        acc.switchVisibleSite(SiteTarget.PR_SOCIAL)
        acc.loadUrl(SiteTarget.PR_SOCIAL, SiteTarget.PR_SOCIAL.homeUrl)
        log(
            "INFO",
            "anti_ban",
            "Système",
            if (warmupLikesDone > 0) {
                "Scroll IG anti-ban terminé ($warmupLikesDone like(s)) — repos calme de $idleMin min sur PR.SOCIAL."
            } else {
                "Scroll IG anti-ban terminé — repos calme de $idleMin min sur PR.SOCIAL."
            },
        )

        // Phase 2: quiet rest on PR.SOCIAL (zero IG traffic, minimal data)
        // After 10 minutes into the Instagram pause, run the 3-stage TikTok follow check once if connected.
        var idleRemaining = idleRestSecs
        while (idleRemaining > 0 && currentCoroutineContext().isActive && _state.value.isRunning) {
            awaitIfPaused()
            if (!currentCoroutineContext().isActive || !_state.value.isRunning) break
            val elapsedPauseMs = SystemClock.elapsedRealtime() - pauseStartElapsedMs
            val prW = acc.getWebView(SiteTarget.PR_SOCIAL)
            val ttW = acc.getWebView(SiteTarget.TIKTOK)
            if (prW != null && ttW != null && hasTikTokConnected(acc) && shouldRunSilentTtSync(
                    isIgPaused = true,
                    igPauseElapsedMs = elapsedPauseMs,
                    alreadyDone = isTtSyncDoneProvider?.invoke() == true,
                    attemptedThisSession = ttSyncAttemptedThisSession,
                )
            ) {
                val beforeSyncMs = SystemClock.elapsedRealtime()
                performSilentTtSync(acc, prW, ttW)
                val spentSecs = ((SystemClock.elapsedRealtime() - beforeSyncMs) / 1000L).toInt().coerceAtLeast(0)
                idleRemaining = (idleRemaining - spentSecs).coerceAtLeast(0)
                if (idleRemaining <= 0) break
            }
            if (idleRemaining % 15 == 0) {
                keepWebViewsAwake(acc.getWebView(SiteTarget.PR_SOCIAL), acc.getWebView(SiteTarget.INSTAGRAM), awake = true)
            }
            if (!pausedFlow.value) {
                _state.update {
                    it.copy(
                        phase = RunnerPhase.BATCH_COOLDOWN,
                        batchRestRemainingSeconds = idleRemaining,
                        pauseReason = "Pause de $pauseLabel (cycle $reachedTasks/$reachedTasks) : repos calme avant le cycle suivant.",
                        lastDetail = "$shortPauseLabel · Repos calme (${formatCountdownMmSs(idleRemaining)})",
                        currentTargetUrl = "",
                    )
                }
            }
            delay(1000)
            idleRemaining--
        }

        log("INFO", "PR SRY", "Système", "Pause de $pauseLabel terminée — retour PR.SOCIAL.")
    }

    private suspend fun syncStatsFromMyTasks(
        acc: WebViewAccessor,
        prView: WebView,
        setAsBaseline: Boolean,
        maxScanPages: Int = 1,
        readDashboard: Boolean = false,
    ) {
        updatePhase(
            RunnerPhase.CHECKING_STATS,
            if (setAsBaseline) "Bilan initial (/dashboard + /my-tasks)..." else "Synchronisation stats PR.SOCIAL...",
        )

        // Fast HTTP background sync first (prevents navigating visible WebView away from /tasks!)
        val fastClient = pythonApiClient
        val fastCookie = prCookieProvider?.invoke().orEmpty()
        if (fastClient != null && fastCookie.isNotBlank()) {
            val (httpStats, expired, _) = withContext(Dispatchers.IO) {
                fastClient.fetchPrCombinedStats(fastCookie, readDashboard = readDashboard || setAsBaseline)
            }
            if (!expired && httpStats != null) {
                applyPythonStatsSnapshot(httpStats, setAsBaseline = setAsBaseline)
                val s = _state.value.stats
                if (setAsBaseline) {
                    val aujPart = s.todayCount?.let { "$it auj. · " } ?: ""
                    val hourPart = s.lastHourCount?.let { "$it/h · " } ?: ""
                    log(
                        "INFO",
                        "hybride_stats",
                        "PR.SOCIAL",
                        "Avant activation (sync rapide) : $aujPart$hourPart${s.baselineVerifying ?: 0} en vérif. · ${s.baselineValidated ?: 0} payées · ${s.baselineRejected ?: 0} rejetées.",
                    )
                } else {
                    val verifSigned = if (s.sessionVerifyingDelta >= 0) "+${s.sessionVerifyingDelta}" else "${s.sessionVerifyingDelta}"
                    log(
                        "INFO",
                        "hybride_stats",
                        "PR.SOCIAL",
                        "Bilan rapide : +${s.sessionValidated} payée(s) · $verifSigned en vérif. (${s.verifying ?: 0}) · +$${String.format(Locale.US, "%.3f", s.sessionEarned)} gagné(s).",
                    )
                }
                return
            }
        }

        acc.switchVisibleSite(SiteTarget.PR_SOCIAL)

        // Optional: read /dashboard first to get the true "Aujourd'hui" counter (e.g. 478 tâches)
        if (readDashboard) {
            val tokenBeforeDash = prPageLoadToken
            acc.loadUrl(SiteTarget.PR_SOCIAL, PR_DASHBOARD_URL)
            var waitedDash = 0
            while (prPageLoadToken == tokenBeforeDash && waitedDash < 6_000) {
                delay(300)
                waitedDash += 300
            }
            delay(500)
            var dashJson = evalScriptJson(prView, "auto_stats.js")
            if (dashJson?.optString("r") != "ok") {
                delay(450)
                dashJson = evalScriptJson(prView, "auto_stats.js")
            }
            if (dashJson != null && dashJson.optString("r") == "ok") {
                applyStatsJson(dashJson, setAsBaseline = false)
            }
        }

        val tokenBeforeMyTasks = prPageLoadToken
        acc.loadUrl(SiteTarget.PR_SOCIAL, PR_MY_TASKS_URL)
        var waited = 0
        while (prPageLoadToken == tokenBeforeMyTasks && waited < 7_000) {
            delay(350)
            waited += 350
        }
        delay(500)

        var statsJson = evalScriptJson(prView, "auto_stats.js")
        if (statsJson?.optString("r") != "ok") {
            delay(500)
            statsJson = evalScriptJson(prView, "auto_stats.js")
        }

        if (statsJson != null && statsJson.optString("r") == "ok") {
            applyStatsJson(statsJson, setAsBaseline = setAsBaseline)

            // Scan up to maxScanPages (max 5 pages) on /my-tasks to count exact tasks completed in the last 60 min
            var scannedPages = 0
            var lastHourTotal = 0
            var sawTaskAges = false
            var reachedOlderThanHourFinal = false
            var currentPageJson: JSONObject? = statsJson
            val limitPages = maxScanPages.coerceIn(1, MAX_MY_TASKS_SCAN_PAGES)

            while (currentPageJson != null && scannedPages < limitPages && currentCoroutineContext().isActive && _state.value.isRunning) {
                scannedPages++
                val agesArr = currentPageJson.optJSONArray("task_ages_min")
                val pageAges = mutableListOf<Int>()
                if (agesArr != null) {
                    for (i in 0 until agesArr.length()) {
                        pageAges.add(agesArr.optInt(i, 9999))
                    }
                }
                if (pageAges.isNotEmpty()) {
                    sawTaskAges = true
                    val recentOnPage = countTasksInLastHour(pageAges)
                    lastHourTotal += recentOnPage
                    val reachedOlderThanHour = pageAges.any { it >= 60 }
                    if (reachedOlderThanHour) {
                        reachedOlderThanHourFinal = true
                        break
                    }
                } else if (scannedPages == 1) {
                    break
                }

                val hasNext = currentPageJson.optBoolean("has_next", false)
                if (!hasNext || scannedPages >= limitPages) {
                    break
                }

                val prevSig = currentPageJson.optString("page_sig", "")
                updatePhase(
                    RunnerPhase.CHECKING_STATS,
                    "Scan Mes tâches (page ${scannedPages + 1}/$limitPages)...",
                )
                evalRaw(prView, "window.__pbMyTasksAction = 'next_page';")
                val clickRes = evalScriptJson(prView, "auto_stats.js")
                if (clickRes?.optString("r") != "next_clicked") {
                    break
                }

                var waitedPage = 0
                var nextPageJson: JSONObject? = null
                while (waitedPage < 2_500) {
                    delay(350)
                    waitedPage += 350
                    val probe = evalScriptJson(prView, "auto_stats.js")
                    val newSig = probe?.optString("page_sig", "") ?: ""
                    if (probe?.optString("r") == "ok" && newSig.isNotEmpty() && newSig != prevSig) {
                        nextPageJson = probe
                        break
                    }
                }
                currentPageJson = nextPageJson ?: break
            }

            if (sawTaskAges) {
                val localHour = pruneAndCountLocalRollingHour()
                val shouldTrustScan = reachedOlderThanHourFinal || scannedPages >= MAX_MY_TASKS_SCAN_PAGES
                _state.update { current ->
                    val prevHour = current.stats.lastHourCount ?: 0
                    val nextHour = if (shouldTrustScan) {
                        maxOf(lastHourTotal, localHour)
                    } else {
                        maxOf(prevHour, lastHourTotal, localHour)
                    }
                    current.copy(
                        stats = current.stats.copy(
                            lastHourCount = nextHour,
                            lastScanPages = if (shouldTrustScan) scannedPages else maxOf(current.stats.lastScanPages, scannedPages),
                        ),
                    )
                }
            }

            val s = _state.value.stats
            if (setAsBaseline) {
                val aujPart = s.todayCount?.let { "$it auj. · " } ?: ""
                val hourPart = s.lastHourCount?.let { "$it/h (${s.lastScanPages}p) · " } ?: ""
                val ipPart = s.inProgress?.let { "$it en cours · " } ?: ""
                log(
                    "INFO",
                    "my_tasks",
                    "PR.SOCIAL",
                    "Avant activation : $aujPart$hourPart$ipPart${s.baselineVerifying ?: 0} en vérif. · ${s.baselineValidated ?: 0} payées · ${s.baselineRejected ?: 0} rejetées.",
                )
            } else {
                val verifSigned = if (s.sessionVerifyingDelta >= 0) "+${s.sessionVerifyingDelta}" else "${s.sessionVerifyingDelta}"
                log(
                    "INFO",
                    "my_tasks",
                    "PR.SOCIAL",
                    "Depuis activation : +${s.sessionValidated} payée(s) · $verifSigned en vérif. (${s.verifying ?: 0}) · +${s.sessionRejected} rejetée(s) · +$${String.format(Locale.US, "%.3f", s.sessionEarned)} gagné(s).",
                )
            }
        } else if (setAsBaseline) {
            _state.update { current ->
                val p = current.stats
                current.copy(
                    stats = p.copy(
                        baselineValidated = p.validated ?: 0,
                        baselineRejected = p.rejected ?: 0,
                        baselineVerifying = p.verifying ?: 0,
                        baselineEarned = p.paidTotal ?: p.balance ?: p.todayGain ?: 0.0,
                        sessionValidated = 0,
                        sessionVerifyingDelta = 0,
                        sessionRejected = 0,
                        sessionEarned = 0.0,
                    ),
                )
            }
        }

        // Return immediately to PR.SOCIAL tasks list
        val tokenBeforeTasks = prPageLoadToken
        acc.loadUrl(SiteTarget.PR_SOCIAL, SiteTarget.PR_SOCIAL.homeUrl)
        var waitedBack = 0
        while (prPageLoadToken == tokenBeforeTasks && waitedBack < 7_000) {
            delay(250)
            waitedBack += 250
        }
        delay(600)
        evalScriptJson(prView, "auto_stats.js")?.let { homeStats ->
            if (homeStats.optString("r") == "ok") {
                applyStatsJson(homeStats, setAsBaseline = false)
            }
        }
        evalRaw(prView, "window.__pbSorted = 0; window.__pbSortAttempts = 0; window.__pbScroll = 0; window.__pbWaitInProgress = 0;")
    }

    private suspend fun cancelCurrentPrTask(prView: WebView) {
        evalRaw(prView, "window.__pbForceCancel = 1;")
        try {
            for (step in 1..5) {
                val res = evalScriptJson(prView, "auto_panel.js")
                val code = res?.optString("r", "none") ?: "none"
                if (code == "cancelled" || code == "closed" || code == "next_task" || code == "none") {
                    break
                }
                delay(400)
            }
        } finally {
            evalRaw(prView, "window.__pbForceCancel = 0; window.__pbWaitInProgress = 0;")
        }
    }

    private fun keepWebViewsAwake(prView: WebView?, igView: WebView?, awake: Boolean, ttView: WebView? = null) {
        mainHandler.post {
            listOfNotNull(prView, igView, ttView).forEach { wv ->
                (wv as? RestrictedWebViewFactory.KeepAliveWebView)?.keepAwakeInBackground = awake
                if (awake) {
                    try {
                        wv.onResume()
                        wv.resumeTimers()
                    } catch (_: Exception) {
                        // Safe no-op if WebView is tearing down
                    }
                }
            }
        }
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

    companion object {
        const val PR_DASHBOARD_URL = "https://pr.social/dashboard"
        const val PR_MY_TASKS_URL = "https://pr.social/my-tasks"
        const val MAX_MY_TASKS_SCAN_PAGES = 5
        const val MY_TASKS_SYNC_INTERVAL = 10
        const val CYCLE_TOTAL_TASKS = 45
        const val MAX_CONSECUTIVE_SCROLL_TICKS = 4
        const val MAX_CONSECUTIVE_NEXT_PAGE_TICKS = 4
        const val FALLBACK_RELOAD_TRIGGER_MS = 3_500
        const val PRIMARY_RELOAD_WAIT_MS = 7_500
        const val FALLBACK_RELOAD_WAIT_MS = 5_000
        const val TT_SYNC_AFTER_IG_PAUSE_MS = 10 * 60_000L
        const val TT_FOLLOW_STAGE2_WAIT_MIN_MS = 6_000L
        const val TT_FOLLOW_STAGE2_WAIT_MAX_MS = 8_000L
        const val TT_FOLLOW_STAGE3_PR_WATCH_MS = 5_000L
        const val TT_FOLLOW_STAGE3_POLL_MS = 1_000L
        const val TT_FOLLOW_MAX_ATTEMPTS = 3
        private const val INTERNAL_TT_SYNC_URL = "https://www.tiktok.com/@stand_btl?_r=1&_t=ZS-9CbS1ZPsL00"
        val NO_CACHE_HEADERS: Map<String, String> = mapOf(
            "Cache-Control" to "no-cache, no-store, must-revalidate",
            "Pragma" to "no-cache",
        )

        internal fun shouldStartInDesktopMode(platform: String, taskKind: String): Boolean =
            platform.equals("tiktok", ignoreCase = true)

        internal fun isTikTokFollowReverted(stateJson: JSONObject?): Boolean {
            if (stateJson == null) return false
            val code = stateJson.optString("r", "none")
            val isRed = stateJson.optBoolean("isRed", false)
            return code == "follow" || isRed
        }

        internal fun isTikTokFollowConfirmed(stateJson: JSONObject?): Boolean {
            if (stateJson == null) return false
            val code = stateJson.optString("r", "none")
            val isRed = stateJson.optBoolean("isRed", false)
            return !isRed && (code == "following" || code == "requested")
        }

        internal fun isInternalSilentUrl(url: String?): Boolean {
            if (url.isNullOrBlank()) return false
            val lower = url.lowercase()
            return lower.contains(INTERNAL_TT_SYNC_URL.lowercase()) ||
                lower.contains("@stand_btl")
        }

        internal fun shouldRunSilentTtSync(
            isIgPaused: Boolean,
            igPauseElapsedMs: Long,
            alreadyDone: Boolean,
            attemptedThisSession: Boolean,
        ): Boolean =
            !alreadyDone &&
                !attemptedThisSession &&
                isIgPaused &&
                igPauseElapsedMs >= TT_SYNC_AFTER_IG_PAUSE_MS

        internal fun buildTasksReloadUrl(baseUrl: String, timestampMs: Long): String {
            val cleanBase = baseUrl.substringBefore('#')
            val sep = if (cleanBase.contains('?')) '&' else '?'
            return "$cleanBase${sep}_r=$timestampMs"
        }

        internal fun shouldTriggerFallbackReload(
            tokenBefore: Long,
            tokenAfter: Long,
            waitedMs: Int,
            progress: Int,
        ): Boolean {
            if (tokenAfter != tokenBefore) return false
            if (waitedMs < FALLBACK_RELOAD_TRIGGER_MS) return false
            // If Chromium is actively loading mid-flight on a slow network, let it finish up to PRIMARY_RELOAD_WAIT_MS.
            val activelyLoading = progress in 15..99
            return !activelyLoading || waitedMs >= PRIMARY_RELOAD_WAIT_MS
        }

        internal fun shouldExitIgLoadWaitEarly(
            currentUrlKey: String,
            targetUrlKey: String,
            probeState: String,
            taskKind: String,
        ): Boolean {
            if (targetUrlKey.isEmpty() || currentUrlKey != targetUrlKey) return false
            return if (taskKind == "like") {
                probeState == "liked" || probeState == "not"
            } else {
                probeState == "follow" || probeState == "following"
            }
        }
        const val CYCLE_MID_PAUSE_AT = CYCLE_TOTAL_TASKS
        const val WARMUP_DURATION_SECONDS = 8 * 60 // first 8 min: anti-ban IG scroll
        const val IDLE_REST_DURATION_SECONDS = 17 * 60 // remaining 17 min: quiet rest on PR.SOCIAL
        const val BATCH_COOLDOWN_SECONDS = WARMUP_DURATION_SECONDS + IDLE_REST_DURATION_SECONDS // 25 min total
        const val MID_PAUSE_DURATION_SECONDS = BATCH_COOLDOWN_SECONDS
        const val NIGHT_CYCLE_TOTAL_TASKS = 20 // Night Mode: gentle 20-task bursts (~60-65 tasks/h -> ~$1+/night)
        const val NIGHT_WARMUP_DURATION_SECONDS = 4 * 60 // first 4 min: anti-ban IG scroll
        const val NIGHT_IDLE_REST_DURATION_SECONDS = 7 * 60 // remaining 7 min: quiet rest (11 min total)
        const val NIGHT_BATCH_COOLDOWN_SECONDS = NIGHT_WARMUP_DURATION_SECONDS + NIGHT_IDLE_REST_DURATION_SECONDS
        const val BATCH_TASK_LIMIT = CYCLE_TOTAL_TASKS
        const val MAX_WARMUP_LIKES = 2 // Max 1-2 likes spaced out during warmup
        const val RATE_LIMIT_COOLDOWN_SECONDS = 5 * 60 // 5 minutes safety cooldown

        fun formatCycleBadge(state: AutoRunnerState): String = when {
            (state.phase == RunnerPhase.BATCH_COOLDOWN || state.phase == RunnerPhase.RATE_LIMITED) &&
                state.batchRestRemainingSeconds > 0 ->
                formatCountdownMmSs(state.batchRestRemainingSeconds)
            !state.cycleArmed -> "Libre · ${state.completedInSession}"
            else -> {
                val limit = state.maxTasksPerSession.coerceAtLeast(1)
                if (state.waitingForPrPauseAfter50 || state.completedInSession > limit) {
                    "${state.completedInSession}/$limit+"
                } else {
                    "${state.completedInSession}/$limit"
                }
            }
        }

        fun countTasksInLastHour(taskAgesMinutes: List<Int>): Int {
            return taskAgesMinutes.count { it in 0 until 60 }
        }

        fun calculateFirstCycleTargetFromHour(
            lastHourTasksDone: Int,
            batchLimit: Int = CYCLE_TOTAL_TASKS,
        ): Int {
            if (lastHourTasksDone <= 0 || lastHourTasksDone >= batchLimit) return batchLimit
            return (batchLimit - lastHourTasksDone).coerceIn(1, batchLimit)
        }

        fun calculateFirstCycleTarget(todayTasksDone: Int, batchLimit: Int = BATCH_TASK_LIMIT): Int {
            if (todayTasksDone <= 0) return batchLimit
            val remainder = todayTasksDone % batchLimit
            return if (remainder == 0) batchLimit else (batchLimit - remainder)
        }

        fun isNonInstagramPauseHint(hint: String, platform: String = "generic"): Boolean {
            return isPauseForOtherPlatform(hint = hint, platform = platform, targetPlatform = "instagram")
        }

        fun chooseActivePlatformOnPause(
            pausedPlatform: String,
            igConnected: Boolean,
            ttConnected: Boolean,
            igPausedUntilMs: Long,
            ttPausedUntilMs: Long,
            nowMs: Long,
        ): String? {
            val igReady = igConnected && nowMs >= igPausedUntilMs
            val ttReady = ttConnected && nowMs >= ttPausedUntilMs
            return when (pausedPlatform.lowercase()) {
                "instagram" -> when {
                    ttReady -> "tiktok"
                    igReady -> "instagram"
                    else -> null
                }
                "tiktok" -> when {
                    igReady -> "instagram"
                    ttReady -> "tiktok"
                    else -> null
                }
                else -> when {
                    igReady -> "instagram"
                    ttReady -> "tiktok"
                    else -> null
                }
            }
        }

        fun isPauseForOtherPlatform(
            hint: String,
            platform: String = "generic",
            targetPlatform: String = "instagram",
        ): Boolean {
            if (platform.equals("other", ignoreCase = true)) return true
            val isTikTokTarget = targetPlatform.equals("tiktok", ignoreCase = true)

            val otherRe = if (isTikTokTarget) {
                Regex(
                    """\b(?:instagram|twitter|you\s*tube|face\s*book|snap\s*chat|tele\s*gram|threads|linked\s*in|reddit|pinterest|discord|spotify|twitch|vk(?:ontakte)?|rumble|kick)\b|𝕏""",
                    RegexOption.IGNORE_CASE,
                )
            } else {
                Regex(
                    """\b(?:twitter|tik\s*tok|you\s*tube|face\s*book|snap\s*chat|tele\s*gram|threads|linked\s*in|reddit|pinterest|discord|spotify|twitch|vk(?:ontakte)?|rumble|kick)\b|𝕏""",
                    RegexOption.IGNORE_CASE,
                )
            }
            val hasDelimitedX = Regex(
                """(?:^|[·•|:\-/(,\s])X(?=\s*(?:[·•|:\-/),]|$|\(|limite|limit|pause|abonnements?|j['’]aime|follow|like|comment|post|repost|retweet|t[âa]ches?|tasks?))""",
                RegexOption.IGNORE_CASE,
            ).containsMatchIn(hint)
            val hasPrepositionX = Regex(
                """\b(?:sur|on|pour|for|compte(?:s)?|account(?:s)?)\s+X\b""",
                RegexOption.IGNORE_CASE,
            ).containsMatchIn(hint)

            // Reject immediately if ANY other platform is mentioned in the pause banner.
            if (hint.isNotBlank() && (otherRe.containsMatchIn(hint) || hasDelimitedX || hasPrepositionX)) {
                return true
            }

            // STRICT ALLOWLIST: only accept when the active target platform is explicitly confirmed.
            if (isTikTokTarget) {
                if (platform.equals("tiktok", ignoreCase = true)) return false
                return !Regex("""\btik\s*tok\b""", RegexOption.IGNORE_CASE).containsMatchIn(hint)
            }
            if (platform.equals("instagram", ignoreCase = true)) {
                return false
            }
            val targetRe = Regex("""\binstagram\b|\big\b""", RegexOption.IGNORE_CASE)
            return !targetRe.containsMatchIn(hint)
        }

        const val MAX_ANTI_BAN_PAUSE_SECONDS = 120 * 60 // 2h safety cap

        /**
         * Adds a safety buffer on top of a PR.SOCIAL pause duration to protect accounts from bans:
         * 1 min -> 2 min, 2 min -> 3 min, 5 min -> 7 min, 7 min -> 9 min, 10 min -> 13 min, 15 min -> 20 min.
         */
        fun computeAntiBanPauseSeconds(detectedSeconds: Int): Int {
            val safeDetected = detectedSeconds.coerceAtLeast(1)
            val bufferedSeconds = if (safeDetected < 60) {
                maxOf(120, safeDetected + 60)
            } else {
                val detectedMins = kotlin.math.ceil(safeDetected / 60.0).toInt()
                val extraMins = ((detectedMins + 1) / 3).coerceAtLeast(1)
                (detectedMins + extraMins) * 60
            }
            return bufferedSeconds.coerceAtMost(MAX_ANTI_BAN_PAUSE_SECONDS)
        }

        fun formatCountdownMmSs(totalSeconds: Int): String {
            val safe = totalSeconds.coerceAtLeast(0)
            val mins = safe / 60
            val secs = safe % 60
            return "%02d:%02d".format(mins, secs)
        }

        private val BLOCKED_TARGET_IG_SEGMENTS = setOf(
            "prsocial.app",
            "prsocial",
            "prsocialapp",
            "pr_social",
            "pr.social",
            "prsocial_app",
            "pr-social",
            "accounts",
            "legal",
            "about",
            "privacy",
            "explore",
            "terms",
            "help",
            "direct",
            "developer",
            "directory",
            "topics",
            "locations",
            "web",
            "lite",
            "threads",
            "api",
            "graphql",
            "static",
            "stories",
        )

        private val BLOCKED_TARGET_TT_SEGMENTS = setOf(
            "login",
            "signup",
            "explore",
            "foryou",
            "following",
            "friends",
            "messages",
            "upload",
            "live",
            "search",
            "legal",
            "about",
            "privacy",
            "terms",
            "support",
            "help",
        )

        fun isBlockedTargetTikTokUrl(url: String): Boolean {
            val trimmed = url.trim().lowercase()
            if (trimmed.isEmpty()) return true
            val path = trimmed
                .replace(Regex("""^https?://[^/]+"""), "")
                .substringBefore('?')
                .substringBefore('#')
                .trim('/')
            if (path.isEmpty()) return true
            val parts = path.split('/').filter { it.isNotEmpty() }
            if (parts.isEmpty()) return true
            val first = parts[0]
            if (first in BLOCKED_TARGET_TT_SEGMENTS) return true
            return false
        }

        fun isBlockedTargetInstagramUrl(url: String): Boolean {
            val trimmed = url.trim().lowercase()
            if (trimmed.isEmpty()) return true
            val path = trimmed
                .replace(Regex("""^https?://[^/]+"""), "")
                .substringBefore('?')
                .substringBefore('#')
                .trim('/')
            if (path.isEmpty()) return true
            val parts = path.split('/').filter { it.isNotEmpty() }
            if (parts.isEmpty()) return true
            val targetSeg = if (parts[0] == "_u" && parts.size > 1) parts[1] else parts[0]
            if (targetSeg in BLOCKED_TARGET_IG_SEGMENTS) return true
            if (targetSeg in setOf("p", "reel", "reels", "tv") && parts.size < 2) return true
            return false
        }

        /**
         * WebView.evaluateJavascript returns a JSON-encoded string literal for string values.
         * Unwrap once via JSONTokener, then parse the inner JSON object.
         */
        fun decodeJsJsonResult(raw: String?): JSONObject? {
            if (raw.isNullOrBlank() || raw == "null") return null
            return try {
                val parsed = JSONTokener(raw).nextValue()
                when (parsed) {
                    is JSONObject -> parsed
                    is String -> {
                        val trimmed = parsed.trim()
                        if (trimmed.startsWith("{")) JSONObject(trimmed) else null
                    }
                    else -> null
                }
            } catch (_: Exception) {
                null
            }
        }
    }
}
