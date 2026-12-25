package com.example.ui

import android.app.Application
import android.webkit.CookieManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import com.example.browser.AdminSecurity
import com.example.browser.AutoRunnerState
import com.example.browser.AutoTaskEngine
import com.example.browser.DataSaverPolicy
import com.example.browser.TaskMode
import com.example.browser.UpdateAnnouncement
import com.example.browser.UpdateChecker
import com.example.browser.WebViewAccessor
import com.example.data.AppDatabase
import com.example.data.ExecutionLogEntity
import com.example.data.ScriptEntity
import com.example.data.ScriptRepository
import com.example.data.SessionPreferences
import com.example.domain.BrowserProfileManager
import com.example.domain.BrowserProfileSlots
import com.example.domain.BrowserSlotSnapshot
import com.example.domain.BubbleSlotSummary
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
    val isAdminUnlocked: Boolean = false,
    val showCreatorSupportBanner: Boolean = false,
    val availableUpdate: UpdateAnnouncement? = null,
    val isCheckingUpdate: Boolean = false,
    val updateFeedUrl: String = UpdateChecker.DEFAULT_FEED_URL,
    val activeSlotId: Int = 1,
    val slots: List<BrowserSlotSnapshot> = BrowserProfileSlots.defaultSnapshots(),
    val activatedSlotIds: Set<Int> = emptySet(),
    val relayModeEnabled: Boolean = true,
    val relayCooldownUntilMs: Map<Int, Long> = emptyMap(),
    val relaySwitchCount: Int = 0,
    val deviceRamGb: Double = 0.0,
    val recommendedMaxSlots: Int = 3,
    val isMultiAccountHubOpen: Boolean = false,
    val multiProfileSupported: Boolean = false,
) {
    val activeSlot: BrowserSlotSnapshot
        get() = slots.firstOrNull { it.slotId == activeSlotId }
            ?: BrowserSlotSnapshot(slotId = activeSlotId)

    val activeSlotProfileName: String
        get() = activeSlot.profileName

    val activeSlotBadge: String
        get() = activeSlot.shortCode

    val activeSlotLabel: String
        get() = activeSlot.displayName

    val connectedCount: Int
        get() = (if (isPrSocialConnected) 1 else 0) + (if (isInstagramConnected) 1 else 0)

    val canUnlockBrowser: Boolean
        get() = isPrSocialConnected && isInstagramConnected

    val activeTabState: BrowserTabState
        get() = if (activeBrowserSite == SiteTarget.PR_SOCIAL) prTabState else igTabState
}

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val repository: ScriptRepository
    private val sessionPrefs: SessionPreferences = SessionPreferences(application)

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    val scripts: StateFlow<List<ScriptEntity>>
    val logs: StateFlow<List<ExecutionLogEntity>>
    val autoRunnerState: StateFlow<AutoRunnerState>

    private val autoTaskEngine: AutoTaskEngine
    private var accessorRef: WebViewAccessor? = null
    private var pendingAutoStart: Boolean = false
    private var pendingAutoStartJob: kotlinx.coroutines.Job? = null
    private var relayJob: kotlinx.coroutines.Job? = null
    private var relayActive: Boolean = false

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
        val initialSlots = BrowserProfileSlots.fromJsonString(
            raw = sessionPrefs.slotsStateJson,
            fallbackSlot1PrConfirmed = sessionPrefs.prSocialConfirmed,
            fallbackSlot1IgConfirmed = sessionPrefs.instagramConfirmed,
            fallbackSlot1PauseAnalysisJson = sessionPrefs.pauseAnalysisJson,
        )
        val initialActiveId = BrowserProfileSlots.sanitizeSlotId(sessionPrefs.activeSlotId)
        val initialActiveSlot = initialSlots.firstOrNull { it.slotId == initialActiveId } ?: initialSlots.first()
        val initialActivated = BrowserProfileSlots.resolveActivatedIds(
            slots = initialSlots,
            savedActivatedIds = BrowserProfileSlots.parseActivatedSlotIds(sessionPrefs.activatedSlotIdsCsv),
        )
        val multiSupported = BrowserProfileManager.isMultiProfileSupported()
        val ramInfo = readDeviceRamInfo(application)
        _uiState.update {
            it.copy(
                activeSlotId = initialActiveId,
                slots = initialSlots,
                activatedSlotIds = initialActivated,
                relayModeEnabled = sessionPrefs.relayModeEnabled,
                deviceRamGb = ramInfo.totalGb,
                recommendedMaxSlots = ramInfo.recommendedSlots,
                multiProfileSupported = multiSupported,
                prTabState = BrowserTabState(currentUrl = initialActiveSlot.prLastUrl),
                igTabState = BrowserTabState(currentUrl = initialActiveSlot.igLastUrl),
            )
        }
        autoTaskEngine.restoreSlotSnapshot(initialActiveSlot)
        autoTaskEngine.onPauseAnalysisChanged = { summary ->
            val json = summary.toJsonString()
            if (_uiState.value.activeSlotId == 1) {
                sessionPrefs.pauseAnalysisJson = json
            }
            updateActiveSlotSnapshot { it.copy(pauseAnalysisJson = json) }
        }
        autoTaskEngine.onRelayYield = { event -> handleRelayYield(event) }
        autoRunnerState = autoTaskEngine.state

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

        // Silently scan the configured GitHub update.json feed on launch (never blocks UI or offline use)
        if (sessionPrefs.updateFeedUrl.isNotBlank()) {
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
                        val title = when {
                            runner.isPaused -> "PR SRY · En pause ($badge)"
                            runner.batchRestRemainingSeconds > 0 -> "PR SRY · Pause $badge"
                            !runner.cycleArmed -> "PR SRY · $badge"
                            else -> "PR SRY · Cycle #${runner.cycleNumber} ($badge)"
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

        // Stop PR SRY if user taps "Arrêter" inside the persistent notification
        viewModelScope.launch {
            AutoRunnerForegroundService.stopRequests.collect {
                autoTaskEngine.stop("Arrêté depuis la notification")
                _uiState.update { it.copy(showCreatorSupportBanner = true) }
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
                    is BubbleOverlayCommand.SelectSlot -> {
                        selectBrowserSlot(command.slotId, unlockIfReady = false)
                    }
                    is BubbleOverlayCommand.SwitchSite -> {
                        selectBrowserSite(command.site)
                    }
                    BubbleOverlayCommand.OpenHome -> {
                        returnToGate()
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
        val activeSlot = state.activeSlot
        val effectiveActivated = BrowserProfileSlots.resolveActivatedIds(state.slots, state.activatedSlotIds)
        val nowMs = android.os.SystemClock.elapsedRealtime()
        val slotSummaries = state.slots.sortedBy { it.slotId }.map { slot ->
            val isActive = slot.slotId == state.activeSlotId
            val prOk = if (isActive) state.isPrSocialConnected else slot.prConfirmed
            val igOk = if (isActive) state.isInstagramConnected else slot.igConfirmed
            val readyAt = state.relayCooldownUntilMs[slot.slotId] ?: 0L
            val cooldownSec = ((readyAt - nowMs + 999L) / 1000L).toInt().coerceAtLeast(0)
            BubbleSlotSummary(
                id = slot.slotId,
                shortCode = slot.shortCode,
                label = slot.displayName,
                accentHex = slot.definition.accentHex,
                prConnected = prOk,
                igConnected = igOk,
                isActive = isActive,
                isActivated = (prOk && igOk) && slot.slotId in effectiveActivated,
                isRunning = isActive && runner.isRunning,
                isPaused = isActive && runner.isPaused,
                completedInSession = if (isActive) runner.completedInSession else slot.completedInSession,
                igUsername = if (isActive) (runner.igUsername ?: slot.igUsername) else slot.igUsername,
                balance = if (isActive) (runner.stats.balance ?: slot.balance) else slot.balance,
                cooldownRemainingSec = if (!isActive) cooldownSec else 0,
            )
        }
        BubbleOverlayStateHub.update(
            BubbleOverlaySnapshot(
                runner = runner,
                activeSite = state.activeBrowserSite,
                hasBlockedAlert = state.lastBlockedBannerHost != null,
                forceClassic = state.bubbleForceClassic,
                isAppInForeground = isAppInForeground,
                activeSlotId = state.activeSlotId,
                activeSlotShortCode = activeSlot.shortCode,
                activeSlotLabel = activeSlot.displayName,
                multiProfileSupported = state.multiProfileSupported,
                activatedCount = effectiveActivated.size,
                relayModeEnabled = state.relayModeEnabled,
                slots = slotSummaries,
            )
        )
    }

    private fun readDeviceRamInfo(app: Application): com.example.domain.DeviceRamInfo {
        return try {
            val am = app.getSystemService(android.content.Context.ACTIVITY_SERVICE) as? android.app.ActivityManager
            val memInfo = android.app.ActivityManager.MemoryInfo()
            am?.getMemoryInfo(memInfo)
            val totalGb = if (memInfo.totalMem > 0L) memInfo.totalMem / (1024.0 * 1024.0 * 1024.0) else 0.0
            val recommended = com.example.domain.RelayScheduler.recommendedSlotsForRamGb(totalGb)
            com.example.domain.DeviceRamInfo(
                totalGb = totalGb,
                recommendedSlots = recommended,
                isLowRam = am?.isLowRamDevice == true || (totalGb in 0.1..3.6),
            )
        } catch (_: Exception) {
            com.example.domain.DeviceRamInfo(totalGb = 0.0, recommendedSlots = 2, isLowRam = false)
        }
    }

    fun setRelayModeEnabled(enabled: Boolean) {
        sessionPrefs.relayModeEnabled = enabled
        _uiState.update {
            it.copy(
                relayModeEnabled = enabled,
                statusToast = if (enabled) {
                    "Relais Rapide activé (bascule auto entre navigateurs)"
                } else {
                    "Relais Rapide désactivé (1 navigateur fixe)"
                },
            )
        }
        publishOverlaySnapshot()
    }

    private fun handleRelayYield(event: com.example.domain.RelayYieldEvent): Boolean {
        val state = _uiState.value
        if (!state.relayModeEnabled) return false
        val effectiveActivated = BrowserProfileSlots.resolveActivatedIds(state.slots, state.activatedSlotIds)
            .filter { it in 1..com.example.domain.MULTI_SLOT_COUNT }
            .sorted()
        if (effectiveActivated.size < 2) return false

        val fromSlotId = state.activeSlotId
        val nowMs = android.os.SystemClock.elapsedRealtime()
        val updatedCooldowns = state.relayCooldownUntilMs.toMutableMap().apply {
            this[fromSlotId] = nowMs + event.waitMs.coerceAtLeast(1_000L)
        }
        val selection = com.example.domain.RelayScheduler.pickNextSlot(
            currentSlotId = fromSlotId,
            activatedIds = effectiveActivated,
            readyAtMsMap = updatedCooldowns,
            nowMs = nowMs,
        ) ?: return false

        relayActive = true
        relayJob?.cancel()
        relayJob = viewModelScope.launch {
            val fromCode = BrowserProfileSlots.definitionFor(fromSlotId).shortCode
            val nextCode = BrowserProfileSlots.definitionFor(selection.nextSlotId).shortCode
            autoTaskEngine.suspendForRelay("Relais $fromCode → $nextCode")
            // Capture the slot we are leaving cleanly; advance its cycle if it just hit 45 tasks
            val capturedRaw = autoTaskEngine.captureIntoSlotSnapshot(
                _uiState.value.activeSlot.copy(
                    prConfirmed = _uiState.value.isPrSocialConnected,
                    igConfirmed = _uiState.value.isInstagramConnected,
                    prLastUrl = _uiState.value.prTabState.currentUrl,
                    igLastUrl = _uiState.value.igTabState.currentUrl,
                )
            )
            val captured = if (event.reason == com.example.domain.RelayYieldReason.CYCLE_PAUSE) {
                capturedRaw.copy(
                    cycleNumber = capturedRaw.cycleNumber.coerceAtLeast(1) + 1,
                    completedInSession = 0,
                    midPauseDoneInCycle = false,
                    waitingForPrPauseAfter50 = false,
                )
            } else {
                capturedRaw
            }
            val updatedSlots = _uiState.value.slots.map { s ->
                if (s.slotId == fromSlotId) captured else s
            }
            persistSlots(updatedSlots)
            _uiState.update {
                it.copy(
                    slots = updatedSlots,
                    relayCooldownUntilMs = updatedCooldowns,
                )
            }

            // Wait only the shortest remaining cooldown if ALL activated browsers are cooling down
            if (selection.waitMs > 0L) {
                val targetCode = BrowserProfileSlots.definitionFor(selection.nextSlotId).shortCode
                var remaining = selection.waitMs
                while (remaining > 0L && relayActive) {
                    val secs = ((remaining + 999L) / 1000L).toInt().coerceAtLeast(1)
                    _uiState.update { it.copy(statusToast = "Relais · $targetCode prêt dans ${secs}s") }
                    publishOverlaySnapshot()
                    val step = minOf(remaining, 1_000L)
                    kotlinx.coroutines.delay(step)
                    remaining -= step
                }
            }
            if (!relayActive) return@launch

            logEvent(
                level = "INFO",
                source = "Relais Rapide",
                site = "$fromCode→$nextCode",
                message = "${event.reason.label} sur $fromCode — bascule instantanée vers $nextCode.",
            )

            if (selection.nextSlotId != _uiState.value.activeSlotId) {
                switchBrowserSlotInternal(
                    targetId = selection.nextSlotId,
                    unlockIfReady = true,
                    isRelayHandoff = true,
                )
                _uiState.update { it.copy(relaySwitchCount = it.relaySwitchCount + 1) }
                // Give Compose AndroidView factory a short window to attach the isolated Chromium profile
                kotlinx.coroutines.delay(450L)
            } else {
                // Re-clear expired cooldown when staying on the same slot
                val cleared = _uiState.value.relayCooldownUntilMs.toMutableMap().apply { remove(selection.nextSlotId) }
                _uiState.update { it.copy(relayCooldownUntilMs = cleared) }
            }
            if (!relayActive) return@launch
            autoTaskEngine.start()
            publishOverlaySnapshot()
        }
        return true
    }

    fun openMultiAccountHub() {
        _uiState.update { it.copy(isMultiAccountHubOpen = true) }
    }

    fun closeMultiAccountHub() {
        _uiState.update { it.copy(isMultiAccountHubOpen = false) }
    }

    fun activateConfiguredSlots() {
        val currentState = _uiState.value
        val readySlots = currentState.slots.filter { it.isFullyConnected }.sortedBy { it.slotId }
        if (readySlots.isEmpty()) {
            showToast("Connectez PR.SOCIAL et Instagram sur au moins 1 navigateur")
            return
        }
        val activatedIds = readySlots.map { it.slotId }.toSet()
        sessionPrefs.activatedSlotIdsCsv = BrowserProfileSlots.formatActivatedSlotIds(activatedIds)
        val firstSlotId = if (currentState.activeSlotId in activatedIds) {
            currentState.activeSlotId
        } else {
            readySlots.first().slotId
        }
        val codes = BrowserProfileSlots.formatSlotCodesList(activatedIds)
        _uiState.update {
            it.copy(
                activatedSlotIds = activatedIds,
                isMultiAccountHubOpen = false,
                statusToast = if (activatedIds.size == 1) {
                    "1 navigateur activé ($codes)"
                } else {
                    "${activatedIds.size} navigateurs activés ($codes)"
                },
            )
        }
        selectBrowserSlot(firstSlotId, unlockIfReady = true)
        logEvent(
            level = "INFO",
            source = "Multi-Compte",
            site = codes,
            message = "${activatedIds.size} navigateur(s) activé(s) : $codes.",
        )
    }

    private fun persistSlots(slots: List<BrowserSlotSnapshot>) {
        sessionPrefs.slotsStateJson = BrowserProfileSlots.toJsonString(slots)
        val slot1 = slots.firstOrNull { it.slotId == 1 }
        if (slot1 != null) {
            sessionPrefs.prSocialConfirmed = slot1.prConfirmed
            sessionPrefs.instagramConfirmed = slot1.igConfirmed
            sessionPrefs.pauseAnalysisJson = slot1.pauseAnalysisJson
        }
    }

    private fun updateActiveSlotSnapshot(transform: (BrowserSlotSnapshot) -> BrowserSlotSnapshot) {
        val currentState = _uiState.value
        val updated = currentState.slots.map { slot ->
            if (slot.slotId == currentState.activeSlotId) transform(slot) else slot
        }
        persistSlots(updated)
        _uiState.update { it.copy(slots = updated) }
    }

    fun selectBrowserSlot(slotId: Int, unlockIfReady: Boolean = false) {
        relayActive = false
        relayJob?.cancel()
        relayJob = null
        switchBrowserSlotInternal(
            targetId = BrowserProfileSlots.sanitizeSlotId(slotId),
            unlockIfReady = unlockIfReady,
            isRelayHandoff = false,
        )
    }

    private fun switchBrowserSlotInternal(
        targetId: Int,
        unlockIfReady: Boolean,
        isRelayHandoff: Boolean,
    ) {
        val currentState = _uiState.value
        if (targetId == currentState.activeSlotId) {
            if (unlockIfReady && currentState.canUnlockBrowser) {
                unlockBrowser()
            }
            return
        }

        // Capture live state & URLs for the slot we are leaving
        val wasRunning = autoRunnerState.value.isRunning
        if (wasRunning && !isRelayHandoff) {
            autoTaskEngine.stop("Bascule vers ${BrowserProfileSlots.definitionFor(targetId).shortCode}")
        }
        val updatedSlots = if (isRelayHandoff) {
            currentState.slots
        } else {
            val currentCaptured = autoTaskEngine.captureIntoSlotSnapshot(
                currentState.activeSlot.copy(
                    prConfirmed = currentState.isPrSocialConnected,
                    igConfirmed = currentState.isInstagramConnected,
                    prLastUrl = currentState.prTabState.currentUrl,
                    igLastUrl = currentState.igTabState.currentUrl,
                )
            )
            currentState.slots.map { slot ->
                if (slot.slotId == currentState.activeSlotId) currentCaptured else slot
            }
        }
        val targetSlot = updatedSlots.firstOrNull { it.slotId == targetId } ?: BrowserSlotSnapshot(slotId = targetId)

        // Probe cookies strictly inside the target slot's isolated Chromium profile
        val cm = BrowserProfileManager.getCookieManager(targetSlot.profileName)
        val prCookies = try { cm?.getCookie(SiteTarget.PR_SOCIAL.homeUrl) } catch (_: Exception) { null }
        val igCookies = try { cm?.getCookie(SiteTarget.INSTAGRAM.homeUrl) } catch (_: Exception) { null }
        val prDetected = DomainWhitelist.detectSessionFromCookies(SiteTarget.PR_SOCIAL, prCookies)
        val igDetected = DomainWhitelist.detectSessionFromCookies(SiteTarget.INSTAGRAM, igCookies)
        val targetPrConnected = targetSlot.prConfirmed || prDetected
        val targetIgConnected = targetSlot.igConfirmed || igDetected

        val syncedSlots = updatedSlots.map { slot ->
            if (slot.slotId == targetId) {
                slot.copy(prConfirmed = targetPrConnected, igConfirmed = targetIgConnected)
            } else slot
        }
        persistSlots(syncedSlots)
        sessionPrefs.activeSlotId = targetId

        autoTaskEngine.restoreSlotSnapshot(targetSlot)

        val shouldUnlock = if (unlockIfReady) (targetPrConnected && targetIgConnected) else currentState.isBrowserUnlocked && (targetPrConnected && targetIgConnected)
        val refreshedActivated = if (targetPrConnected && targetIgConnected) {
            (currentState.activatedSlotIds + targetId)
        } else {
            currentState.activatedSlotIds - targetId
        }
        val finalActivated = BrowserProfileSlots.resolveActivatedIds(syncedSlots, refreshedActivated)
        sessionPrefs.activatedSlotIdsCsv = BrowserProfileSlots.formatActivatedSlotIds(finalActivated)
        val clearedCooldowns = currentState.relayCooldownUntilMs.toMutableMap().apply { remove(targetId) }
        _uiState.update { state ->
            state.copy(
                activeSlotId = targetId,
                slots = syncedSlots,
                activatedSlotIds = finalActivated,
                relayCooldownUntilMs = clearedCooldowns,
                isPrSocialConnected = targetPrConnected,
                isInstagramConnected = targetIgConnected,
                isBrowserUnlocked = shouldUnlock,
                isMultiAccountHubOpen = if (shouldUnlock && unlockIfReady) false else state.isMultiAccountHubOpen,
                activeBrowserSite = if (isRelayHandoff) SiteTarget.PR_SOCIAL else state.activeBrowserSite,
                prTabState = BrowserTabState(currentUrl = targetSlot.prLastUrl),
                igTabState = BrowserTabState(currentUrl = targetSlot.igLastUrl),
                activeMainTab = if (shouldUnlock && unlockIfReady) MainTab.BROWSER else state.activeMainTab,
                statusToast = when {
                    isRelayHandoff -> "⚡ Relais → ${targetSlot.shortCode} · ${targetSlot.displayName}"
                    wasRunning -> "Bascule vers ${targetSlot.shortCode} · ${targetSlot.displayName} (ancien mis en veille)"
                    else -> "Navigateur actif : ${targetSlot.shortCode} · ${targetSlot.displayName}"
                },
            )
        }
        publishOverlaySnapshot()
        if (!isRelayHandoff) {
            logEvent(
                level = "INFO",
                source = "Multi-Compte",
                site = targetSlot.shortCode,
                message = "Bascule sur ${targetSlot.displayName} (profil isolé : ${targetSlot.profileName}).",
            )
        }
    }

    fun renameSlot(slotId: Int, newLabel: String) {
        val targetId = BrowserProfileSlots.sanitizeSlotId(slotId)
        val clean = newLabel.trim().take(24)
        val updated = _uiState.value.slots.map { slot ->
            if (slot.slotId == targetId) slot.copy(customLabel = clean) else slot
        }
        persistSlots(updated)
        _uiState.update {
            it.copy(
                slots = updated,
                statusToast = "Nom mis à jour : ${BrowserProfileSlots.definitionFor(targetId).shortCode} · ${clean.ifBlank { BrowserProfileSlots.definitionFor(targetId).defaultLabel }}",
            )
        }
        publishOverlaySnapshot()
    }

    fun resetSlotData(slotId: Int, clearProfileCookiesAction: (String, () -> Unit) -> Unit) {
        val targetId = BrowserProfileSlots.sanitizeSlotId(slotId)
        val targetSlot = _uiState.value.slots.firstOrNull { it.slotId == targetId } ?: return
        val isActive = targetId == _uiState.value.activeSlotId
        if (isActive && autoRunnerState.value.isRunning) {
            autoTaskEngine.stop("Réinitialisation de ${targetSlot.shortCode}")
        }
        clearProfileCookiesAction(targetSlot.profileName) {
            val resetSlot = BrowserSlotSnapshot(
                slotId = targetId,
                customLabel = targetSlot.customLabel,
            )
            val updatedSlots = _uiState.value.slots.map { slot ->
                if (slot.slotId == targetId) resetSlot else slot
            }
            val nextActivated = _uiState.value.activatedSlotIds - targetId
            sessionPrefs.activatedSlotIdsCsv = BrowserProfileSlots.formatActivatedSlotIds(nextActivated)
            persistSlots(updatedSlots)
            if (isActive) {
                autoTaskEngine.restoreSlotSnapshot(resetSlot)
            }
            _uiState.update { state ->
                state.copy(
                    slots = updatedSlots,
                    activatedSlotIds = nextActivated,
                    isPrSocialConnected = if (isActive) false else state.isPrSocialConnected,
                    isInstagramConnected = if (isActive) false else state.isInstagramConnected,
                    isBrowserUnlocked = if (isActive) false else state.isBrowserUnlocked,
                    prTabState = if (isActive) BrowserTabState(currentUrl = SiteTarget.PR_SOCIAL.homeUrl) else state.prTabState,
                    igTabState = if (isActive) BrowserTabState(currentUrl = SiteTarget.INSTAGRAM.homeUrl) else state.igTabState,
                    statusToast = "${targetSlot.displayName} réinitialisé",
                )
            }
            publishOverlaySnapshot()
            logEvent("INFO", "Multi-Compte", targetSlot.shortCode, "Données isolées réinitialisées pour ${targetSlot.displayName}.")
        }
    }

    fun setAppInForeground(inForeground: Boolean) {
        if (isAppInForeground == inForeground) return
        isAppInForeground = inForeground
        publishOverlaySnapshot()
        val app = getApplication<Application>()
        if (!inForeground && _uiState.value.bubbleEnabled && android.provider.Settings.canDrawOverlays(app)) {
            AutoRunnerForegroundService.showOverlay(app)
        }
    }

    fun startAutoRunner() {
        val pending = _uiState.value.availableUpdate
        if (pending != null && pending.mandatory) {
            showToast("Mise à jour obligatoire requise (${pending.versionName})")
            return
        }
        _uiState.update { it.copy(showCreatorSupportBanner = false) }
        autoTaskEngine.start()
    }

    fun togglePauseAutoRunner() {
        autoTaskEngine.togglePause()
    }

    fun stopAutoRunner() {
        stopAutoRunner("Arrêté par l'utilisateur")
    }

    fun stopAutoRunner(reason: String) {
        val wasRunning = autoRunnerState.value.isRunning || relayActive
        relayActive = false
        relayJob?.cancel()
        relayJob = null
        autoTaskEngine.stop(reason)
        if (wasRunning) {
            AutoRunnerForegroundService.showCreatorSupportNotification(getApplication())
            _uiState.update { it.copy(showCreatorSupportBanner = true) }
        }
    }

    fun dismissCreatorSupport() {
        _uiState.update { it.copy(showCreatorSupportBanner = false) }
    }

    fun setTaskMode(mode: TaskMode) {
        autoTaskEngine.setMode(mode)
    }

    fun setCooldownSeconds(seconds: Int) {
        autoTaskEngine.setCooldownSeconds(seconds)
    }

    fun setVibrationEnabled(enabled: Boolean) {
        autoTaskEngine.setVibrationEnabled(enabled)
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
                statusToast = "Lien GitHub enregistré — vérification...",
            )
        }
        checkForUpdates(manual = true)
        return true
    }

    fun refreshDetectedSessions() {
        val stateNow = _uiState.value
        val activeSlot = stateNow.activeSlot
        val refreshedSlots = stateNow.slots.map { slot ->
            val cm = BrowserProfileManager.getCookieManager(slot.profileName)
            val prCookies = try { cm?.getCookie(SiteTarget.PR_SOCIAL.homeUrl) } catch (_: Exception) { null }
            val igCookies = try { cm?.getCookie(SiteTarget.INSTAGRAM.homeUrl) } catch (_: Exception) { null }
            val prDetected = DomainWhitelist.detectSessionFromCookies(SiteTarget.PR_SOCIAL, prCookies)
            val igDetected = DomainWhitelist.detectSessionFromCookies(SiteTarget.INSTAGRAM, igCookies)
            slot.copy(
                prConfirmed = slot.prConfirmed || prDetected,
                igConfirmed = slot.igConfirmed || igDetected,
            )
        }
        persistSlots(refreshedSlots)
        val refreshedActive = refreshedSlots.firstOrNull { it.slotId == activeSlot.slotId } ?: activeSlot

        _uiState.update { state ->
            state.copy(
                slots = refreshedSlots,
                isPrSocialConnected = refreshedActive.prConfirmed,
                isInstagramConnected = refreshedActive.igConfirmed,
                bubbleEnabled = sessionPrefs.bubbleEnabled,
                bubbleForceClassic = sessionPrefs.bubbleForceClassic,
                webViewSoftwareMode = sessionPrefs.webViewSoftwareMode,
                dataSaverEnabled = sessionPrefs.dataSaverEnabled,
                dataSaverBlockedCount = DataSaverPolicy.blockedRequestsCount.get(),
                updateFeedUrl = sessionPrefs.updateFeedUrl,
            )
        }
        publishOverlaySnapshot()
    }

    fun openLoginSheet(site: SiteTarget, slotId: Int = _uiState.value.activeSlotId) {
        if (slotId != _uiState.value.activeSlotId) {
            selectBrowserSlot(slotId, unlockIfReady = false)
        }
        _uiState.update { it.copy(activeLoginSheet = site) }
    }

    fun closeLoginSheet() {
        _uiState.update { it.copy(activeLoginSheet = null) }
    }

    fun checkAutoSessionOnLoginPage(site: SiteTarget, currentUrl: String) {
        val cm = BrowserProfileManager.getCookieManager(_uiState.value.activeSlotProfileName) ?: return
        val cookies = try { cm.getCookie(currentUrl) } catch (_: Exception) { null }
        val detected = DomainWhitelist.detectSessionFromCookies(site, cookies) &&
            !DomainWhitelist.looksLikeLoginPath(currentUrl)

        if (detected) {
            when (site) {
                SiteTarget.PR_SOCIAL -> if (!_uiState.value.isPrSocialConnected) {
                    confirmAccountConnected(site, autoDetected = true)
                }
                SiteTarget.INSTAGRAM -> if (!_uiState.value.isInstagramConnected) {
                    confirmAccountConnected(site, autoDetected = true)
                }
            }
        }
    }

    fun confirmAccountConnected(site: SiteTarget, autoDetected: Boolean = false) {
        val activeSlotId = _uiState.value.activeSlotId
        val updatedSlots = _uiState.value.slots.map { slot ->
            if (slot.slotId == activeSlotId) {
                slot.copy(
                    prConfirmed = if (site == SiteTarget.PR_SOCIAL) true else slot.prConfirmed,
                    igConfirmed = if (site == SiteTarget.INSTAGRAM) true else slot.igConfirmed,
                )
            } else slot
        }
        val activeNowReady = updatedSlots.firstOrNull { it.slotId == activeSlotId }?.isFullyConnected == true
        val nextActivated = if (activeNowReady) {
            (_uiState.value.activatedSlotIds + activeSlotId)
        } else {
            _uiState.value.activatedSlotIds
        }
        sessionPrefs.activatedSlotIdsCsv = BrowserProfileSlots.formatActivatedSlotIds(nextActivated)
        persistSlots(updatedSlots)
        _uiState.update { state ->
            state.copy(
                slots = updatedSlots,
                activatedSlotIds = nextActivated,
                isPrSocialConnected = if (site == SiteTarget.PR_SOCIAL) true else state.isPrSocialConnected,
                isInstagramConnected = if (site == SiteTarget.INSTAGRAM) true else state.isInstagramConnected,
                activeLoginSheet = if (autoDetected) state.activeLoginSheet else null,
                statusToast = if (autoDetected) {
                    "Session ${site.displayName} détectée (${state.activeSlotBadge})"
                } else {
                    "${site.displayName} connecté sur ${state.activeSlotBadge}"
                },
            )
        }
        publishOverlaySnapshot()
        logEvent(
            level = "INFO",
            source = "Session",
            site = "${_uiState.value.activeSlotBadge} · ${site.displayName}",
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

    fun startFromGate() {
        if (!_uiState.value.canUnlockBrowser) return
        pendingAutoStartJob?.cancel()
        pendingAutoStart = true
        _uiState.update {
            it.copy(
                isBrowserUnlocked = true,
                activeMainTab = MainTab.BROWSER,
                activeBrowserSite = SiteTarget.PR_SOCIAL,
                statusToast = "Démarrage automatique PR SRY...",
            )
        }
        syncExternalOverlay()
        logEvent(
            level = "INFO",
            source = "PR SRY",
            site = "Système",
            message = "Démarrage lancé depuis l'accueil (tâches automatiques en arrière-plan).",
        )
        pendingAutoStartJob = viewModelScope.launch {
            // Wait up to ~3.5s for WebViews to mount and pr.social to settle, then start automatically
            repeat(14) {
                delay(250L)
                if (!pendingAutoStart) return@launch
                val acc = accessorRef
                if (acc?.getWebView(SiteTarget.PR_SOCIAL) != null &&
                    acc.getWebView(SiteTarget.INSTAGRAM) != null &&
                    it >= 8
                ) {
                    triggerPendingAutoStart()
                    return@launch
                }
            }
            if (pendingAutoStart) {
                triggerPendingAutoStart()
            }
        }
    }

    private fun triggerPendingAutoStart() {
        if (!pendingAutoStart) return
        val acc = accessorRef ?: return
        if (acc.getWebView(SiteTarget.PR_SOCIAL) == null ||
            acc.getWebView(SiteTarget.INSTAGRAM) == null
        ) return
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
            if (site == SiteTarget.PR_SOCIAL) {
                if (state.prTabState.currentUrl == url) state
                else state.copy(prTabState = state.prTabState.copy(currentUrl = url))
            } else {
                if (state.igTabState.currentUrl == url) state
                else state.copy(igTabState = state.igTabState.copy(currentUrl = url))
            }
        }
    }

    fun updateProgress(site: SiteTarget, progress: Int) {
        _uiState.update { state ->
            if (site == SiteTarget.PR_SOCIAL) {
                if (state.prTabState.progress == progress) state
                else state.copy(prTabState = state.prTabState.copy(progress = progress))
            } else {
                if (state.igTabState.progress == progress) state
                else state.copy(igTabState = state.igTabState.copy(progress = progress))
            }
        }
    }

    fun updateNavState(site: SiteTarget, canGoBack: Boolean, canGoForward: Boolean) {
        _uiState.update { state ->
            if (site == SiteTarget.PR_SOCIAL) {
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
            } else {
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
        relayActive = false
        relayJob?.cancel()
        relayJob = null
        autoTaskEngine.stop("Déconnexion — PR SRY arrêté")
        clearCookiesAction {
            sessionPrefs.clearAll()
            val freshSlots = BrowserProfileSlots.defaultSnapshots()
            autoTaskEngine.restoreSlotSnapshot(freshSlots.first())
            val ramInfo = readDeviceRamInfo(getApplication())
            _uiState.update {
                MainUiState(
                    isBrowserUnlocked = false,
                    bubbleEnabled = sessionPrefs.bubbleEnabled,
                    bubbleForceClassic = sessionPrefs.bubbleForceClassic,
                    webViewSoftwareMode = sessionPrefs.webViewSoftwareMode,
                    dataSaverEnabled = sessionPrefs.dataSaverEnabled,
                    dataSaverBlockedCount = DataSaverPolicy.blockedRequestsCount.get(),
                    updateFeedUrl = sessionPrefs.updateFeedUrl,
                    activeSlotId = 1,
                    slots = freshSlots,
                    relayModeEnabled = sessionPrefs.relayModeEnabled,
                    deviceRamGb = ramInfo.totalGb,
                    recommendedMaxSlots = ramInfo.recommendedSlots,
                    multiProfileSupported = BrowserProfileManager.isMultiProfileSupported(),
                    statusToast = "Sessions déconnectées et cookies effacés (3 navigateurs)",
                )
            }
            publishOverlaySnapshot()
            logEvent(
                level = "INFO",
                source = "Session",
                site = "Système",
                message = "Déconnexion globale effectuée sur les 3 navigateurs.",
            )
        }
    }

    fun sendBrowserCommand(command: BrowserCommand) {
        _browserCommands.tryEmit(command)
    }

    fun onPageFinishedInBrowser(site: SiteTarget, url: String) {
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
