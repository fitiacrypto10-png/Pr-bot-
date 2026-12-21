package com.example.ui

import android.app.Application
import android.webkit.CookieManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.browser.AutoRunnerState
import com.example.browser.AutoTaskEngine
import com.example.browser.TaskMode
import com.example.browser.WebViewAccessor
import com.example.data.AppDatabase
import com.example.data.ExecutionLogEntity
import com.example.data.ScriptEntity
import com.example.data.ScriptRepository
import com.example.data.SessionPreferences
import com.example.domain.DomainWhitelist
import com.example.domain.ScriptTarget
import com.example.domain.SiteTarget
import com.example.service.AutoRunnerForegroundService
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
    val quickScriptsExpanded: Boolean = true,
    val runnerPanelExpanded: Boolean = true,
    val bubbleEnabled: Boolean = true,
    val bubbleForceClassic: Boolean = false,
) {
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

        refreshDetectedSessions()

        // Keep Foreground Service & WakeLock synchronized with Automate execution (screen-off support)
        viewModelScope.launch {
            var wasRunning = false
            autoRunnerState.collect { runner ->
                if (runner.isRunning) {
                    wasRunning = true
                    val title = if (runner.batchRestRemainingSeconds > 0) {
                        "PR SRY · Pause ${AutoTaskEngine.formatCountdownMmSs(runner.batchRestRemainingSeconds)}"
                    } else {
                        "PR SRY · Cycle #${runner.cycleNumber} (${runner.completedInSession}/${runner.maxTasksPerSession})"
                    }
                    AutoRunnerForegroundService.startOrUpdate(
                        context = application,
                        title = title,
                        content = "${runner.phase.label} — ${runner.lastDetail}",
                    )
                } else if (wasRunning) {
                    wasRunning = false
                    AutoRunnerForegroundService.stop(application)
                }
            }
        }

        // Stop Automate if user taps "Arrêter" inside the persistent notification
        viewModelScope.launch {
            AutoRunnerForegroundService.stopRequests.collect {
                autoTaskEngine.stop("Arrêté depuis la notification")
            }
        }
    }

    override fun onCleared() {
        AutoRunnerForegroundService.stop(getApplication())
        super.onCleared()
    }

    fun attachWebViewAccessor(accessor: WebViewAccessor) {
        autoTaskEngine.attachAccessor(accessor)
    }

    fun detachWebViewAccessor() {
        autoTaskEngine.detachAccessor()
    }

    fun startAutoRunner() {
        autoTaskEngine.start()
    }

    fun stopAutoRunner() {
        autoTaskEngine.stop()
    }

    fun setTaskMode(mode: TaskMode) {
        autoTaskEngine.setMode(mode)
    }

    fun setCooldownSeconds(seconds: Int) {
        autoTaskEngine.setCooldownSeconds(seconds)
    }

    fun toggleRunnerPanel() {
        _uiState.update { it.copy(runnerPanelExpanded = !it.runnerPanelExpanded) }
    }

    fun refreshLiveData() {
        autoTaskEngine.refreshIgUsername()
        autoTaskEngine.refreshPrStats()
    }

    fun setBubbleEnabled(enabled: Boolean) {
        sessionPrefs.bubbleEnabled = enabled
        _uiState.update { it.copy(bubbleEnabled = enabled) }
    }

    fun setBubbleForceClassic(forceClassic: Boolean) {
        sessionPrefs.bubbleForceClassic = forceClassic
        _uiState.update { it.copy(bubbleForceClassic = forceClassic) }
    }

    fun refreshDetectedSessions() {
        val cm = try {
            CookieManager.getInstance()
        } catch (_: Exception) {
            null
        }
        val prCookies = try { cm?.getCookie(SiteTarget.PR_SOCIAL.homeUrl) } catch (_: Exception) { null }
        val igCookies = try { cm?.getCookie(SiteTarget.INSTAGRAM.homeUrl) } catch (_: Exception) { null }

        val prDetected = DomainWhitelist.detectSessionFromCookies(SiteTarget.PR_SOCIAL, prCookies)
        val igDetected = DomainWhitelist.detectSessionFromCookies(SiteTarget.INSTAGRAM, igCookies)

        _uiState.update { state ->
            state.copy(
                isPrSocialConnected = sessionPrefs.prSocialConfirmed || prDetected,
                isInstagramConnected = sessionPrefs.instagramConfirmed || igDetected,
                bubbleEnabled = sessionPrefs.bubbleEnabled,
                bubbleForceClassic = sessionPrefs.bubbleForceClassic,
            )
        }
    }

    fun openLoginSheet(site: SiteTarget) {
        _uiState.update { it.copy(activeLoginSheet = site) }
    }

    fun closeLoginSheet() {
        _uiState.update { it.copy(activeLoginSheet = null) }
    }

    fun checkAutoSessionOnLoginPage(site: SiteTarget, currentUrl: String) {
        val cm = try { CookieManager.getInstance() } catch (_: Exception) { null } ?: return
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
        when (site) {
            SiteTarget.PR_SOCIAL -> sessionPrefs.prSocialConfirmed = true
            SiteTarget.INSTAGRAM -> sessionPrefs.instagramConfirmed = true
        }
        _uiState.update { state ->
            state.copy(
                isPrSocialConnected = if (site == SiteTarget.PR_SOCIAL) true else state.isPrSocialConnected,
                isInstagramConnected = if (site == SiteTarget.INSTAGRAM) true else state.isInstagramConnected,
                activeLoginSheet = if (autoDetected) state.activeLoginSheet else null,
                statusToast = if (autoDetected) {
                    "Session ${site.displayName} détectée"
                } else {
                    "${site.displayName} marqué comme connecté"
                },
            )
        }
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

    fun returnToGate() {
        _uiState.update { it.copy(isBrowserUnlocked = false) }
    }

    fun selectMainTab(tab: MainTab) {
        _uiState.update { it.copy(activeMainTab = tab) }
    }

    fun selectBrowserSite(site: SiteTarget) {
        _uiState.update { it.copy(activeBrowserSite = site, activeMainTab = MainTab.BROWSER) }
    }

    fun toggleQuickScriptsBar() {
        _uiState.update { it.copy(quickScriptsExpanded = !it.quickScriptsExpanded) }
    }

    fun updateUrl(site: SiteTarget, url: String) {
        _uiState.update { state ->
            if (site == SiteTarget.PR_SOCIAL) {
                state.copy(prTabState = state.prTabState.copy(currentUrl = url))
            } else {
                state.copy(igTabState = state.igTabState.copy(currentUrl = url))
            }
        }
    }

    fun updateProgress(site: SiteTarget, progress: Int) {
        _uiState.update { state ->
            if (site == SiteTarget.PR_SOCIAL) {
                state.copy(prTabState = state.prTabState.copy(progress = progress))
            } else {
                state.copy(igTabState = state.igTabState.copy(progress = progress))
            }
        }
    }

    fun updateNavState(site: SiteTarget, canGoBack: Boolean, canGoForward: Boolean) {
        _uiState.update { state ->
            if (site == SiteTarget.PR_SOCIAL) {
                state.copy(
                    prTabState = state.prTabState.copy(
                        canGoBack = canGoBack,
                        canGoForward = canGoForward,
                    )
                )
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
        autoTaskEngine.stop("Déconnexion — PR SRY arrêté")
        clearCookiesAction {
            sessionPrefs.clearAll()
            _uiState.update {
                MainUiState(statusToast = "Sessions déconnectées et cookies effacés")
            }
            logEvent(
                level = "INFO",
                source = "Session",
                site = "Système",
                message = "Déconnexion globale effectuée. Navigateur verrouillé.",
            )
        }
    }

    fun sendBrowserCommand(command: BrowserCommand) {
        _browserCommands.tryEmit(command)
    }

    fun onPageFinishedInBrowser(site: SiteTarget, url: String) {
        autoTaskEngine.onPageFinished(site, url)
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
        _uiState.update {
            it.copy(isEditorOpen = true, editingScript = script)
        }
    }

    fun closeScriptEditor() {
        _uiState.update { it.copy(isEditorOpen = false, editingScript = null) }
    }

    fun saveScript(script: ScriptEntity, runAfterSave: Boolean = false) {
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
        viewModelScope.launch {
            repository.saveScript(script.copy(isEnabled = !script.isEnabled))
        }
    }

    fun duplicateScript(script: ScriptEntity) {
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
