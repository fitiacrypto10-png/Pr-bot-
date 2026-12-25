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
import kotlinx.coroutines.withTimeoutOrNull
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

enum class NetworkPriority(val label: String) {
    TIKTOK_FIRST("TikTok d'abord"),
    TIKTOK_ONLY("TikTok seul"),
    INSTAGRAM_ONLY("Instagram seul"),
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
    LOADING_TIKTOK("Ouverture TikTok"),
    EXECUTING_TT_ACTION("Action TikTok"),
    CONFIRMING_TT_ACTION("Confirmation TikTok"),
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
    val networkPriority: NetworkPriority = NetworkPriority.TIKTOK_FIRST,
    val activeTargetNetwork: SiteTarget = SiteTarget.TIKTOK,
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
    val pauseAnalysis: PrPauseAnalysisSummary = PrPauseAnalysisSummary(),
)

interface WebViewAccessor {
    fun getWebView(site: SiteTarget): WebView?
    fun switchVisibleSite(site: SiteTarget)
    fun loadUrl(site: SiteTarget, url: String)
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

    fun reportSiteHttpAlert(site: SiteTarget, statusCode: Int, retryAfterHeader: String?) {
        if (site == SiteTarget.INSTAGRAM && statusCode == 429) {
            val wasActive = smartTracker.isIgShieldActive()
            smartTracker.recordIgHttpAlert(statusCode, retryAfterHeader)
            val rem = smartTracker.engageIgShield("http_429")
            _state.update {
                it.copy(
                    igShieldRemainingSeconds = rem,
                    igShieldReason = smartTracker.igShieldReason,
                )
            }
            if (!wasActive) {
                log("WARN", "anti_ban", "Instagram", "🛡️ Bouclier IG activé (HTTP 429) — pause Instagram ${rem / 60} min.")
            }
        }
    }

    fun onCookieAccountSwitched(site: SiteTarget) {
        if (site == SiteTarget.INSTAGRAM || site == SiteTarget.PR_SOCIAL) {
            smartTracker.clearAll()
            triedTaskKeys.clear()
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
        acc: WebViewAccessor,
        blockKind: String,
        activePriority: NetworkPriority,
        sourceTag: String,
    ): TaskExecutionOutcome {
        val secs = smartTracker.engageIgShield(blockKind)
        val reasonLabel = smartTracker.igShieldReason
        syncSmartTimersToState()
        val hasTtFallback = acc.getWebView(SiteTarget.TIKTOK) != null && activePriority == NetworkPriority.TIKTOK_FIRST
        if (hasTtFallback) {
            log(
                "WARN",
                sourceTag,
                "Instagram",
                "🛡️ Bouclier IG activé ($reasonLabel · ${secs / 60} min) — bascule automatique vers TikTok sans bloquer la session.",
            )
            return TaskExecutionOutcome.IG_SHIELD_FALLBACK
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

    fun setNetworkPriority(priority: NetworkPriority) {
        val prev = _state.value.networkPriority
        _state.update {
            it.copy(
                networkPriority = priority,
                activeTargetNetwork = when (priority) {
                    NetworkPriority.TIKTOK_FIRST, NetworkPriority.TIKTOK_ONLY -> SiteTarget.TIKTOK
                    NetworkPriority.INSTAGRAM_ONLY -> SiteTarget.INSTAGRAM
                },
            )
        }
        if (prev != priority && _state.value.isRunning) {
            log("INFO", "PR SRY", "Système", "Priorité réseau modifiée : ${priority.label}.")
        }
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
            SiteTarget.PR_SOCIAL -> {
                prPageLoadToken++
                scope.launch {
                    delay(1000)
                    refreshPrStats()
                }
            }
            SiteTarget.TIKTOK -> {
                lastLoadedTtUrl = url
                ttPageLoadToken++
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
                    acc.getWebView(SiteTarget.TIKTOK),
                    awake = false,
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
            accessor?.getWebView(SiteTarget.TIKTOK),
            awake = false,
        )
        _state.update {
            it.copy(
                isRunning = false,
                isPaused = false,
                phase = RunnerPhase.IDLE,
                batchRestRemainingSeconds = 0,
                pauseReason = "",
                lastDetail = reason,
                currentTargetUrl = "",
            )
        }
        log("INFO", "PR SRY", "Système", reason)
    }

    fun clearSessionCounters() {
        triedTaskKeys.clear()
        smartTracker.clearAll()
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
        CAPTCHA_FALLBACK,
        IG_SHIELD_FALLBACK,
    }

    private suspend fun runLoop(acc: WebViewAccessor) {
        val initialMode = _state.value.mode
        val initialPriority = _state.value.networkPriority
        val initialNightActive = _state.value.isNightModeActive
        val initialBatchLimit = if (initialNightActive) NIGHT_CYCLE_TOTAL_TASKS else CYCLE_TOTAL_TASKS
        var skipContinue = false
        tasksSinceMyTasksSync = 0
        var emptyReloadCount = 0
        var lastSelectedKey: String? = null
        val skippedRetryCountByUrl = mutableMapOf<String, Int>()
        var activeScanNetwork: SiteTarget = when (initialPriority) {
            NetworkPriority.TIKTOK_FIRST, NetworkPriority.TIKTOK_ONLY -> {
                if (acc.getWebView(SiteTarget.TIKTOK) != null || initialPriority == NetworkPriority.TIKTOK_ONLY) {
                    SiteTarget.TIKTOK
                } else {
                    SiteTarget.INSTAGRAM
                }
            }
            NetworkPriority.INSTAGRAM_ONLY -> SiteTarget.INSTAGRAM
        }
        var igFallbackStreak = 0
        var ttNightStreak = 0
        var consecutiveStuckSkips = 0
        var lastAppliedPriority = initialPriority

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
                "Mode Nuit démarré (${initialMode.label} · ${initialPriority.label}) : blocs de $NIGHT_CYCLE_TOTAL_TASKS tâches + pause de 11 min jusqu'à 06h00."
            } else {
                "Démarré (mode : ${initialMode.label} · ${initialPriority.label}) : cycles de $CYCLE_TOTAL_TASKS tâches suivis d'une pause de 25 min. Les pauses PR.SOCIAL restent respectées."
            },
        )

        // First peek Instagram username & snapshot baseline from /dashboard + /my-tasks (up to 5 pages max) for accurate stats
        if (acc.getWebView(SiteTarget.INSTAGRAM) != null) {
            refreshIgUsername()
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
                    ttNightStreak = 0
                    igFallbackStreak = 0
                    consecutiveStuckSkips = 0
                    continue
                }

                val prView = acc.getWebView(SiteTarget.PR_SOCIAL)
                val igView = acc.getWebView(SiteTarget.INSTAGRAM)
                val ttView = acc.getWebView(SiteTarget.TIKTOK)

                val configuredPriority = current.networkPriority
                if (configuredPriority != lastAppliedPriority) {
                    lastAppliedPriority = configuredPriority
                    igFallbackStreak = 0
                    ttNightStreak = 0
                    activeScanNetwork = when (configuredPriority) {
                        NetworkPriority.TIKTOK_FIRST, NetworkPriority.TIKTOK_ONLY -> SiteTarget.TIKTOK
                        NetworkPriority.INSTAGRAM_ONLY -> SiteTarget.INSTAGRAM
                    }
                    if (prView != null) {
                        evalRaw(prView, "window.__pbScroll = 0; window.__pbSorted = 0; window.__pbSortAttempts = 0; window.__pbIgTabTried = 0; window.__pbTtTabTried = 0;")
                    }
                } else if (configuredPriority == NetworkPriority.TIKTOK_FIRST) {
                    if (isNightActive && activeScanNetwork == SiteTarget.TIKTOK && igView != null && ttNightStreak >= 10) {
                        activeScanNetwork = SiteTarget.INSTAGRAM
                        ttNightStreak = 0
                        igFallbackStreak = 0
                        if (prView != null) {
                            evalRaw(prView, "window.__pbScroll = 0; window.__pbSorted = 0; window.__pbSortAttempts = 0; window.__pbIgTabTried = 0; window.__pbTtTabTried = 0;")
                        }
                        log("INFO", "PR SRY", "Système", "Mode Nuit · rotation douce vers Instagram après 10 tâches TikTok.")
                    } else {
                        val igTurnThreshold = if (isNightActive) 10 else 5
                        if (activeScanNetwork == SiteTarget.INSTAGRAM && ttView != null && igFallbackStreak >= igTurnThreshold) {
                            activeScanNetwork = SiteTarget.TIKTOK
                            igFallbackStreak = 0
                            ttNightStreak = 0
                            if (prView != null) {
                                evalRaw(prView, "window.__pbScroll = 0; window.__pbSorted = 0; window.__pbSortAttempts = 0; window.__pbIgTabTried = 0; window.__pbTtTabTried = 0;")
                            }
                            log("INFO", "PR SRY", "Système", "Mode Bêta TikTok d'abord — nouveau contrôle des tâches TikTok.")
                        } else if (activeScanNetwork == SiteTarget.TIKTOK && ttView == null && igView != null) {
                            activeScanNetwork = SiteTarget.INSTAGRAM
                        }
                    }
                } else if (configuredPriority == NetworkPriority.TIKTOK_ONLY) {
                    activeScanNetwork = SiteTarget.TIKTOK
                } else {
                    activeScanNetwork = SiteTarget.INSTAGRAM
                }

                val activeTargetReady = when (activeScanNetwork) {
                    SiteTarget.TIKTOK -> ttView != null
                    SiteTarget.INSTAGRAM -> igView != null
                    SiteTarget.PR_SOCIAL -> false
                }
                if (prView == null || !activeTargetReady) {
                    updatePhase(RunnerPhase.PAUSED, "En attente du navigateur (${activeScanNetwork.displayName})...")
                    delay(1500)
                    continue
                }
                syncSmartTimersToState()
                if (activeScanNetwork == SiteTarget.INSTAGRAM && smartTracker.isIgShieldActive()) {
                    if (configuredPriority == NetworkPriority.TIKTOK_FIRST && ttView != null) {
                        activeScanNetwork = SiteTarget.TIKTOK
                        igFallbackStreak = 0
                    } else {
                        val rem = smartTracker.igShieldRemainingSeconds()
                        updatePhase(RunnerPhase.RATE_LIMITED, "🛡️ Bouclier IG actif (${formatCountdownMmSs(rem)})")
                        delay(5000)
                        continue
                    }
                }
                val followPausedNow = smartTracker.isFollowReviewPaused()
                val effAllowFollow = allowFollow && !followPausedNow
                if (!effAllowFollow && !allowLike) {
                    val rem = smartTracker.followReviewRemainingSeconds()
                    updatePhase(RunnerPhase.RATE_LIMITED, "⏳ Abonnements en vérif. (${formatCountdownMmSs(rem)})")
                    delay(3000)
                    continue
                }
                keepWebViewsAwake(prView, igView, ttView, awake = true)

                val targetNetKey = if (activeScanNetwork == SiteTarget.TIKTOK) "tiktok" else "instagram"
                _state.update { it.copy(activeTargetNetwork = activeScanNetwork) }

                // Sync live mode & target network flags into PR.SOCIAL page context
                evalRaw(
                    prView,
                    "window.__pbTargetNetwork = '$targetNetKey'; " +
                        "window.__pbAllowFollow = ${if (effAllowFollow) 1 else 0}; " +
                        "window.__pbAllowLike = ${if (allowLike) 1 else 0}; " +
                        "window.__pbSkipContinue = ${if (skipContinue) 1 else 0}; " +
                        "window.__pbVerifyMode = 'click';"
                )

                // STEP 1: Fast scan & priority selection on PR.SOCIAL
                val netShort = activeScanNetwork.displayName
                val searchLabel = when {
                    !effAllowFollow && allowLike -> "Recherche J'aime $netShort..."
                    activeMode == TaskMode.FOLLOW_ONLY -> "Recherche Abonnement $netShort..."
                    activeMode == TaskMode.LIKE_ONLY -> "Recherche J'aime $netShort..."
                    else -> "Recherche tâche $netShort..."
                }
                updatePhase(RunnerPhase.SELECTING_TASK, searchLabel)
                acc.switchVisibleSite(SiteTarget.PR_SOCIAL)
                val combinedTried = (triedTaskKeys + smartTracker.activeTaskKeys()).associateWith { 1 }
                val triedKeysJson = JSONObject(combinedTried).toString()
                evalRaw(prView, "window.__pbTried = window.__pbTried || {}; window.__pbTried = Object.assign(window.__pbTried, $triedKeysJson);")
                val selectRes = evalScriptJson(prView, "auto_select.js")
                skipContinue = false
                val selectCode = selectRes?.optString("r", "none") ?: "none"

                var pendingDirectVerify = false
                var taskKind = if (allowLike && !effAllowFollow) "like" else "follow"

                when (selectCode) {
                    "login" -> {
                        delay(2500)
                        val confirmRes = evalScriptJson(prView, "auto_select.js")
                        if (confirmRes?.optString("r") == "login") {
                            updatePhase(RunnerPhase.NEEDS_LOGIN, "Session PR.SOCIAL expirée — en attente")
                            log("WARN", "auto_select", "PR.SOCIAL", "Session PR.SOCIAL expirée — en attente de reconnexion.")
                            delay(5000)
                        }
                        continue
                    }
                    "next_task" -> {
                        clearLastSelectedKey(prView, lastSelectedKey)
                        lastSelectedKey = null
                        _state.update { it.copy(lastDetail = "Passage direct à Tâche suivante...") }
                        log("INFO", "auto_select", "PR.SOCIAL", "Tâche en double/prise — clic rapide sur Tâche suivante.")
                        delay(150)
                        continue
                    }
                    "inprogress_alert" -> {
                        clearLastSelectedKey(prView, lastSelectedKey)
                        lastSelectedKey = null
                        _state.update { it.copy(lastDetail = "Alerte tâche en cours — reprise...") }
                        log("INFO", "auto_select", "PR.SOCIAL", "Alerte 'Tâche en cours' traitée — reprise.")
                        delay(150)
                        continue
                    }
                    "open_panel" -> {
                        emptyReloadCount = 0
                        log("LOG", "auto_select", "PR.SOCIAL", "Fiche déjà ouverte détectée — lecture directe.")
                    }
                    "pending_verify" -> {
                        emptyReloadCount = 0
                        taskKind = selectRes?.optString("k", taskKind) ?: taskKind
                        _state.update { it.copy(currentTaskKind = taskKind) }
                        pendingDirectVerify = true
                        log("INFO", "auto_select", "PR.SOCIAL", "Fiche déjà prête pour vérification ($taskKind) — contrôle avant nouvelle tâche.")
                    }
                    "closed", "scrolled" -> {
                        delay(100)
                        continue
                    }
                    "next" -> {
                        delay(160)
                        continue
                    }
                    "pr_pause" -> {
                        val bannerHintRaw = selectRes?.optString("hint", "")?.trim().orEmpty()
                        val pausePlatform = selectRes?.optString("platform", "generic")?.trim().orEmpty()
                        if (isPauseForOtherPlatform(bannerHintRaw, pausePlatform, activeScanNetwork)) {
                            log(
                                "INFO",
                                "auto_select",
                                "PR.SOCIAL",
                                "Pause d'une autre plateforme ignorée (hors ${activeScanNetwork.displayName}) : « ${bannerHintRaw.take(90)} ».",
                            )
                            delay(600)
                            continue
                        }
                        if (activeScanNetwork == SiteTarget.TIKTOK &&
                            pausePlatform.equals("tiktok", ignoreCase = true) &&
                            configuredPriority == NetworkPriority.TIKTOK_FIRST &&
                            igView != null
                        ) {
                            igFallbackStreak = 0
                            ttNightStreak = 0
                            activeScanNetwork = SiteTarget.INSTAGRAM
                            evalRaw(prView, "window.__pbScroll = 0; window.__pbSorted = 0; window.__pbSortAttempts = 0; window.__pbIgTabTried = 0; window.__pbTtTabTried = 0;")
                            log("INFO", "auto_select", "PR.SOCIAL", "Pause TikTok sur PR.SOCIAL — bascule temporaire sur Instagram (mode Bêta).")
                            delay(350)
                            continue
                        }
                        emptyReloadCount = 0
                        val keepRunning = handlePrPauseBanner(acc, prView, selectRes)
                        if (!keepRunning) break
                        continue
                    }
                    "none" -> {
                        if (activeScanNetwork == SiteTarget.TIKTOK &&
                            configuredPriority == NetworkPriority.TIKTOK_FIRST &&
                            igView != null
                        ) {
                            igFallbackStreak = 0
                            ttNightStreak = 0
                            activeScanNetwork = SiteTarget.INSTAGRAM
                            evalRaw(prView, "window.__pbScroll = 0; window.__pbSorted = 0; window.__pbSortAttempts = 0; window.__pbIgTabTried = 0; window.__pbTtTabTried = 0;")
                            log("INFO", "auto_select", "PR.SOCIAL", "Aucune tâche TikTok disponible — bascule vers Instagram.")
                            delay(250)
                            continue
                        }
                        emptyReloadCount++
                        val keepGoing = handleEmptyTasksReload(
                            acc = acc,
                            prView = prView,
                            activeNetwork = activeScanNetwork,
                            emptyReloadCount = emptyReloadCount,
                        )
                        if (!keepGoing) break
                        if (configuredPriority == NetworkPriority.TIKTOK_FIRST && ttView != null) {
                            activeScanNetwork = SiteTarget.TIKTOK
                            igFallbackStreak = 0
                            ttNightStreak = 0
                        }
                        continue
                    }
                    "follow_review_lock" -> {
                        handleFollowReviewLock(prView, selectRes?.optString("hint", "") ?: "")
                        delay(250)
                        continue
                    }
                    "rate_429" -> {
                        handleRate429(selectRes?.optInt("retryAfter", 30) ?: 30, selectRes?.optString("hint", "") ?: "")
                        continue
                    }
                    "clicked", "continue" -> {
                        emptyReloadCount = 0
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
                            lastSelectedKey = key
                        } else {
                            lastSelectedKey = null
                        }
                        taskKind = selectRes?.optString("k", taskKind) ?: taskKind
                        val isNew = selectRes?.optBoolean("isNew", false) == true
                        _state.update { it.copy(currentTaskKind = taskKind) }
                        val tag = if (isNew) "nouvelle priorité" else selectCode
                        log("LOG", "auto_select", "PR.SOCIAL", "Tâche sélectionnée ($tag · $taskKind)")
                        delay(120)
                    }
                }

                var targetUrl: String? = null

                if (!pendingDirectVerify) {
                    // STEP 2: Analyze opened task panel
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
                            clearLastSelectedKey(prView, lastSelectedKey)
                            lastSelectedKey = null
                            _state.update { it.copy(lastDetail = "Places prises · Tâche suivante") }
                            log("INFO", "auto_panel", "PR.SOCIAL", "Tâche déjà prise/indisponible — passage rapide sur Tâche suivante.")
                            delay(150)
                            continue
                        }
                        "inprogress_alert" -> {
                            clearLastSelectedKey(prView, lastSelectedKey)
                            lastSelectedKey = null
                            evalRaw(prView, "window.__pbScroll = 0;")
                            _state.update { it.copy(lastDetail = "Tâche en cours détectée — reprise...") }
                            log("INFO", "auto_panel", "PR.SOCIAL", "Alerte 'Tâche en cours' détectée — reprise.")
                            delay(400)
                            continue
                        }
                        "skipped" -> {
                            skipContinue = true
                            val isWrongNet = panelRes?.optBoolean("wrongNetwork", false) == true
                            val detail = if (isWrongNet) "Tâche hors ${activeScanNetwork.displayName} ignorée" else "Tâche ignorée"
                            val msg = if (isWrongNet) {
                                "Tâche hors ${activeScanNetwork.displayName} / capture d'écran détectée — fiche fermée sans commencer."
                            } else {
                                "Tâche non compatible/expirée ignorée."
                            }
                            _state.update { it.copy(skippedInSession = it.skippedInSession + 1, lastDetail = detail) }
                            log("INFO", "auto_panel", "PR.SOCIAL", msg)
                            delay(120)
                            continue
                        }
                        "next" -> {
                            delay(150)
                            continue
                        }
                        "follow_review_lock" -> {
                            handleFollowReviewLock(prView, panelRes?.optString("text", "") ?: "")
                            delay(250)
                            continue
                        }
                        "rate_429" -> {
                            handleRate429(panelRes?.optInt("retryAfter", 30) ?: 30, panelRes?.optString("text", "") ?: "")
                            continue
                        }
                        "conflict_409" -> {
                            clearLastSelectedKey(prView, lastSelectedKey)
                            lastSelectedKey = null
                            delay(200)
                            continue
                        }
                        "start" -> {
                            updatePhase(RunnerPhase.STARTING_TASK, "Clic sur Commencer...")
                            val startRes = evalScriptJson(prView, "auto_start.js")
                            when (startRes?.optString("r")) {
                                "skipped" -> {
                                    skipContinue = true
                                    _state.update { it.copy(skippedInSession = it.skippedInSession + 1, lastDetail = "Tâche hors ${activeScanNetwork.displayName} ignorée") }
                                    log("INFO", "auto_start", "PR.SOCIAL", "Démarrage bloqué : tâche hors ${activeScanNetwork.displayName} fermée.")
                                    delay(100)
                                    continue
                                }
                                "next_task" -> {
                                    clearLastSelectedKey(prView, lastSelectedKey)
                                    lastSelectedKey = null
                                    _state.update { it.copy(lastDetail = "Places prises · Tâche suivante") }
                                    log("INFO", "auto_start", "PR.SOCIAL", "Toutes les places prises — passage rapide sur Tâche suivante.")
                                    delay(100)
                                    continue
                                }
                                "follow_review_lock" -> {
                                    handleFollowReviewLock(prView, startRes.optString("hint", ""))
                                    delay(250)
                                    continue
                                }
                                "rate_429" -> {
                                    handleRate429(startRes.optInt("retryAfter", 30), startRes.optString("hint", ""))
                                    continue
                                }
                                "conflict_409" -> {
                                    clearLastSelectedKey(prView, lastSelectedKey)
                                    lastSelectedKey = null
                                    delay(200)
                                    continue
                                }
                            }
                            delay(150)
                        }
                        "inprogress" -> {
                            // Already started: check link or direct verification
                        }
                    }

                    taskKind = panelRes?.optString("k", taskKind) ?: taskKind
                    _state.update { it.copy(currentTaskKind = taskKind) }

                    // STEP 3: Extract target URL from panel (Instagram or TikTok)
                    val extractRes = extractTaskTargetUrl(prView, activeScanNetwork)
                    if (extractRes.jumpedToNext) {
                        clearLastSelectedKey(prView, lastSelectedKey)
                        lastSelectedKey = null
                        delay(100)
                        continue
                    }
                    targetUrl = extractRes.url
                    if (targetUrl == "") {
                        delay(120)
                        continue
                    }

                    if (targetUrl == null) {
                        // Before skipping, verify whether a "Vérifier" / "Valider la tâche" button is already waiting!
                        evalRaw(prView, "window.__pbVerifyMode = 'check_only';")
                        val directCheck = evalScriptJson(prView, "auto_verify.js")
                        evalRaw(prView, "window.__pbVerifyMode = 'click';")
                        if (directCheck?.optBoolean("hasCheck", false) == true) {
                            log("INFO", "auto_link", "PR.SOCIAL", "Bouton Vérifier déjà visible — vérification de la tâche en attente.")
                            pendingDirectVerify = true
                        } else {
                            _state.update { it.copy(skippedInSession = it.skippedInSession + 1, lastDetail = "Lien ${activeScanNetwork.displayName} introuvable") }
                            log("WARN", "auto_link", "PR.SOCIAL", "Aucun lien ${activeScanNetwork.displayName} trouvé sur la fiche.")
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
                            activeScanNetwork = activeScanNetwork,
                            resolvedTargetUrl = resolvedTargetUrl,
                            taskKind = taskKind,
                            configuredPriority = configuredPriority,
                            skippedRetryCountByUrl = skippedRetryCountByUrl,
                        )
                        if (!branchResult.proceedToVerify) {
                            if (branchResult.resetConsecutiveSkips) consecutiveStuckSkips = 0
                            if (branchResult.incrementSkip) {
                                consecutiveStuckSkips++
                                if (activeScanNetwork == SiteTarget.INSTAGRAM && configuredPriority == NetworkPriority.TIKTOK_FIRST) {
                                    igFallbackStreak++
                                }
                            }
                            if (branchResult.requestSkipContinue) skipContinue = true
                            branchResult.switchNetworkTo?.let { nextNet ->
                                activeScanNetwork = nextNet
                                ttNightStreak = 0
                                igFallbackStreak = 0
                                evalRaw(prView, "window.__pbScroll = 0; window.__pbSorted = 0; window.__pbSortAttempts = 0; window.__pbIgTabTried = 0; window.__pbTtTabTried = 0;")
                            }
                            if (consecutiveStuckSkips >= 4) {
                                consecutiveStuckSkips = 0
                                skipContinue = true
                                if (configuredPriority == NetworkPriority.TIKTOK_FIRST && igView != null && ttView != null) {
                                    activeScanNetwork = if (activeScanNetwork == SiteTarget.TIKTOK) SiteTarget.INSTAGRAM else SiteTarget.TIKTOK
                                }
                                evalRaw(prView, "window.__pbScroll = 0; window.__pbSorted = 0; window.__pbSortAttempts = 0; window.__pbWaitInProgress = 0; window.__pbForceCancel = 0; window.__pbIgTabTried = 0; window.__pbTtTabTried = 0;")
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

                // STEP 6: Aligned PR.SOCIAL verification + quick confirm + Tâche suivante chain
                val verified = verifyPrTaskWithObstacleRecovery(
                    acc = acc,
                    prView = prView,
                    igView = igView,
                    ttView = ttView,
                    targetNetwork = activeScanNetwork,
                    targetUrl = targetUrl?.takeIf { it.isNotBlank() },
                    taskKind = taskKind,
                )

                evalRaw(prView, "window.__pbWaitInProgress = 0;")

                if (activeScanNetwork == SiteTarget.INSTAGRAM && configuredPriority == NetworkPriority.TIKTOK_FIRST) {
                    igFallbackStreak++
                } else if (activeScanNetwork == SiteTarget.TIKTOK && verified) {
                    ttNightStreak++
                }

                if (verified) {
                    consecutiveStuckSkips = 0
                    lastSelectedKey = null
                    handleVerifiedTaskCompletion(acc, prView)
                } else {
                    consecutiveStuckSkips++
                    _state.update {
                        it.copy(
                            skippedInSession = it.skippedInSession + 1,
                            lastDetail = "Passée — recherche tâche suivante",
                            currentTargetUrl = "",
                        )
                    }
                    log("INFO", "auto_verify", "PR.SOCIAL", "Fiche ignorée ou passée à Tâche suivante.")
                    if (consecutiveStuckSkips >= 4) {
                        consecutiveStuckSkips = 0
                        skipContinue = true
                        if (configuredPriority == NetworkPriority.TIKTOK_FIRST && igView != null && ttView != null) {
                            activeScanNetwork = if (activeScanNetwork == SiteTarget.TIKTOK) SiteTarget.INSTAGRAM else SiteTarget.TIKTOK
                        }
                        evalRaw(prView, "window.__pbScroll = 0; window.__pbSorted = 0; window.__pbSortAttempts = 0; window.__pbWaitInProgress = 0; window.__pbForceCancel = 0; window.__pbIgTabTried = 0; window.__pbTtTabTried = 0;")
                        acc.loadUrl(SiteTarget.PR_SOCIAL, SiteTarget.PR_SOCIAL.homeUrl)
                        delay(1500)
                        log("INFO", "PR SRY", "PR.SOCIAL", "Anti-blocage : rechargement PR.SOCIAL après 4 vérifications ignorées.")
                    } else {
                        delay(120)
                    }
                }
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
    )

    private data class TargetBranchResult(
        val proceedToVerify: Boolean = false,
        val shouldBreak: Boolean = false,
        val incrementSkip: Boolean = false,
        val resetConsecutiveSkips: Boolean = false,
        val requestSkipContinue: Boolean = false,
        val switchNetworkTo: SiteTarget? = null,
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
        activeScanNetwork: SiteTarget,
    ): ExtractUrlResult {
        updatePhase(RunnerPhase.FINDING_LINK, "Extraction du lien ${activeScanNetwork.displayName}...")
        var targetUrl: String? = null
        for (attempt in 1..12) {
            val linkRes = evalScriptJson(prView, "auto_link.js")
            when (linkRes?.optString("r", "none") ?: "none") {
                "link" -> {
                    val candidate = linkRes?.optString("u", "")?.takeIf { it.isNotBlank() }
                    val isBlockedCandidate = candidate != null && if (activeScanNetwork == SiteTarget.TIKTOK) {
                        isBlockedTargetTikTokUrl(candidate)
                    } else {
                        isBlockedTargetInstagramUrl(candidate)
                    }
                    if (isBlockedCandidate) {
                        log("WARN", "auto_link", "PR.SOCIAL", "Lien PR.SOCIAL / générique ignoré ($candidate) — attente du vrai profil de la tâche...")
                        delay(150)
                    } else {
                        targetUrl = candidate
                        break
                    }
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
        activeScanNetwork: SiteTarget,
        resolvedTargetUrl: String,
        taskKind: String,
        configuredPriority: NetworkPriority,
        skippedRetryCountByUrl: MutableMap<String, Int>,
    ): TargetBranchResult {
        val verdict = DomainWhitelist.validateUrl(resolvedTargetUrl)
        if (!verdict.isAllowed || verdict.matchedSite != activeScanNetwork) {
            onBlockedExternal(SiteTarget.PR_SOCIAL, verdict.host, "Lien extrait hors ${activeScanNetwork.primaryDomain}")
            _state.update { it.copy(skippedInSession = it.skippedInSession + 1) }
            delay(150)
            return TargetBranchResult()
        }
        val blockedUrl = if (activeScanNetwork == SiteTarget.TIKTOK) {
            isBlockedTargetTikTokUrl(resolvedTargetUrl)
        } else {
            isBlockedTargetInstagramUrl(resolvedTargetUrl)
        }
        if (blockedUrl) {
            log("WARN", "auto_link", "PR.SOCIAL", "Profil PR.SOCIAL / générique bloqué : $resolvedTargetUrl")
            _state.update { it.copy(skippedInSession = it.skippedInSession + 1, lastDetail = "Lien PR.SOCIAL ignoré") }
            delay(150)
            return TargetBranchResult()
        }

        awaitIfPaused()
        if (!currentCoroutineContext().isActive || !_state.value.isRunning) {
            return TargetBranchResult(shouldBreak = true)
        }

        val outcome = if (activeScanNetwork == SiteTarget.TIKTOK) {
            performTikTokTaskAction(
                acc = acc,
                prView = prView,
                ttView = ttView!!,
                ttUrl = resolvedTargetUrl,
                taskKind = taskKind,
                forceReload = true,
            )
        } else {
            performInstagramTaskAction(
                acc = acc,
                prView = prView,
                igView = igView!!,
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
            TaskExecutionOutcome.CAPTCHA_FALLBACK -> {
                val nextNet = if (igView != null && configuredPriority == NetworkPriority.TIKTOK_FIRST) {
                    log("INFO", "PR SRY", "Système", "Mode Nuit : bascule automatique sur Instagram suite à un captcha TikTok.")
                    SiteTarget.INSTAGRAM
                } else null
                TargetBranchResult(switchNetworkTo = nextNet)
            }
            TaskExecutionOutcome.IG_SHIELD_FALLBACK -> {
                val nextNet = if (ttView != null && configuredPriority == NetworkPriority.TIKTOK_FIRST) {
                    log("INFO", "PR SRY", "Système", "Bouclier IG actif — bascule automatique vers TikTok.")
                    SiteTarget.TIKTOK
                } else null
                TargetBranchResult(switchNetworkTo = nextNet)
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
        evalRaw(prView, "window.__pbScroll = 0; window.__pbTried = {}; window.__pbSorted = 0; window.__pbSortAttempts = 0; window.__pbWaitInProgress = 0; window.__pbIgTabTried = 0; window.__pbTtTabTried = 0;")
        val prTokenAfterPause = prPageLoadToken
        acc.loadUrl(SiteTarget.PR_SOCIAL, SiteTarget.PR_SOCIAL.homeUrl)
        var waitedAfterPause = 0
        while (prPageLoadToken == prTokenAfterPause && waitedAfterPause < 6_000) {
            delay(250)
            waitedAfterPause += 250
        }
        delay(900)
        refreshPrStats()
        return true
    }

    private suspend fun handleEmptyTasksReload(
        acc: WebViewAccessor,
        prView: WebView,
        activeNetwork: SiteTarget,
        emptyReloadCount: Int,
    ): Boolean {
        if (tasksSinceMyTasksSync > 0 || emptyReloadCount % 12 == 1) {
            syncStatsFromMyTasks(acc, prView, setAsBaseline = false)
            tasksSinceMyTasksSync = 0
            return currentCoroutineContext().isActive && _state.value.isRunning
        }
        val backoffSec = when {
            emptyReloadCount <= 1 -> 3
            emptyReloadCount == 2 -> 6
            emptyReloadCount == 3 -> 10
            else -> 15
        }
        log("INFO", "auto_select", "PR.SOCIAL", "Aucune tâche ${activeNetwork.displayName} restante — actualisation automatique dans ${backoffSec}s.")
        for (sec in backoffSec downTo 1) {
            awaitIfPaused()
            if (!currentCoroutineContext().isActive || !_state.value.isRunning) return false
            updatePhase(RunnerPhase.NO_TASKS, "Aucune tâche · nouvelle vérif. dans ${sec}s")
            delay(1000)
        }
        if (!currentCoroutineContext().isActive || !_state.value.isRunning) return false
        evalRaw(prView, "window.__pbScroll = 0; window.__pbTried = {}; window.__pbSorted = 0; window.__pbSortAttempts = 0; window.__pbWaitInProgress = 0; window.__pbIgTabTried = 0; window.__pbTtTabTried = 0;")
        updatePhase(RunnerPhase.NO_TASKS, "Aucune tâche · actualisation en cours...")
        val prTokenBeforeReload = prPageLoadToken
        acc.loadUrl(SiteTarget.PR_SOCIAL, SiteTarget.PR_SOCIAL.homeUrl)
        var waitedPr = 0
        while (prPageLoadToken == prTokenBeforeReload && waitedPr < 6_000) {
            delay(250)
            waitedPr += 250
        }
        delay(900)
        refreshPrStats()
        return currentCoroutineContext().isActive && _state.value.isRunning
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
    ): TaskExecutionOutcome {
        val currentKey = normalizeIgUrlKey(lastLoadedIgUrl)
        val targetKey = normalizeIgUrlKey(igUrl)
        val needLoad = forceReload || currentKey.isEmpty() || targetKey.isEmpty() || currentKey != targetKey

        updatePhase(RunnerPhase.LOADING_INSTAGRAM, "Chargement : ${igUrl.removePrefix("https://www.")}")
        _state.update { it.copy(currentTargetUrl = igUrl) }

        val isFollowTask = taskKind != "like"
        if (needLoad) {
            val tokenBeforeLoad = igPageLoadToken
            acc.loadUrl(SiteTarget.INSTAGRAM, igUrl)
            acc.switchVisibleSite(SiteTarget.INSTAGRAM)
            var waited = 0
            while (igPageLoadToken == tokenBeforeLoad && waited < 10_000) {
                if (waited > 0 && waited % 2_000 == 0) {
                    keepWebViewsAwake(prView, igView, acc.getWebView(SiteTarget.TIKTOK), awake = true)
                }
                delay(150)
                waited += 150
            }
            delay(if (isFollowTask) 250 else 500)
        } else {
            acc.switchVisibleSite(SiteTarget.INSTAGRAM)
            keepWebViewsAwake(prView, igView, acc.getWebView(SiteTarget.TIKTOK), awake = true)
            delay(if (isFollowTask) 150 else 320)
        }

        updatePhase(
            RunnerPhase.EXECUTING_IG_ACTION,
            if (taskKind == "like") "Exécution J'aime sur Instagram..." else "Abonnement Instagram...",
        )
        val actionScript = if (taskKind == "like") "ig_like.js" else "auto_ig_follow.js"
        val stateScript = if (taskKind == "like") "ig_like_state.js" else "auto_ig_state.js"
        val expectedConfirmed = if (taskKind == "like") "liked" else "following"

        var actionRes = evalScriptJson(igView, actionScript)
        var actionCode = actionRes?.optString("r", "notfound") ?: "notfound"
        var rateLimited = actionRes?.optBoolean("rate", false) == true

        var retryFind = 0
        val maxRetryFind = if (isFollowTask) 8 else 6
        while (!rateLimited && (actionCode == "notfound" || actionCode == "dismissed" || actionCode == "error") && retryFind < maxRetryFind) {
            retryFind++
            if (actionCode == "notfound") {
                evalRaw(igView, "window.scrollBy(0, 220);")
            }
            delay(if (isFollowTask) 250 else 400)
            actionRes = evalScriptJson(igView, actionScript)
            actionCode = actionRes?.optString("r", "notfound") ?: "notfound"
            rateLimited = actionRes?.optBoolean("rate", false) == true
        }

        smartTracker.consumePendingIgHttpAlert()?.let { (code, retrySecs) ->
            return handleIgShieldTriggered(
                acc = acc,
                blockKind = "http_$code",
                activePriority = _state.value.networkPriority,
                sourceTag = "WebView",
            )
        }

        if (rateLimited) {
            val blockKind = actionRes?.optString("blockKind", "feedback_required").orEmpty().ifBlank { "feedback_required" }
            return handleIgShieldTriggered(
                acc = acc,
                blockKind = blockKind,
                activePriority = _state.value.networkPriority,
                sourceTag = actionScript,
            )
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
                val msg = if (reason == "restricted") {
                    "Profil Instagram restreint / limite d'âge — tâche annulée sur PR.SOCIAL."
                } else {
                    "Page ou compte Instagram introuvable/supprimé — tâche annulée sur PR.SOCIAL."
                }
                log("WARN", actionScript, "Instagram", msg)
                _state.update { it.copy(skippedInSession = it.skippedInSession + 1, currentTargetUrl = "") }
                acc.switchVisibleSite(SiteTarget.PR_SOCIAL)
                delay(250)
                cancelCurrentPrTask(prView)
                delay(350)
                return TaskExecutionOutcome.SKIPPED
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
                // For Instagram Follow: switch directly back to PR.SOCIAL verifier right after tapping Follow
                if (isFollowTask) {
                    lastIgFreshActionAtMs = SystemClock.elapsedRealtime()
                    log("LOG", actionScript, "Instagram", "Suivi cliqué — bascule directe vers vérificateur PR.SOCIAL.")
                    delay(80)
                    return TaskExecutionOutcome.SUCCESS
                }

                log("LOG", actionScript, "Instagram", "Action effectuée ($taskKind), confirmation...")
                updatePhase(RunnerPhase.CONFIRMING_IG_ACTION, "Vérification de l'état sur Instagram...")
                delay(500)
                var confirmRes = evalScriptJson(igView, stateScript)
                if (confirmRes?.optBoolean("rate", false) == true) {
                    val blockKind = confirmRes.optString("blockKind", "feedback_required").ifBlank { "feedback_required" }
                    return handleIgShieldTriggered(
                        acc = acc,
                        blockKind = blockKind,
                        activePriority = _state.value.networkPriority,
                        sourceTag = stateScript,
                    )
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
                                val blockKind = confirmRes.optString("blockKind", "feedback_required").ifBlank { "feedback_required" }
                                return handleIgShieldTriggered(
                                    acc = acc,
                                    blockKind = blockKind,
                                    activePriority = _state.value.networkPriority,
                                    sourceTag = stateScript,
                                )
                            }
                            confirmedState = confirmRes?.optString("r", "unknown") ?: "unknown"
                        }
                    }
                }

                log("INFO", stateScript, "Instagram", "État confirmé : $confirmedState")
                if (confirmedState != expectedConfirmed) {
                    log("WARN", stateScript, "Instagram", "J'aime non confirmé ($confirmedState) — tâche conservée sans annulation.")
                    _state.update { it.copy(skippedInSession = it.skippedInSession + 1, currentTargetUrl = "") }
                    acc.switchVisibleSite(SiteTarget.PR_SOCIAL)
                    delay(350)
                    return TaskExecutionOutcome.SKIPPED
                }
                lastIgFreshActionAtMs = SystemClock.elapsedRealtime()
                return TaskExecutionOutcome.SUCCESS
            }
            "already" -> {
                log("INFO", actionScript, "Instagram", "Déjà suivi ($taskKind) — bascule directe vers PR.SOCIAL.")
                return TaskExecutionOutcome.SUCCESS
            }
            else -> {
                // NEVER cancel a PR.SOCIAL task just because Instagram was slow to render or the button wasn't found.
                // Only genuinely restricted / age-gated / broken profiles trigger cancelCurrentPrTask above.
                log("WARN", actionScript, "Instagram", "Bouton introuvable ($actionCode, profil non restreint) — tâche conservée sans annulation.")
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
    ): TaskExecutionOutcome {
        val currentKey = normalizeIgUrlKey(lastLoadedTtUrl)
        val targetKey = normalizeIgUrlKey(ttUrl)
        val needLoad = forceReload || currentKey.isEmpty() || targetKey.isEmpty() || currentKey != targetKey

        updatePhase(RunnerPhase.LOADING_TIKTOK, "Chargement TikTok : ${ttUrl.removePrefix("https://www.")}")
        _state.update { it.copy(currentTargetUrl = ttUrl) }

        val isFollowTask = taskKind != "like"
        if (needLoad) {
            val tokenBeforeLoad = ttPageLoadToken
            acc.loadUrl(SiteTarget.TIKTOK, ttUrl)
            acc.switchVisibleSite(SiteTarget.TIKTOK)
            var waited = 0
            while (ttPageLoadToken == tokenBeforeLoad && waited < 10_000) {
                if (waited > 0 && waited % 2_000 == 0) {
                    keepWebViewsAwake(prView, acc.getWebView(SiteTarget.INSTAGRAM), ttView, awake = true)
                }
                delay(150)
                waited += 150
            }
            delay(if (isFollowTask) 450 else 650)
        } else {
            acc.switchVisibleSite(SiteTarget.TIKTOK)
            keepWebViewsAwake(prView, acc.getWebView(SiteTarget.INSTAGRAM), ttView, awake = true)
            delay(if (isFollowTask) 220 else 360)
        }

        updatePhase(
            RunnerPhase.EXECUTING_TT_ACTION,
            if (isFollowTask) "Abonnement TikTok..." else "Exécution J'aime sur TikTok...",
        )
        val actionScript = if (isFollowTask) "auto_tt_follow.js" else "auto_tt_like.js"
        val expectedDone = if (isFollowTask) "ALREADY_FOLLOWING" else "ALREADY_LIKED"

        evalRaw(ttView, "window.__pbLocateOnly = 0; window.__pbCheckOnly = 0;")
        var actionRes = evalScriptJson(ttView, actionScript)
        var actionStatus = actionRes?.optString("status", "BUTTON_NOT_FOUND") ?: "BUTTON_NOT_FOUND"

        var retryFind = 0
        while ((actionStatus == "BUTTON_NOT_FOUND" || actionStatus == "ERROR") && retryFind < 8) {
            retryFind++
            if (isFollowTask && retryFind == 3) {
                evalRaw(ttView, "window.scrollBy(0, 140);")
            }
            delay(350)
            actionRes = evalScriptJson(ttView, actionScript)
            actionStatus = actionRes?.optString("status", "BUTTON_NOT_FOUND") ?: "BUTTON_NOT_FOUND"
        }

        if (actionStatus == "CAPTCHA") {
            if (_state.value.isNightModeActive) {
                val hasIgFallback = acc.getWebView(SiteTarget.INSTAGRAM) != null &&
                    _state.value.networkPriority == NetworkPriority.TIKTOK_FIRST
                if (hasIgFallback) {
                    log("WARN", actionScript, "TikTok", "Mode Nuit : Captcha TikTok détecté — bascule automatique vers Instagram sans bloquer la nuit.")
                    return TaskExecutionOutcome.CAPTCHA_FALLBACK
                }
                log("WARN", actionScript, "TikTok", "Mode Nuit : Captcha TikTok détecté — pause sécurité 5 min avant nouvelle tentative.")
                waitSafetyCooldown(
                    seconds = RATE_LIMIT_COOLDOWN_SECONDS,
                    prefix = "Mode Nuit · Captcha TikTok",
                    reason = "Captcha TikTok rencontré en Mode Nuit : attente calme de 5 min pour ne pas figer la session.",
                )
                return TaskExecutionOutcome.RATE_LIMITED
            }
            acc.switchVisibleSite(SiteTarget.TIKTOK)
            log("WARN", actionScript, "TikTok", "Captcha / puzzle TikTok détecté — résolution manuelle requise.")
            onToast("Captcha TikTok : résolvez le puzzle puis appuyez sur Reprendre")
            pause()
            _state.update { it.copy(lastDetail = "Captcha TikTok — résolvez puis Reprendre") }
            awaitIfPaused()
            if (!currentCoroutineContext().isActive || !_state.value.isRunning) {
                return TaskExecutionOutcome.SKIPPED
            }
            delay(500)
            actionRes = evalScriptJson(ttView, actionScript)
            actionStatus = actionRes?.optString("status", "BUTTON_NOT_FOUND") ?: "BUTTON_NOT_FOUND"
        }

        when (actionStatus) {
            "RATE_LIMIT" -> {
                log("ERROR", actionScript, "TikTok", "Limite TikTok détectée — pause sécurité 5 min.")
                waitSafetyCooldown(
                    seconds = RATE_LIMIT_COOLDOWN_SECONDS,
                    prefix = "Limite TikTok · pause",
                    reason = "TikTok a affiché un avertissement de limite d'actions : pause sécurité de 5 min pour protéger le compte.",
                )
                return TaskExecutionOutcome.RATE_LIMITED
            }
            "LOGIN_REQUIRED" -> {
                delay(2500)
                val confirmLogin = evalScriptJson(ttView, actionScript)
                if (confirmLogin?.optString("status") == "LOGIN_REQUIRED") {
                    updatePhase(RunnerPhase.NEEDS_LOGIN, "Session TikTok expirée — en attente")
                    log("WARN", actionScript, "TikTok", "Session TikTok expirée — en attente de reconnexion.")
                    delay(5000)
                }
                return TaskExecutionOutcome.NEEDS_LOGIN
            }
            "UNAVAILABLE" -> {
                log("WARN", actionScript, "TikTok", "Compte ou vidéo TikTok introuvable/privée — tâche annulée sur PR.SOCIAL.")
                _state.update { it.copy(skippedInSession = it.skippedInSession + 1, currentTargetUrl = "") }
                acc.switchVisibleSite(SiteTarget.PR_SOCIAL)
                delay(250)
                cancelCurrentPrTask(prView)
                delay(350)
                return TaskExecutionOutcome.SKIPPED
            }
            "ALREADY_FOLLOWING", "ALREADY_LIKED" -> {
                log("INFO", actionScript, "TikTok", "Déjà validé sur TikTok ($taskKind) — bascule vers PR.SOCIAL.")
                return TaskExecutionOutcome.SUCCESS
            }
            "CLICKED", "LOCATED" -> {
                updatePhase(
                    RunnerPhase.CONFIRMING_TT_ACTION,
                    if (isFollowTask) "Confirmation abonnement TikTok..." else "Confirmation J'aime TikTok...",
                )
                delay(450)
                evalRaw(ttView, "window.__pbCheckOnly = 1; window.__pbLocateOnly = 0;")
                var checkRes = evalScriptJson(ttView, actionScript)
                evalRaw(ttView, "window.__pbCheckOnly = 0;")
                var checkStatus = checkRes?.optString("status", "") ?: ""

                if (checkStatus == "RATE_LIMIT") {
                    waitSafetyCooldown(
                        seconds = RATE_LIMIT_COOLDOWN_SECONDS,
                        prefix = "Limite TikTok · pause",
                        reason = "TikTok a affiché une limite juste après le clic : pause sécurité de 5 min.",
                    )
                    return TaskExecutionOutcome.RATE_LIMITED
                }

                // If JS click didn't flip TikTok button state, dispatch a real native Android MotionEvent tap
                if (checkStatus != expectedDone && checkStatus == "NOT_YET") {
                    evalRaw(ttView, "window.__pbLocateOnly = 1; window.__pbCheckOnly = 0;")
                    val locRes = evalScriptJson(ttView, actionScript) ?: actionRes
                    evalRaw(ttView, "window.__pbLocateOnly = 0;")
                    if (locRes != null) {
                        val tapped = performNativeTap(
                            webView = ttView,
                            cx = locRes.optDouble("cx", 0.0),
                            cy = locRes.optDouble("cy", 0.0),
                            vw = locRes.optDouble("vw", 0.0),
                            vh = locRes.optDouble("vh", 0.0),
                        )
                        if (tapped) {
                            log("INFO", actionScript, "TikTok", "Tapotage natif envoyé sur TikTok ($taskKind)...")
                            delay(550)
                            evalRaw(ttView, "window.__pbCheckOnly = 1;")
                            checkRes = evalScriptJson(ttView, actionScript)
                            evalRaw(ttView, "window.__pbCheckOnly = 0;")
                            checkStatus = checkRes?.optString("status", "") ?: ""
                            if (checkStatus == "RATE_LIMIT") {
                                waitSafetyCooldown(
                                    seconds = RATE_LIMIT_COOLDOWN_SECONDS,
                                    prefix = "Limite TikTok · pause",
                                    reason = "TikTok a affiché une limite après tapotage : pause sécurité de 5 min.",
                                )
                                return TaskExecutionOutcome.RATE_LIMITED
                            }
                        }
                    }
                }

                if (!isFollowTask && checkStatus != expectedDone) {
                    log("WARN", actionScript, "TikTok", "J'aime TikTok non confirmé ($checkStatus) — tâche conservée sans annulation.")
                    _state.update { it.copy(skippedInSession = it.skippedInSession + 1, currentTargetUrl = "") }
                    acc.switchVisibleSite(SiteTarget.PR_SOCIAL)
                    delay(300)
                    return TaskExecutionOutcome.SKIPPED
                }

                lastIgFreshActionAtMs = SystemClock.elapsedRealtime()
                log("LOG", actionScript, "TikTok", "Action TikTok effectuée ($taskKind) — retour vérificateur PR.SOCIAL.")
                delay(100)
                return TaskExecutionOutcome.SUCCESS
            }
            else -> {
                log("WARN", actionScript, "TikTok", "Bouton TikTok introuvable ($actionStatus) — tâche conservée sans annulation.")
                _state.update { it.copy(skippedInSession = it.skippedInSession + 1, currentTargetUrl = "") }
                acc.switchVisibleSite(SiteTarget.PR_SOCIAL)
                delay(350)
                return TaskExecutionOutcome.SKIPPED
            }
        }
    }

    @Volatile
    private var lastIgFreshActionAtMs: Long = 0L

    private suspend fun verifyPrTaskWithObstacleRecovery(
        acc: WebViewAccessor,
        prView: WebView,
        igView: WebView?,
        ttView: WebView?,
        targetNetwork: SiteTarget,
        targetUrl: String?,
        taskKind: String,
    ): Boolean {
        updatePhase(RunnerPhase.VERIFYING_PR, "Validation sur PR.SOCIAL...")
        acc.switchVisibleSite(SiteTarget.PR_SOCIAL)
        delay(80)

        // PR.SOCIAL returns "Un peu trop vite" if we click "Vérifier" < ~4s after following/liking.
        // Switch back immediately so the user sees PR.SOCIAL, then finish waiting here before clicking!
        val actionTs = lastIgFreshActionAtMs
        if (actionTs > 0L) {
            lastIgFreshActionAtMs = 0L
            val minDelayMs = 4_200L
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

        var resolvedUrl = targetUrl
        var targetRetryUsed = false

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
                            if (resolvedUrl == null) {
                                resolvedUrl = evalScriptJson(prView, "auto_link.js")
                                    ?.takeIf { it.optString("r") == "link" }
                                    ?.optString("u")
                                    ?.takeIf {
                                        it.isNotBlank() && if (targetNetwork == SiteTarget.TIKTOK) {
                                            !isBlockedTargetTikTokUrl(it)
                                        } else {
                                            !isBlockedTargetInstagramUrl(it)
                                        }
                                    }
                            }
                            if (resolvedUrl != null && !targetRetryUsed) {
                                targetRetryUsed = true
                                log("INFO", "auto_verify", targetNetwork.displayName, "Vérification pas encore prise en compte — contrôle rapide sur ${targetNetwork.displayName}...")
                                val retryRes = if (targetNetwork == SiteTarget.TIKTOK && ttView != null) {
                                    performTikTokTaskAction(
                                        acc = acc,
                                        prView = prView,
                                        ttView = ttView,
                                        ttUrl = resolvedUrl,
                                        taskKind = taskKind,
                                        forceReload = false,
                                    )
                                } else if (igView != null) {
                                    performInstagramTaskAction(
                                        acc = acc,
                                        prView = prView,
                                        igView = igView,
                                        igUrl = resolvedUrl,
                                        taskKind = taskKind,
                                        forceReload = false,
                                    )
                                } else {
                                    TaskExecutionOutcome.SKIPPED
                                }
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

    private suspend fun waitSafetyCooldown(seconds: Int, prefix: String, reason: String) {
        for (sec in seconds downTo 1) {
            awaitIfPaused()
            if (!currentCoroutineContext().isActive || !_state.value.isRunning) break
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
        val allowIgWarmup = igView != null && _state.value.networkPriority != NetworkPriority.TIKTOK_ONLY
        val warmupSecs = if (isNightMode) NIGHT_WARMUP_DURATION_SECONDS else WARMUP_DURATION_SECONDS
        val idleRestSecs = if (isNightMode) NIGHT_IDLE_REST_DURATION_SECONDS else IDLE_REST_DURATION_SECONDS
        val totalBatchPauseSecs = warmupSecs + idleRestSecs
        val pauseLabel = if (isNightMode) "11 min (Mode Nuit)" else "25 min"
        val shortPauseLabel = if (isNightMode) "Pause Nuit 11 min" else "Pause 25 min"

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
                if (totalRest % 15 == 0) {
                    keepWebViewsAwake(acc.getWebView(SiteTarget.PR_SOCIAL), null, acc.getWebView(SiteTarget.TIKTOK), awake = true)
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
                keepWebViewsAwake(acc.getWebView(SiteTarget.PR_SOCIAL), activeIg, acc.getWebView(SiteTarget.TIKTOK), awake = true)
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
        var idleRemaining = idleRestSecs
        while (idleRemaining > 0 && currentCoroutineContext().isActive && _state.value.isRunning) {
            awaitIfPaused()
            if (!currentCoroutineContext().isActive || !_state.value.isRunning) break
            if (idleRemaining % 15 == 0) {
                keepWebViewsAwake(acc.getWebView(SiteTarget.PR_SOCIAL), acc.getWebView(SiteTarget.INSTAGRAM), acc.getWebView(SiteTarget.TIKTOK), awake = true)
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
            if (setAsBaseline) "Bilan initial (/dashboard + /my-tasks)..." else "Vérification Mes tâches...",
        )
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

    private fun keepWebViewsAwake(prView: WebView?, igView: WebView?, ttView: WebView? = null, awake: Boolean) {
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

        fun isPauseForOtherPlatform(
            hint: String,
            platform: String = "generic",
            targetNetwork: SiteTarget = SiteTarget.INSTAGRAM,
        ): Boolean {
            if (platform.equals("other", ignoreCase = true)) return true
            if (hint.isBlank()) return false
            val targetRe = if (targetNetwork == SiteTarget.TIKTOK) {
                Regex("""\btik\s*tok\b""", RegexOption.IGNORE_CASE)
            } else {
                Regex("""\binstagram\b|\big\b""", RegexOption.IGNORE_CASE)
            }
            if (targetRe.containsMatchIn(hint)) return false

            val otherRe = if (targetNetwork == SiteTarget.TIKTOK) {
                Regex(
                    """\b(?:instagram|twitter|you\s*tube|face\s*book|snap\s*chat|tele\s*gram|threads|linked\s*in|reddit|pinterest|discord|spotify|twitch|vkontakte|rumble|kick)\b|𝕏""",
                    RegexOption.IGNORE_CASE,
                )
            } else {
                Regex(
                    """\b(?:twitter|tik\s*tok|you\s*tube|face\s*book|snap\s*chat|tele\s*gram|threads|linked\s*in|reddit|pinterest|discord|spotify|twitch|vkontakte|rumble|kick)\b|𝕏""",
                    RegexOption.IGNORE_CASE,
                )
            }
            if (otherRe.containsMatchIn(hint)) return true
            val hasDelimitedX = Regex(
                """(?:^|[·•|:\-/(,\s])X(?=\s*(?:[·•|:\-/),]|$|\(|limite|limit|pause|abonnements?|j['’]aime|follow|like|comment|post|repost|retweet|t[âa]ches?|tasks?))""",
                RegexOption.IGNORE_CASE,
            ).containsMatchIn(hint)
            if (hasDelimitedX) return true
            return Regex(
                """\b(?:sur|on|pour|for|compte(?:s)?|account(?:s)?)\s+X\b""",
                RegexOption.IGNORE_CASE,
            ).containsMatchIn(hint)
        }

        fun isNonInstagramPauseHint(hint: String, platform: String = "generic"): Boolean {
            return isPauseForOtherPlatform(hint = hint, platform = platform, targetNetwork = SiteTarget.INSTAGRAM)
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
            "prsocial.app",
            "prsocial",
            "prsocialapp",
            "pr_social",
            "pr.social",
            "prsocial_app",
            "pr-social",
            "login",
            "signup",
            "explore",
            "foryou",
            "following",
            "friends",
            "live",
            "messages",
            "notifications",
            "upload",
            "search",
            "discover",
            "tag",
            "music",
            "channel",
            "about",
            "legal",
            "privacy",
            "terms",
            "help",
            "safety",
            "business",
            "creator",
            "api",
            "static",
            "passport",
            "verify",
        )

        fun isBlockedTargetTikTokUrl(url: String): Boolean {
            val trimmed = url.trim().lowercase()
            if (trimmed.isEmpty()) return true
            val host = trimmed.substringAfter("://", "")
                .substringBefore('/')
                .substringBefore('?')
                .substringBefore('#')
                .substringBefore(':')
            val path = trimmed
                .replace(Regex("""^https?://[^/]+"""), "")
                .substringBefore('?')
                .substringBefore('#')
                .trim('/')
            if (path.isEmpty()) return true
            if (host == "vm.tiktok.com" || host == "vt.tiktok.com") {
                return false
            }
            val parts = path.split('/').filter { it.isNotEmpty() }
            if (parts.isEmpty()) return true
            val cleanFirst = parts[0].removePrefix("@")
            if (cleanFirst in BLOCKED_TARGET_TT_SEGMENTS) return true
            if (cleanFirst in setOf("v", "t", "video", "photo") && parts.size < 2) return true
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
