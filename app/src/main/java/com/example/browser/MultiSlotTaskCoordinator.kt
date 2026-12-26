package com.example.browser

import com.example.data.BrowserSlot
import com.example.domain.SiteTarget
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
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

interface SlotCookieGateway {
    fun getPrCookie(slot: BrowserSlot): String
    fun getIgCookie(slot: BrowserSlot): String
    fun onCookiesUpdated(slot: BrowserSlot, site: SiteTarget, updatedCookie: String)
    fun onSessionExpired(slot: BrowserSlot, site: SiteTarget, reason: String)
}

/**
 * Orchestrates 1, 2, or all 3 separated browser slots (PRINCIPAL, MULTI_1, MULTI_2)
 * simultaneously via pure HTTP/JSON workers on a shared Dispatcher, avoiding extra
 * WebView processes so 3 concurrent accounts stay light and stable on 6 GB RAM phones.
 */
class MultiSlotTaskCoordinator(
    private val scope: CoroutineScope,
    private val apiClient: PythonApiClient,
    private val cookieGateway: SlotCookieGateway,
    private val log: (level: String, source: String, site: String, message: String) -> Unit,
    private val onToast: (String) -> Unit,
    private val onCycleCompletedNotification: ((BrowserSlot, Int) -> Unit)? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val _slotStates = MutableStateFlow(
        BrowserSlot.entries.associateWith { AutoRunnerState(lastDetail = defaultDetailFor(it)) }
    )
    val slotStates: StateFlow<Map<BrowserSlot, AutoRunnerState>> = _slotStates.asStateFlow()

    private val _runningSlots = MutableStateFlow<Set<BrowserSlot>>(emptySet())
    val runningSlots: StateFlow<Set<BrowserSlot>> = _runningSlots.asStateFlow()

    private val jobs = mutableMapOf<BrowserSlot, Job>()
    private val trackers = BrowserSlot.entries.associateWith { PrSmartSessionTracker() }
    private val pausedFlows = BrowserSlot.entries.associateWith { MutableStateFlow(false) }

    private var sharedMode: TaskMode = TaskMode.FOLLOW_THEN_LIKE
    private var sharedCooldownSeconds: Int = 6
    private var sharedVibrationEnabled: Boolean = false
    private var nightEnabled: Boolean = false
    private var nightActive: Boolean = false
    private var nightLabel: String = "Désactivé"

    fun stateFor(slot: BrowserSlot): AutoRunnerState =
        _slotStates.value[slot] ?: AutoRunnerState(lastDetail = defaultDetailFor(slot))

    fun setMode(mode: TaskMode) {
        sharedMode = mode
        updateAllSlotStates { it.copy(mode = mode) }
    }

    fun setCooldownSeconds(seconds: Int) {
        sharedCooldownSeconds = seconds.coerceIn(6, 30)
        updateAllSlotStates { it.copy(cooldownSeconds = sharedCooldownSeconds) }
    }

    fun setVibrationEnabled(enabled: Boolean) {
        sharedVibrationEnabled = enabled
        updateAllSlotStates { it.copy(vibrationEnabled = enabled) }
    }

    fun setNightModeStatus(enabled: Boolean, active: Boolean, label: String) {
        nightEnabled = enabled
        nightActive = active
        nightLabel = label
        val targetBatch = if (active) {
            AutoTaskEngine.NIGHT_CYCLE_TOTAL_TASKS
        } else {
            AutoTaskEngine.CYCLE_TOTAL_TASKS
        }
        updateAllSlotStates { st ->
            st.copy(
                nightModeEnabled = enabled,
                isNightModeActive = active,
                nightStatusLabel = label,
                maxTasksPerSession = if (st.isRunning || active) targetBatch else st.maxTasksPerSession,
            )
        }
    }

    fun onSlotCookieUpdated(slot: BrowserSlot) {
        trackers[slot]?.clearAll()
        updateSlotState(slot) { st ->
            st.copy(
                igShieldRemainingSeconds = 0,
                igShieldReason = "",
                followReviewRemainingSeconds = 0,
                phase = if (st.phase == RunnerPhase.NEEDS_LOGIN) RunnerPhase.IDLE else st.phase,
            )
        }
    }

    fun startSlot(slot: BrowserSlot): Boolean {
        if (jobs[slot]?.isActive == true) return true
        val prCookie = cookieGateway.getPrCookie(slot)
        val igCookie = cookieGateway.getIgCookie(slot)
        if (prCookie.isBlank() || igCookie.isBlank()) {
            val missing = if (prCookie.isBlank()) "PR.SOCIAL" else "Instagram"
            onToast("${slot.shortLabel} : cookie $missing manquant")
            return false
        }

        pausedFlows[slot]?.value = false
        val job = scope.launch(ioDispatcher) {
            try {
                runWorkerLoop(slot)
            } catch (_: CancellationException) {
                pausedFlows[slot]?.value = false
                updateSlotState(slot) { st ->
                    if (st.isRunning) {
                        st.copy(
                            isRunning = false,
                            isPaused = false,
                            phase = RunnerPhase.IDLE,
                            batchRestRemainingSeconds = 0,
                            pauseReason = "",
                            lastDetail = "Arrêté (${slot.shortLabel})",
                        )
                    } else st
                }
            } finally {
                pausedFlows[slot]?.value = false
                syncRunningSet(slot, running = false)
            }
        }
        jobs[slot] = job
        syncRunningSet(slot, running = true)
        return true
    }

    fun startSlots(slots: Collection<BrowserSlot>): List<BrowserSlot> {
        val started = mutableListOf<BrowserSlot>()
        for (slot in slots.distinct()) {
            if (startSlot(slot)) {
                started.add(slot)
            }
        }
        if (started.size > 1) {
            log(
                "INFO",
                "Multi-Chrome",
                "Système",
                "🚀 Lancement simultané de ${started.size} navigateurs isolés : ${started.joinToString(", ") { it.shortLabel }} (moteur HTTP léger).",
            )
        }
        return started
    }

    fun stopSlot(slot: BrowserSlot, reason: String = "Arrêté par l'utilisateur") {
        jobs.remove(slot)?.cancel()
        pausedFlows[slot]?.value = false
        updateSlotState(slot) { st ->
            st.copy(
                isRunning = false,
                isPaused = false,
                phase = RunnerPhase.IDLE,
                batchRestRemainingSeconds = 0,
                pauseReason = "",
                lastDetail = reason,
            )
        }
        syncRunningSet(slot, running = false)
    }

    fun stopAll(reason: String = "Arrêté par l'utilisateur") {
        BrowserSlot.entries.forEach { slot ->
            jobs.remove(slot)?.cancel()
            pausedFlows[slot]?.value = false
            updateSlotState(slot) { st ->
                if (st.isRunning) {
                    st.copy(
                        isRunning = false,
                        isPaused = false,
                        phase = RunnerPhase.IDLE,
                        batchRestRemainingSeconds = 0,
                        pauseReason = "",
                        lastDetail = reason,
                    )
                } else st
            }
        }
        _runningSlots.value = emptySet()
    }

    fun togglePauseSlot(slot: BrowserSlot) {
        val st = stateFor(slot)
        if (!st.isRunning) return
        val nextPaused = !st.isPaused
        pausedFlows[slot]?.value = nextPaused
        updateSlotState(slot) { cur ->
            cur.copy(
                isPaused = nextPaused,
                phase = if (nextPaused) RunnerPhase.PAUSED else RunnerPhase.SELECTING_TASK,
                lastDetail = if (nextPaused) "En pause (${slot.shortLabel})" else "Reprise (${slot.shortLabel})",
            )
        }
    }

    fun togglePauseAll() {
        val running = _runningSlots.value
        if (running.isEmpty()) return
        val anyUnpaused = running.any { !stateFor(it).isPaused }
        for (slot in running) {
            pausedFlows[slot]?.value = anyUnpaused
            updateSlotState(slot) { cur ->
                cur.copy(
                    isPaused = anyUnpaused,
                    phase = if (anyUnpaused) RunnerPhase.PAUSED else RunnerPhase.SELECTING_TASK,
                    lastDetail = if (anyUnpaused) "En pause" else "Reprise des tâches",
                )
            }
        }
    }

    private suspend fun runWorkerLoop(slot: BrowserSlot) {
        val tracker = trackers.getValue(slot)
        var prCookie = cookieGateway.getPrCookie(slot)
        var igCookie = cookieGateway.getIgCookie(slot)
        val initialBatchLimit = if (nightActive) {
            AutoTaskEngine.NIGHT_CYCLE_TOTAL_TASKS
        } else {
            AutoTaskEngine.CYCLE_TOTAL_TASKS
        }

        updateSlotState(slot) { cur ->
            cur.copy(
                isRunning = true,
                isPaused = false,
                phase = RunnerPhase.CHECKING_STATS,
                mode = sharedMode,
                cooldownSeconds = sharedCooldownSeconds,
                vibrationEnabled = sharedVibrationEnabled,
                nightModeEnabled = nightEnabled,
                isNightModeActive = nightActive,
                nightStatusLabel = nightLabel,
                maxTasksPerSession = initialBatchLimit,
                completedInSession = 0,
                batchRestRemainingSeconds = 0,
                pauseReason = "",
                lastDetail = "${slot.shortLabel} · Synchronisation HTTP...",
            )
        }

        log(
            "INFO",
            "PythonJSON",
            slot.shortLabel,
            "⚡ Moteur léger activé sur ${slot.displayName} (cookies isolés · faible RAM).",
        )

        val (initialStats, statsExpired) = apiClient.fetchPrSummaryStats(prCookie)
        if (statsExpired) {
            handleSlotExpired(slot, SiteTarget.PR_SOCIAL, "Session PR.SOCIAL expirée au démarrage")
            return
        }
        if (initialStats != null) {
            applySnapshotStats(slot, initialStats, setAsBaseline = true)
        }

        var tasksSinceStatsSync = 0
        while (currentCoroutineContext().isActive) {
            awaitIfPaused(slot)
            prCookie = cookieGateway.getPrCookie(slot).ifBlank { prCookie }
            igCookie = cookieGateway.getIgCookie(slot).ifBlank { igCookie }

            if (prCookie.isBlank()) {
                handleSlotExpired(slot, SiteTarget.PR_SOCIAL, "Cookie PR.SOCIAL manquant")
                return
            }
            if (igCookie.isBlank()) {
                handleSlotExpired(slot, SiteTarget.INSTAGRAM, "Cookie Instagram manquant")
                return
            }

            // Respect IG Shield if active
            val shieldRem = tracker.igShieldRemainingSeconds()
            if (shieldRem > 0) {
                waitSlotCooldown(
                    slot = slot,
                    seconds = shieldRem.coerceAtMost(AutoTaskEngine.RATE_LIMIT_COOLDOWN_SECONDS * 2),
                    phase = RunnerPhase.RATE_LIMITED,
                    prefix = "${slot.shortLabel} · Bouclier IG",
                    reason = "Protection IG active (${tracker.igShieldReason})",
                )
                continue
            }

            updateSlotState(slot) {
                it.copy(
                    phase = RunnerPhase.SELECTING_TASK,
                    igShieldRemainingSeconds = tracker.igShieldRemainingSeconds(),
                    followReviewRemainingSeconds = tracker.followReviewRemainingSeconds(),
                    lastDetail = "${slot.shortLabel} · Recherche de tâche IG...",
                )
            }

            when (val fetch = apiClient.fetchPrTasks(prCookie)) {
                is PrTasksFetchResult.SessionExpired -> {
                    handleSlotExpired(slot, SiteTarget.PR_SOCIAL, fetch.reason)
                    return
                }
                is PrTasksFetchResult.RateLimited -> {
                    tracker.engagePrRateLimit(fetch.waitSeconds)
                    waitSlotCooldown(
                        slot = slot,
                        seconds = fetch.waitSeconds,
                        phase = RunnerPhase.RATE_LIMITED,
                        prefix = "${slot.shortLabel} · Limite PR",
                        reason = fetch.reason,
                    )
                    continue
                }
                is PrTasksFetchResult.NetworkError -> {
                    updateSlotState(slot) {
                        it.copy(
                            errorsInSession = it.errorsInSession + 1,
                            lastDetail = "${slot.shortLabel} · Réseau: ${fetch.message.take(40)}",
                        )
                    }
                    delay(EMPTY_REFRESH_DELAY_MS)
                    continue
                }
                is PrTasksFetchResult.Success -> {
                    if (fetch.updatedPrCookie.isNotBlank() && fetch.updatedPrCookie != prCookie) {
                        prCookie = fetch.updatedPrCookie
                        cookieGateway.onCookiesUpdated(slot, SiteTarget.PR_SOCIAL, prCookie)
                    }
                    fetch.stats?.let { applySnapshotStats(slot, it, setAsBaseline = false) }

                    // Honor Instagram/generic PR pause banner if not belonging to unrelated networks
                    val pauseHint = fetch.pauseHint
                    if (!pauseHint.isNullOrBlank() &&
                        !AutoTaskEngine.isPauseForOtherPlatform(pauseHint, fetch.pausePlatform)
                    ) {
                        val rawSecs = fetch.pauseSeconds ?: AutoTaskEngine.RATE_LIMIT_COOLDOWN_SECONDS
                        val safeSecs = AutoTaskEngine.computeAntiBanPauseSeconds(rawSecs)
                        log(
                            "WARN",
                            "PythonJSON",
                            slot.shortLabel,
                            "⏸️ Pause PR.SOCIAL détectée ($pauseHint) -> attente ${safeSecs / 60} min.",
                        )
                        waitSlotCooldown(
                            slot = slot,
                            seconds = safeSecs,
                            phase = RunnerPhase.RATE_LIMITED,
                            prefix = "${slot.shortLabel} · Pause PR",
                            reason = pauseHint,
                        )
                        continue
                    }

                    val activeExcluded = tracker.activeTaskKeys()
                    val candidate = pickCandidateTask(
                        tasks = fetch.tasks,
                        mode = stateFor(slot).mode,
                        followPaused = tracker.isFollowReviewPaused(),
                        excludedIds = activeExcluded,
                    )

                    if (candidate == null) {
                        updateSlotState(slot) {
                            it.copy(
                                phase = RunnerPhase.NO_TASKS,
                                lastDetail = "${slot.shortLabel} · Aucune tâche dispo (refresh 3s)",
                            )
                        }
                        delay(EMPTY_REFRESH_DELAY_MS)
                        continue
                    }

                    tracker.rememberTaskKey(candidate.id)
                    updateSlotState(slot) {
                        it.copy(
                            phase = RunnerPhase.STARTING_TASK,
                            currentTaskKind = candidate.kind,
                            currentTargetUrl = candidate.targetUrl,
                            lastDetail = "${slot.shortLabel} · Tâche #${candidate.id} (${candidate.kind})",
                        )
                    }

                    val resolvedUrl = when (val startRes = apiClient.startPrTask(candidate.id, prCookie)) {
                        is PrStartResult.SessionExpired -> {
                            handleSlotExpired(slot, SiteTarget.PR_SOCIAL, startRes.reason)
                            return
                        }
                        is PrStartResult.RateLimited -> {
                            waitSlotCooldown(
                                slot = slot,
                                seconds = startRes.waitSeconds,
                                phase = RunnerPhase.RATE_LIMITED,
                                prefix = "${slot.shortLabel} · Limite PR",
                                reason = startRes.reason,
                            )
                            continue
                        }
                        is PrStartResult.Unavailable -> {
                            updateSlotState(slot) { it.copy(skippedInSession = it.skippedInSession + 1) }
                            delay(800L)
                            continue
                        }
                        is PrStartResult.Failed -> {
                            updateSlotState(slot) { it.copy(errorsInSession = it.errorsInSession + 1) }
                            delay(1_200L)
                            continue
                        }
                        is PrStartResult.Started -> {
                            if (startRes.updatedPrCookie.isNotBlank() && startRes.updatedPrCookie != prCookie) {
                                prCookie = startRes.updatedPrCookie
                                cookieGateway.onCookiesUpdated(slot, SiteTarget.PR_SOCIAL, prCookie)
                            }
                            startRes.taskUrl?.takeIf { it.isNotBlank() } ?: candidate.targetUrl
                        }
                    }

                    if (resolvedUrl.isBlank() || AutoTaskEngine.isBlockedTargetInstagramUrl(resolvedUrl)) {
                        apiClient.cancelPrTask(candidate.id, prCookie)
                        updateSlotState(slot) { it.copy(skippedInSession = it.skippedInSession + 1) }
                        delay(800L)
                        continue
                    }

                    updateSlotState(slot) {
                        it.copy(
                            phase = RunnerPhase.EXECUTING_IG_ACTION,
                            currentTargetUrl = resolvedUrl,
                            lastDetail = "${slot.shortLabel} · Action IG (${candidate.kind})...",
                        )
                    }

                    val igRes = if (candidate.kind == "like") {
                        apiClient.executeIgLike(resolvedUrl, igCookie)
                    } else {
                        apiClient.executeIgFollow(resolvedUrl, igCookie)
                    }

                    when (igRes) {
                        is IgActionResult.SessionExpired -> {
                            handleSlotExpired(slot, SiteTarget.INSTAGRAM, igRes.reason)
                            return
                        }
                        is IgActionResult.ShieldTriggered -> {
                            val shieldSecs = tracker.engageIgShield(
                                igRes.blockKind,
                                explicitSeconds = igRes.retryAfterSeconds,
                            )
                            log(
                                "ERROR",
                                "PythonJSON",
                                slot.shortLabel,
                                "🛡️ ${igRes.detail} — pause ${shieldSecs / 60} min.",
                            )
                            waitSlotCooldown(
                                slot = slot,
                                seconds = shieldSecs.coerceAtMost(AutoTaskEngine.RATE_LIMIT_COOLDOWN_SECONDS * 3),
                                phase = RunnerPhase.RATE_LIMITED,
                                prefix = "${slot.shortLabel} · Bouclier IG",
                                reason = igRes.detail,
                            )
                            continue
                        }
                        is IgActionResult.Unavailable -> {
                            apiClient.cancelPrTask(candidate.id, prCookie)
                            updateSlotState(slot) { it.copy(skippedInSession = it.skippedInSession + 1) }
                            delay(800L)
                            continue
                        }
                        is IgActionResult.Failed -> {
                            updateSlotState(slot) { it.copy(errorsInSession = it.errorsInSession + 1) }
                            delay(1_500L)
                            continue
                        }
                        is IgActionResult.Success -> {
                            if (igRes.updatedIgCookie.isNotBlank() && igRes.updatedIgCookie != igCookie) {
                                igCookie = igRes.updatedIgCookie
                                cookieGateway.onCookiesUpdated(slot, SiteTarget.INSTAGRAM, igCookie)
                            }
                            log("INFO", "PythonJSON", slot.shortLabel, "${igRes.detail} — attente 3s...")
                        }
                    }

                    // Mandatory 3 seconds pause before verifying on PR.SOCIAL (reduces rejections)
                    updateSlotState(slot) {
                        it.copy(
                            phase = RunnerPhase.VERIFYING_PR,
                            lastDetail = "${slot.shortLabel} · Attente 3s avant validation...",
                        )
                    }
                    delay(POST_ACTION_VERIFY_WAIT_MS)
                    awaitIfPaused(slot)

                    var verifyAttempts = 0
                    var verifiedOk = false
                    while (verifyAttempts < 2 && currentCoroutineContext().isActive) {
                        verifyAttempts++
                        when (val checkRes = apiClient.checkPrTask(candidate.id, prCookie)) {
                            is PrCheckResult.Verified -> {
                                if (checkRes.updatedPrCookie.isNotBlank() && checkRes.updatedPrCookie != prCookie) {
                                    prCookie = checkRes.updatedPrCookie
                                    cookieGateway.onCookiesUpdated(slot, SiteTarget.PR_SOCIAL, prCookie)
                                }
                                verifiedOk = true
                                break
                            }
                            is PrCheckResult.TooFast -> {
                                if (checkRes.updatedPrCookie.isNotBlank() && checkRes.updatedPrCookie != prCookie) {
                                    prCookie = checkRes.updatedPrCookie
                                    cookieGateway.onCookiesUpdated(slot, SiteTarget.PR_SOCIAL, prCookie)
                                }
                                delay(checkRes.waitSeconds.coerceIn(2, 12) * 1000L)
                            }
                            is PrCheckResult.FollowReviewLock -> {
                                tracker.pauseFollowsForReview()
                                log(
                                    "WARN",
                                    "PythonJSON",
                                    slot.shortLabel,
                                    "⏳ Abonnements PR en révision (${checkRes.message}) — bascule sur J'aime.",
                                )
                                break
                            }
                            is PrCheckResult.TargetUnavailable -> {
                                apiClient.cancelPrTask(candidate.id, prCookie)
                                break
                            }
                            is PrCheckResult.RateLimited -> {
                                waitSlotCooldown(
                                    slot = slot,
                                    seconds = checkRes.waitSeconds,
                                    phase = RunnerPhase.RATE_LIMITED,
                                    prefix = "${slot.shortLabel} · Limite PR",
                                    reason = checkRes.reason,
                                )
                                break
                            }
                            is PrCheckResult.SessionExpired -> {
                                handleSlotExpired(slot, SiteTarget.PR_SOCIAL, checkRes.reason)
                                return
                            }
                            is PrCheckResult.NotCompleted -> {
                                updateSlotState(slot) { it.copy(skippedInSession = it.skippedInSession + 1) }
                                break
                            }
                        }
                    }

                    if (verifiedOk) {
                        tasksSinceStatsSync++
                        var completedNow = 0
                        var cycleNow = 1
                        var targetBatchNow = initialBatchLimit
                        updateSlotState(slot) { cur ->
                            val nextCompleted = cur.completedInSession + 1
                            completedNow = nextCompleted
                            cycleNow = cur.cycleNumber
                            targetBatchNow = if (nightActive) {
                                AutoTaskEngine.NIGHT_CYCLE_TOTAL_TASKS
                            } else {
                                AutoTaskEngine.CYCLE_TOTAL_TASKS
                            }
                            cur.copy(
                                completedInSession = nextCompleted,
                                completedTotal = cur.completedTotal + 1,
                                tasksSinceLastPrPause = cur.tasksSinceLastPrPause + 1,
                                maxTasksPerSession = targetBatchNow,
                                lastDetail = "${slot.shortLabel} · Validée ($completedNow/$targetBatchNow)",
                            )
                        }
                        log(
                            "INFO",
                            "PythonJSON",
                            slot.shortLabel,
                            "✅ Tâche #${candidate.id} validée ($completedNow/$targetBatchNow).",
                        )

                        if (tasksSinceStatsSync >= AutoTaskEngine.MY_TASKS_SYNC_INTERVAL) {
                            tasksSinceStatsSync = 0
                            val (syncStats, _) = apiClient.fetchPrSummaryStats(prCookie)
                            if (syncStats != null) {
                                applySnapshotStats(slot, syncStats, setAsBaseline = false)
                            }
                        }

                        if (completedNow >= targetBatchNow) {
                            val restSecs = if (nightActive) {
                                AutoTaskEngine.NIGHT_BATCH_COOLDOWN_SECONDS
                            } else {
                                AutoTaskEngine.BATCH_COOLDOWN_SECONDS
                            }
                            log(
                                "INFO",
                                "PythonJSON",
                                slot.shortLabel,
                                "🎯 Cycle #$cycleNow terminé ($completedNow tâches) — pause ${restSecs / 60} min.",
                            )
                            onCycleCompletedNotification?.invoke(slot, completedNow)
                            waitSlotCooldown(
                                slot = slot,
                                seconds = restSecs,
                                phase = RunnerPhase.BATCH_COOLDOWN,
                                prefix = "${slot.shortLabel} · Pause cycle",
                                reason = "Pause automatique entre cycles (${restSecs / 60} min).",
                            )
                            updateSlotState(slot) { cur ->
                                cur.copy(
                                    completedInSession = 0,
                                    cycleNumber = cur.cycleNumber + 1,
                                    batchRestRemainingSeconds = 0,
                                    pauseReason = "",
                                )
                            }
                            continue
                        }
                    }

                    // Inter-task safety delay
                    val stepDelaySecs = stateFor(slot).cooldownSeconds.coerceIn(3, 30)
                    waitSlotCooldown(
                        slot = slot,
                        seconds = stepDelaySecs,
                        phase = RunnerPhase.COOLDOWN,
                        prefix = "${slot.shortLabel} · Pause",
                        reason = "",
                    )
                }
            }
        }
    }

    private fun pickCandidateTask(
        tasks: List<PrTaskItem>,
        mode: TaskMode,
        followPaused: Boolean,
        excludedIds: Set<String>,
    ): PrTaskItem? {
        val eligible = tasks.filter { task ->
            task.id !in excludedIds &&
                task.platform == "instagram" &&
                task.kind != "other"
        }
        if (eligible.isEmpty()) return null
        return when (mode) {
            TaskMode.FOLLOW_ONLY -> {
                if (followPaused) null else eligible.firstOrNull { it.kind == "follow" }
            }
            TaskMode.LIKE_ONLY -> eligible.firstOrNull { it.kind == "like" }
            TaskMode.FOLLOW_THEN_LIKE -> {
                if (followPaused) {
                    eligible.firstOrNull { it.kind == "like" }
                } else {
                    eligible.firstOrNull { it.kind == "follow" } ?: eligible.firstOrNull { it.kind == "like" }
                }
            }
        }
    }

    private fun handleSlotExpired(slot: BrowserSlot, site: SiteTarget, reason: String) {
        log(
            "WARN",
            "PythonJSON",
            slot.shortLabel,
            "🔑 Session ${site.displayName} expirée dans ${slot.shortLabel} ($reason) — autres navigateurs maintenus.",
        )
        updateSlotState(slot) { cur ->
            cur.copy(
                isRunning = false,
                isPaused = false,
                phase = RunnerPhase.NEEDS_LOGIN,
                batchRestRemainingSeconds = 0,
                pauseReason = reason,
                lastDetail = "${site.displayName} expiré — à recoller",
            )
        }
        syncRunningSet(slot, running = false)
        cookieGateway.onSessionExpired(slot, site, reason)
    }

    private suspend fun waitSlotCooldown(
        slot: BrowserSlot,
        seconds: Int,
        phase: RunnerPhase,
        prefix: String,
        reason: String,
    ) {
        val safe = seconds.coerceAtLeast(1)
        for (rem in safe downTo 1) {
            awaitIfPaused(slot)
            if (!currentCoroutineContext().isActive) return
            updateSlotState(slot) { cur ->
                cur.copy(
                    phase = phase,
                    batchRestRemainingSeconds = if (phase == RunnerPhase.COOLDOWN) 0 else rem,
                    pauseReason = reason,
                    igShieldRemainingSeconds = trackers[slot]?.igShieldRemainingSeconds() ?: 0,
                    followReviewRemainingSeconds = trackers[slot]?.followReviewRemainingSeconds() ?: 0,
                    lastDetail = "$prefix ${AutoTaskEngine.formatCountdownMmSs(rem)}",
                )
            }
            delay(1_000L)
        }
        updateSlotState(slot) { cur ->
            cur.copy(batchRestRemainingSeconds = 0, pauseReason = "")
        }
    }

    private suspend fun awaitIfPaused(slot: BrowserSlot) {
        val flow = pausedFlows[slot] ?: return
        if (flow.value) {
            flow.first { !it }
        }
    }

    private fun applySnapshotStats(
        slot: BrowserSlot,
        snap: PrStatsSnapshot,
        setAsBaseline: Boolean,
    ) {
        updateSlotState(slot) { current ->
            val prev = current.stats
            val nextBalance = snap.balance ?: prev.balance
            val nextInProgress = snap.inProgress ?: prev.inProgress
            val nextVerifying = snap.verifying ?: prev.verifying
            val nextRejected = snap.rejected ?: prev.rejected
            val nextValidated = snap.validated ?: prev.validated
            val nextTodayGain = snap.todayGain ?: prev.todayGain
            val nextTodayCount = snap.todayCount ?: prev.todayCount
            val nextPaidTotal = snap.paidTotal ?: prev.paidTotal
            val earnedMetric = nextPaidTotal ?: nextBalance ?: nextTodayGain

            val baseVal = if (setAsBaseline) (nextValidated ?: 0) else prev.baselineValidated
            val baseRej = if (setAsBaseline) (nextRejected ?: 0) else prev.baselineRejected
            val baseVerif = if (setAsBaseline) (nextVerifying ?: 0) else prev.baselineVerifying
            val baseEarn = if (setAsBaseline) (earnedMetric ?: 0.0) else prev.baselineEarned

            val sesVal = if (setAsBaseline) 0 else if (baseVal != null && nextValidated != null) {
                (nextValidated - baseVal).coerceAtLeast(0)
            } else prev.sessionValidated
            val sesVerifDelta = if (setAsBaseline) 0 else if (baseVerif != null && nextVerifying != null) {
                nextVerifying - baseVerif
            } else prev.sessionVerifyingDelta
            val sesRej = if (setAsBaseline) 0 else if (baseRej != null && nextRejected != null) {
                (nextRejected - baseRej).coerceAtLeast(0)
            } else prev.sessionRejected
            val sesEarn = if (setAsBaseline) 0.0 else if (baseEarn != null && earnedMetric != null) {
                (earnedMetric - baseEarn).coerceAtLeast(0.0)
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
                    lastHourCount = snap.lastHourCount ?: prev.lastHourCount,
                    baselineValidated = baseVal,
                    baselineRejected = baseRej,
                    baselineVerifying = baseVerif,
                    baselineEarned = baseEarn,
                    sessionValidated = sesVal,
                    sessionVerifyingDelta = sesVerifDelta,
                    sessionRejected = sesRej,
                    sessionEarned = sesEarn,
                    updatedAt = System.currentTimeMillis(),
                )
            )
        }
    }

    private fun updateSlotState(
        slot: BrowserSlot,
        transform: (AutoRunnerState) -> AutoRunnerState,
    ) {
        _slotStates.update { map ->
            val current = map[slot] ?: AutoRunnerState(lastDetail = defaultDetailFor(slot))
            map + (slot to transform(current))
        }
    }

    private fun updateAllSlotStates(transform: (AutoRunnerState) -> AutoRunnerState) {
        _slotStates.update { map ->
            map.mapValues { (_, st) -> transform(st) }
        }
    }

    private fun syncRunningSet(slot: BrowserSlot, running: Boolean) {
        _runningSlots.update { current ->
            if (running) current + slot else current - slot
        }
    }

    companion object {
        const val POST_ACTION_VERIFY_WAIT_MS = 3_000L
        const val EMPTY_REFRESH_DELAY_MS = 3_000L

        private fun defaultDetailFor(slot: BrowserSlot): String =
            "${slot.shortLabel} · Prêt (moteur léger)"
    }
}
