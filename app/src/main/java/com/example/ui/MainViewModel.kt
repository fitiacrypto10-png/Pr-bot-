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
import com.example.browser.MultiSlotTaskCoordinator
import com.example.browser.NightModeScheduler
import com.example.browser.PythonApiClient
import com.example.browser.SlotCookieGateway
import com.example.browser.TaskMode
import com.example.browser.UpdateAnnouncement
import com.example.browser.UpdateChecker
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
    val isBrowserUnlocked: Boolean = false,
    val activeLoginSheet: SiteTarget? = null,
    val activeMainTab: MainTab = MainTab.BROWSER,
    val activeBrowserSite: SiteTarget = SiteTarget.PR_SOCIAL,
    val prTabState: BrowserTabState = BrowserTabState(currentUrl = SiteTarget.PR_SOCIAL.homeUrl),
    val igTabState: BrowserTabState = BrowserTabState(currentUrl = SiteTarget.INSTAGRAM.homeUrl),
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
    val autoUpdatePaused: Boolean = true,
    val showCookieManager: Boolean = false,
    val cookieManagerSite: SiteTarget = SiteTarget.INSTAGRAM,
    val savedCookieProfileCount: Int = 0,
    val activeBrowserSlot: BrowserSlot = BrowserSlot.PRINCIPAL,
    val slotStatuses: Map<BrowserSlot, BrowserSlotStatus> = emptyMap(),
    val domScriptsPaused: Boolean = true,
    val useRapidJsonEngine: Boolean = true,
    val runningSlots: Set<BrowserSlot> = emptySet(),
    val slotRunnerStates: Map<BrowserSlot, AutoRunnerState> = emptyMap(),
) {
    val connectedSocialCount: Int
        get() = if (isInstagramConnected) 1 else 0

    val connectedCount: Int
        get() = (if (isPrSocialConnected) 1 else 0) + connectedSocialCount

    val isPrincipalReady: Boolean
        get() = isPrSocialConnected && isInstagramConnected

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
                BrowserSlot.MULTI_1, BrowserSlot.MULTI_2 -> slotStatuses[slot]?.isReady == true
            }
        }

    val runningSlotCount: Int
        get() = runningSlots.size

    val readyMultiSlot: BrowserSlot?
        get() = BrowserSlot.multiSlots.firstOrNull { slotStatuses[it]?.isReady == true }

    val effectiveStartSlot: BrowserSlot
        get() = if (activeBrowserSlot == BrowserSlot.PRINCIPAL && !isPrincipalReady && readyMultiSlot != null) {
            readyMultiSlot!!
        } else {
            activeBrowserSlot
        }

    val readyMultiCount: Int
        get() = BrowserSlot.multiSlots.count { slotStatuses[it]?.isReady == true }

    val configuredMultiCount: Int
        get() = BrowserSlot.multiSlots.count { slotStatuses[it]?.hasAnyData == true }

    val canUnlockBrowser: Boolean
        get() = isPrincipalReady || activeSlotReady || readyMultiSlot != null

    val activeTabState: BrowserTabState
        get() = when (activeBrowserSite) {
            SiteTarget.PR_SOCIAL -> prTabState
            SiteTarget.INSTAGRAM -> igTabState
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
    private val multiCoordinator: MultiSlotTaskCoordinator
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
                        }
                        _uiState.update {
                            it.copy(
                                isPrSocialConnected = if (site == SiteTarget.PR_SOCIAL) false else it.isPrSocialConnected,
                                isInstagramConnected = if (site == SiteTarget.INSTAGRAM) false else it.isInstagramConnected,
                                slotStatuses = cookieStore.buildAllSlotStatuses(sessionPrefs),
                                statusToast = "Principal : reconnexion ${site.displayName} requise",
                            )
                        }
                    }
                }
            },
            log = { level, source, site, message -> logEvent(level, source, site, message) },
            onToast = { message -> showToast(message) },
        )

        autoRunnerState = combine(
            autoTaskEngine.state,
            multiCoordinator.slotStates,
            multiCoordinator.runningSlots,
            _uiState,
        ) { domRunner, slotStates, runningSlots, ui ->
            if (!ui.useRapidJsonEngine && domRunner.isRunning) {
                domRunner
            } else {
                val activeSlotState = slotStates[ui.activeBrowserSlot] ?: AutoRunnerState()
                val primaryRunning = if (activeSlotState.isRunning || runningSlots.isEmpty()) {
                    activeSlotState
                } else {
                    runningSlots.firstOrNull()?.let { slotStates[it] } ?: activeSlotState
                }
                if (runningSlots.size > 1) {
                    val sumSessionDone = runningSlots.sumOf { slotStates[it]?.completedInSession ?: 0 }
                    val sumTotalDone = runningSlots.sumOf { slotStates[it]?.completedTotal ?: 0 }
                    primaryRunning.copy(
                        isRunning = true,
                        completedInSession = sumSessionDone,
                        completedTotal = sumTotalDone,
                        lastDetail = "${runningSlots.size} navigateurs actifs · $sumTotalDone tâches",
                    )
                } else if (!ui.useRapidJsonEngine) {
                    domRunner
                } else {
                    primaryRunning
                }
            }
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = AutoRunnerState(),
        )

        viewModelScope.launch {
            combine(multiCoordinator.slotStates, multiCoordinator.runningSlots) { map, running ->
                map to running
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
        refreshDetectedSessions()

        viewModelScope.launch {
            cookieStore.profiles.collect { list ->
                _uiState.update { it.copy(savedCookieProfileCount = list.size) }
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
    }

    override fun onCleared() {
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
        if (!inForeground && _uiState.value.bubbleEnabled && android.provider.Settings.canDrawOverlays(app)) {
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
        if (sessionPrefs.useRapidJsonEngine) {
            cookieStore.snapshotPrincipalCookies(sessionPrefs)
            val targets = _uiState.value.readySlots.ifEmpty { listOf(_uiState.value.activeBrowserSlot) }
            val started = multiCoordinator.startSlots(targets)
            if (started.isNotEmpty()) {
                showToast(
                    if (started.size > 1) {
                        "${started.size} navigateurs lancés en simultané !"
                    } else {
                        "Moteur rapide démarré (${started.first().shortLabel})"
                    }
                )
            }
        } else {
            autoTaskEngine.start()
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
        if (!sessionPrefs.useRapidJsonEngine) {
            setUseRapidJsonEngine(true)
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
        val started = multiCoordinator.startSlots(ready)
        if (started.isNotEmpty()) {
            showToast(
                if (started.size > 1) {
                    "🚀 ${started.size} navigateurs lancés simultanément !"
                } else {
                    "Démarré sur ${started.first().shortLabel}"
                }
            )
        }
    }

    fun toggleSlotRunner(slot: BrowserSlot) {
        if (multiCoordinator.runningSlots.value.contains(slot)) {
            multiCoordinator.stopSlot(slot, "Arrêté (${slot.shortLabel})")
            showToast("${slot.shortLabel} arrêté")
            return
        }
        val status = cookieStore.buildSlotStatus(slot, sessionPrefs)
        if (!status.isReady) {
            showToast("${slot.shortLabel} incomplet : ajoutez PR.SOCIAL + Instagram")
            return
        }
        cookieStore.snapshotPrincipalCookies(sessionPrefs)
        if (!sessionPrefs.useRapidJsonEngine) {
            setUseRapidJsonEngine(true)
        }
        if (multiCoordinator.startSlot(slot)) {
            showToast("${slot.shortLabel} démarré en parallèle")
        }
    }

    fun stopAllMultiSlots() {
        stopAutoRunner("Arrêté par l'utilisateur")
    }

    fun togglePauseAutoRunner() {
        if (multiCoordinator.runningSlots.value.isNotEmpty()) {
            multiCoordinator.togglePauseAll()
        } else {
            autoTaskEngine.togglePause()
        }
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
        autoTaskEngine.stop(reason)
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
        } catch (_: Exception) {
            true
        }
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
            if (sessionPrefs.useRapidJsonEngine) {
                cookieStore.snapshotPrincipalCookies(sessionPrefs)
                val ready = _uiState.value.readySlots
                if (ready.isNotEmpty()) {
                    _uiState.update {
                        it.copy(
                            isBrowserUnlocked = true,
                            activeMainTab = MainTab.BROWSER,
                            activeBrowserSite = SiteTarget.PR_SOCIAL,
                            showCreatorSupportBanner = false,
                            statusToast = "Mode Nuit démarré (${ready.size} navig.)",
                        )
                    }
                    syncExternalOverlay()
                    multiCoordinator.startSlots(ready)
                    return
                }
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
        sessionPrefs.useRapidJsonEngine = paused
        if (paused && autoTaskEngine.state.value.isRunning) {
            autoTaskEngine.stop("Scripts DOM mis en pause")
        }
        _uiState.update {
            it.copy(
                domScriptsPaused = paused,
                useRapidJsonEngine = paused,
                statusToast = if (paused) {
                    "Scripts DOM en pause — moteur Python/JSON léger actif"
                } else {
                    "Scripts DOM réactivés sur WebView"
                },
            )
        }
        logEvent(
            level = "INFO",
            source = "Moteur",
            site = "Système",
            message = if (paused) {
                "Scripts DOM auto-tâche mis en pause (isolés). Bascule sur le moteur HTTP/JSON multi-navigateurs."
            } else {
                "Scripts DOM auto-tâche réactivés en mode WebView."
            },
        )
    }

    fun setUseRapidJsonEngine(enabled: Boolean) {
        setDomScriptsPaused(enabled)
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
        if (_uiState.value.bubbleEnabled && android.provider.Settings.canDrawOverlays(app)) {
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
                if (shouldShow) {
                    if (announcement.mandatory && autoRunnerState.value.isRunning) {
                        autoTaskEngine.stop("Mise à jour obligatoire (${announcement.versionName})")
                    }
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
                        "Mise à jour détectée : ${announcement.versionName} (${announcement.title})${if (announcement.mandatory) " [OBLIGATOIRE]" else ""}.",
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
        if (ann.mandatory) {
            showToast("Mise à jour obligatoire : impossible de fermer")
            return
        }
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
        val activeSlot = BrowserSlot.fromId(sessionPrefs.activeBrowserSlotId)
        val checkLivePrincipal = cookieStore.isMultiProfileSupported() || activeSlot == BrowserSlot.PRINCIPAL
        val cm = if (checkLivePrincipal) cookieStore.resolveCookieManager(BrowserSlot.PRINCIPAL) else null
        val prCookies = try { cm?.getCookie(SiteTarget.PR_SOCIAL.homeUrl) } catch (_: Exception) { null }
        val igCookies = try { cm?.getCookie(SiteTarget.INSTAGRAM.homeUrl) } catch (_: Exception) { null }
        val prConnected = sessionPrefs.prSocialConfirmed ||
            DomainWhitelist.detectSessionFromCookies(SiteTarget.PR_SOCIAL, prCookies)
        val igConnected = sessionPrefs.instagramConfirmed ||
            DomainWhitelist.detectSessionFromCookies(SiteTarget.INSTAGRAM, igCookies)
        sessionPrefs.prSocialConfirmed = prConnected
        sessionPrefs.instagramConfirmed = igConnected

        if (activeSlot.isTemporary && cookieStore.isMultiProfileSupported()) {
            cookieStore.activateSlotCookies(activeSlot, activeSlot, sessionPrefs)
        }
        val statuses = cookieStore.buildAllSlotStatuses(sessionPrefs)

        _uiState.update { state ->
            state.copy(
                isPrSocialConnected = prConnected,
                isInstagramConnected = igConnected,
                activeBrowserSlot = activeSlot,
                slotStatuses = statuses,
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
            )
        }
        evaluateNightModeSchedule()
        publishOverlaySnapshot()
    }

    fun selectBrowserSlot(slot: BrowserSlot) {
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
                prTabState = BrowserTabState(currentUrl = SiteTarget.PR_SOCIAL.homeUrl),
                igTabState = BrowserTabState(currentUrl = SiteTarget.INSTAGRAM.homeUrl),
                statusToast = "Vue WebView : ${slot.displayName}",
            )
        }
        accessorRef?.loadUrl(SiteTarget.PR_SOCIAL, SiteTarget.PR_SOCIAL.homeUrl)
        accessorRef?.loadUrl(SiteTarget.INSTAGRAM, SiteTarget.INSTAGRAM.homeUrl)
        publishOverlaySnapshot()
        logEvent(
            level = "INFO",
            source = "Multi-compte",
            site = "Système",
            message = "Bascule vue sur ${slot.displayName} (données WebView séparées).",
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
        val status = cookieStore.buildSlotStatus(slot, sessionPrefs)
        if (!status.isReady) {
            val missing = buildList {
                if (!status.isPrConnected || status.prSessionExpired) add("PR.SOCIAL (cookie de session)")
                if (!status.isIgConnected || status.igSessionExpired) add("Instagram (cookie)")
            }.joinToString(" + ")
            showToast("${slot.shortLabel} incomplet : ajoutez $missing")
            return
        }
        if (sessionPrefs.useRapidJsonEngine) {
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
                showToast("${slot.shortLabel} démarré en parallèle !")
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
        _uiState.update { it.copy(activeLoginSheet = site) }
    }

    fun closeLoginSheet() {
        _uiState.update { it.copy(activeLoginSheet = null) }
    }

    fun openCookieManager(site: SiteTarget = SiteTarget.INSTAGRAM) {
        _uiState.update {
            it.copy(
                showCookieManager = true,
                cookieManagerSite = site,
                slotStatuses = cookieStore.buildAllSlotStatuses(sessionPrefs),
            )
        }
    }

    fun closeCookieManager() {
        _uiState.update { it.copy(showCookieManager = false) }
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
        }
        autoTaskEngine.onCookieAccountSwitched(site)
        _uiState.update { state ->
            state.copy(
                isPrSocialConnected = if (site == SiteTarget.PR_SOCIAL) true else state.isPrSocialConnected,
                isInstagramConnected = if (site == SiteTarget.INSTAGRAM) true else state.isInstagramConnected,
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
        val state = _uiState.value
        val cm = cookieStore.resolveCookieManager(BrowserSlot.PRINCIPAL) ?: return
        val cookies = try { cm.getCookie(currentUrl) } catch (_: Exception) { null }
        val detected = DomainWhitelist.detectSessionFromCookies(site, cookies) &&
            !DomainWhitelist.looksLikeLoginPath(currentUrl)

        if (detected) {
            when (site) {
                SiteTarget.PR_SOCIAL -> if (!state.isPrSocialConnected) {
                    confirmAccountConnected(site, autoDetected = true)
                }
                SiteTarget.INSTAGRAM -> if (!state.isInstagramConnected) {
                    confirmAccountConnected(site, autoDetected = true)
                }
            }
        }
    }

    fun confirmAccountConnected(site: SiteTarget, autoDetected: Boolean = false) {
        when (site) {
            SiteTarget.PR_SOCIAL -> sessionPrefs.prSocialConfirmed = true
            SiteTarget.INSTAGRAM -> sessionPrefs.instagramConfirmed = true
        }
        cookieStore.snapshotPrincipalCookies(sessionPrefs)
        _uiState.update { state ->
            state.copy(
                isPrSocialConnected = if (site == SiteTarget.PR_SOCIAL) true else state.isPrSocialConnected,
                isInstagramConnected = if (site == SiteTarget.INSTAGRAM) true else state.isInstagramConnected,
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

        if (sessionPrefs.useRapidJsonEngine) {
            val ready = snapshot.readySlots
            if (ready.isNotEmpty()) {
                if (!fromNightSchedule && sessionPrefs.nightModeEnabled) {
                    sessionPrefs.nightStoppedKey = ""
                    evaluateNightModeSchedule()
                }
                val toastText = if (fromNightSchedule || autoRunnerState.value.isNightModeActive) {
                    "Mode Nuit démarré (${ready.size} navig.)..."
                } else if (ready.size > 1) {
                    "🚀 ${ready.size} navigateurs lancés en simultané !"
                } else {
                    "Démarrage PR SRY (${ready.first().shortLabel})..."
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
                multiCoordinator.startSlots(ready)
                return
            }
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
        if (currentSlot.isTemporary && DomainWhitelist.looksLikeLoginPath(url)) {
            val alreadyFlagged = when (site) {
                SiteTarget.PR_SOCIAL -> sessionPrefs.isMultiSlotPrExpired(currentSlot.id)
                SiteTarget.INSTAGRAM -> sessionPrefs.isMultiSlotIgExpired(currentSlot.id)
            }
            if (!alreadyFlagged) {
                when (site) {
                    SiteTarget.PR_SOCIAL -> sessionPrefs.setMultiSlotPrExpired(currentSlot.id, true)
                    SiteTarget.INSTAGRAM -> sessionPrefs.setMultiSlotIgExpired(currentSlot.id, true)
                }
                _uiState.update {
                    it.copy(
                        slotStatuses = cookieStore.buildAllSlotStatuses(sessionPrefs),
                        statusToast = "Cookie ${site.displayName} expiré dans ${currentSlot.shortLabel} — à recoller",
                    )
                }
                logEvent(
                    level = "WARN",
                    source = "Multi-compte",
                    site = site.displayName,
                    message = "Session temporaire expirée dans ${currentSlot.shortLabel} (redirection vers login).",
                )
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
}

sealed interface BrowserCommand {
    data class GoBack(val site: SiteTarget) : BrowserCommand
    data class GoForward(val site: SiteTarget) : BrowserCommand
    data class Reload(val site: SiteTarget) : BrowserCommand
    data class GoHome(val site: SiteTarget) : BrowserCommand
}
