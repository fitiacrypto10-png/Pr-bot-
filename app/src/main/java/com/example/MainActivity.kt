package com.example

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.zIndex
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.browser.RestrictedWebViewFactory
import com.example.data.BrowserSlot
import com.example.domain.ScriptTarget
import com.example.domain.SiteTarget
import com.example.service.CreatorLinks
import com.example.ui.MainTab
import com.example.ui.MainViewModel
import com.example.ui.components.BubbleCapabilities
import com.example.ui.components.CookieManagerSheet
import com.example.ui.components.FloatingAssistantBubbleOverlay
import com.example.ui.components.CreatorSupportDialog
import com.example.ui.components.MultiProcessAccountsSheet
import com.example.ui.components.UpdateAnnouncementDialog
import com.example.ui.screens.AccountLoginModal
import com.example.ui.screens.BlockedDomainsSheet
import com.example.ui.screens.BrowserWorkspace
import com.example.ui.screens.ConnectionGateScreen
import com.example.ui.screens.ConsoleAndAccountsScreen
import com.example.ui.screens.DualWebViewHolder
import com.example.ui.screens.ScriptEditorModal
import com.example.ui.screens.ScriptsScreen
import com.example.ui.theme.BlockedRose
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.EmeraldText
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianSurfaceElevated
import com.example.ui.theme.PRScriptBrowserTheme
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextTertiary
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            enableEdgeToEdge(
                statusBarStyle = SystemBarStyle.dark(Color.parseColor("#090B10")),
                navigationBarStyle = SystemBarStyle.dark(Color.parseColor("#10141D")),
            )
        } catch (_: Throwable) {
            // Safe fallback on OEM ROMs where edge-to-edge system bar styling throws
        }
        setContent {
            PRScriptBrowserTheme {
                PRScriptBrowserApp()
            }
        }
    }
}

@Composable
fun PRScriptBrowserApp(viewModel: MainViewModel = viewModel()) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val autoRunnerState by viewModel.autoRunnerState.collectAsStateWithLifecycle()
    val scripts by viewModel.scripts.collectAsStateWithLifecycle()
    val savedCookieProfiles by viewModel.savedCookieProfiles.collectAsStateWithLifecycle()
    val isolatedSlots by viewModel.isolatedSlots.collectAsStateWithLifecycle()
    val isolatedOverlayMode by viewModel.isolatedOverlayMode.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val webViewHolder = remember { DualWebViewHolder() }
    val context = LocalContext.current

    var pendingLaunchFromGate by remember { mutableStateOf(false) }
    var pendingLaunchSlot by remember { mutableStateOf<BrowserSlot?>(null) }
    var pendingLaunchAllSlots by remember { mutableStateOf(false) }
    var canDrawOverlays by remember { mutableStateOf(safeCanDrawOverlays(context)) }
    var isIgnoringBatteryOptimizations by remember {
        mutableStateOf(checkIgnoringBatteryOptimizations(context))
    }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { _ ->
        val slotToStart = pendingLaunchSlot
        val launchAll = pendingLaunchAllSlots
        pendingLaunchSlot = null
        pendingLaunchAllSlots = false
        if (launchAll) {
            pendingLaunchFromGate = false
            viewModel.startAllReadySlots()
        } else if (slotToStart != null) {
            pendingLaunchFromGate = false
            viewModel.startSlotFromCookieManager(slotToStart)
        } else if (pendingLaunchFromGate) {
            pendingLaunchFromGate = false
            viewModel.startFromGate()
        } else {
            viewModel.startAutoRunner()
        }
    }

    val overlayPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { _ ->
        canDrawOverlays = safeCanDrawOverlays(context)
        if (canDrawOverlays) {
            viewModel.setBubbleEnabled(true)
            viewModel.syncExternalOverlay()
            viewModel.showToast("Bulle flottante externe activée")
        } else {
            viewModel.showToast("Autorisation de superposition refusée")
        }
    }

    val requestOverlayPermission: () -> Unit = {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${context.packageName}"),
        )
        overlayPermissionLauncher.launch(intent)
    }

    val batteryOptimizationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { _ ->
        isIgnoringBatteryOptimizations = checkIgnoringBatteryOptimizations(context)
        if (isIgnoringBatteryOptimizations) {
            viewModel.showToast("Batterie : arrière-plan autorisé sans restriction")
        }
    }

    val openBatterySettings: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !checkIgnoringBatteryOptimizations(context)) {
            try {
                batteryOptimizationLauncher.launch(
                    Intent(
                        Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                        Uri.parse("package:${context.packageName}"),
                    )
                )
            } catch (_: Exception) {
                try {
                    context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                } catch (_: Exception) {
                    try {
                        context.startActivity(
                            Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.parse("package:${context.packageName}"),
                            )
                        )
                    } catch (_: Exception) {
                        // Safe no-op
                    }
                }
            }
        } else {
            try {
                val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                } else {
                    Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:${context.packageName}"),
                    )
                }
                context.startActivity(intent)
            } catch (_: Exception) {
                // Safe no-op
            }
        }
    }

    val startRunnerWithNotificationCheck: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            pendingLaunchFromGate = false
            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            viewModel.startAutoRunner()
        }
    }

    val startFromGateWithNotificationCheck: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            pendingLaunchSlot = null
            pendingLaunchFromGate = true
            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            viewModel.startFromGate()
        }
    }

    val startSlotWithNotificationCheck: (BrowserSlot) -> Unit = { slot ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            pendingLaunchSlot = slot
            pendingLaunchAllSlots = false
            pendingLaunchFromGate = false
            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            viewModel.startSlotFromCookieManager(slot)
        }
    }

    val startAllSlotsWithNotificationCheck: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            pendingLaunchAllSlots = true
            pendingLaunchSlot = null
            pendingLaunchFromGate = false
            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            viewModel.startAllReadySlots()
        }
    }

    LaunchedEffect(Unit) {
        if (!checkIgnoringBatteryOptimizations(context) && viewModel.consumeBatteryPromptOnLaunch()) {
            kotlinx.coroutines.delay(450L)
            openBatterySettings()
        }
    }

    LaunchedEffect(uiState.statusToast) {
        val message = uiState.statusToast ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        viewModel.consumeToast()
    }

    BackHandler(
        enabled = autoRunnerState.isRunning &&
            !uiState.isEditorOpen &&
            uiState.activeLoginSheet == null &&
            !uiState.showCookieManager &&
            !uiState.showMultiAccountLockedDialog &&
            (!uiState.isBrowserUnlocked || uiState.activeMainTab == MainTab.BROWSER)
    ) {
        (context as? Activity)?.moveTaskToBack(true)
    }

    BackHandler(
        enabled = uiState.isBrowserUnlocked &&
            uiState.activeMainTab != MainTab.BROWSER &&
            !uiState.isEditorOpen &&
            uiState.activeLoginSheet == null &&
            !uiState.showCookieManager &&
            !uiState.showMultiAccountLockedDialog
    ) {
        viewModel.selectMainTab(MainTab.BROWSER)
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    canDrawOverlays = safeCanDrawOverlays(context)
                    isIgnoringBatteryOptimizations = checkIgnoringBatteryOptimizations(context)
                    viewModel.setAppInForeground(true)
                    viewModel.syncExternalOverlay()
                }
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> viewModel.setAppInForeground(false)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.setAppInForeground(false)
        }
    }

    val noModalOpen = uiState.activeLoginSheet == null &&
        !uiState.isEditorOpen &&
        !uiState.showBlockedSheet &&
        !uiState.showCookieManager &&
        !uiState.showMultiAccountLockedDialog
    val isBrowserTabActive = uiState.isBrowserUnlocked && uiState.activeMainTab == MainTab.BROWSER
    val supportsAppBackdrop = BubbleCapabilities.effectiveBackdropBlur(uiState.bubbleForceClassic) &&
        uiState.bubbleEnabled &&
        noModalOpen &&
        !isBrowserTabActive
    val appBackdrop = if (supportsAppBackdrop) rememberLayerBackdrop() else null

    Box(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(if (appBackdrop != null) Modifier.layerBackdrop(appBackdrop) else Modifier),
        ) {
            Scaffold(
                containerColor = ObsidianBg,
                contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = {
                SnackbarHost(snackbarHostState) { data ->
                    Snackbar(
                        snackbarData = data,
                        containerColor = ObsidianSurfaceElevated,
                        contentColor = TextPrimary,
                        actionColor = EmeraldPrimary,
                    )
                }
            },
            bottomBar = {
                // Hide bottom NavigationBar on Gate or while browsing so the WebView is ultra-clean
                if (uiState.isBrowserUnlocked && uiState.activeMainTab != MainTab.BROWSER) {
                    NavigationBar(
                        containerColor = ObsidianSurface,
                        windowInsets = WindowInsets.navigationBars,
                    ) {
                        NavigationBarItem(
                            selected = false,
                            onClick = { viewModel.selectMainTab(MainTab.BROWSER) },
                            icon = {
                                Icon(
                                    imageVector = Icons.Outlined.Public,
                                    contentDescription = stringResource(R.string.nav_browser),
                                )
                            },
                            label = { Text(stringResource(R.string.nav_browser)) },
                            colors = navBarItemColors(),
                            modifier = Modifier.testTag("nav_browser_tab"),
                        )

                        NavigationBarItem(
                            selected = uiState.activeMainTab == MainTab.SCRIPTS,
                            onClick = { viewModel.selectMainTab(MainTab.SCRIPTS) },
                            icon = {
                                Icon(
                                    imageVector = if (uiState.activeMainTab == MainTab.SCRIPTS) {
                                        Icons.Filled.Code
                                    } else Icons.Outlined.Code,
                                    contentDescription = stringResource(R.string.nav_scripts),
                                )
                            },
                            label = { Text(stringResource(R.string.nav_scripts)) },
                            colors = navBarItemColors(),
                            modifier = Modifier.testTag("nav_scripts_tab"),
                        )

                        val blockedCount = uiState.blockedAttempts.size
                        NavigationBarItem(
                            selected = uiState.activeMainTab == MainTab.CONSOLE,
                            onClick = { viewModel.selectMainTab(MainTab.CONSOLE) },
                            icon = {
                                BadgedBox(
                                    badge = {
                                        if (blockedCount > 0) {
                                            Badge(
                                                containerColor = BlockedRose,
                                                contentColor = TextPrimary,
                                            ) {
                                                Text(
                                                    text = if (blockedCount > 99) "99+" else "$blockedCount",
                                                    style = MaterialTheme.typography.labelSmall,
                                                )
                                            }
                                        }
                                    }
                                ) {
                                    Icon(
                                        imageVector = if (uiState.activeMainTab == MainTab.CONSOLE) {
                                            Icons.Filled.Terminal
                                        } else Icons.Outlined.Terminal,
                                        contentDescription = stringResource(R.string.nav_console),
                                    )
                                }
                            },
                            label = { Text(stringResource(R.string.nav_console)) },
                            colors = navBarItemColors(),
                            modifier = Modifier.testTag("nav_console_tab"),
                        )
                    }
                }
            },
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                if (uiState.isBrowserUnlocked || autoRunnerState.isRunning) {
                    val browserVisible = uiState.isBrowserUnlocked && uiState.activeMainTab == MainTab.BROWSER
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .zIndex(if (browserVisible) 0f else -1f),
                    ) {
                        BrowserWorkspace(
                            uiState = uiState,
                            autoRunnerState = autoRunnerState,
                            scripts = scripts,
                            isVisible = browserVisible,
                            webViewHolder = webViewHolder,
                            browserCommands = viewModel.browserCommands,
                            scriptRunEvents = viewModel.scriptRunEvents,
                            onAttachAccessor = viewModel::attachWebViewAccessor,
                            onDetachAccessor = viewModel::detachWebViewAccessor,
                            onStartRunner = startRunnerWithNotificationCheck,
                            onStopRunner = viewModel::stopAutoRunner,
                            onModeChange = viewModel::setTaskMode,
                            onCooldownChange = viewModel::setCooldownSeconds,
                            onToggleRunnerPanel = viewModel::toggleRunnerPanel,
                            onRefreshLiveData = viewModel::refreshLiveData,
                            onClearPauseAnalysis = viewModel::clearPauseAnalysis,
                            onSelectSite = viewModel::selectBrowserSite,
                            onUrlChanged = viewModel::updateUrl,
                            onProgressChanged = viewModel::updateProgress,
                            onNavStateChanged = viewModel::updateNavState,
                            onPageFinished = viewModel::onPageFinishedInBrowser,
                            onBlockedNavigation = viewModel::onBlockedNavigation,
                            onConsoleLog = { level, source, site, message ->
                                viewModel.logEvent(level, source, site.displayName, message)
                            },
                            onScriptDispatchResult = viewModel::onScriptDispatchResult,
                            onRunScript = viewModel::runScript,
                            onToggleBubbleEnabled = { enabled ->
                                if (enabled && !safeCanDrawOverlays(context)) {
                                    requestOverlayPermission()
                                } else {
                                    viewModel.setBubbleEnabled(enabled)
                                }
                            },
                            onVibrationChange = viewModel::setVibrationEnabled,
                            onToggleDataSaver = viewModel::setDataSaverEnabled,
                            onToggleNightMode = viewModel::setNightModeEnabled,
                            onSetVerifySpeedMode = viewModel::setVerifySpeedMode,
                            onMeasureNetworkSpeed = { viewModel.measureNetworkSpeed(showToastResult = true) },
                            onToggleDomScriptsPaused = viewModel::setDomScriptsPaused,
                            onToggleRapidJsonEngine = viewModel::setUseRapidJsonEngine,
                            onStartAllSlots = startAllSlotsWithNotificationCheck,
                            onToggleSlotRunner = viewModel::toggleSlotRunner,
                            onToggleWebViewSoftwareMode = viewModel::setWebViewSoftwareMode,
                            onReturnToGate = viewModel::returnToGate,
                            onOpenScriptsTab = { viewModel.selectMainTab(MainTab.SCRIPTS) },
                            onOpenConsoleTab = { viewModel.selectMainTab(MainTab.CONSOLE) },
                            onOpenCookieManager = viewModel::openCookieManager,
                            onOpenMultiProcessSheet = viewModel::openMultiProcessSheet,
                            onSiteApiAlert = viewModel::reportSiteHttpAlert,
                            onDismissBlockedBanner = viewModel::dismissBlockedBanner,
                            onOpenBlockedSheet = viewModel::openBlockedSheet,
                            onCheckUpdates = { viewModel.checkForUpdates(manual = true) },
                            onRequestOverlayPermission = requestOverlayPermission,
                            onSendCommand = viewModel::sendBrowserCommand,
                        )
                    }
                }

                if (!uiState.isBrowserUnlocked) {
                    ConnectionGateScreen(
                        uiState = uiState,
                        isRunnerRunning = autoRunnerState.isRunning,
                        canDrawOverlays = canDrawOverlays,
                        isIgnoringBatteryOptimizations = isIgnoringBatteryOptimizations,
                        backdropEffectsEnabled = uiState.activeLoginSheet == null &&
                            !uiState.showCookieManager &&
                            !uiState.showMultiProcessSheet &&
                            !uiState.showMultiAccountLockedDialog,
                        onConnectClick = viewModel::openLoginSheet,
                        onOpenCookieManager = viewModel::openCookieManager,
                        onOpenMultiProcessSheet = viewModel::openMultiProcessSheet,
                        onToggleBubbleEnabled = { enabled ->
                            viewModel.setBubbleEnabled(enabled)
                            if (enabled && !safeCanDrawOverlays(context)) {
                                requestOverlayPermission()
                            }
                        },
                        onToggleNightMode = viewModel::setNightModeEnabled,
                        onRequestOverlayPermission = requestOverlayPermission,
                        onOpenBatterySettings = openBatterySettings,
                        onStartFromGate = startFromGateWithNotificationCheck,
                        onUnlockBrowser = viewModel::unlockBrowser,
                    )
                }

                if (uiState.isBrowserUnlocked && uiState.activeMainTab == MainTab.SCRIPTS) {
                    ScriptsScreen(
                        scripts = scripts,
                        isAdminUnlocked = uiState.isAdminUnlocked,
                        updateFeedUrl = uiState.updateFeedUrl,
                        domScriptsPaused = uiState.domScriptsPaused,
                        onToggleDomScriptsPaused = viewModel::setDomScriptsPaused,
                        autoUpdatePaused = uiState.autoUpdatePaused,
                        onToggleAutoUpdatePaused = viewModel::setAutoUpdatePaused,
                        onUnlockAdmin = viewModel::unlockAdmin,
                        onLockAdmin = viewModel::lockAdmin,
                        onSaveUpdateFeedUrl = viewModel::setUpdateFeedUrl,
                        onCreateNew = viewModel::openNewScriptEditor,
                        onEdit = viewModel::openEditScriptEditor,
                        onRun = { script -> viewModel.runScript(script) },
                        onToggleEnabled = viewModel::toggleScriptEnabled,
                        onDuplicate = viewModel::duplicateScript,
                        onDelete = viewModel::deleteScript,
                        onShowMessage = viewModel::showToast,
                    )
                }

                if (uiState.isBrowserUnlocked && uiState.activeMainTab == MainTab.CONSOLE) {
                    val logs by viewModel.logs.collectAsStateWithLifecycle()
                    ConsoleAndAccountsScreen(
                        uiState = uiState,
                        logs = logs,
                        isIgnoringBatteryOptimizations = isIgnoringBatteryOptimizations,
                        onFilterChange = viewModel::setLogFilter,
                        onClearLogs = viewModel::clearLogs,
                        onReconnectSite = viewModel::openLoginSheet,
                        onOpenCookieManager = viewModel::openCookieManager,
                        onOpenMultiProcessSheet = viewModel::openMultiProcessSheet,
                        onToggleBubbleEnabled = { enabled ->
                            if (enabled && !safeCanDrawOverlays(context)) {
                                requestOverlayPermission()
                            } else {
                                viewModel.setBubbleEnabled(enabled)
                            }
                        },
                        onToggleBubbleForceClassic = viewModel::setBubbleForceClassic,
                        onOpenBatterySettings = openBatterySettings,
                        onRequestDisconnectAll = viewModel::openDisconnectDialog,
                        onDismissDisconnectDialog = viewModel::closeDisconnectDialog,
                        onConfirmDisconnectAll = {
                            viewModel.performDisconnectAll { done ->
                                RestrictedWebViewFactory.clearAllSessionCookies {
                                    webViewHolder.destroyAll()
                                    done()
                                }
                            }
                        },
                    )
                }
            }
        }
        }

        if (uiState.bubbleEnabled && noModalOpen) {
            val quickScriptsForSite = remember(scripts, uiState.activeBrowserSite, uiState.isAdminUnlocked) {
                if (!uiState.isAdminUnlocked) {
                    emptyList()
                } else {
                    scripts.filter {
                        it.isEnabled && ScriptTarget.fromKey(it.targetSite).matches(uiState.activeBrowserSite)
                    }
                }
            }
            FloatingAssistantBubbleOverlay(
                runner = autoRunnerState,
                activeSite = uiState.activeBrowserSite,
                quickScripts = quickScriptsForSite,
                forceClassic = uiState.bubbleForceClassic,
                hasBlockedAlert = uiState.lastBlockedBannerHost != null,
                backdrop = appBackdrop,
                onStartRunner = {
                    if (!uiState.isBrowserUnlocked && uiState.canUnlockBrowser) {
                        startFromGateWithNotificationCheck()
                    } else {
                        startRunnerWithNotificationCheck()
                    }
                },
                onTogglePauseRunner = viewModel::togglePauseAutoRunner,
                onStopRunner = { viewModel.stopAutoRunner("Arrêté depuis la bulle") },
                onSwitchSite = { site ->
                    if (!uiState.isBrowserUnlocked && uiState.canUnlockBrowser) {
                        viewModel.unlockBrowser()
                    }
                    viewModel.selectBrowserSite(site)
                },
                onRunScript = { script ->
                    if (!uiState.isBrowserUnlocked && uiState.canUnlockBrowser) {
                        viewModel.unlockBrowser()
                    }
                    viewModel.runScript(script, uiState.activeBrowserSite)
                },
                onOpenScripts = {
                    if (uiState.isBrowserUnlocked) viewModel.selectMainTab(MainTab.SCRIPTS)
                },
                onOpenConsole = {
                    if (uiState.isBrowserUnlocked) viewModel.selectMainTab(MainTab.CONSOLE)
                },
                onHideBubble = { viewModel.setBubbleEnabled(false) },
            )
        }

        // Login WebView Modal (used on Gate step 01 / 02 and from Console → Reconnecter)
        AnimatedVisibility(
            visible = uiState.activeLoginSheet != null,
            enter = fadeIn(androidx.compose.animation.core.tween(160)),
            exit = fadeOut(androidx.compose.animation.core.tween(100)),
        ) {
            uiState.activeLoginSheet?.let { targetSite ->
                AccountLoginModal(
                    site = targetSite,
                    isConnected = when (targetSite) {
                        SiteTarget.PR_SOCIAL -> uiState.isPrSocialConnected
                        SiteTarget.INSTAGRAM -> uiState.isInstagramConnected
                        SiteTarget.TIKTOK -> uiState.isTiktokConnected
                    },
                    useSoftwareRendering = uiState.webViewSoftwareMode,
                    desktopMode = targetSite == SiteTarget.TIKTOK && uiState.tiktokDesktopMode,
                    lastBlockedHost = uiState.lastBlockedBannerHost,
                    onUrlLoaded = viewModel::checkAutoSessionOnLoginPage,
                    onBlocked = viewModel::onBlockedNavigation,
                    onConsoleLog = { level, source, site, message ->
                        viewModel.logEvent(level, source, site.displayName, message)
                    },
                    onToggleSoftwareMode = viewModel::setWebViewSoftwareMode,
                    onToggleDesktopMode = viewModel::setTikTokDesktopMode,
                    onOpenCookieManager = viewModel::openCookieManager,
                    onOpenTikTokCookie = viewModel::openTikTokCookieDialog,
                    onConfirmSession = { site ->
                        viewModel.confirmAccountConnected(site, autoDetected = false)
                    },
                    onClose = viewModel::closeLoginSheet,
                )
            }
        }

        // Full-Screen Script Editor Overlay (only accessible when Admin unlocked)
        AnimatedVisibility(
            visible = uiState.isAdminUnlocked && uiState.isEditorOpen && uiState.editingScript != null,
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            uiState.editingScript?.let { editing ->
                ScriptEditorModal(
                    initialScript = editing,
                    onSave = viewModel::saveScript,
                    onDismiss = viewModel::closeScriptEditor,
                    onShowMessage = viewModel::showToast,
                )
            }
        }

        // Blocked Navigation Attempts Bottom Sheet
        if (uiState.showBlockedSheet) {
            BlockedDomainsSheet(
                attempts = uiState.blockedAttempts,
                onDismiss = viewModel::closeBlockedSheet,
            )
        }

        // Direct single-account Cookie Login / Import / Export Sheet
        if (uiState.showCookieManager) {
            CookieManagerSheet(
                initialSite = uiState.cookieManagerSite,
                isPrConnected = uiState.isPrSocialConnected,
                isIgConnected = uiState.isInstagramConnected,
                isTtConnected = uiState.isTiktokConnected,
                profiles = savedCookieProfiles,
                onExportSiteCookies = { site, onCopied ->
                    viewModel.exportLiveCookiesForSite(
                        site = site,
                        slot = BrowserSlot.PRINCIPAL,
                        onCopied = onCopied,
                    )
                },
                onImportAndConnectCookie = { site, label, raw, save ->
                    viewModel.importAndApplyCookies(site, label, raw, save) { reloadedSite, url ->
                        webViewHolder.get(reloadedSite)?.post {
                            webViewHolder.get(reloadedSite)?.loadUrl(url)
                        }
                    }
                },
                onActivateProfile = { profile ->
                    viewModel.activateSavedCookieProfile(profile) { reloadedSite, url ->
                        webViewHolder.get(reloadedSite)?.post {
                            webViewHolder.get(reloadedSite)?.loadUrl(url)
                        }
                    }
                },
                onDeleteProfile = viewModel::deleteSavedCookieProfile,
                onDismiss = viewModel::closeCookieManager,
            )
        }

        // Multi-Process Isolated Browsers Sheet (:wb1–:wb4, including Principal)
        if (uiState.showMultiProcessSheet) {
            MultiProcessAccountsSheet(
                slots = isolatedSlots,
                overlayMode = isolatedOverlayMode,
                canDrawOverlays = canDrawOverlays,
                isIgnoringBatteryOpt = isIgnoringBatteryOptimizations,
                onOpenSlotBrowser = { slotIdx, site ->
                    viewModel.openIsolatedSlotBrowser(slotIdx, site)
                },
                onStartSlot = viewModel::startIsolatedSlot,
                onPauseSlot = viewModel::pauseIsolatedSlot,
                onResumeSlot = viewModel::resumeIsolatedSlot,
                onStopSlot = viewModel::stopIsolatedSlot,
                onClearSlot = viewModel::clearIsolatedSlot,
                onStartAll = viewModel::startAllIsolatedSlots,
                onStopAll = viewModel::stopAllIsolatedSlots,
                onPingAll = viewModel::pingAllIsolatedSlots,
                onOverlayModeChanged = viewModel::setIsolatedOverlayMode,
                onRequestOverlayPermission = requestOverlayPermission,
                onOpenBatterySettings = openBatterySettings,
                onDismiss = viewModel::closeMultiProcessSheet,
            )
        }

        // In-App Update Announcement Dialog (opens MediaFire link in external browser)
        uiState.availableUpdate?.let { update ->
            UpdateAnnouncementDialog(
                announcement = update,
                onDownload = {
                    try {
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse(update.downloadUrl)).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                        )
                    } catch (_: Exception) {
                        viewModel.showToast("Impossible d'ouvrir le lien de téléchargement")
                    }
                    viewModel.dismissAvailableUpdate()
                },
                onDismiss = viewModel::dismissAvailableUpdate,
            )
        }
        // Creator Support Card Dialog (shown after stopping tasks)
        if (uiState.showCreatorSupportBanner && uiState.availableUpdate == null) {
            CreatorSupportDialog(
                onFollow = {
                    try {
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse(CreatorLinks.FACEBOOK_URL)).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                        )
                    } catch (_: Exception) {
                        viewModel.showToast("Impossible d'ouvrir Facebook")
                    }
                    viewModel.dismissCreatorSupport()
                },
                onDismiss = viewModel::dismissCreatorSupport,
            )
        }
    }
}

@Composable
private fun navBarItemColors() = NavigationBarItemDefaults.colors(
    selectedIconColor = EmeraldText,
    selectedTextColor = EmeraldPrimary,
    indicatorColor = EmeraldContainer,
    unselectedIconColor = TextTertiary,
    unselectedTextColor = TextTertiary,
)

private fun safeCanDrawOverlays(context: Context): Boolean = try {
    Settings.canDrawOverlays(context)
} catch (_: Throwable) {
    false
}

private fun checkIgnoringBatteryOptimizations(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return true
    return try {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return true
        pm.isIgnoringBatteryOptimizations(context.packageName)
    } catch (_: Throwable) {
        true
    }
}
