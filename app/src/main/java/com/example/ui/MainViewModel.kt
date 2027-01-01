package com.example.ui

import android.app.Application
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.webkit.CookieManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.browser.AdminSecurity
import com.example.browser.AutoRunnerState
import com.example.browser.AutoTaskEngine
import com.example.browser.DataSaverPolicy
import com.example.browser.HybridSlotBridge
import com.example.browser.MultiAccountDiagnosticReport
import com.example.browser.MultiAccountDiagnostics
import com.example.browser.MultiSlotIgScriptResult
import com.example.browser.MultiSlotIgWebViewRunner
import com.example.browser.MultiSlotTaskCoordinator
import com.example.browser.NetworkLatencyMonitor
import com.example.browser.NetworkLatencySnapshot
import com.example.browser.NetworkQuality
import com.example.browser.NightModeScheduler
import com.example.browser.PrTaskItem
import com.example.browser.PythonApiClient
import com.example.browser.SlotCookieGateway
import com.example.browser.TaskMode
import com.example.browser.UpdateAnnouncement
import com.example.browser.UpdateChecker
import com.example.browser.VerifySpeedMode
import com.example.browser.WebViewAccessor
import com.example.data.AppDatabase
import com.example.data.BrowserSlot
import com.example.data.BrowserSlotStatus
import com.example.data.CookieAccountStore
import com.example.data.ExecutionLogEntity
import com.example.data.SavedCookieProfile
import com.example.data.ScriptEntity
import com.example.data.ScriptRepository
import com.example.data.SessionPreferences
import com.example.domain.DomainWhitelist
import com.example.domain.ScriptTarget
import com.example.domain.SiteTarget
import com.example.service.AutoRunnerForegroundService
import com.example.service.BubbleOverlayCommand
import com.example.service.BubbleOverlaySnapshot
import com.example.service.BubbleOverlayStateHub
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class MainTab {
    BROWSER,
    SCRIPTS,
    CONSOLE,
}

enum class LogFilter(val label: String) {
    ALL("Tout"),
    SCRIPTS("Scripts"),
    ERRORS("Erreurs"),
    BLOCKED("Bloqués"),
}

data class BlockedAttempt(
    val timestamp: Long = System.currentTimeMillis(),
    val sourceSite: SiteTarget,
    val blockedHost: String,
    val reason: String,
)

data class BrowserTabState(
    val currentUrl: String,
    val progress: Int = 0,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
)

data class ScriptRunEvent(
    val scriptId: Long,
    val scriptName: String,
    val targetSite: SiteTarget,
    val code: String,
)

data class MainUiState(
    val isPrSocialConnected: Boolean = false,
    val isInstagramConnected: Boolean = false,
    val isTiktokConnected: Boolean = false,
    val isBrowserUnlocked: Boolean = false,
    val activeLoginSheet: SiteTarget? = null,
    val activeMainTab: MainTab = MainTab.BROWSER,
    val activeBrowserSite: SiteTarget = SiteTarget.PR_SOCIAL,
    val prTabState: BrowserTabState = BrowserTabState(currentUrl = SiteTarget.PR_SOCIAL.homeUrl),
    val igTabState: BrowserTabState = BrowserTabState(currentUrl = SiteTarget.INSTAGRAM.homeUrl),
    val ttTabState: BrowserTabState = BrowserTabState(currentUrl = SiteTarget.TIKTOK.homeUrl),
    val lastBlockedBannerHost: String? = null,
    val blockedAttempts: List<BlockedAttempt> = emptyList(),
    val showBlockedSheet: Boolean = false,
    val showDisconnectDialog: Boolean = false,
    val editingScript: ScriptEntity? = null,
    val isEditorOpen: Boolean = false,
    val logFilter: LogFilter = LogFilter.ALL,
    val statusToast: String? = null,
    val quickScriptsExpanded: Boolean = false,
    val runnerPanelExpanded: Boolean = false,
    val bubbleEnabled: Boolean = true,
    val bubbleForceClassic: Boolean = false,
    val webViewSoftwareMode: Boolean = false,
    val dataSaverEnabled: Boolean = true,
    val dataSaverBlockedCount: Long = 0L,
    val nightModeEnabled: Boolean = false,
    val nightStatusLabel: String = "Désactivé",
    val isAdminUnlocked: Boolean = false,
    val showCreatorSupportBanner: Boolean = false,
    val availableUpdate: UpdateAnnouncement? = null,
    val isCheckingUpdate: Boolean = false,
    val updateFeedUrl: String = UpdateChecker.DEFAULT_FEED_URL,
    val autoUpdatePaused: Boolean = false,
    val showCookieManager: Boolean = false,
    val showMultiAccountLockedDialog: Boolean = false,
    val tiktokDesktopMode: Boolean = true,
    val showTikTokCookieDialog: Boolean = false,
    val tiktokCookieError: String? = null,
    val cookieManagerSite: SiteTarget = SiteTarget.INSTAGRAM,
    val savedCookieProfileCount: Int = 0,
    val activeBrowserSlot: BrowserSlot = BrowserSlot.PRINCIPAL,
    val slotStatuses: Map<BrowserSlot, BrowserSlotStatus> = emptyMap(),
    val domScriptsPaused: Boolean = false,
    val useRapidJsonEngine: Boolean = true,
    val verifySpeedMode: VerifySpeedMode = VerifySpeedMode.AUTO,
    val networkLatencyMs: Int? = null,
    val networkQualityLabel: String = "Auto",
    val isMeasuringLatency: Boolean = false,
    val runningSlots: Set<BrowserSlot> = emptySet(),
    val slotRunnerStates: Map<BrowserSlot, AutoRunnerState> = emptyMap(),
    val multiAccountDiagnostic: MultiAccountDiagnosticReport? = null,
    val showMultiProcessSheet: Boolean = false,
) {
    val connectedSocialCount: Int
        get() = if (isInstagramConnected || (MainViewModel.TIKTOK_LOGIN_ENABLED && isTiktokConnected)) 1 else 0

    val connectedCount: Int
        get() = (if (isPrSocialConnected) 1 else 0) + connectedSocialCount

    val isPrincipalReady: Boolean
        get() = isPrSocialConnected && (isInstagramConnected || (MainViewModel.TIKTOK_LOGIN_ENABLED && isTiktokConnected))

    val activeSlotStatus: BrowserSlotStatus?
        get() = slotStatuses[activeBrowserSlot]

    val activeSlotReady: Boolean
        get() = when (activeBrowserSlot) {
            BrowserSlot.PRINCIPAL -> isPrincipalReady
            BrowserSlot.MULTI_1, BrowserSlot.MULTI_2 -> activeSlotStatus?.isReady == true
        }

    val readySlots: List<BrowserSlot>
        get() = BrowserSlot.entries.filter { slot ->
            when (slot) {
                BrowserSlot.PRINCIPAL -> isPrincipalReady
                BrowserSlot.MULTI_1, BrowserSlot.MULTI_2 ->
                    !MainViewModel.MULTI_ACCOUNT_LOCKED && slotStatuses[slot]?.isReady == true
            }
        }

    val runningSlotCount: Int
        get() = runningSlots.size

    val readyMultiSlot: BrowserSlot?
        get() = if (MainViewModel.MULTI_ACCOUNT_LOCKED) {
            null
        } else {
            BrowserSlot.multiSlots.firstOrNull { slotStatuses[it]?.isReady == true }
        }

    val effectiveStartSlot: BrowserSlot
        get() = if (MainViewModel.MULTI_ACCOUNT_LOCKED) {
            BrowserSlot.PRINCIPAL
        } else if (activeBrowserSlot == BrowserSlot.PRINCIPAL && !isPrincipalReady && readyMultiSlot != null) {
            readyMultiSlot!!
        } else {
            activeBrowserSlot
        }

    val readyMultiCount: Int
        get() = BrowserSlot.multiSlots.count { slotStatuses[it]?.isReady == true }

    val configuredMultiCount: Int
        get() = BrowserSlot.multiSlots.count { slotStatuses[it]?.hasAnyData == true }

    val canUnlockBrowser: Boolean
        get() = if (MainViewModel.MULTI_ACCOUNT_LOCKED) {
            isPrincipalReady
        } else {
            isPrincipalReady || activeSlotReady || readyMultiSlot != null
        }

    val activeTabState: BrowserTabState
        get() = when (activeBrowserSite) {
            SiteTarget.PR_SOCIAL -> prTabState
            SiteTarget.INSTAGRAM -> igTabState
            SiteTarget.TIKTOK -> ttTabState
        }
}

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val repository: ScriptRepository
    private val sessionPrefs: SessionPreferences = SessionPreferences(application)
    private val cookieStore: CookieAccountStore = CookieAccountStore(application)

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    val scripts: StateFlow<List<ScriptEntity>>
    val logs: StateFlow<List<ExecutionLogEntity>>
    val autoRunnerState: StateFlow<AutoRunnerState>
    val savedCookieProfiles: StateFlow<List<SavedCookieProfile>> = cookieStore.profiles

    private val autoTaskEngine: AutoTaskEngine
    private val pythonApiClient = PythonApiClient()
    private val multiIgRunner: MultiSlotIgWebViewRunner
    private val multiCoordinator: MultiSlotTaskCoordinator
    private val multiProcessController = com.example.multiprocess.MultiProcessBotController(application)
    val isolatedSlots: StateFlow<Map<Int, com.example.multiprocess.IsolatedSlotSnapshot>> = multiProcessController.slots
    val isolatedOverlayMode: StateFlow<com.example.multiprocess.IsolatedOverlayMode> = multiProcessController.overlayMode
    private var accessorRef: WebViewAccessor? = null
    private var pendingAutoStart: Boolean = false
    private var pendingAutoStartJob: kotlinx.coroutines.Job? = null

    private val _scriptRunEvents = MutableSharedFlow<ScriptRunEvent>(extraBufferCapacity = 16)
    val scriptRunEvents: SharedFlow<ScriptRunEvent> = _scriptRunEvents.asSharedFlow()

    private val _browserCommands = MutableSharedFlow<BrowserCommand>(extraBufferCapacity = 16)
    val browserCommands: SharedFlow<BrowserCommand> = _browserCommands.asSharedFlow()

    init {
        val db = AppDatabase.getInstance(application)
        repository = ScriptRepository(db.appDao())

        autoTaskEngine = AutoTaskEngine(
            context = application,
            scope = viewModelScope,
            log = { level, source, site, message -> logEvent(level, source, site, message) },
            onBlockedExternal = { site, host, reason -> onBlockedNavigation(site, host, reason) },
            onToast = { message -> showToast(message) },
        )
        autoTaskEngine.setPauseAnalysis(
            com.example.browser.PrPauseAnalysisSummary.fromJsonString(sessionPrefs.pauseAnalysisJson)
        )
        autoTaskEngine.onPauseAnalysisChanged = { summary ->
            sessionPrefs.pauseAnalysisJson = summary.toJsonString()
        }

        autoTaskEngine.pythonApiClient = pythonApiClient
        autoTaskEngine.prCookieProvider = {
            cookieStore.resolveSlotCookieHeader(_uiState.value.activeBrowserSlot, SiteTarget.PR_SOCIAL, sessionPrefs)
        }
        autoTaskEngine.isInstagramConnectedProvider = {
            _uiState.value.isInstagramConnected
        }
        autoTaskEngine.isTikTokConnectedProvider = {
            _uiState.value.isTiktokConnected
        }
        autoTaskEngine.isTtSyncDoneProvider = {
            sessionPrefs.ttSyncStepDone
        }
        autoTaskEngine.onTtSyncDone = {
            sessionPrefs.ttSyncStepDone = true
        }

        multiIgRunner = MultiSlotIgWebViewRunner(
            context = application,
            cookieStore = cookieStore,
            log = { level, source, site, message -> logEvent(level, source, site, message) },
            timingsProvider = {
                NetworkLatencyMonitor.computeTimings(
                    latencyMs = _uiState.value.networkLatencyMs,
                    speedMode = _uiState.value.verifySpeedMode,
                )
            },
        )
        refreshMultiAccountDiagnostic()

        multiCoordinator = MultiSlotTaskCoordinator(
            scope = viewModelScope,
            apiClient = pythonApiClient,
            cookieGateway = object : SlotCookieGateway {
                override fun getPrCookie(slot: BrowserSlot): String =
                    cookieStore.resolveSlotCookieHeader(slot, SiteTarget.PR_SOCIAL, sessionPrefs)

                override fun getIgCookie(slot: BrowserSlot): String =
                    cookieStore.resolveSlotCookieHeader(slot, SiteTarget.INSTAGRAM, sessionPrefs)

                override fun onCookiesUpdated(slot: BrowserSlot, site: SiteTarget, updatedCookie: String) {
                    cookieStore.persistSlotUpdatedCookie(slot, site, updatedCookie, sessionPrefs)
                }

                override fun onSessionExpired(slot: BrowserSlot, site: SiteTarget, reason: String) {
                    if (slot.isTemporary) {
                        when (site) {
                            SiteTarget.PR_SOCIAL -> sessionPrefs.setMultiSlotPrExpired(slot.id, true)
                            SiteTarget.INSTAGRAM -> sessionPrefs.setMultiSlotIgExpired(slot.id, true)
                            SiteTarget.TIKTOK -> Unit
                        }
                        _uiState.update {
                            it.copy(
                                slotStatuses = cookieStore.buildAllSlotStatuses(sessionPrefs),
                                statusToast = "${slot.shortLabel} : ${site.displayName} expiré — à recoller",
                            )
                        }
                    } else {
                        when (site) {
                            SiteTarget.PR_SOCIAL -> sessionPrefs.prSocialConfirmed = false
                            SiteTarget.INSTAGRAM -> sessionPrefs.instagramConfirmed = false
                            SiteTarget.TIKTOK -> {
                                sessionPrefs.tiktokConfirmed = false
                                sessionPrefs.ttSyncStepDone = false
                            }
                        }
                        _uiState.update {
                            it.copy(
                                isPrSocialConnected = if (site == SiteTarget.PR_SOCIAL) false else it.isPrSocialConnected,
                                isInstagramConnected = if (site == SiteTarget.INSTAGRAM) false else it.isInstagramConnected,
                                isTiktokConnected = if (site == SiteTarget.TIKTOK) false else it.isTiktokConnected,
                                slotStatuses = cookieStore.buildAllSlotStatuses(sessionPrefs),
                                statusToast = "Principal : reconnexion ${site.displayName} requise",
                            )
                        }
                    }
                }
            },
            log = { level, source, site, message -> logEvent(level, source, site, message) },
            onToast = { message -> showToast(message) },
            hybridBridge = object : HybridSlotBridge {
                override fun isDomSyncActiveForSlot(slot: BrowserSlot): Boolean {
                    val acc = accessorRef ?: return false
                    return !sessionPrefs.domScriptsPaused &&
                        _uiState.value.activeBrowserSlot == slot &&
                        acc.getWebView(SiteTarget.PR_SOCIAL) != null &&
                        acc.getWebView(SiteTarget.INSTAGRAM) != null
                }

                override fun useScriptDrivenIgForSlot(slot: BrowserSlot): Boolean {
                    // For MULTI_1 & MULTI_2, always use Python (search + start + validate)
                    // combined with the user's real Instagram scripts in that slot's isolated WebView.
                    return slot.isTemporary
                }

                override suspend fun executeIgViaSlotScript(
                    slot: BrowserSlot,
                    targetUrl: String,
                    kind: String,
                    igCookie: String,
                ): MultiSlotIgScriptResult {
                    return multiIgRunner.executeIgTaskAction(
                        slot = slot,
                        targetUrl = targetUrl,
                        taskKind = kind,
                        igCookieHeader = igCookie,
                    )
                }

                override suspend fun syncTasksToDomCache(tasks: List<PrTaskItem>, triedIds: Set<String>) {
                    autoTaskEngine.pushExternalTaskCacheToWebView(tasks, triedIds)
                }

                override suspend fun executeIgFallback(
                    targetUrl: String,
                    kind: String,
                ): AutoTaskEngine.HybridIgFallbackOutcome {
                    return autoTaskEngine.executeHybridIgActionFallback(targetUrl, kind)
                }

                override suspend fun verifyPrFallback(targetUrl: String?, kind: String): Boolean {
                    return autoTaskEngine.verifyPrTaskDomFallback(targetUrl, kind)
                }

                override suspend fun runActiveDomWarmupStep(allowLike: Boolean): String? {
                    return autoTaskEngine.runHybridDomWarmupStep(allowLike)
                }

                override suspend fun runWarmupForSlot(slot: BrowserSlot, allowLike: Boolean): String? {
                    return multiIgRunner.runWarmupStep(slot, allowLike)
                }

                override fun onPauseDetected(
                    slot: BrowserSlot,
                    runnerState: AutoRunnerState,
                    hint: String,
                    rawSeconds: Int,
                    bufferedSeconds: Int,
                ) {
                    autoTaskEngine.recordExternalPauseEvent(
                        runnerSnapshot = runnerState,
                        hint = hint,
                        rawSeconds = rawSeconds,
                        bufferedSeconds = bufferedSeconds,
                    )
                }

                override fun triggerValidationVibration() {
                    autoTaskEngine.triggerValidationVibration()
                }
            },
        )

        autoRunnerState = combine(
            autoTaskEngine.state,
            multiCoordinator.slotStates,
            multiCoordinator.runningSlots,
            _uiState,
        ) { domRunner, slotStates, multiRunningSlots, ui ->
            val principalRunning = domRunner.isRunning
            val activeCount = (if (principalRunning) 1 else 0) + multiRunningSlots.size
            val base = when {
                ui.activeBrowserSlot == BrowserSlot.PRINCIPAL && (principalRunning || multiRunningSlots.isEmpty()) ->
                    domRunner
                ui.activeBrowserSlot.isTemporary && (slotStates[ui.activeBrowserSlot]?.isRunning == true || !principalRunning) ->
                    slotStates[ui.activeBrowserSlot] ?: AutoRunnerState()
                principalRunning -> domRunner
                else -> multiRunningSlots.firstOrNull()?.let { slotStates[it] } ?: domRunner
            }
            val merged = if (activeCount > 1) {
                val sumSession = (if (principalRunning) domRunner.completedInSession else 0) +
                    multiRunningSlots.sumOf { slotStates[it]?.completedInSession ?: 0 }
                val sumTotal = (if (principalRunning) domRunner.completedTotal else 0) +
                    multiRunningSlots.sumOf { slotStates[it]?.completedTotal ?: 0 }
                base.copy(
                    isRunning = true,
                    completedInSession = sumSession,
                    completedTotal = sumTotal,
                    lastDetail = "$activeCount navigateurs actifs · $sumTotal tâches",
                )
            } else {
                base
            }
            merged.copy(
                pauseAnalysis = domRunner.pauseAnalysis,
                igUsername = merged.igUsername ?: domRunner.igUsername,
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = AutoRunnerState(),
        )

        viewModelScope.launch {
            combine(autoTaskEngine.state, multiCoordinator.slotStates, multiCoordinator.runningSlots) { dom, map, running ->
                val mergedMap = map + (BrowserSlot.PRINCIPAL to dom)
                val mergedRunning = if (dom.isRunning) running + BrowserSlot.PRINCIPAL else running - BrowserSlot.PRINCIPAL
                mergedMap to mergedRunning
            }.collect { (map, running) ->
                _uiState.update { it.copy(slotRunnerStates = map, runningSlots = running) }
            }
        }

        scripts = repository.scripts.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList(),
        )
        logs = repository.logs.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList(),
        )

        DataSaverPolicy.enabled = sessionPrefs.dataSaverEnabled
        val savedSpeedMode = VerifySpeedMode.fromId(sessionPrefs.verifySpeedModeId)
        val savedLatency = sessionPrefs.lastMeasuredLatencyMs.takeIf { it > 0 }
        autoTaskEngine.setVerifySpeedMode(savedSpeedMode)
        if (savedLatency != null) {
            autoTaskEngine.applyNetworkLatency(
                NetworkLatencySnapshot(
                    latencyMs = savedLatency,
                    quality = NetworkQuality.fromLatencyMs(savedLatency),
                    measuredAtMs = System.currentTimeMillis(),
                )
            )
        }
        refreshDetectedSessions()
        measureNetworkSpeed(showToastResult = false)

        viewModelScope.launch {
            cookieStore.profiles.collect { list ->
                _uiState.update { it.copy(savedCookieProfileCount = list.size) }
            }
        }

        // Silently keep MainUiState latency synchronized with AutoTaskEngine background re-checks
        viewModelScope.launch {
            autoTaskEngine.state.collect { runner ->
                val engineMs = runner.networkLatencyMs
                if (engineMs != null && engineMs > 0 && engineMs != _uiState.value.networkLatencyMs) {
                    sessionPrefs.lastMeasuredLatencyMs = engineMs
                    _uiState.update {
                        it.copy(
                            networkLatencyMs = engineMs,
                            networkQualityLabel = runner.networkQualityLabel,
                        )
                    }
                }
            }
        }

        // Silently scan the configured GitHub update.json feed on launch only when not paused
        if (!sessionPrefs.autoUpdatePaused && sessionPrefs.updateFeedUrl.isNotBlank()) {
            checkForUpdates(manual = false)
        }

        // Keep Foreground Service, WakeLock, and External Overlay Bubble synchronized with PR SRY state
        viewModelScope.launch {
            var wasRunning = false
            var lastPaused = false
            var lastPhase: com.example.browser.RunnerPhase? = null
            var lastCompleted = -1
            var lastShowOverlay = _uiState.value.bubbleEnabled
            var lastServiceDispatchMs = 0L
            autoRunnerState.collect { runner ->
                val state = _uiState.value
                publishOverlaySnapshot(runner)
                if (runner.isRunning) {
                    val now = android.os.SystemClock.uptimeMillis()
                    val criticalChange = !wasRunning ||
                        runner.isPaused != lastPaused ||
                        runner.phase != lastPhase ||
                        runner.completedInSession != lastCompleted ||
                        state.bubbleEnabled != lastShowOverlay
                    if (criticalChange || (now - lastServiceDispatchMs) >= 5_000L) {
                        lastServiceDispatchMs = now
                        lastPaused = runner.isPaused
                        lastPhase = runner.phase
                        lastCompleted = runner.completedInSession
                        lastShowOverlay = state.bubbleEnabled
                        val badge = AutoTaskEngine.formatCycleBadge(runner)
                        val activeCount = state.runningSlots.size
                        val multiPrefix = if (activeCount > 1) "$activeCount navig. · " else ""
                        val title = when {
                            runner.isPaused -> "PR SRY · En pause ($multiPrefix$badge)"
                            runner.batchRestRemainingSeconds > 0 && runner.isNightModeActive -> "PR SRY Nuit · Pause $multiPrefix$badge"
                            runner.batchRestRemainingSeconds > 0 -> "PR SRY · Pause $multiPrefix$badge"
                            runner.isNightModeActive -> "PR SRY Nuit · $multiPrefix Cycle #${runner.cycleNumber} ($badge)"
                            !runner.cycleArmed -> "PR SRY · $multiPrefix$badge"
                            else -> "PR SRY · ${multiPrefix}Cycle #${runner.cycleNumber} ($badge)"
                        }
                        AutoRunnerForegroundService.startOrUpdate(
                            context = application,
                            title = title,
                            content = "${runner.phase.label} — ${runner.lastDetail}",
                            showOverlay = state.bubbleEnabled,
                        )
                    }
                    wasRunning = true
                } else if (wasRunning) {
                    wasRunning = false
                    lastPaused = false
                    lastPhase = null
                    lastCompleted = -1
                    AutoRunnerForegroundService.stopRunnerKeepOverlayIfNeeded(application)
                }
            }
        }

        // Periodic Night Mode schedule check (23h00 auto-start within 22h-01h online window, 06h00 auto-stop)
        viewModelScope.launch {
            while (true) {
                evaluateNightModeSchedule()
                delay(15_000L)
            }
        }

        // Stop PR SRY if user taps "Arrêter" inside the persistent notification
        viewModelScope.launch {
            AutoRunnerForegroundService.stopRequests.collect {
                if (autoRunnerState.value.isNightModeActive) {
                    NightModeScheduler.computeNightKey()?.let { sessionPrefs.nightStoppedKey = it }
                }
                multiCoordinator.stopAll("Arrêté depuis la notification")
                autoTaskEngine.stop("Arrêté depuis la notification")
                _uiState.update { it.copy(showCreatorSupportBanner = true) }
                evaluateNightModeSchedule()
            }
        }

        // React to actions tapped inside the external system floating bubble
        viewModelScope.launch {
            BubbleOverlayStateHub.commands.collect { command ->
                when (command) {
                    BubbleOverlayCommand.StartRunner -> {
                        if (!_uiState.value.isBrowserUnlocked && _uiState.value.canUnlockBrowser) {
                            startFromGate()
                        } else {
                            startAutoRunner()
                        }
                    }
                    BubbleOverlayCommand.TogglePauseRunner -> togglePauseAutoRunner()
                    BubbleOverlayCommand.StopRunner -> stopAutoRunner("Arrêté depuis la bulle")
                    BubbleOverlayCommand.HideOverlay -> {
                        sessionPrefs.bubbleEnabled = false
                        _uiState.update { it.copy(bubbleEnabled = false) }
                    }
                }
            }
        }

        // Lifecycle ON_RESUME / ON_PAUSE handles showing the external overlay only when backgrounded
        multiProcessController.register()
    }

    override fun onCleared() {
        multiProcessController.unregister()
        multiIgRunner.releaseAll()
        AutoRunnerForegroundService.stop(getApplication())
        super.onCleared()
    }

    fun attachWebViewAccessor(accessor: WebViewAccessor) {
        accessorRef = accessor
        autoTaskEngine.attachAccessor(accessor)
    }

    fun detachWebViewAccessor() {
        accessorRef = null
        pendingAutoStart = false
        pendingAutoStartJob?.cancel()
        pendingAutoStartJob = null
        autoTaskEngine.detachAccessor()
    }

    private var isAppInForeground: Boolean = false

    private fun publishOverlaySnapshot(runner: AutoRunnerState = autoRunnerState.value) {
        val state = _uiState.value
        BubbleOverlayStateHub.update(
            BubbleOverlaySnapshot(
                runner = runner,
                hasBlockedAlert = state.lastBlockedBannerHost != null,
                forceClassic = state.bubbleForceClassic,
                isAppInForeground = isAppInForeground,
            )
        )
    }

    fun setAppInForeground(inForeground: Boolean) {
        if (isAppInForeground == inForeground) return
        isAppInForeground = inForeground
        publishOverlaySnapshot()
        val app = getApplication<Application>()
        if (!inForeground && _uiState.value.bubbleEnabled && safeCanDrawOverlays(app)) {
            AutoRunnerForegroundService.showOverlay(app)
        }
        if (inForeground) {
            evaluateNightModeSchedule()
        }
    }

    fun startAutoRunner() {
        val pending = _uiState.value.availableUpdate
        if (pending != null && pending.mandatory) {
            showToast("Mise à jour obligatoire requise (${pending.versionName})")
            return
        }
        if (sessionPrefs.nightModeEnabled) {
            sessionPrefs.nightStoppedKey = ""
        }
        evaluateNightModeSchedule()
        _uiState.update { it.copy(showCreatorSupportBanner = false) }
        val activeSlot = _uiState.value.activeBrowserSlot
        if (activeSlot == BrowserSlot.PRINCIPAL) {
            // Principal ALWAYS runs strictly with the user's own DOM scripts.
            autoTaskEngine.start()
            showToast("Principal démarré (tes scripts WebView)")
        } else {
            // MULTI_1 / MULTI_2 run Python (search + link + validate) + user's IG scripts in isolated WebViews.
            if (multiCoordinator.startSlot(activeSlot)) {
                showToast("${activeSlot.shortLabel} démarré (Python + scripts IG)")
            }
        }
    }

    fun startAllReadySlots() {
        val pending = _uiState.value.availableUpdate
        if (pending != null && pending.mandatory) {
            showToast("Mise à jour obligatoire requise (${pending.versionName})")
            return
        }
        cookieStore.snapshotPrincipalCookies(sessionPrefs)
        val ready = _uiState.value.readySlots
        if (ready.isEmpty()) {
            showToast("Aucun navigateur complet prêt (PR.SOCIAL + Instagram requis)")
            return
        }
        if (sessionPrefs.nightModeEnabled) {
            sessionPrefs.nightStoppedKey = ""
        }
        evaluateNightModeSchedule()
        _uiState.update {
            it.copy(
                isBrowserUnlocked = true,
                showCreatorSupportBanner = false,
            )
        }
        syncExternalOverlay()
        val startedLabels = mutableListOf<String>()
        if (ready.contains(BrowserSlot.PRINCIPAL)) {
            if (_uiState.value.activeBrowserSlot != BrowserSlot.PRINCIPAL) {
                selectBrowserSlot(BrowserSlot.PRINCIPAL)
            }
            autoTaskEngine.start()
            startedLabels.add(BrowserSlot.PRINCIPAL.shortLabel)
        }
        val multiReady = if (MULTI_ACCOUNT_LOCKED) emptyList() else ready.filter { it.isTemporary }
        val diag = refreshMultiAccountDiagnostic()
        val effectiveMultiReady = if (multiReady.isNotEmpty() && !diag.multiProfileSupported) {
            showToast("Multi-compte bloqué : isolation multi-profils non supportée par ce WebView.")
            logEvent(
                level = "WARN",
                source = "Multi-compte",
                site = "Système",
                message = "Exécution multi-comptes ignorée : MULTI_PROFILE Chromium indisponible (protection contre le mélange des cookies).",
            )
            emptyList()
        } else {
            multiReady
        }
        val totalToLaunch = startedLabels.size + effectiveMultiReady.size
        diag.warningForCount(totalToLaunch)?.let { warn ->
            logEvent("WARN", "Diagnostic", "Système", warn)
            showToast(warn)
        }
        if (effectiveMultiReady.isNotEmpty()) {
            val startedMulti = multiCoordinator.startSlots(effectiveMultiReady)
            startedLabels.addAll(startedMulti.map { it.shortLabel })
        }
        refreshMultiAccountDiagnostic()
        if (startedLabels.isNotEmpty()) {
            showToast(
                if (startedLabels.size > 1) {
                    "🚀 ${startedLabels.size} navigateurs lancés (${startedLabels.joinToString(", ")})"
                } else {
                    "Démarré sur ${startedLabels.first()}"
                }
            )
        }
    }

    fun toggleSlotRunner(slot: BrowserSlot) {
        if (slot == BrowserSlot.PRINCIPAL) {
            if (autoTaskEngine.state.value.isRunning) {
                autoTaskEngine.stop("Arrêté (Principal)")
                showToast("Principal arrêté")
            } else {
                if (!_uiState.value.isPrincipalReady) {
                    showToast("Principal incomplet : connectez PR.SOCIAL + Instagram")
                    return
                }
                if (_uiState.value.activeBrowserSlot != BrowserSlot.PRINCIPAL) {
                    selectBrowserSlot(BrowserSlot.PRINCIPAL)
                }
                autoTaskEngine.start()
                showToast("Principal démarré (tes scripts WebView)")
            }
            return
        }
        if (MULTI_ACCOUNT_LOCKED && slot.isTemporary) {
            return
        }
        if (multiCoordinator.runningSlots.value.contains(slot)) {
            multiCoordinator.stopSlot(slot, "Arrêté (${slot.shortLabel})")
            multiIgRunner.releaseSlot(slot)
            refreshMultiAccountDiagnostic()
            showToast("${slot.shortLabel} arrêté")
            return
        }
        val diag = refreshMultiAccountDiagnostic()
        if (!diag.multiProfileSupported) {
            showToast("Isolation multi-profils non supportée par ce téléphone (mettez à jour Android System WebView).")
            return
        }
        val status = cookieStore.buildSlotStatus(slot, sessionPrefs)
        if (!status.isReady) {
            showToast("${slot.shortLabel} incomplet : ajoutez PR.SOCIAL + Instagram")
            return
        }
        val activeAfterStart = multiCoordinator.runningSlots.value.size +
            (if (autoTaskEngine.state.value.isRunning) 1 else 0) + 1
        diag.warningForCount(activeAfterStart)?.let { warn ->
            logEvent("WARN", "Diagnostic", "Système", warn)
            showToast(warn)
        }
        cookieStore.snapshotPrincipalCookies(sessionPrefs)
        if (multiCoordinator.startSlot(slot)) {
            refreshMultiAccountDiagnostic()
            showToast("${slot.shortLabel} démarré (profil isolé)")
        }
    }

    fun stopAllMultiSlots() {
        stopAutoRunner("Arrêté par l'utilisateur")
    }

    fun togglePauseAutoRunner() {
        val multiRunning = multiCoordinator.runningSlots.value.isNotEmpty()
        val principalRunning = autoTaskEngine.state.value.isRunning
        if (multiRunning) multiCoordinator.togglePauseAll()
        if (principalRunning) autoTaskEngine.togglePause()
    }

    fun stopAutoRunner() {
        stopAutoRunner("Arrêté par l'utilisateur")
    }

    fun stopAutoRunner(reason: String) {
        val wasRunning = autoRunnerState.value.isRunning || multiCoordinator.runningSlots.value.isNotEmpty()
        if (autoRunnerState.value.isNightModeActive) {
            NightModeScheduler.computeNightKey()?.let { sessionPrefs.nightStoppedKey = it }
        }
        multiCoordinator.stopAll(reason)
        multiIgRunner.releaseAll()
        autoTaskEngine.stop(reason)
        refreshMultiAccountDiagnostic()
        if (wasRunning) {
            AutoRunnerForegroundService.showCreatorSupportNotification(getApplication())
            _uiState.update { it.copy(showCreatorSupportBanner = true) }
        }
        evaluateNightModeSchedule()
    }

    fun dismissCreatorSupport() {
        _uiState.update { it.copy(showCreatorSupportBanner = false) }
    }

    fun setNightModeEnabled(enabled: Boolean) {
        sessionPrefs.nightModeEnabled = enabled
        if (enabled) {
            sessionPrefs.nightStoppedKey = ""
        } else {
            sessionPrefs.nightActivatedKey = ""
            sessionPrefs.nightStoppedKey = ""
        }
        evaluateNightModeSchedule()
        logEvent(
            level = "INFO",
            source = "Mode Nuit",
            site = "Système",
            message = if (enabled) {
                "Mode Nuit activé (démarrage auto à 23h00 si en ligne entre 22h et 01h, arrêt à 06h00)."
            } else {
                "Mode Nuit automatique désactivé."
            },
        )
        showToast(
            if (enabled) {
                "Mode Nuit armé (23h00 → 06h00)"
            } else {
                "Mode Nuit désactivé"
            }
        )
    }

    private fun isDeviceOnline(app: Application): Boolean {
        return try {
            val cm = app.getSystemService(ConnectivityManager::class.java) ?: return true
            val network = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(network) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ||
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ||
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN))
        } catch (_: Throwable) {
            true
        }
    }

    private fun safeCanDrawOverlays(app: Application): Boolean = try {
        android.provider.Settings.canDrawOverlays(app)
    } catch (_: Throwable) {
        false
    }

    private fun evaluateNightModeSchedule() {
        val app = getApplication<Application>()
        val ui = _uiState.value
        val runner = autoRunnerState.value
        val decision = NightModeScheduler.evaluate(
            featureEnabled = sessionPrefs.nightModeEnabled,
            isOnline = isDeviceOnline(app),
            canRunAccounts = ui.canUnlockBrowser,
            isRunnerRunning = runner.isRunning,
            isNightCurrentlyRunning = runner.isRunning && runner.isNightModeActive,
            activatedNightKey = sessionPrefs.nightActivatedKey,
            manuallyStoppedNightKey = sessionPrefs.nightStoppedKey,
        )

        if (decision.shouldMarkOnlineWindow && decision.nightKey != null &&
            sessionPrefs.nightOnlineWindowKey != decision.nightKey
        ) {
            sessionPrefs.nightOnlineWindowKey = decision.nightKey
        }

        val justActivatedTonight = decision.newActivatedNightKey.isNotBlank() &&
            decision.newActivatedNightKey != sessionPrefs.nightActivatedKey
        if (justActivatedTonight) {
            sessionPrefs.nightActivatedKey = decision.newActivatedNightKey
            logEvent(
                level = "INFO",
                source = "Mode Nuit",
                site = "Système",
                message = "Mode Nuit engagé pour la nuit (${decision.newActivatedNightKey}) : blocs de 20 tâches / pause 11 min jusqu'à 06h00.",
            )
        }

        autoTaskEngine.setNightModeStatus(
            enabled = sessionPrefs.nightModeEnabled,
            active = decision.shouldBeNightActive,
            label = decision.statusLabel,
        )
        multiCoordinator.setNightModeStatus(
            enabled = sessionPrefs.nightModeEnabled,
            active = decision.shouldBeNightActive,
            label = decision.statusLabel,
        )
        if (ui.nightModeEnabled != sessionPrefs.nightModeEnabled ||
            ui.nightStatusLabel != decision.statusLabel
        ) {
            _uiState.update {
                it.copy(
                    nightModeEnabled = sessionPrefs.nightModeEnabled,
                    nightStatusLabel = decision.statusLabel,
                )
            }
        }

        if (decision.shouldStopForMorning) {
            val doneTonight = runner.completedTotal
            multiCoordinator.stopAll("Mode Nuit terminé à 06h00 ($doneTonight tâches)")
            autoTaskEngine.stop("Mode Nuit terminé à 06h00 ($doneTonight tâches)")
            showToast("Mode Nuit terminé à 06h00 · $doneTonight tâches")
            logEvent(
                level = "INFO",
                source = "Mode Nuit",
                site = "Système",
                message = "Fin automatique à 06h00 ($doneTonight tâches effectuées).",
            )
            return
        }

        if (decision.shouldAutoStart && !pendingAutoStart) {
            val pendingUpdate = _uiState.value.availableUpdate
            if (pendingUpdate != null && pendingUpdate.mandatory) return
            cookieStore.snapshotPrincipalCookies(sessionPrefs)
            val multiReady = _uiState.value.readySlots.filter { it.isTemporary }
            if (multiReady.isNotEmpty() && !_uiState.value.isPrincipalReady) {
                _uiState.update {
                    it.copy(
                        isBrowserUnlocked = true,
                        activeMainTab = MainTab.BROWSER,
                        activeBrowserSite = SiteTarget.PR_SOCIAL,
                        showCreatorSupportBanner = false,
                        statusToast = "Mode Nuit démarré (${multiReady.size} navig. multi)",
                    )
                }
                syncExternalOverlay()
                multiCoordinator.startSlots(multiReady)
                return
            }
            if (multiReady.isNotEmpty()) {
                multiCoordinator.startSlots(multiReady)
            }
            if (requiredWebViewsReady(accessorRef, _uiState.value)) {
                _uiState.update {
                    it.copy(
                        isBrowserUnlocked = true,
                        activeMainTab = MainTab.BROWSER,
                        activeBrowserSite = SiteTarget.PR_SOCIAL,
                        showCreatorSupportBanner = false,
                        statusToast = "Mode Nuit démarré automatiquement (23h → 06h)",
                    )
                }
                syncExternalOverlay()
                autoTaskEngine.start()
            } else {
                startFromGate(fromNightSchedule = true)
            }
        }
    }

    fun setTaskMode(mode: TaskMode) {
        autoTaskEngine.setMode(mode)
        multiCoordinator.setMode(mode)
    }

    fun setCooldownSeconds(seconds: Int) {
        autoTaskEngine.setCooldownSeconds(seconds)
        multiCoordinator.setCooldownSeconds(seconds)
    }

    fun setVibrationEnabled(enabled: Boolean) {
        autoTaskEngine.setVibrationEnabled(enabled)
        multiCoordinator.setVibrationEnabled(enabled)
    }

    fun setDomScriptsPaused(paused: Boolean) {
        sessionPrefs.domScriptsPaused = paused
        if (paused && !sessionPrefs.useRapidJsonEngine && autoTaskEngine.state.value.isRunning) {
            autoTaskEngine.stop("Scripts DOM mis en pause")
        }
        val rapid = sessionPrefs.useRapidJsonEngine
        val statusText = when {
            rapid && !paused -> "Mode Hybride synchronisé (Scripts DOM + Python)"
            rapid && paused -> "Scripts DOM en pause — moteur Python seul"
            !rapid && !paused -> "Scripts DOM WebView actifs"
            else -> "Scripts DOM en pause"
        }
        _uiState.update {
            it.copy(
                domScriptsPaused = paused,
                statusToast = statusText,
            )
        }
        logEvent(
            level = "INFO",
            source = "HybrideSync",
            site = "Système",
            message = statusText,
        )
    }

    fun setUseRapidJsonEngine(enabled: Boolean) {
        sessionPrefs.useRapidJsonEngine = enabled
        if (enabled && autoTaskEngine.state.value.isRunning) {
            autoTaskEngine.stop("Bascule sur moteur Hybride Python + Scripts")
        } else if (!enabled && multiCoordinator.runningSlots.value.isNotEmpty()) {
            multiCoordinator.stopAll("Bascule sur Scripts WebView")
        }
        val paused = sessionPrefs.domScriptsPaused
        val msg = if (enabled) {
            if (!paused) {
                "Mode Hybride synchronisé activé (Scripts DOM + Python · 3 navigateurs)."
            } else {
                "Moteur Python/JSON multi-navigateurs activé."
            }
        } else {
            "Mode Scripts WebView avec accélération stats Python activé."
        }
        _uiState.update {
            it.copy(
                useRapidJsonEngine = enabled,
                statusToast = msg,
            )
        }
        logEvent(
            level = "INFO",
            source = "Moteur",
            site = "Système",
            message = msg,
        )
    }

    fun setVerifySpeedMode(mode: VerifySpeedMode) {
        sessionPrefs.verifySpeedModeId = mode.id
        autoTaskEngine.setVerifySpeedMode(mode)
        val timings = NetworkLatencyMonitor.computeTimings(
            latencyMs = _uiState.value.networkLatencyMs,
            speedMode = mode,
        )
        _uiState.update { it.copy(verifySpeedMode = mode) }
        val msInfo = _uiState.value.networkLatencyMs?.let { "$it ms" } ?: "Auto"
        val msg = "Vitesse : ${mode.label} ($msInfo · IG ~${timings.displayConfirmSeconds} · PR ~${timings.displayPrWaitSeconds})"
        showToast(msg)
        logEvent(
            level = "INFO",
            source = "Vitesse",
            site = "Système",
            message = msg,
        )
    }

    fun measureNetworkSpeed(showToastResult: Boolean = true) {
        if (_uiState.value.isMeasuringLatency) return
        _uiState.update { it.copy(isMeasuringLatency = true) }
        viewModelScope.launch {
            val snap = NetworkLatencyMonitor.measureLatency()
            if (snap.isValid && snap.latencyMs != null) {
                sessionPrefs.lastMeasuredLatencyMs = snap.latencyMs
                autoTaskEngine.applyNetworkLatency(snap)
                val timings = NetworkLatencyMonitor.computeTimings(
                    latencyMs = snap.latencyMs,
                    speedMode = _uiState.value.verifySpeedMode,
                )
                _uiState.update {
                    it.copy(
                        isMeasuringLatency = false,
                        networkLatencyMs = snap.latencyMs,
                        networkQualityLabel = snap.quality.label,
                    )
                }
                if (showToastResult) {
                    showToast("Réseau : ${snap.latencyMs} ms (${snap.quality.label}) · IG ~${timings.displayConfirmSeconds}")
                }
                logEvent(
                    level = "INFO",
                    source = "Réseau",
                    site = snap.probeTarget.ifBlank { "Système" },
                    message = "Latence mesurée : ${snap.latencyMs} ms (${snap.quality.label}) — délais calculés : IG ~${timings.displayConfirmSeconds}, PR ~${timings.displayPrWaitSeconds}.",
                )
            } else {
                _uiState.update { it.copy(isMeasuringLatency = false) }
                if (showToastResult) {
                    showToast("Test réseau impossible (${snap.error ?: "hors ligne"})")
                }
            }
        }
    }

    fun toggleRunnerPanel() {
        _uiState.update { it.copy(runnerPanelExpanded = !it.runnerPanelExpanded) }
    }

    fun clearPauseAnalysis() {
        autoTaskEngine.clearPauseAnalysis()
    }

    fun refreshLiveData() {
        autoTaskEngine.refreshIgUsername()
        autoTaskEngine.refreshPrStats()
    }

    fun setBubbleEnabled(enabled: Boolean) {
        sessionPrefs.bubbleEnabled = enabled
        _uiState.update { it.copy(bubbleEnabled = enabled) }
        val app = getApplication<Application>()
        if (enabled && android.provider.Settings.canDrawOverlays(app)) {
            AutoRunnerForegroundService.showOverlay(app)
        } else {
            AutoRunnerForegroundService.hideOverlay(app)
        }
    }

    fun syncExternalOverlay() {
        val app = getApplication<Application>()
        if (_uiState.value.bubbleEnabled && safeCanDrawOverlays(app)) {
            AutoRunnerForegroundService.showOverlay(app)
        }
    }

    fun consumeBatteryPromptOnLaunch(): Boolean {
        if (sessionPrefs.batteryPromptShown) return false
        sessionPrefs.batteryPromptShown = true
        return true
    }

    fun setBubbleForceClassic(forceClassic: Boolean) {
        sessionPrefs.bubbleForceClassic = forceClassic
        _uiState.update { it.copy(bubbleForceClassic = forceClassic) }
        publishOverlaySnapshot()
    }

    fun setWebViewSoftwareMode(enabled: Boolean) {
        sessionPrefs.webViewSoftwareMode = enabled
        _uiState.update { it.copy(webViewSoftwareMode = enabled) }
        logEvent(
            level = "INFO",
            source = "WebView",
            site = "Système",
            message = if (enabled) {
                "Mode compatible activé (rendu logiciel anti-écran noir)."
            } else {
                "Mode compatible désactivé (rendu matériel)."
            },
        )
    }

    fun setDataSaverEnabled(enabled: Boolean) {
        sessionPrefs.dataSaverEnabled = enabled
        DataSaverPolicy.enabled = enabled
        _uiState.update {
            it.copy(
                dataSaverEnabled = enabled,
                dataSaverBlockedCount = DataSaverPolicy.blockedRequestsCount.get(),
                statusToast = if (enabled) {
                    "Éco Data activé (vidéos & photos bloquées)"
                } else {
                    "Éco Data désactivé (images & vidéos actives)"
                },
            )
        }
        logEvent(
            level = "INFO",
            source = "DataSaver",
            site = "Système",
            message = if (enabled) {
                "Mode Éco Data activé : vidéos, reels, photos CDN, polices et télémétrie bloqués."
            } else {
                "Mode Éco Data désactivé : chargement complet des médias autorisé."
            },
        )
    }

    fun unlockAdmin(password: String): Boolean {
        val ok = AdminSecurity.verifyPassword(password)
        if (ok) {
            _uiState.update {
                it.copy(
                    isAdminUnlocked = true,
                    statusToast = "Espace admin déverrouillé",
                )
            }
            logEvent("INFO", "Admin", "Système", "Accès administrateur aux scripts déverrouillé.")
        } else {
            logEvent("WARN", "Admin", "Système", "Tentative d'accès admin refusée (code invalide).")
        }
        return ok
    }

    fun lockAdmin() {
        _uiState.update {
            it.copy(
                isAdminUnlocked = false,
                isEditorOpen = false,
                editingScript = null,
                statusToast = "Espace scripts verrouillé",
            )
        }
    }

    fun checkForUpdates(manual: Boolean = true) {
        if (sessionPrefs.autoUpdatePaused) {
            if (manual) {
                showToast("Mises à jour automatiques actuellement en pause")
            }
            return
        }
        val feedUrl = _uiState.value.updateFeedUrl.ifBlank { sessionPrefs.updateFeedUrl }
        if (feedUrl.isBlank()) {
            if (manual) {
                showToast("Lien GitHub de mise à jour non configuré")
            }
            return
        }
        if (_uiState.value.isCheckingUpdate) return
        _uiState.update { it.copy(isCheckingUpdate = true) }
        viewModelScope.launch {
            val result = UpdateChecker.fetchAnnouncement(feedUrl)
            result.onSuccess { announcement ->
                val lastSeen = sessionPrefs.lastSeenUpdateUrl
                val dismissed = if (manual) "" else sessionPrefs.dismissedUpdateKey
                val shouldShow = UpdateChecker.isUpdateAvailable(
                    announcement = announcement,
                    currentVersionCode = BuildConfig.VERSION_CODE,
                    dismissedKey = dismissed,
                    lastSeenUrl = lastSeen,
                )
                sessionPrefs.lastSeenUpdateUrl = announcement.downloadUrl
                if (shouldShow && !announcement.mandatory) {
                    _uiState.update {
                        it.copy(
                            isCheckingUpdate = false,
                            availableUpdate = announcement,
                        )
                    }
                    logEvent(
                        "INFO",
                        "Updates",
                        "Système",
                        "Mise à jour détectée : ${announcement.versionName} (${announcement.title}).",
                    )
                } else {
                    _uiState.update { it.copy(isCheckingUpdate = false) }
                    if (manual) {
                        showToast("Vous utilisez déjà la dernière version")
                    }
                }
            }.onFailure { err ->
                _uiState.update { it.copy(isCheckingUpdate = false) }
                if (manual) {
                    showToast("Vérification impossible : ${err.message ?: "erreur réseau"}")
                }
            }
        }
    }

    fun dismissAvailableUpdate() {
        val ann = _uiState.value.availableUpdate ?: return
        sessionPrefs.dismissedUpdateKey = ann.key
        _uiState.update { it.copy(availableUpdate = null) }
    }

    fun setUpdateFeedUrl(rawUrl: String): Boolean {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) {
            sessionPrefs.updateFeedUrl = ""
            _uiState.update {
                it.copy(
                    updateFeedUrl = "",
                    statusToast = "Source de mise à jour effacée",
                )
            }
            return true
        }
        val normalized = UpdateChecker.normalizeGithubFeedUrl(trimmed)
        if (normalized.isEmpty()) {
            showToast("Utilisez un lien GitHub HTTPS valide")
            return false
        }
        sessionPrefs.updateFeedUrl = normalized
        sessionPrefs.dismissedUpdateKey = ""
        _uiState.update {
            it.copy(
                updateFeedUrl = normalized,
                statusToast = if (sessionPrefs.autoUpdatePaused) {
                    "Lien GitHub enregistré (mises à jour toujours en pause)"
                } else {
                    "Lien GitHub enregistré — vérification..."
                },
            )
        }
        if (!sessionPrefs.autoUpdatePaused) {
            checkForUpdates(manual = true)
        }
        return true
    }

    fun setAutoUpdatePaused(paused: Boolean) {
        sessionPrefs.autoUpdatePaused = paused
        _uiState.update {
            it.copy(
                autoUpdatePaused = paused,
                availableUpdate = if (paused) null else it.availableUpdate,
                statusToast = if (paused) {
                    "Mises à jour automatiques mises en pause"
                } else {
                    "Mises à jour automatiques réactivées"
                },
            )
        }
        logEvent(
            level = "INFO",
            source = "Updates",
            site = "Système",
            message = if (paused) {
                "Système de mise à jour automatique mis en pause (accès aux anciennes versions maintenu)."
            } else {
                "Système de mise à jour automatique réactivé."
            },
        )
        if (!paused) {
            checkForUpdates(manual = true)
        }
    }

    fun refreshDetectedSessions() {
        val rawActiveSlot = BrowserSlot.fromId(sessionPrefs.activeBrowserSlotId)
        val activeSlot = if (MULTI_ACCOUNT_LOCKED && rawActiveSlot.isTemporary) {
            sessionPrefs.activeBrowserSlotId = BrowserSlot.PRINCIPAL.id
            BrowserSlot.PRINCIPAL
        } else {
            rawActiveSlot
        }
        val checkLivePrincipal = cookieStore.isMultiProfileSupported() || activeSlot == BrowserSlot.PRINCIPAL
        val cm = if (checkLivePrincipal) cookieStore.resolveCookieManager(BrowserSlot.PRINCIPAL) else null
        val prCookies = try { cm?.getCookie(SiteTarget.PR_SOCIAL.homeUrl) } catch (_: Throwable) { null }
        val igCookies = try { cm?.getCookie(SiteTarget.INSTAGRAM.homeUrl) } catch (_: Throwable) { null }
        val ttCookies = if (TIKTOK_LOGIN_ENABLED) {
            try { cm?.getCookie(SiteTarget.TIKTOK.homeUrl) } catch (_: Throwable) { null }
        } else {
            null
        }
        val prConnected = sessionPrefs.prSocialConfirmed ||
            DomainWhitelist.detectSessionFromCookies(SiteTarget.PR_SOCIAL, prCookies)
        val igConnected = sessionPrefs.instagramConfirmed ||
            DomainWhitelist.detectSessionFromCookies(SiteTarget.INSTAGRAM, igCookies)
        val ttConnected = if (TIKTOK_LOGIN_ENABLED) {
            sessionPrefs.tiktokConfirmed ||
                DomainWhitelist.detectSessionFromCookies(SiteTarget.TIKTOK, ttCookies)
        } else {
            false
        }
        sessionPrefs.prSocialConfirmed = prConnected
        sessionPrefs.instagramConfirmed = igConnected
        sessionPrefs.tiktokConfirmed = ttConnected

        if (activeSlot.isTemporary && cookieStore.isMultiProfileSupported()) {
            cookieStore.activateSlotCookies(activeSlot, activeSlot, sessionPrefs)
        }
        val statuses = cookieStore.buildAllSlotStatuses(sessionPrefs)

        _uiState.update { state ->
            state.copy(
                isPrSocialConnected = prConnected,
                isInstagramConnected = igConnected,
                isTiktokConnected = ttConnected,
                activeBrowserSlot = activeSlot,
                slotStatuses = statuses,
                bubbleEnabled = sessionPrefs.bubbleEnabled,
                bubbleForceClassic = sessionPrefs.bubbleForceClassic,
                webViewSoftwareMode = sessionPrefs.webViewSoftwareMode,
                tiktokDesktopMode = sessionPrefs.tiktokDesktopMode,
                dataSaverEnabled = sessionPrefs.dataSaverEnabled,
                dataSaverBlockedCount = DataSaverPolicy.blockedRequestsCount.get(),
                nightModeEnabled = sessionPrefs.nightModeEnabled,
                updateFeedUrl = sessionPrefs.updateFeedUrl,
                autoUpdatePaused = sessionPrefs.autoUpdatePaused,
                domScriptsPaused = sessionPrefs.domScriptsPaused,
                useRapidJsonEngine = sessionPrefs.useRapidJsonEngine,
                verifySpeedMode = VerifySpeedMode.fromId(sessionPrefs.verifySpeedModeId),
                networkLatencyMs = sessionPrefs.lastMeasuredLatencyMs.takeIf { it > 0 } ?: state.networkLatencyMs,
                networkQualityLabel = NetworkQuality.fromLatencyMs(
                    sessionPrefs.lastMeasuredLatencyMs.takeIf { it > 0 } ?: state.networkLatencyMs
                ).label,
            )
        }
        evaluateNightModeSchedule()
        publishOverlaySnapshot()
    }

    fun selectBrowserSlot(
        slot: BrowserSlot,
        initialPrUrl: String = SiteTarget.PR_SOCIAL.homeUrl,
        initialIgUrl: String = SiteTarget.INSTAGRAM.homeUrl,
    ) {
        if (MULTI_ACCOUNT_LOCKED && slot.isTemporary) {
            return
        }
        val targetPrUrl = initialPrUrl.takeIf {
            DomainWhitelist.isSiteUrl(it, SiteTarget.PR_SOCIAL)
        } ?: SiteTarget.PR_SOCIAL.homeUrl
        val targetIgUrl = initialIgUrl.takeIf {
            DomainWhitelist.isSiteUrl(it, SiteTarget.INSTAGRAM)
        } ?: SiteTarget.INSTAGRAM.homeUrl
        val previousSlot = _uiState.value.activeBrowserSlot
        if (previousSlot == slot) {
            _uiState.update { it.copy(slotStatuses = cookieStore.buildAllSlotStatuses(sessionPrefs)) }
            return
        }
        if (autoTaskEngine.state.value.isRunning) {
            autoTaskEngine.stop("Changement de navigateur (${slot.shortLabel})")
        }
        cookieStore.activateSlotCookies(previousSlot, slot, sessionPrefs)
        sessionPrefs.activeBrowserSlotId = slot.id
        autoTaskEngine.onCookieAccountSwitched(SiteTarget.PR_SOCIAL)
        autoTaskEngine.onCookieAccountSwitched(SiteTarget.INSTAGRAM)

        val statuses = cookieStore.buildAllSlotStatuses(sessionPrefs)
        _uiState.update { state ->
            state.copy(
                activeBrowserSlot = slot,
                slotStatuses = statuses,
                prTabState = BrowserTabState(currentUrl = targetPrUrl),
                igTabState = BrowserTabState(currentUrl = targetIgUrl),
                statusToast = "Vue WebView : ${slot.displayName}",
            )
        }
        accessorRef?.loadUrl(SiteTarget.PR_SOCIAL, targetPrUrl)
        accessorRef?.loadUrl(SiteTarget.INSTAGRAM, targetIgUrl)
        publishOverlaySnapshot()
        logEvent(
            level = "INFO",
            source = "Multi-compte",
            site = "Système",
            message = "Bascule vue sur ${slot.displayName} (données WebView séparées).",
        )
    }

    fun openMultiSlotLogin(slot: BrowserSlot, site: SiteTarget) {
        if (!slot.isTemporary) {
            return
        }
        if (MULTI_ACCOUNT_LOCKED) {
            return
        }
        if (!cookieStore.isMultiProfileSupported()) {
            showToast("Profil isolé indisponible sur cet appareil : ouverture annulée pour protéger le compte Principal.")
            return
        }
        val loginUrl = when (site) {
            SiteTarget.PR_SOCIAL -> SiteTarget.PR_SOCIAL.loginUrl
            SiteTarget.INSTAGRAM -> "https://www.instagram.com/accounts/login/"
            SiteTarget.TIKTOK -> SiteTarget.TIKTOK.loginUrl
        }
        if (autoTaskEngine.state.value.isRunning) {
            autoTaskEngine.stop("Connexion manuelle ${site.displayName} (${slot.shortLabel})")
        }
        val previousSlot = _uiState.value.activeBrowserSlot
        if (previousSlot != slot) {
            selectBrowserSlot(
                slot = slot,
                initialPrUrl = if (site == SiteTarget.PR_SOCIAL) loginUrl else SiteTarget.PR_SOCIAL.homeUrl,
                initialIgUrl = if (site == SiteTarget.INSTAGRAM) loginUrl else SiteTarget.INSTAGRAM.homeUrl,
            )
        } else {
            _uiState.update { state ->
                when (site) {
                    SiteTarget.PR_SOCIAL -> state.copy(prTabState = state.prTabState.copy(currentUrl = loginUrl))
                    SiteTarget.INSTAGRAM -> state.copy(igTabState = state.igTabState.copy(currentUrl = loginUrl))
                    SiteTarget.TIKTOK -> state.copy(ttTabState = state.ttTabState.copy(currentUrl = loginUrl))
                }
            }
            accessorRef?.loadUrl(site, loginUrl)
        }
        _uiState.update { state ->
            state.copy(
                isBrowserUnlocked = true,
                activeMainTab = MainTab.BROWSER,
                activeBrowserSite = site,
                showCookieManager = false,
                statusToast = "Connexion normale ${site.displayName} ouverte dans ${slot.shortLabel}",
            )
        }
        publishOverlaySnapshot()
        logEvent(
            level = "INFO",
            source = "Multi-compte",
            site = site.displayName,
            message = "Ouverture de la page de connexion normale dans ${slot.shortLabel} (profil isolé).",
        )
    }

    fun openMultiSlotVerificationUrl(slot: BrowserSlot, rawUrl: String) {
        if (!slot.isTemporary) {
            showToast("Le lien de vérification email est réservé au Multi-compte.")
            return
        }
        if (MULTI_ACCOUNT_LOCKED) {
            return
        }
        if (!cookieStore.isMultiProfileSupported()) {
            showToast("Profil isolé indisponible sur cet appareil : ouverture annulée pour protéger le compte Principal.")
            return
        }
        val verifiedUrl = validatePrVerificationUrl(rawUrl).getOrElse { err ->
            showToast(err.message ?: "Lien de vérification PR.SOCIAL invalide.")
            return
        }
        if (autoTaskEngine.state.value.isRunning) {
            autoTaskEngine.stop("Vérification email PR.SOCIAL (${slot.shortLabel})")
        }
        val previousSlot = _uiState.value.activeBrowserSlot
        if (previousSlot != slot) {
            selectBrowserSlot(slot, initialPrUrl = verifiedUrl)
        } else {
            _uiState.update { state ->
                state.copy(
                    prTabState = state.prTabState.copy(currentUrl = verifiedUrl),
                )
            }
            accessorRef?.loadUrl(SiteTarget.PR_SOCIAL, verifiedUrl)
        }
        _uiState.update { state ->
            state.copy(
                isBrowserUnlocked = true,
                activeMainTab = MainTab.BROWSER,
                activeBrowserSite = SiteTarget.PR_SOCIAL,
                showCookieManager = false,
                statusToast = "Lien de vérification PR.SOCIAL ouvert dans ${slot.shortLabel}",
            )
        }
        publishOverlaySnapshot()
        logEvent(
            level = "INFO",
            source = "Multi-compte",
            site = SiteTarget.PR_SOCIAL.displayName,
            message = "Ouverture d'un lien de vérification email dans ${slot.shortLabel} (profil isolé).",
        )
    }

    fun setMultiSlotCookie(
        slot: BrowserSlot,
        site: SiteTarget,
        rawCookieInput: String,
    ) {
        val injectLive = _uiState.value.activeBrowserSlot == slot
        val result = cookieStore.applyCookiesToMultiSlot(
            slot = slot,
            site = site,
            rawCookieInput = rawCookieInput,
            sessionPrefs = sessionPrefs,
            injectLiveWebView = injectLive,
        ).getOrElse { err ->
            showToast(err.message ?: "Cookie invalide")
            return
        }

        val statuses = cookieStore.buildAllSlotStatuses(sessionPrefs)
        _uiState.update { state ->
            state.copy(
                slotStatuses = statuses,
                statusToast = "${slot.shortLabel} · ${site.displayName} prêt (${result.cookieCount} cookies)",
            )
        }
        if (injectLive) {
            autoTaskEngine.onCookieAccountSwitched(site)
            accessorRef?.loadUrl(site, site.homeUrl)
            if (site == SiteTarget.INSTAGRAM) {
                viewModelScope.launch {
                    delay(1800)
                    autoTaskEngine.refreshIgUsername()
                }
            }
        }
        multiIgRunner.markCookieDirty(slot)
        multiCoordinator.onSlotCookieUpdated(slot)
        logEvent(
            level = "INFO",
            source = "Multi-compte",
            site = site.displayName,
            message = "${slot.shortLabel} : cookie ${site.displayName} mis à jour (${result.cookieCount} cookie(s)" +
                "${if (result.hasAuthCookie) " · session prête" else ""}).",
        )
    }

    fun clearMultiSlot(slot: BrowserSlot) {
        if (!slot.isTemporary) return
        val wasActive = _uiState.value.activeBrowserSlot == slot
        multiCoordinator.stopSlot(slot, "${slot.shortLabel} vidé")
        multiIgRunner.releaseSlot(slot)
        if (wasActive && autoTaskEngine.state.value.isRunning) {
            autoTaskEngine.stop("${slot.shortLabel} vidé")
        }
        cookieStore.clearMultiSlotData(
            slot = slot,
            sessionPrefs = sessionPrefs,
            alsoWipeDefaultIfActive = wasActive,
        )
        if (wasActive) {
            cookieStore.activateSlotCookies(slot, BrowserSlot.PRINCIPAL, sessionPrefs)
            sessionPrefs.activeBrowserSlotId = BrowserSlot.PRINCIPAL.id
            autoTaskEngine.onCookieAccountSwitched(SiteTarget.PR_SOCIAL)
            autoTaskEngine.onCookieAccountSwitched(SiteTarget.INSTAGRAM)
        }
        val statuses = cookieStore.buildAllSlotStatuses(sessionPrefs)
        _uiState.update { state ->
            state.copy(
                activeBrowserSlot = if (wasActive) BrowserSlot.PRINCIPAL else state.activeBrowserSlot,
                slotStatuses = statuses,
                prTabState = if (wasActive) BrowserTabState(currentUrl = SiteTarget.PR_SOCIAL.homeUrl) else state.prTabState,
                igTabState = if (wasActive) BrowserTabState(currentUrl = SiteTarget.INSTAGRAM.homeUrl) else state.igTabState,
                statusToast = "${slot.shortLabel} vidé",
            )
        }
        logEvent(
            level = "INFO",
            source = "Multi-compte",
            site = "Système",
            message = "Données et cookies de ${slot.shortLabel} effacés.",
        )
    }

    fun startSlotFromCookieManager(slot: BrowserSlot) {
        if (MULTI_ACCOUNT_LOCKED && slot.isTemporary) {
            return
        }
        val status = cookieStore.buildSlotStatus(slot, sessionPrefs)
        if (!status.isReady) {
            val missing = buildList {
                if (!status.isPrConnected || status.prSessionExpired) add("PR.SOCIAL")
                if (!status.isIgConnected || status.igSessionExpired) add("Instagram (cookie)")
            }.joinToString(" + ")
            showToast("${slot.shortLabel} incomplet : ajoutez $missing")
            return
        }
        if (slot.isTemporary) {
            cookieStore.snapshotPrincipalCookies(sessionPrefs)
            closeCookieManager()
            _uiState.update {
                it.copy(
                    isBrowserUnlocked = true,
                    activeMainTab = MainTab.BROWSER,
                    showCreatorSupportBanner = false,
                )
            }
            syncExternalOverlay()
            if (multiCoordinator.startSlot(slot)) {
                showToast("${slot.shortLabel} démarré (Python + scripts IG)")
            }
            return
        }
        if (_uiState.value.activeBrowserSlot != slot) {
            selectBrowserSlot(slot)
        }
        closeCookieManager()
        startFromGate()
    }

    fun openLoginSheet(site: SiteTarget) {
        if (!TIKTOK_LOGIN_ENABLED && site == SiteTarget.TIKTOK) {
            showToast("Connexion TikTok désactivée")
            return
        }
        _uiState.update { it.copy(activeLoginSheet = site) }
    }

    fun closeLoginSheet() {
        _uiState.update { it.copy(activeLoginSheet = null) }
    }

    fun refreshMultiAccountDiagnostic(): MultiAccountDiagnosticReport {
        val report = MultiAccountDiagnostics.inspect(
            context = getApplication(),
            multiProfileSupported = cookieStore.isMultiProfileSupported(),
            activeIsolatedWebViews = multiIgRunner.activeWebViewCount(),
        )
        _uiState.update { it.copy(multiAccountDiagnostic = report) }
        return report
    }

    fun openCookieManager(site: SiteTarget = SiteTarget.INSTAGRAM) {
        val targetSite = if (!TIKTOK_LOGIN_ENABLED && site == SiteTarget.TIKTOK) {
            SiteTarget.INSTAGRAM
        } else {
            site
        }
        _uiState.update {
            it.copy(
                showCookieManager = true,
                cookieManagerSite = targetSite,
                showMultiAccountLockedDialog = false,
                slotStatuses = cookieStore.buildAllSlotStatuses(sessionPrefs),
            )
        }
    }

    fun closeCookieManager() {
        _uiState.update { it.copy(showCookieManager = false) }
    }

    fun dismissMultiAccountLockedDialog() {
        _uiState.update { it.copy(showMultiAccountLockedDialog = false) }
    }

    fun setTikTokDesktopMode(enabled: Boolean) {
        sessionPrefs.tiktokDesktopMode = enabled
        _uiState.update { it.copy(tiktokDesktopMode = enabled) }
        showToast(if (enabled) "Mode PC TikTok activé (Code QR)" else "Mode mobile TikTok activé")
    }

    fun openTikTokCookieDialog() {
        if (!TIKTOK_LOGIN_ENABLED) {
            showToast("Connexion TikTok désactivée")
            return
        }
        _uiState.update { it.copy(showTikTokCookieDialog = true, tiktokCookieError = null) }
    }

    fun dismissTikTokCookieDialog() {
        _uiState.update { it.copy(showTikTokCookieDialog = false, tiktokCookieError = null) }
    }

    fun applyTikTokPrincipalCookie(rawInput: String) {
        if (!TIKTOK_LOGIN_ENABLED) {
            showToast("Connexion TikTok désactivée")
            return
        }
        cookieStore.applyPrincipalSiteCookies(
            site = SiteTarget.TIKTOK,
            rawCookieInput = rawInput,
            requireAuthCookie = true,
        ).onSuccess { result ->
            sessionPrefs.tiktokConfirmed = true
            sessionPrefs.ttSyncStepDone = false
            autoTaskEngine.onCookieAccountSwitched(SiteTarget.TIKTOK)
            _uiState.update { state ->
                state.copy(
                    isTiktokConnected = true,
                    showTikTokCookieDialog = false,
                    tiktokCookieError = null,
                    activeLoginSheet = null,
                    slotStatuses = cookieStore.buildAllSlotStatuses(sessionPrefs),
                    statusToast = "TikTok connecté par cookie (${result.cookieCount} cookies)",
                )
            }
            publishOverlaySnapshot()
            accessorRef?.loadUrl(SiteTarget.TIKTOK, SiteTarget.TIKTOK.homeUrl)
            viewModelScope.launch {
                delay(1800)
                autoTaskEngine.refreshTtUsername()
            }
            logEvent(
                level = "INFO",
                source = "Cookies",
                site = SiteTarget.TIKTOK.displayName,
                message = "Session TikTok importée par cookie (${result.cookieCount} cookie(s)).",
            )
        }.onFailure { err ->
            _uiState.update {
                it.copy(
                    tiktokCookieError = err.message ?: "Cookie TikTok invalide (sessionid requis).",
                )
            }
        }
    }

    fun reportSiteHttpAlert(site: SiteTarget, statusCode: Int, retryAfterHeader: String?) {
        autoTaskEngine.reportSiteHttpAlert(site, statusCode, retryAfterHeader)
    }

    fun exportLiveCookiesForSite(
        site: SiteTarget,
        slot: BrowserSlot = _uiState.value.activeBrowserSlot,
        onCopied: (String) -> Unit,
    ) {
        cookieStore.exportLiveCookies(site, slot)
            .onSuccess { (header, count) ->
                onCopied(header)
                showToast("$count cookie(s) ${site.displayName} copié(s)")
                logEvent(
                    level = "INFO",
                    source = "Cookies",
                    site = site.displayName,
                    message = "Export de $count cookie(s) actifs (${slot.shortLabel}) vers le presse-papiers.",
                )
            }
            .onFailure { err ->
                showToast(err.message ?: "Aucun cookie actif pour ${site.displayName}")
            }
    }

    fun importAndApplyCookies(
        site: SiteTarget,
        label: String,
        rawCookieInput: String,
        saveProfile: Boolean,
        onReloadSite: (SiteTarget, String) -> Unit = { _, _ -> },
    ) {
        if (!TIKTOK_LOGIN_ENABLED && site == SiteTarget.TIKTOK) {
            showToast("Connexion TikTok désactivée")
            return
        }
        val activeSlot = _uiState.value.activeBrowserSlot
        if (activeSlot.isTemporary) {
            setMultiSlotCookie(activeSlot, site, rawCookieInput)
            onReloadSite(site, site.homeUrl)
            closeCookieManager()
            return
        }
        val applied = cookieStore.applyCookiesToWebView(site, rawCookieInput, BrowserSlot.PRINCIPAL).getOrElse { err ->
            showToast(err.message ?: "Cookie invalide")
            return
        }
        val effectiveLabel = if (saveProfile) {
            cookieStore.saveProfile(site, label, applied.normalizedHeader)
                .getOrNull()?.label ?: label.ifBlank { site.displayName }
        } else {
            label.ifBlank { site.displayName }
        }
        finishCookieSwitch(
            site = site,
            profileLabel = effectiveLabel,
            cookieCount = applied.cookieCount,
            hasAuthCookie = applied.hasAuthCookie,
            onReloadSite = onReloadSite,
        )
    }

    fun activateSavedCookieProfile(
        profile: SavedCookieProfile,
        onReloadSite: (SiteTarget, String) -> Unit = { _, _ -> },
    ) {
        if (!TIKTOK_LOGIN_ENABLED && profile.site == SiteTarget.TIKTOK) {
            showToast("Connexion TikTok désactivée")
            return
        }
        val applied = cookieStore.applyCookiesToWebView(profile.site, profile.cookieHeader, BrowserSlot.PRINCIPAL).getOrElse { err ->
            showToast(err.message ?: "Impossible d'appliquer ce profil cookie")
            return
        }
        finishCookieSwitch(
            site = profile.site,
            profileLabel = profile.label,
            cookieCount = applied.cookieCount,
            hasAuthCookie = applied.hasAuthCookie,
            onReloadSite = onReloadSite,
        )
    }

    fun deleteSavedCookieProfile(id: String) {
        cookieStore.deleteProfile(id)
        showToast("Profil cookie supprimé")
    }

    private fun finishCookieSwitch(
        site: SiteTarget,
        profileLabel: String,
        cookieCount: Int,
        hasAuthCookie: Boolean,
        onReloadSite: (SiteTarget, String) -> Unit,
    ) {
        when (site) {
            SiteTarget.PR_SOCIAL -> sessionPrefs.prSocialConfirmed = true
            SiteTarget.INSTAGRAM -> sessionPrefs.instagramConfirmed = true
            SiteTarget.TIKTOK -> sessionPrefs.tiktokConfirmed = true
        }
        autoTaskEngine.onCookieAccountSwitched(site)
        _uiState.update { state ->
            state.copy(
                isPrSocialConnected = if (site == SiteTarget.PR_SOCIAL) true else state.isPrSocialConnected,
                isInstagramConnected = if (site == SiteTarget.INSTAGRAM) true else state.isInstagramConnected,
                isTiktokConnected = if (site == SiteTarget.TIKTOK) true else state.isTiktokConnected,
                slotStatuses = cookieStore.buildAllSlotStatuses(sessionPrefs),
                showCookieManager = false,
                activeLoginSheet = null,
                statusToast = "Compte « $profileLabel » activé ($cookieCount cookies)",
            )
        }
        publishOverlaySnapshot()
        accessorRef?.loadUrl(site, site.homeUrl)
        onReloadSite(site, site.homeUrl)
        if (site == SiteTarget.INSTAGRAM) {
            viewModelScope.launch {
                delay(1800)
                autoTaskEngine.refreshIgUsername()
            }
        } else if (TIKTOK_LOGIN_ENABLED && site == SiteTarget.TIKTOK) {
            viewModelScope.launch {
                delay(1800)
                autoTaskEngine.refreshTtUsername()
            }
        }
        logEvent(
            level = "INFO",
            source = "Cookies",
            site = site.displayName,
            message = "Bascule sur « $profileLabel » ($cookieCount cookie(s)" +
                "${if (hasAuthCookie) " · session auth prête" else ""}).",
        )
    }

    fun checkAutoSessionOnLoginPage(site: SiteTarget, currentUrl: String) {
        if (!DomainWhitelist.isSiteUrl(currentUrl, site)) return
        val state = _uiState.value
        val activeSlot = state.activeBrowserSlot
        val cm = cookieStore.resolveCookieManager(activeSlot) ?: return
        val cookies = try { cm.getCookie(currentUrl) } catch (_: Exception) { null }
        val detected = DomainWhitelist.detectSessionFromCookies(site, cookies) &&
            !DomainWhitelist.looksLikeLoginPath(currentUrl)

        if (detected) {
            if (activeSlot.isTemporary) {
                val hadReady = when (site) {
                    SiteTarget.PR_SOCIAL -> state.slotStatuses[activeSlot]?.let { it.isPrConnected && !it.prSessionExpired } == true
                    SiteTarget.INSTAGRAM -> state.slotStatuses[activeSlot]?.let { it.isIgConnected && !it.igSessionExpired } == true
                    SiteTarget.TIKTOK -> false
                }
                if (site != SiteTarget.TIKTOK && cookieStore.syncLiveSlotSessionIfDetected(activeSlot, site, sessionPrefs)) {
                    _uiState.update {
                        it.copy(
                            slotStatuses = cookieStore.buildAllSlotStatuses(sessionPrefs),
                            statusToast = if (!hadReady) "Session ${site.displayName} détectée (${activeSlot.shortLabel})" else it.statusToast,
                        )
                    }
                    publishOverlaySnapshot()
                }
                return
            }
            when (site) {
                SiteTarget.PR_SOCIAL -> if (!state.isPrSocialConnected) {
                    confirmAccountConnected(site, autoDetected = true)
                }
                SiteTarget.INSTAGRAM -> if (!state.isInstagramConnected) {
                    confirmAccountConnected(site, autoDetected = true)
                }
                SiteTarget.TIKTOK -> if (TIKTOK_LOGIN_ENABLED && !state.isTiktokConnected) {
                    confirmAccountConnected(site, autoDetected = true)
                }
            }
        }
    }

    fun confirmAccountConnected(site: SiteTarget, autoDetected: Boolean = false) {
        if (!TIKTOK_LOGIN_ENABLED && site == SiteTarget.TIKTOK) return
        when (site) {
            SiteTarget.PR_SOCIAL -> sessionPrefs.prSocialConfirmed = true
            SiteTarget.INSTAGRAM -> sessionPrefs.instagramConfirmed = true
            SiteTarget.TIKTOK -> sessionPrefs.tiktokConfirmed = true
        }
        cookieStore.snapshotPrincipalCookies(sessionPrefs)
        _uiState.update { state ->
            state.copy(
                isPrSocialConnected = if (site == SiteTarget.PR_SOCIAL) true else state.isPrSocialConnected,
                isInstagramConnected = if (site == SiteTarget.INSTAGRAM) true else state.isInstagramConnected,
                isTiktokConnected = if (site == SiteTarget.TIKTOK) true else state.isTiktokConnected,
                slotStatuses = cookieStore.buildAllSlotStatuses(sessionPrefs),
                activeLoginSheet = if (autoDetected) state.activeLoginSheet else null,
                statusToast = if (autoDetected) {
                    "Session ${site.displayName} détectée"
                } else {
                    "${site.displayName} connecté"
                },
            )
        }
        publishOverlaySnapshot()
        logEvent(
            level = "INFO",
            source = "Session",
            site = site.displayName,
            message = if (autoDetected) {
                "Connexion détectée automatiquement sur ${site.primaryDomain}."
            } else {
                "Session validée manuellement sur ${site.primaryDomain}."
            },
        )
    }

    fun unlockBrowser() {
        if (!_uiState.value.canUnlockBrowser) return
        _uiState.update {
            it.copy(
                isBrowserUnlocked = true,
                activeMainTab = MainTab.BROWSER,
            )
        }
        logEvent(
            level = "INFO",
            source = "Navigateur",
            site = "Système",
            message = "Navigateur déverrouillé (2/2 comptes connectés).",
        )
    }

    fun startFromGate(fromNightSchedule: Boolean = false) {
        val snapshot = _uiState.value
        if (!snapshot.canUnlockBrowser) return
        cookieStore.snapshotPrincipalCookies(sessionPrefs)

        val multiReady = if (MULTI_ACCOUNT_LOCKED) emptyList() else snapshot.readySlots.filter { it.isTemporary }
        if (multiReady.isNotEmpty() && !snapshot.isPrincipalReady) {
            if (!fromNightSchedule && sessionPrefs.nightModeEnabled) {
                sessionPrefs.nightStoppedKey = ""
                evaluateNightModeSchedule()
            }
            val toastText = if (fromNightSchedule || autoRunnerState.value.isNightModeActive) {
                "Mode Nuit démarré (${multiReady.size} navig. multi)..."
            } else if (multiReady.size > 1) {
                "🚀 ${multiReady.size} navigateurs multi lancés (Python + scripts IG)"
            } else {
                "Démarrage ${multiReady.first().shortLabel} (Python + scripts IG)..."
            }
            _uiState.update {
                it.copy(
                    isBrowserUnlocked = true,
                    activeMainTab = MainTab.BROWSER,
                    activeBrowserSite = SiteTarget.PR_SOCIAL,
                    showCreatorSupportBanner = false,
                    statusToast = toastText,
                )
            }
            syncExternalOverlay()
            multiCoordinator.startSlots(multiReady)
            return
        }
        // If Principal is ready, start Principal with user's DOM scripts AND launch any ready multi-slots in parallel!
        if (multiReady.isNotEmpty()) {
            multiCoordinator.startSlots(multiReady)
        }

        val targetSlot = snapshot.effectiveStartSlot
        if (targetSlot != snapshot.activeBrowserSlot) {
            selectBrowserSlot(targetSlot)
        }
        if (!fromNightSchedule && sessionPrefs.nightModeEnabled) {
            sessionPrefs.nightStoppedKey = ""
            evaluateNightModeSchedule()
        }
        val toastText = if (fromNightSchedule || autoRunnerState.value.isNightModeActive) {
            "Mode Nuit démarré (23h00 → 06h00)..."
        } else if (targetSlot.isTemporary) {
            "Démarrage PR SRY (${targetSlot.shortLabel})..."
        } else {
            "Démarrage automatique PR SRY..."
        }
        pendingAutoStartJob?.cancel()
        pendingAutoStart = true
        _uiState.update {
            it.copy(
                isBrowserUnlocked = true,
                activeMainTab = MainTab.BROWSER,
                activeBrowserSite = SiteTarget.PR_SOCIAL,
                statusToast = toastText,
            )
        }
        syncExternalOverlay()
        logEvent(
            level = "INFO",
            source = "PR SRY",
            site = "Système",
            message = "Démarrage lancé depuis l'accueil (${targetSlot.shortLabel} · PR.SOCIAL + Instagram).",
        )
        pendingAutoStartJob = viewModelScope.launch {
            // Wait up to ~3.5s for WebViews to mount and pr.social to settle, then start automatically
            repeat(14) {
                delay(250L)
                if (!pendingAutoStart) return@launch
                if (requiredWebViewsReady(accessorRef, _uiState.value) && it >= 8) {
                    triggerPendingAutoStart()
                    return@launch
                }
            }
            if (pendingAutoStart) {
                triggerPendingAutoStart()
            }
        }
    }

    private fun requiredWebViewsReady(acc: WebViewAccessor?, state: MainUiState): Boolean {
        if (acc == null) return false
        if (acc.getWebView(SiteTarget.PR_SOCIAL) == null) return false
        val igReady = if (state.activeBrowserSlot.isTemporary) {
            state.slotStatuses[state.activeBrowserSlot]?.isIgConnected == true
        } else {
            state.isInstagramConnected
        }
        if (igReady && acc.getWebView(SiteTarget.INSTAGRAM) == null) return false
        if (!igReady && state.isTiktokConnected && acc.getWebView(SiteTarget.TIKTOK) == null) return false
        return true
    }

    private fun triggerPendingAutoStart() {
        if (!pendingAutoStart) return
        if (!requiredWebViewsReady(accessorRef, _uiState.value)) return
        pendingAutoStart = false
        pendingAutoStartJob?.cancel()
        pendingAutoStartJob = null
        if (!autoRunnerState.value.isRunning) {
            autoTaskEngine.start()
        }
    }

    fun returnToGate() {
        pendingAutoStart = false
        pendingAutoStartJob?.cancel()
        pendingAutoStartJob = null
        _uiState.update { it.copy(isBrowserUnlocked = false) }
    }

    fun selectMainTab(tab: MainTab) {
        _uiState.update { it.copy(activeMainTab = tab) }
    }

    fun selectBrowserSite(site: SiteTarget) {
        if (!TIKTOK_LOGIN_ENABLED && site == SiteTarget.TIKTOK) return
        _uiState.update { it.copy(activeBrowserSite = site, activeMainTab = MainTab.BROWSER) }
        publishOverlaySnapshot()
    }

    fun toggleQuickScriptsBar() {
        _uiState.update { it.copy(quickScriptsExpanded = !it.quickScriptsExpanded) }
    }

    fun updateUrl(site: SiteTarget, url: String) {
        _uiState.update { state ->
            when (site) {
                SiteTarget.PR_SOCIAL -> {
                    if (state.prTabState.currentUrl == url) state
                    else state.copy(prTabState = state.prTabState.copy(currentUrl = url))
                }
                SiteTarget.INSTAGRAM -> {
                    if (state.igTabState.currentUrl == url) state
                    else state.copy(igTabState = state.igTabState.copy(currentUrl = url))
                }
                SiteTarget.TIKTOK -> {
                    val visibleUrl = if (AutoTaskEngine.isInternalSilentUrl(url)) SiteTarget.TIKTOK.homeUrl else url
                    if (state.ttTabState.currentUrl == visibleUrl) state
                    else state.copy(ttTabState = state.ttTabState.copy(currentUrl = visibleUrl))
                }
            }
        }
    }

    fun updateProgress(site: SiteTarget, progress: Int) {
        _uiState.update { state ->
            when (site) {
                SiteTarget.PR_SOCIAL -> {
                    if (state.prTabState.progress == progress) state
                    else state.copy(prTabState = state.prTabState.copy(progress = progress))
                }
                SiteTarget.INSTAGRAM -> {
                    if (state.igTabState.progress == progress) state
                    else state.copy(igTabState = state.igTabState.copy(progress = progress))
                }
                SiteTarget.TIKTOK -> {
                    if (state.ttTabState.progress == progress) state
                    else state.copy(ttTabState = state.ttTabState.copy(progress = progress))
                }
            }
        }
    }

    fun updateNavState(site: SiteTarget, canGoBack: Boolean, canGoForward: Boolean) {
        _uiState.update { state ->
            when (site) {
                SiteTarget.PR_SOCIAL -> {
                    if (state.prTabState.canGoBack == canGoBack && state.prTabState.canGoForward == canGoForward) {
                        state
                    } else {
                        state.copy(
                            prTabState = state.prTabState.copy(
                                canGoBack = canGoBack,
                                canGoForward = canGoForward,
                            )
                        )
                    }
                }
                SiteTarget.INSTAGRAM -> {
                    if (state.igTabState.canGoBack == canGoBack && state.igTabState.canGoForward == canGoForward) {
                        state
                    } else {
                        state.copy(
                            igTabState = state.igTabState.copy(
                                canGoBack = canGoBack,
                                canGoForward = canGoForward,
                            )
                        )
                    }
                }
                SiteTarget.TIKTOK -> {
                    if (state.ttTabState.canGoBack == canGoBack && state.ttTabState.canGoForward == canGoForward) {
                        state
                    } else {
                        state.copy(
                            ttTabState = state.ttTabState.copy(
                                canGoBack = canGoBack,
                                canGoForward = canGoForward,
                            )
                        )
                    }
                }
            }
        }
    }

    fun onBlockedNavigation(sourceSite: SiteTarget, blockedHost: String, reason: String) {
        val attempt = BlockedAttempt(
            sourceSite = sourceSite,
            blockedHost = blockedHost,
            reason = reason,
        )
        _uiState.update { state ->
            state.copy(
                lastBlockedBannerHost = blockedHost,
                blockedAttempts = (listOf(attempt) + state.blockedAttempts).take(50),
            )
        }
        logEvent(
            level = "BLOCKED",
            source = "Garde-fou",
            site = sourceSite.displayName,
            message = "Bloqué : $blockedHost ($reason)",
        )
        viewModelScope.launch {
            delay(4000)
            _uiState.update { current ->
                if (current.lastBlockedBannerHost == blockedHost) {
                    current.copy(lastBlockedBannerHost = null)
                } else current
            }
        }
    }

    fun dismissBlockedBanner() {
        _uiState.update { it.copy(lastBlockedBannerHost = null) }
    }

    fun openBlockedSheet() {
        _uiState.update { it.copy(showBlockedSheet = true) }
    }

    fun closeBlockedSheet() {
        _uiState.update { it.copy(showBlockedSheet = false) }
    }

    fun openDisconnectDialog() {
        _uiState.update { it.copy(showDisconnectDialog = true) }
    }

    fun closeDisconnectDialog() {
        _uiState.update { it.copy(showDisconnectDialog = false) }
    }

    fun performDisconnectAll(clearCookiesAction: (() -> Unit) -> Unit) {
        pendingAutoStart = false
        pendingAutoStartJob?.cancel()
        pendingAutoStartJob = null
        multiCoordinator.stopAll("Déconnexion — PR SRY arrêté")
        multiIgRunner.releaseAll()
        autoTaskEngine.stop("Déconnexion — PR SRY arrêté")
        clearCookiesAction {
            BrowserSlot.multiSlots.forEach { slot ->
                cookieStore.clearMultiSlotData(slot, sessionPrefs, alsoWipeDefaultIfActive = false)
            }
            sessionPrefs.clearAll()
            sessionPrefs.nightActivatedKey = ""
            sessionPrefs.nightStoppedKey = ""
            _uiState.update {
                MainUiState(
                    isBrowserUnlocked = false,
                    activeBrowserSlot = BrowserSlot.PRINCIPAL,
                    slotStatuses = cookieStore.buildAllSlotStatuses(sessionPrefs),
                    bubbleEnabled = sessionPrefs.bubbleEnabled,
                    bubbleForceClassic = sessionPrefs.bubbleForceClassic,
                    webViewSoftwareMode = sessionPrefs.webViewSoftwareMode,
                    dataSaverEnabled = sessionPrefs.dataSaverEnabled,
                    dataSaverBlockedCount = DataSaverPolicy.blockedRequestsCount.get(),
                    nightModeEnabled = sessionPrefs.nightModeEnabled,
                    updateFeedUrl = sessionPrefs.updateFeedUrl,
                    autoUpdatePaused = sessionPrefs.autoUpdatePaused,
                    domScriptsPaused = sessionPrefs.domScriptsPaused,
                    useRapidJsonEngine = sessionPrefs.useRapidJsonEngine,
                    statusToast = "Sessions déconnectées et cookies effacés",
                )
            }
            evaluateNightModeSchedule()
            publishOverlaySnapshot()
            logEvent(
                level = "INFO",
                source = "Session",
                site = "Système",
                message = "Déconnexion globale effectuée et navigateur verrouillé.",
            )
        }
    }

    fun sendBrowserCommand(command: BrowserCommand) {
        _browserCommands.tryEmit(command)
    }

    fun onPageFinishedInBrowser(site: SiteTarget, url: String) {
        val currentSlot = _uiState.value.activeBrowserSlot
        if (currentSlot.isTemporary && site != SiteTarget.TIKTOK) {
            if (DomainWhitelist.looksLikeLoginPath(url)) {
                val hasSavedSession = when (site) {
                    SiteTarget.PR_SOCIAL -> sessionPrefs.getMultiSlotPrCookie(currentSlot.id).isNotBlank()
                    SiteTarget.INSTAGRAM -> sessionPrefs.getMultiSlotIgCookie(currentSlot.id).isNotBlank()
                    SiteTarget.TIKTOK -> false
                }
                val alreadyFlagged = when (site) {
                    SiteTarget.PR_SOCIAL -> sessionPrefs.isMultiSlotPrExpired(currentSlot.id)
                    SiteTarget.INSTAGRAM -> sessionPrefs.isMultiSlotIgExpired(currentSlot.id)
                    SiteTarget.TIKTOK -> false
                }
                // Only flag as expired when a previously saved session got redirected to login.
                // Never warn when the user intentionally opens an empty slot to sign in normally.
                if (hasSavedSession && !alreadyFlagged) {
                    when (site) {
                        SiteTarget.PR_SOCIAL -> sessionPrefs.setMultiSlotPrExpired(currentSlot.id, true)
                        SiteTarget.INSTAGRAM -> sessionPrefs.setMultiSlotIgExpired(currentSlot.id, true)
                        SiteTarget.TIKTOK -> Unit
                    }
                    _uiState.update {
                        it.copy(
                            slotStatuses = cookieStore.buildAllSlotStatuses(sessionPrefs),
                            statusToast = "Session ${site.displayName} expirée dans ${currentSlot.shortLabel} — reconnectez-vous ou recollez le cookie",
                        )
                    }
                    logEvent(
                        level = "WARN",
                        source = "Multi-compte",
                        site = site.displayName,
                        message = "Session expirée dans ${currentSlot.shortLabel} (redirection vers login).",
                    )
                }
            } else {
                val prevStatus = _uiState.value.slotStatuses[currentSlot]
                val wasReady = when (site) {
                    SiteTarget.PR_SOCIAL -> prevStatus?.isPrConnected == true && !prevStatus.prSessionExpired
                    SiteTarget.INSTAGRAM -> prevStatus?.isIgConnected == true && !prevStatus.igSessionExpired
                    SiteTarget.TIKTOK -> false
                }
                if (cookieStore.syncLiveSlotSessionIfDetected(currentSlot, site, sessionPrefs)) {
                    _uiState.update {
                        it.copy(
                            slotStatuses = cookieStore.buildAllSlotStatuses(sessionPrefs),
                            statusToast = if (!wasReady) {
                                "Connexion ${site.displayName} détectée dans ${currentSlot.shortLabel}"
                            } else {
                                it.statusToast
                            },
                        )
                    }
                    publishOverlaySnapshot()
                    if (!wasReady) {
                        logEvent(
                            level = "INFO",
                            source = "Multi-compte",
                            site = site.displayName,
                            message = "Connexion normale détectée et isolée dans ${currentSlot.shortLabel}.",
                        )
                    }
                }
            }
        }
        autoTaskEngine.onPageFinished(site, url)
        val blocked = DataSaverPolicy.blockedRequestsCount.get()
        if (blocked != _uiState.value.dataSaverBlockedCount) {
            _uiState.update { it.copy(dataSaverBlockedCount = blocked) }
        }
        if (pendingAutoStart && site == SiteTarget.PR_SOCIAL) {
            viewModelScope.launch {
                delay(550L)
                triggerPendingAutoStart()
            }
        }
        if (sessionPrefs.domScriptsPaused) return
        val matchingAutoScripts = scripts.value.filter {
            it.isEnabled && it.runOnPageLoad && ScriptTarget.fromKey(it.targetSite).matches(site)
        }
        if (matchingAutoScripts.isEmpty()) return

        matchingAutoScripts.forEach { script ->
            viewModelScope.launch {
                if (script.delayMs > 0) {
                    delay(script.delayMs.coerceAtMost(30_000L))
                }
                dispatchScript(script, site)
            }
        }
    }

    fun runScript(script: ScriptEntity, preferredSite: SiteTarget? = null) {
        val target = ScriptTarget.fromKey(script.targetSite)
        val sitesToRun = when {
            preferredSite != null && target.matches(preferredSite) -> listOf(preferredSite)
            target == ScriptTarget.PR_SOCIAL -> listOf(SiteTarget.PR_SOCIAL)
            target == ScriptTarget.INSTAGRAM -> listOf(SiteTarget.INSTAGRAM)
            target == ScriptTarget.TIKTOK -> listOf(SiteTarget.TIKTOK)
            else -> listOf(_uiState.value.activeBrowserSite)
        }
        // Switch user to Browser view so they can watch execution immediately
        _uiState.update {
            it.copy(
                activeMainTab = MainTab.BROWSER,
                activeBrowserSite = sitesToRun.first(),
            )
        }
        sitesToRun.forEach { site ->
            viewModelScope.launch {
                if (script.delayMs > 0) {
                    logEvent(
                        level = "INFO",
                        source = script.name,
                        site = site.displayName,
                        message = "Exécution planifiée dans ${script.delayMs} ms...",
                    )
                    delay(script.delayMs.coerceAtMost(30_000L))
                }
                dispatchScript(script, site)
            }
        }
    }

    private fun dispatchScript(script: ScriptEntity, site: SiteTarget) {
        logEvent(
            level = "INFO",
            source = script.name,
            site = site.displayName,
            message = "Injection sur ${site.displayName}...",
        )
        _scriptRunEvents.tryEmit(
            ScriptRunEvent(
                scriptId = script.id,
                scriptName = script.name,
                targetSite = site,
                code = script.code,
            )
        )
    }

    fun onScriptDispatchResult(scriptId: Long, scriptName: String, site: SiteTarget, ok: Boolean, detail: String) {
        viewModelScope.launch {
            if (scriptId > 0) {
                repository.markScriptExecuted(scriptId, if (ok) "OK" else "ERREUR")
            }
            if (!ok) {
                repository.addLog("ERROR", scriptName, site.displayName, detail)
            }
        }
    }

    fun openNewScriptEditor(prefillCode: String = "") {
        if (!_uiState.value.isAdminUnlocked) {
            showToast("Code administrateur requis")
            return
        }
        _uiState.update {
            it.copy(
                isEditorOpen = true,
                editingScript = ScriptEntity(
                    name = "",
                    targetSite = ScriptTarget.BOTH.storageKey,
                    code = prefillCode,
                    isEnabled = true,
                    runOnPageLoad = false,
                ),
            )
        }
    }

    fun openEditScriptEditor(script: ScriptEntity) {
        if (!_uiState.value.isAdminUnlocked) {
            showToast("Code administrateur requis")
            return
        }
        _uiState.update {
            it.copy(isEditorOpen = true, editingScript = script)
        }
    }

    fun closeScriptEditor() {
        _uiState.update { it.copy(isEditorOpen = false, editingScript = null) }
    }

    fun saveScript(script: ScriptEntity, runAfterSave: Boolean = false) {
        if (!_uiState.value.isAdminUnlocked) {
            showToast("Code administrateur requis")
            return
        }
        viewModelScope.launch {
            val savedId = repository.saveScript(script)
            _uiState.update {
                it.copy(
                    isEditorOpen = false,
                    editingScript = null,
                    statusToast = "Script « ${script.name} » enregistré",
                )
            }
            repository.addLog(
                level = "INFO",
                source = script.name,
                site = ScriptTarget.fromKey(script.targetSite).displayLabel,
                message = "Script sauvegardé localement.",
            )
            if (runAfterSave && _uiState.value.isBrowserUnlocked) {
                runScript(script.copy(id = savedId))
            }
        }
    }

    fun toggleScriptEnabled(script: ScriptEntity) {
        if (!_uiState.value.isAdminUnlocked) {
            showToast("Code administrateur requis")
            return
        }
        viewModelScope.launch {
            repository.saveScript(script.copy(isEnabled = !script.isEnabled))
        }
    }

    fun duplicateScript(script: ScriptEntity) {
        if (!_uiState.value.isAdminUnlocked) {
            showToast("Code administrateur requis")
            return
        }
        viewModelScope.launch {
            repository.saveScript(
                script.copy(
                    id = 0L,
                    name = "${script.name} (copie)",
                    lastRunAt = null,
                    lastStatus = null,
                    createdAt = System.currentTimeMillis(),
                )
            )
            _uiState.update { it.copy(statusToast = "Script dupliqué") }
        }
    }

    fun deleteScript(script: ScriptEntity) {
        if (!_uiState.value.isAdminUnlocked) {
            showToast("Code administrateur requis")
            return
        }
        viewModelScope.launch {
            repository.deleteScript(script.id)
            _uiState.update { it.copy(statusToast = "Script supprimé") }
        }
    }

    fun setLogFilter(filter: LogFilter) {
        _uiState.update { it.copy(logFilter = filter) }
    }

    fun clearLogs() {
        viewModelScope.launch {
            repository.clearLogs()
            _uiState.update { it.copy(blockedAttempts = emptyList(), statusToast = "Journal effacé") }
        }
    }

    fun logEvent(level: String, source: String, site: String, message: String) {
        viewModelScope.launch {
            repository.addLog(level, source, site, message)
        }
    }

    fun consumeToast() {
        _uiState.update { it.copy(statusToast = null) }
    }

    fun showToast(message: String) {
        _uiState.update { it.copy(statusToast = message) }
    }

    fun openMultiProcessSheet() {
        multiProcessController.pingAll()
        _uiState.update { it.copy(showMultiProcessSheet = true) }
    }

    fun closeMultiProcessSheet() {
        _uiState.update { it.copy(showMultiProcessSheet = false) }
    }

    fun openIsolatedSlotBrowser(slotIndex: Int, site: SiteTarget = SiteTarget.PR_SOCIAL) {
        multiProcessController.openBrowserForSlot(getApplication(), slotIndex, site)
    }

    fun startIsolatedSlot(slotIndex: Int) {
        multiProcessController.startSlot(slotIndex, dataSaver = true)
    }

    fun pauseIsolatedSlot(slotIndex: Int) {
        multiProcessController.pauseSlot(slotIndex)
    }

    fun resumeIsolatedSlot(slotIndex: Int) {
        multiProcessController.resumeSlot(slotIndex)
    }

    fun stopIsolatedSlot(slotIndex: Int) {
        multiProcessController.stopSlot(slotIndex)
    }

    fun clearIsolatedSlot(slotIndex: Int) {
        multiProcessController.clearSlot(slotIndex)
        showToast("Données du compte isolé #$slotIndex effacées")
    }

    fun startAllIsolatedSlots() {
        multiProcessController.startAllSlots(dataSaver = true)
    }

    fun stopAllIsolatedSlots() {
        multiProcessController.stopAllSlots()
    }

    fun pingAllIsolatedSlots() {
        multiProcessController.pingAll()
    }

    fun setIsolatedOverlayMode(mode: com.example.multiprocess.IsolatedOverlayMode) {
        multiProcessController.setOverlayMode(mode)
    }

    companion object {
        /** Multi-compte is enabled via OS-level isolated Linux processes (:wb1–:wb4). */
        const val MULTI_ACCOUNT_LOCKED = false

        /** TikTok login/connection is disabled across the app. */
        const val TIKTOK_LOGIN_ENABLED = false

        /**
         * Validates a PR.SOCIAL email verification link pasted from Gmail.
         * Strictly requires HTTPS and an official pr.social domain.
         */
        fun validatePrVerificationUrl(rawUrl: String): Result<String> {
            val trimmed = rawUrl.trim()
            if (trimmed.isEmpty()) {
                return Result.failure(IllegalArgumentException("Collez d'abord le lien de vérification PR.SOCIAL."))
            }
            if (!DomainWhitelist.isSiteUrl(trimmed, SiteTarget.PR_SOCIAL)) {
                return Result.failure(
                    IllegalArgumentException("Lien invalide : seul un lien https://pr.social/... est autorisé."),
                )
            }
            return Result.success(trimmed)
        }
    }
}

sealed interface BrowserCommand {
    data class GoBack(val site: SiteTarget) : BrowserCommand
    data class GoForward(val site: SiteTarget) : BrowserCommand
    data class Reload(val site: SiteTarget) : BrowserCommand
    data class GoHome(val site: SiteTarget) : BrowserCommand
}
