package com.example.browser

import android.content.Context
import android.os.Handler
import android.os.Looper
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
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import org.json.JSONTokener
import kotlin.coroutines.resume

enum class TaskMode(val label: String) {
    FOLLOW_ONLY("Abonnements"),
    LIKE_ONLY("J'aime"),
    FOLLOW_THEN_LIKE("Abo + J'aime"),
}

enum class RunnerPhase(val label: String) {
    IDLE("En veille"),
    CHECKING_IG("Vérification Instagram"),
    SELECTING_TASK("Sélection PR.SOCIAL"),
    OPENING_PANEL("Analyse de la fiche"),
    STARTING_TASK("Démarrage tâche"),
    FINDING_LINK("Extraction lien IG"),
    LOADING_INSTAGRAM("Ouverture Instagram"),
    EXECUTING_IG_ACTION("Action Instagram"),
    CONFIRMING_IG_ACTION("Confirmation IG"),
    VERIFYING_PR("Validation PR.SOCIAL"),
    COOLDOWN("Pause sécurité"),
    BATCH_COOLDOWN("Pause 15 min"),
    PAUSED("En pause"),
    RATE_LIMITED("Limite Instagram détectée"),
    NEEDS_LOGIN("Reconnexion requise"),
    NO_TASKS("Aucune tâche disponible"),
    COMPLETED("Cycle terminé"),
}

data class PrSocialStats(
    val balance: Double? = null,
    val verifying: Int? = null,
    val rejected: Int? = null,
    val todayGain: Double? = null,
    val todayCount: Int? = null,
    val paidTotal: Double? = null,
    val updatedAt: Long? = null,
)

data class AutoRunnerState(
    val isRunning: Boolean = false,
    val phase: RunnerPhase = RunnerPhase.IDLE,
    val mode: TaskMode = TaskMode.FOLLOW_THEN_LIKE,
    val currentTaskKind: String = "follow", // "follow" | "like"
    val currentTargetUrl: String = "",
    val completedInSession: Int = 0,
    val completedTotal: Int = 0,
    val cycleNumber: Int = 1,
    val skippedInSession: Int = 0,
    val errorsInSession: Int = 0,
    val batchRestRemainingSeconds: Int = 0,
    val igUsername: String? = null,
    val stats: PrSocialStats = PrSocialStats(),
    val lastDetail: String = "Prêt · 50 tâches / pause 15 min",
    val cooldownSeconds: Int = 6,
    val maxTasksPerSession: Int = AutoTaskEngine.BATCH_TASK_LIMIT,
    val activeScriptView: Boolean = false,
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
    @Volatile
    private var igPageLoadToken: Long = 0L
    @Volatile
    private var prPageLoadToken: Long = 0L
    private val mainHandler = Handler(Looper.getMainLooper())

    private val scriptCache = mutableMapOf<String, String>()

    fun attachAccessor(webViewAccessor: WebViewAccessor) {
        accessor = webViewAccessor
    }

    fun detachAccessor() {
        accessor = null
    }

    fun setMode(mode: TaskMode) {
        _state.update { it.copy(mode = mode) }
    }

    fun setCooldownSeconds(seconds: Int) {
        _state.update { it.copy(cooldownSeconds = seconds.coerceIn(3, 30)) }
    }

    fun setMaxTasks(max: Int) {
        _state.update { it.copy(maxTasksPerSession = max.coerceIn(1, 100)) }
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
                val balance = json.optDouble("balance").takeIf { json.has("balance") && !it.isNaN() }
                val verifying = if (json.has("verifying")) json.optInt("verifying") else null
                val rejected = if (json.has("rejected")) json.optInt("rejected") else null
                val todayGain = json.optDouble("gain").takeIf { json.has("gain") && !it.isNaN() }
                val todayCount = if (json.has("count")) json.optInt("count") else null
                val paidTotal = json.optDouble("paid_total").takeIf { json.has("paid_total") && !it.isNaN() }
                _state.update { current ->
                    val prev = current.stats
                    current.copy(
                        stats = PrSocialStats(
                            balance = balance ?: prev.balance,
                            verifying = verifying ?: prev.verifying,
                            rejected = rejected ?: prev.rejected,
                            todayGain = todayGain ?: prev.todayGain,
                            todayCount = todayCount ?: prev.todayCount,
                            paidTotal = paidTotal ?: prev.paidTotal,
                            updatedAt = System.currentTimeMillis(),
                        ),
                    )
                }
            }
        }
    }

    fun start() {
        if (_state.value.isRunning) return
        val acc = accessor ?: run {
            onToast("Ouvrez d'abord le navigateur")
            return
        }

        runnerJob?.cancel()
        runnerJob = scope.launch {
            try {
                runLoop(acc)
            } catch (_: CancellationException) {
                _state.update {
                    if (it.isRunning) {
                        it.copy(
                            isRunning = false,
                            phase = RunnerPhase.IDLE,
                            batchRestRemainingSeconds = 0,
                            lastDetail = "Arrêté par l'utilisateur",
                        )
                    } else it
                }
            }
        }
    }

    fun stop(reason: String = "PR SRY arrêté") {
        runnerJob?.cancel()
        runnerJob = null
        _state.update {
            it.copy(
                isRunning = false,
                phase = RunnerPhase.IDLE,
                batchRestRemainingSeconds = 0,
                lastDetail = reason,
                currentTargetUrl = "",
            )
        }
        log("INFO", "PR SRY", "Système", reason)
    }

    fun clearSessionCounters() {
        _state.update {
            it.copy(
                completedInSession = 0,
                completedTotal = 0,
                cycleNumber = 1,
                skippedInSession = 0,
                errorsInSession = 0,
                batchRestRemainingSeconds = 0,
            )
        }
    }

    private suspend fun runLoop(acc: WebViewAccessor) {
        val initialMode = _state.value.mode
        var skipContinue = false

        _state.update {
            it.copy(
                isRunning = true,
                phase = RunnerPhase.SELECTING_TASK,
                batchRestRemainingSeconds = 0,
                lastDetail = "Cycle #${it.cycleNumber} · 0/${it.maxTasksPerSession} tâches",
                currentTaskKind = if (initialMode == TaskMode.LIKE_ONLY) "like" else "follow",
            )
        }
        log("INFO", "PR SRY", "Système", "Démarré (mode : ${initialMode.label}, limite ${BATCH_TASK_LIMIT} tâches puis pause 15 min).")

        val prViewInit = acc.getWebView(SiteTarget.PR_SOCIAL)
        if (prViewInit != null) {
            evalRaw(prViewInit, "window.__pbSorted = 0; window.__pbScroll = 0; window.__pbWaitInProgress = 0;")
        }

        // First peek Instagram username & PR stats silently
        refreshIgUsername()
        refreshPrStats()

        while (currentCoroutineContext().isActive) {
            try {
                val current = _state.value
                val activeMode = current.mode
                val allowFollow = activeMode != TaskMode.LIKE_ONLY
                val allowLike = activeMode != TaskMode.FOLLOW_ONLY

                if (current.completedInSession >= current.maxTasksPerSession) {
                    // Mandatory 15-minute cooldown after 50 tasks before resuming the next cycle
                    log(
                        "INFO",
                        "PR SRY",
                        "Système",
                        "Limite de ${current.maxTasksPerSession} tâches atteinte — pause de 15 minutes avant reprise.",
                    )
                    onToast("50 tâches atteintes : pause de 15 min")
                    for (sec in BATCH_COOLDOWN_SECONDS downTo 1) {
                        _state.update {
                            it.copy(
                                phase = RunnerPhase.BATCH_COOLDOWN,
                                batchRestRemainingSeconds = sec,
                                lastDetail = "Reprise auto dans ${formatCountdownMmSs(sec)}",
                                currentTargetUrl = "",
                            )
                        }
                        delay(1000)
                    }
                    val nextCycle = _state.value.cycleNumber + 1
                    _state.update {
                        it.copy(
                            completedInSession = 0,
                            cycleNumber = nextCycle,
                            batchRestRemainingSeconds = 0,
                            phase = RunnerPhase.SELECTING_TASK,
                            lastDetail = "Reprise cycle #$nextCycle (0/${it.maxTasksPerSession})",
                        )
                    }
                    val resetPrView = acc.getWebView(SiteTarget.PR_SOCIAL)
                    if (resetPrView != null) {
                        evalRaw(resetPrView, "window.__pbScroll = 0; window.__pbWaitInProgress = 0;")
                    }
                    log("INFO", "PR SRY", "Système", "Pause de 15 min terminée — lancement du cycle #$nextCycle.")
                    continue
                }

                val prView = acc.getWebView(SiteTarget.PR_SOCIAL)
                val igView = acc.getWebView(SiteTarget.INSTAGRAM)
                if (prView == null || igView == null) {
                    updatePhase(RunnerPhase.PAUSED, "En attente du navigateur...")
                    delay(1500)
                    continue
                }

                // Sync live mode flags into PR.SOCIAL page context
                evalRaw(
                    prView,
                    "window.__pbAllowFollow = ${if (allowFollow) 1 else 0}; " +
                        "window.__pbAllowLike = ${if (allowLike) 1 else 0}; " +
                        "window.__pbSkipContinue = ${if (skipContinue) 1 else 0};"
                )

                // STEP 1: Fast scan & priority selection on PR.SOCIAL
                val searchLabel = when (activeMode) {
                    TaskMode.FOLLOW_ONLY -> "Recherche Abonnement..."
                    TaskMode.LIKE_ONLY -> "Recherche J'aime..."
                    TaskMode.FOLLOW_THEN_LIKE -> "Recherche tâche prioritaire..."
                }
                updatePhase(RunnerPhase.SELECTING_TASK, searchLabel)
                acc.switchVisibleSite(SiteTarget.PR_SOCIAL)
                val selectRes = evalScriptJson(prView, "auto_select.js")
                val selectCode = selectRes?.optString("r", "none") ?: "none"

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
                    "closed" -> {
                        delay(450)
                        continue
                    }
                    "scrolled" -> {
                        delay(450)
                        continue
                    }
                    "next" -> {
                        delay(900)
                        continue
                    }
                    "none" -> {
                        evalRaw(prView, "window.__pbScroll = 0; window.__pbTried = {}; window.__pbSorted = 0; window.__pbWaitInProgress = 0;")
                        updatePhase(RunnerPhase.NO_TASKS, "Aucune tâche · actualisation en cours...")
                        val prTokenBeforeReload = prPageLoadToken
                        acc.loadUrl(SiteTarget.PR_SOCIAL, SiteTarget.PR_SOCIAL.homeUrl)
                        var waitedPr = 0
                        while (prPageLoadToken == prTokenBeforeReload && waitedPr < 6_000) {
                            delay(350)
                            waitedPr += 350
                        }
                        // Allow React task list to hydrate cleanly after reload
                        delay(1600)
                        refreshPrStats()
                        continue
                    }
                    "clicked", "continue" -> {
                        val kind = selectRes?.optString("k", if (allowLike && !allowFollow) "like" else "follow") ?: "follow"
                        val isNew = selectRes?.optBoolean("isNew", false) == true
                        _state.update { it.copy(currentTaskKind = kind) }
                        val tag = if (isNew) "nouvelle priorité" else selectCode
                        log("LOG", "auto_select", "PR.SOCIAL", "Tâche sélectionnée ($tag · $kind)")
                        delay(900)
                    }
                }

                // STEP 2: Analyze opened task panel
                updatePhase(RunnerPhase.OPENING_PANEL, "Lecture de la fiche PR.SOCIAL...")
                var panelRes = evalScriptJson(prView, "auto_panel.js")
                var panelCode = panelRes?.optString("r", "next") ?: "next"

                if (panelCode == "waiting") {
                    delay(1500)
                    panelRes = evalScriptJson(prView, "auto_panel.js")
                    panelCode = panelRes?.optString("r", "next") ?: "next"
                }

                when (panelCode) {
                    "skipped" -> {
                        skipContinue = true
                        _state.update { it.copy(skippedInSession = it.skippedInSession + 1, lastDetail = "Tâche ignorée") }
                        log("INFO", "auto_panel", "PR.SOCIAL", "Tâche non compatible ignorée/annulée.")
                        delay(1200)
                        skipContinue = false
                        continue
                    }
                    "next" -> {
                        delay(1000)
                        continue
                    }
                    "start" -> {
                        updatePhase(RunnerPhase.STARTING_TASK, "Clic sur Commencer...")
                        evalScriptJson(prView, "auto_start.js")
                        delay(1800)
                    }
                    "inprogress" -> {
                        // Already started: jump straight to finding the link
                    }
                }

                val taskKind = panelRes?.optString("k", _state.value.currentTaskKind) ?: _state.value.currentTaskKind
                _state.update { it.copy(currentTaskKind = taskKind) }

                // STEP 3: Extract Instagram URL from panel
                updatePhase(RunnerPhase.FINDING_LINK, "Extraction du lien Instagram...")
                var igUrl: String? = null
                for (attempt in 1..6) {
                    val linkRes = evalScriptJson(prView, "auto_link.js")
                    val linkCode = linkRes?.optString("r", "none") ?: "none"
                    when (linkCode) {
                        "link" -> {
                            igUrl = linkRes?.optString("u", "")?.takeIf { it.isNotBlank() }
                            break
                        }
                        "skipped" -> {
                            _state.update { it.copy(skippedInSession = it.skippedInSession + 1) }
                            log("INFO", "auto_link", "PR.SOCIAL", "Tâche ignorée lors de la recherche du lien.")
                            break
                        }
                        "waiting", "none" -> delay(1600)
                    }
                }

                if (igUrl == null) {
                    _state.update { it.copy(skippedInSession = it.skippedInSession + 1, lastDetail = "Lien IG introuvable") }
                    log("WARN", "auto_link", "PR.SOCIAL", "Aucun lien Instagram trouvé sur la fiche.")
                    delay(1400)
                    continue
                }

                // Strictly validate extracted URL against our DomainWhitelist!
                val verdict = DomainWhitelist.validateUrl(igUrl)
                if (!verdict.isAllowed || verdict.matchedSite != SiteTarget.INSTAGRAM) {
                    onBlockedExternal(SiteTarget.PR_SOCIAL, verdict.host, "Lien extrait hors instagram.com")
                    _state.update { it.copy(skippedInSession = it.skippedInSession + 1) }
                    delay(1200)
                    continue
                }

                // STEP 4: Load URL in Instagram WebView
                updatePhase(RunnerPhase.LOADING_INSTAGRAM, "Chargement : ${igUrl.removePrefix("https://www.")}")
                _state.update { it.copy(currentTargetUrl = igUrl) }
                val tokenBeforeLoad = igPageLoadToken
                acc.switchVisibleSite(SiteTarget.INSTAGRAM)
                acc.loadUrl(SiteTarget.INSTAGRAM, igUrl)

                // Wait up to 12 seconds for onPageFinished
                var waited = 0
                while (igPageLoadToken == tokenBeforeLoad && waited < 12_000) {
                    delay(400)
                    waited += 400
                }
                // Extra settle time for React SPA hydration
                delay(2800)

                // STEP 5: Execute Follow or Like action on Instagram
                updatePhase(
                    RunnerPhase.EXECUTING_IG_ACTION,
                    if (taskKind == "like") "Exécution J'aime sur Instagram..." else "Exécution Abonnement sur Instagram...",
                )
                val actionScript = if (taskKind == "like") "ig_like.js" else "auto_ig_follow.js"
                val stateScript = if (taskKind == "like") "ig_like_state.js" else "auto_ig_state.js"
                val expectedConfirmed = if (taskKind == "like") "liked" else "following"

                val actionRes = evalScriptJson(igView, actionScript)
                val actionCode = actionRes?.optString("r", "notfound") ?: "notfound"
                val rateLimited = actionRes?.optBoolean("rate", false) == true

                if (rateLimited) {
                    log("ERROR", actionScript, "Instagram", "Limite Instagram détectée — pause sécurité 5 min.")
                    waitSafetyCooldown(RATE_LIMIT_COOLDOWN_SECONDS, "Limite IG · pause")
                    continue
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
                        continue
                    }
                    "clicked" -> {
                        log("LOG", actionScript, "Instagram", "Action effectuée ($taskKind), confirmation...")
                        updatePhase(RunnerPhase.CONFIRMING_IG_ACTION, "Vérification de l'état sur Instagram...")
                        delay(2000)
                        val confirmRes = evalScriptJson(igView, stateScript)
                        if (confirmRes?.optBoolean("rate", false) == true) {
                            log("ERROR", stateScript, "Instagram", "Limite détectée après clic — pause sécurité 5 min.")
                            waitSafetyCooldown(RATE_LIMIT_COOLDOWN_SECONDS, "Limite IG · pause")
                            continue
                        }
                        val confirmedState = confirmRes?.optString("r", "unknown") ?: "unknown"
                        log("INFO", stateScript, "Instagram", "État confirmé : $confirmedState")
                        if (confirmedState != expectedConfirmed) {
                            delay(1500)
                        }
                    }
                    "already" -> {
                        log("INFO", actionScript, "Instagram", "Action déjà effectuée ($taskKind).")
                    }
                    else -> {
                        log("WARN", actionScript, "Instagram", "Bouton introuvable ($actionCode) — vérification ignorée.")
                        _state.update { it.copy(skippedInSession = it.skippedInSession + 1) }
                        acc.switchVisibleSite(SiteTarget.PR_SOCIAL)
                        delay(1500)
                        continue
                    }
                }

                // STEP 6: Return to PR.SOCIAL and click Vérifier
                updatePhase(RunnerPhase.VERIFYING_PR, "Validation de la tâche sur PR.SOCIAL...")
                acc.switchVisibleSite(SiteTarget.PR_SOCIAL)
                delay(1000)

                var verified = false
                for (attempt in 1..3) {
                    val verifyRes = evalScriptJson(prView, "auto_verify.js")
                    val vCode = verifyRes?.optString("r", "none") ?: "none"
                    when (vCode) {
                        "verified" -> {
                            verified = true
                            break
                        }
                        "resumed" -> delay(1400)
                        else -> delay(1000)
                    }
                }

                evalRaw(prView, "window.__pbWaitInProgress = 0;")

                if (verified) {
                    _state.update {
                        it.copy(
                            completedInSession = it.completedInSession + 1,
                            completedTotal = it.completedTotal + 1,
                            lastDetail = "Cycle #${it.cycleNumber} · ${it.completedInSession + 1}/${it.maxTasksPerSession} validée",
                            currentTargetUrl = "",
                        )
                    }
                    log("INFO", "auto_verify", "PR.SOCIAL", "Tâche validée ! Cycle #${_state.value.cycleNumber} : ${_state.value.completedInSession}/${_state.value.maxTasksPerSession}")
                    refreshPrStats()
                } else {
                    _state.update {
                        it.copy(
                            errorsInSession = it.errorsInSession + 1,
                            lastDetail = "Bouton Vérifier introuvable",
                            currentTargetUrl = "",
                        )
                    }
                    log("WARN", "auto_verify", "PR.SOCIAL", "Impossible de valider automatiquement cette fiche.")
                }

                // Cooldown before next cycle
                val waitSecs = _state.value.cooldownSeconds
                for (sec in waitSecs downTo 1) {
                    updatePhase(RunnerPhase.COOLDOWN, "Prochaine tâche dans ${sec}s...")
                    delay(1000)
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

    private suspend fun waitSafetyCooldown(seconds: Int, prefix: String) {
        for (sec in seconds downTo 1) {
            _state.update {
                it.copy(
                    phase = RunnerPhase.RATE_LIMITED,
                    batchRestRemainingSeconds = sec,
                    lastDetail = "$prefix ${formatCountdownMmSs(sec)}",
                    currentTargetUrl = "",
                )
            }
            delay(1000)
        }
        _state.update { it.copy(batchRestRemainingSeconds = 0) }
    }

    private fun updatePhase(phase: RunnerPhase, detail: String) {
        _state.update { it.copy(phase = phase, lastDetail = detail) }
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

    companion object {
        const val BATCH_TASK_LIMIT = 50
        const val BATCH_COOLDOWN_SECONDS = 15 * 60 // 15 minutes
        const val RATE_LIMIT_COOLDOWN_SECONDS = 5 * 60 // 5 minutes safety cooldown

        fun formatCountdownMmSs(totalSeconds: Int): String {
            val safe = totalSeconds.coerceAtLeast(0)
            val mins = safe / 60
            val secs = safe % 60
            return "%02d:%02d".format(mins, secs)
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
