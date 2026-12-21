package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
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
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.browser.RestrictedWebViewFactory
import com.example.domain.SiteTarget
import com.example.ui.MainTab
import com.example.ui.MainViewModel
import com.example.ui.components.FloatingAssistantBubbleOverlay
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

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.parseColor("#090B10")),
            navigationBarStyle = SystemBarStyle.dark(Color.parseColor("#10141D")),
        )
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
    val logs by viewModel.logs.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val webViewHolder = remember { DualWebViewHolder() }
    val context = androidx.compose.ui.platform.LocalContext.current

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { _ ->
        // Proceed whether granted or denied — service still keeps process active
        viewModel.startAutoRunner()
    }

    val startRunnerWithNotificationCheck: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            viewModel.startAutoRunner()
        }
    }

    LaunchedEffect(uiState.statusToast) {
        val message = uiState.statusToast ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        viewModel.consumeToast()
    }

    // Back from secondary tabs returns to Browser tab first
    BackHandler(
        enabled = uiState.isBrowserUnlocked &&
            uiState.activeMainTab != MainTab.BROWSER &&
            !uiState.isEditorOpen &&
            uiState.activeLoginSheet == null
    ) {
        viewModel.selectMainTab(MainTab.BROWSER)
    }

    Box(modifier = Modifier.fillMaxSize()) {
        if (!uiState.isBrowserUnlocked) {
            Scaffold(
                containerColor = ObsidianBg,
                snackbarHost = {
                    SnackbarHost(snackbarHostState) { data ->
                        Snackbar(
                            snackbarData = data,
                            containerColor = ObsidianSurfaceElevated,
                            contentColor = TextPrimary,
                        )
                    }
                },
                contentWindowInsets = WindowInsets.safeDrawing,
            ) { innerPadding ->
                Box(modifier = Modifier.padding(innerPadding)) {
                    ConnectionGateScreen(
                        uiState = uiState,
                        onConnectClick = viewModel::openLoginSheet,
                        onUnlockBrowser = viewModel::unlockBrowser,
                    )
                }
            }
        } else {
            Scaffold(
                containerColor = ObsidianBg,
                contentWindowInsets = WindowInsets.safeDrawing,
                snackbarHost = {
                    SnackbarHost(snackbarHostState) { data ->
                        Snackbar(
                            snackbarData = data,
                            containerColor = ObsidianSurfaceElevated,
                            contentColor = TextPrimary,
                        )
                    }
                },
                bottomBar = {
                    NavigationBar(
                        containerColor = ObsidianSurface,
                        windowInsets = WindowInsets.navigationBars,
                    ) {
                        NavigationBarItem(
                            selected = uiState.activeMainTab == MainTab.BROWSER,
                            onClick = { viewModel.selectMainTab(MainTab.BROWSER) },
                            icon = {
                                Icon(
                                    imageVector = if (uiState.activeMainTab == MainTab.BROWSER) {
                                        Icons.Filled.Public
                                    } else Icons.Outlined.Public,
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
                },
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                ) {
                    // Always keep BrowserWorkspace composed so dual WebViews & running scripts stay alive
                    BrowserWorkspace(
                        uiState = uiState,
                        autoRunnerState = autoRunnerState,
                        scripts = scripts,
                        isVisible = uiState.activeMainTab == MainTab.BROWSER,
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
                        onToggleQuickBar = viewModel::toggleQuickScriptsBar,
                        onDismissBlockedBanner = viewModel::dismissBlockedBanner,
                        onOpenBlockedSheet = viewModel::openBlockedSheet,
                        onReturnToGate = viewModel::returnToGate,
                        onSendCommand = viewModel::sendBrowserCommand,
                    )

                    if (uiState.activeMainTab == MainTab.SCRIPTS) {
                        ScriptsScreen(
                            scripts = scripts,
                            onCreateNew = viewModel::openNewScriptEditor,
                            onEdit = viewModel::openEditScriptEditor,
                            onRun = { script -> viewModel.runScript(script) },
                            onToggleEnabled = viewModel::toggleScriptEnabled,
                            onDuplicate = viewModel::duplicateScript,
                            onDelete = viewModel::deleteScript,
                            onShowMessage = viewModel::showToast,
                        )
                    }

                    if (uiState.activeMainTab == MainTab.CONSOLE) {
                        ConsoleAndAccountsScreen(
                            uiState = uiState,
                            logs = logs,
                            onFilterChange = viewModel::setLogFilter,
                            onClearLogs = viewModel::clearLogs,
                            onReconnectSite = viewModel::openLoginSheet,
                            onToggleBubbleEnabled = viewModel::setBubbleEnabled,
                            onToggleBubbleForceClassic = viewModel::setBubbleForceClassic,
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

                    // Realistic Liquid Glass Floating Bubble (Android 10+) or Classic Bubble (Android < 10)
                    if (uiState.bubbleEnabled && uiState.activeLoginSheet == null && !uiState.isEditorOpen) {
                        val quickScripts = remember(scripts, uiState.activeBrowserSite) {
                            scripts.filter { it.isEnabled }
                        }
                        FloatingAssistantBubbleOverlay(
                            runner = autoRunnerState,
                            activeSite = uiState.activeBrowserSite,
                            quickScripts = quickScripts,
                            forceClassic = uiState.bubbleForceClassic,
                            hasBlockedAlert = uiState.lastBlockedBannerHost != null,
                            onStartRunner = startRunnerWithNotificationCheck,
                            onStopRunner = viewModel::stopAutoRunner,
                            onSwitchSite = viewModel::selectBrowserSite,
                            onRunScript = { script -> viewModel.runScript(script) },
                            onOpenScripts = { viewModel.selectMainTab(MainTab.SCRIPTS) },
                            onOpenConsole = { viewModel.selectMainTab(MainTab.CONSOLE) },
                            onHideBubble = {
                                viewModel.setBubbleEnabled(false)
                                viewModel.showToast("Bulle masquée (réactivable dans Console)")
                            },
                        )
                    }
                }
            }
        }

        // Login WebView Modal Overlay (used both from Gate and from Console Reconnect)
        AnimatedVisibility(
            visible = uiState.activeLoginSheet != null,
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            uiState.activeLoginSheet?.let { targetSite ->
                AccountLoginModal(
                    site = targetSite,
                    isConnected = if (targetSite == SiteTarget.PR_SOCIAL) {
                        uiState.isPrSocialConnected
                    } else uiState.isInstagramConnected,
                    lastBlockedHost = uiState.lastBlockedBannerHost,
                    onUrlLoaded = viewModel::checkAutoSessionOnLoginPage,
                    onBlocked = viewModel::onBlockedNavigation,
                    onConsoleLog = { level, source, site, message ->
                        viewModel.logEvent(level, source, site.displayName, message)
                    },
                    onConfirmSession = { site ->
                        viewModel.confirmAccountConnected(site, autoDetected = false)
                    },
                    onClose = viewModel::closeLoginSheet,
                )
            }
        }

        // Full-Screen Script Editor Overlay
        AnimatedVisibility(
            visible = uiState.isEditorOpen && uiState.editingScript != null,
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
