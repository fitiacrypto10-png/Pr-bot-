package com.example.ui.screens

import android.view.View
import android.webkit.WebView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.R
import com.example.browser.AutoRunnerState
import com.example.browser.RestrictedWebViewFactory
import com.example.browser.ScriptExecutor
import com.example.browser.TaskMode
import com.example.browser.WebViewAccessor
import com.example.browser.WebViewCallbacks
import com.example.data.ScriptEntity
import com.example.domain.ScriptTarget
import com.example.domain.SiteTarget
import com.example.ui.BlockedAttempt
import com.example.ui.BrowserCommand
import com.example.ui.MainUiState
import com.example.ui.ScriptRunEvent
import com.example.ui.components.AutoRunnerBar
import com.example.ui.theme.BlockedRose
import com.example.ui.theme.BlockedRoseContainer
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.EmeraldText
import com.example.ui.theme.InstagramMagenta
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianSurfaceElevated
import com.example.ui.theme.PrSocialBlue
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import kotlinx.coroutines.flow.SharedFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class DualWebViewHolder {
    var prWebView: WebView? = null
    var igWebView: WebView? = null

    fun get(site: SiteTarget): WebView? = when (site) {
        SiteTarget.PR_SOCIAL -> prWebView
        SiteTarget.INSTAGRAM -> igWebView
    }

    fun destroyAll() {
        RestrictedWebViewFactory.safeDestroy(prWebView)
        RestrictedWebViewFactory.safeDestroy(igWebView)
        prWebView = null
        igWebView = null
    }
}

@Composable
fun BrowserWorkspace(
    uiState: MainUiState,
    autoRunnerState: AutoRunnerState,
    scripts: List<ScriptEntity>,
    isVisible: Boolean,
    webViewHolder: DualWebViewHolder,
    browserCommands: SharedFlow<BrowserCommand>,
    scriptRunEvents: SharedFlow<ScriptRunEvent>,
    onAttachAccessor: (WebViewAccessor) -> Unit,
    onDetachAccessor: () -> Unit,
    onStartRunner: () -> Unit,
    onStopRunner: () -> Unit,
    onModeChange: (TaskMode) -> Unit,
    onCooldownChange: (Int) -> Unit,
    onToggleRunnerPanel: () -> Unit,
    onRefreshLiveData: () -> Unit,
    onSelectSite: (SiteTarget) -> Unit,
    onUrlChanged: (SiteTarget, String) -> Unit,
    onProgressChanged: (SiteTarget, Int) -> Unit,
    onNavStateChanged: (SiteTarget, Boolean, Boolean) -> Unit,
    onPageFinished: (SiteTarget, String) -> Unit,
    onBlockedNavigation: (SiteTarget, String, String) -> Unit,
    onConsoleLog: (String, String, SiteTarget, String) -> Unit,
    onScriptDispatchResult: (Long, String, SiteTarget, Boolean, String) -> Unit,
    onRunScript: (ScriptEntity, SiteTarget) -> Unit,
    onToggleQuickBar: () -> Unit,
    onDismissBlockedBanner: () -> Unit,
    onOpenBlockedSheet: () -> Unit,
    onReturnToGate: () -> Unit,
    onSendCommand: (BrowserCommand) -> Unit,
) {
    val context = LocalContext.current

    val callbacks = remember {
        WebViewCallbacks(
            onUrlChanged = onUrlChanged,
            onProgressChanged = onProgressChanged,
            onNavStateChanged = onNavStateChanged,
            onPageFinished = onPageFinished,
            onBlockedNavigation = onBlockedNavigation,
            onConsoleLog = onConsoleLog,
        )
    }

    // Listen to browser navigation commands
    LaunchedEffect(browserCommands) {
        browserCommands.collect { command ->
            when (command) {
                is BrowserCommand.GoBack -> webViewHolder.get(command.site)?.goBack()
                is BrowserCommand.GoForward -> webViewHolder.get(command.site)?.goForward()
                is BrowserCommand.Reload -> webViewHolder.get(command.site)?.reload()
                is BrowserCommand.GoHome -> webViewHolder.get(command.site)?.loadUrl(command.site.homeUrl)
            }
        }
    }

    // Listen to JavaScript injection requests
    LaunchedEffect(scriptRunEvents) {
        scriptRunEvents.collect { event ->
            val targetView = webViewHolder.get(event.targetSite)
            if (targetView == null) {
                onScriptDispatchResult(
                    event.scriptId,
                    event.scriptName,
                    event.targetSite,
                    false,
                    "Onglet WebView non initialisé",
                )
            } else {
                ScriptExecutor.execute(
                    webView = targetView,
                    scriptName = event.scriptName,
                    rawCode = event.code,
                ) { ok, detail ->
                    onScriptDispatchResult(event.scriptId, event.scriptName, event.targetSite, ok, detail)
                }
            }
        }
    }

    DisposableEffect(webViewHolder) {
        onAttachAccessor(
            object : WebViewAccessor {
                override fun getWebView(site: SiteTarget): WebView? = webViewHolder.get(site)

                override fun switchVisibleSite(site: SiteTarget) {
                    onSelectSite(site)
                }

                override fun loadUrl(site: SiteTarget, url: String) {
                    webViewHolder.get(site)?.post {
                        webViewHolder.get(site)?.loadUrl(url)
                    }
                }
            }
        )
        onDispose {
            onDetachAccessor()
            webViewHolder.destroyAll()
        }
    }

    val activeSite = uiState.activeBrowserSite
    val tabState = uiState.activeTabState
    val matchingQuickScripts = remember(scripts, activeSite) {
        scripts.filter { it.isEnabled && ScriptTarget.fromKey(it.targetSite).matches(activeSite) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg),
    ) {
        // Strictly visible chrome only when on Browser tab (WebViews remain alive behind or hidden!)
        if (isVisible) {
            Surface(
                color = ObsidianSurface,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    // Two-site restricted tab switcher
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(ObsidianBg)
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        SiteTabButton(
                            label = "PR.SOCIAL",
                            domain = "pr.social",
                            accent = PrSocialBlue,
                            selected = activeSite == SiteTarget.PR_SOCIAL,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("tab_pr_social"),
                            onClick = { onSelectSite(SiteTarget.PR_SOCIAL) },
                        )
                        SiteTabButton(
                            label = "Instagram",
                            domain = "instagram.com",
                            accent = InstagramMagenta,
                            selected = activeSite == SiteTarget.INSTAGRAM,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("tab_instagram"),
                            onClick = { onSelectSite(SiteTarget.INSTAGRAM) },
                        )
                    }

                    Spacer(Modifier.height(8.dp))

                    // Read-only verified HTTPS URL Bar + Shield Counter
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Surface(
                            color = ObsidianSurfaceElevated,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, ObsidianBorder),
                            modifier = Modifier
                                .weight(1f)
                                .height(42.dp),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Lock,
                                    contentDescription = stringResource(R.string.browser_lock_desc),
                                    tint = EmeraldPrimary,
                                    modifier = Modifier.size(14.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = tabState.currentUrl,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }

                        // Blocked Domains Shield Pill
                        Surface(
                            color = if (uiState.blockedAttempts.isNotEmpty()) BlockedRoseContainer else EmeraldContainer,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(
                                1.dp,
                                if (uiState.blockedAttempts.isNotEmpty()) BlockedRose.copy(alpha = 0.5f)
                                else EmeraldPrimary.copy(alpha = 0.35f),
                            ),
                            modifier = Modifier
                                .height(48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(onClick = onOpenBlockedSheet)
                                .testTag("shield_blocked_button"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Shield,
                                    contentDescription = stringResource(R.string.browser_shield_desc),
                                    tint = if (uiState.blockedAttempts.isNotEmpty()) BlockedRose else EmeraldPrimary,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = uiState.blockedAttempts.size.toString(),
                                    fontFamily = JetBrainsMonoFontFamily,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (uiState.blockedAttempts.isNotEmpty()) BlockedRose else EmeraldText,
                                )
                            }
                        }
                    }
                }
            }

            if (tabState.progress in 1..99) {
                LinearProgressIndicator(
                    progress = { tabState.progress / 100f },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.5.dp),
                    color = if (activeSite == SiteTarget.PR_SOCIAL) PrSocialBlue else InstagramMagenta,
                    trackColor = ObsidianSurface,
                )
            }

            // Blocked External Navigation Banner
            AnimatedVisibility(
                visible = uiState.lastBlockedBannerHost != null,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                val host = uiState.lastBlockedBannerHost
                if (host != null) {
                    Surface(
                        color = BlockedRoseContainer,
                        border = BorderStroke(1.dp, BlockedRose.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Warning,
                                contentDescription = null,
                                tint = BlockedRose,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.browser_blocked_banner, host),
                                style = MaterialTheme.typography.bodySmall,
                                color = TextPrimary,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(onClick = onDismissBlockedBanner) {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = stringResource(R.string.action_close),
                                    tint = TextSecondary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }
            AutoRunnerBar(
                runner = autoRunnerState,
                expanded = uiState.runnerPanelExpanded,
                onToggleExpand = onToggleRunnerPanel,
                onStart = onStartRunner,
                onStop = onStopRunner,
                onModeChange = onModeChange,
                onCooldownChange = onCooldownChange,
                onRefreshStats = onRefreshLiveData,
            )
        }

        // Persistent Dual WebView Stack (keeps DOM state and scripts alive!)
        Box(
            modifier = if (isVisible) {
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
            } else {
                Modifier.size(0.dp)
            },
        ) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = {
                    RestrictedWebViewFactory.create(
                        context = context,
                        site = SiteTarget.PR_SOCIAL,
                        attachScriptBridge = true,
                        callbacks = callbacks,
                    ).also {
                        webViewHolder.prWebView = it
                        it.loadUrl(SiteTarget.PR_SOCIAL.homeUrl)
                    }
                },
                update = { view ->
                    view.visibility = if (isVisible && activeSite == SiteTarget.PR_SOCIAL) {
                        View.VISIBLE
                    } else {
                        View.GONE
                    }
                },
            )

            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = {
                    RestrictedWebViewFactory.create(
                        context = context,
                        site = SiteTarget.INSTAGRAM,
                        attachScriptBridge = true,
                        callbacks = callbacks,
                    ).also {
                        webViewHolder.igWebView = it
                        it.loadUrl(SiteTarget.INSTAGRAM.homeUrl)
                    }
                },
                update = { view ->
                    view.visibility = if (isVisible && activeSite == SiteTarget.INSTAGRAM) {
                        View.VISIBLE
                    } else {
                        View.GONE
                    }
                },
            )
        }

        if (isVisible) {
            // Quick Script Execution Bar
            AnimatedVisibility(
                visible = uiState.quickScriptsExpanded,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                Surface(
                    color = ObsidianSurface,
                    border = BorderStroke(1.dp, ObsidianBorder),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (matchingQuickScripts.isEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Code,
                                contentDescription = null,
                                tint = TextTertiary,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.browser_no_scripts_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = TextTertiary,
                            )
                        }
                    } else {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            items(matchingQuickScripts, key = { it.id }) { script ->
                                Surface(
                                    color = EmeraldContainer.copy(alpha = 0.85f),
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, EmeraldPrimary.copy(alpha = 0.45f)),
                                    modifier = Modifier
                                        .height(48.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { onRunScript(script, activeSite) }
                                        .testTag("quick_run_script_${script.id}"),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.PlayArrow,
                                            contentDescription = stringResource(R.string.browser_run_script, script.name),
                                            tint = EmeraldPrimary,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = script.name,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = EmeraldText,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Browser Navigation Toolbar
            Surface(
                color = ObsidianSurface,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = { onSendCommand(BrowserCommand.GoBack(activeSite)) },
                        enabled = tabState.canGoBack,
                        modifier = Modifier.testTag("browser_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.browser_back_desc),
                            tint = if (tabState.canGoBack) TextPrimary else TextTertiary,
                        )
                    }
                    IconButton(
                        onClick = { onSendCommand(BrowserCommand.GoForward(activeSite)) },
                        enabled = tabState.canGoForward,
                        modifier = Modifier.testTag("browser_forward_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = stringResource(R.string.browser_forward_desc),
                            tint = if (tabState.canGoForward) TextPrimary else TextTertiary,
                        )
                    }
                    IconButton(
                        onClick = { onSendCommand(BrowserCommand.Reload(activeSite)) },
                        modifier = Modifier.testTag("browser_reload_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = stringResource(R.string.browser_reload_desc),
                            tint = TextPrimary,
                        )
                    }
                    IconButton(
                        onClick = { onSendCommand(BrowserCommand.GoHome(activeSite)) },
                        modifier = Modifier.testTag("browser_home_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Home,
                            contentDescription = stringResource(R.string.browser_home_desc),
                            tint = TextPrimary,
                        )
                    }
                    IconButton(
                        onClick = onToggleQuickBar,
                        modifier = Modifier.testTag("browser_toggle_scripts_bar"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Code,
                            contentDescription = stringResource(R.string.browser_quick_scripts),
                            tint = if (uiState.quickScriptsExpanded) EmeraldPrimary else TextSecondary,
                        )
                    }
                    IconButton(
                        onClick = onReturnToGate,
                        modifier = Modifier.testTag("browser_open_gate_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Lock,
                            contentDescription = stringResource(R.string.browser_menu_gate),
                            tint = TextSecondary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SiteTabButton(
    label: String,
    domain: String,
    accent: Color,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        color = if (selected) ObsidianSurfaceElevated else Color.Transparent,
        shape = RoundedCornerShape(10.dp),
        border = if (selected) BorderStroke(1.dp, accent.copy(alpha = 0.6f)) else null,
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(if (selected) accent else TextTertiary),
            )
            Spacer(Modifier.width(8.dp))
            Column {
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (selected) TextPrimary else TextSecondary,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                )
                Text(
                    text = domain,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (selected) accent else TextTertiary,
                    maxLines = 1,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BlockedDomainsSheet(
    attempts: List<BlockedAttempt>,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val timeFormatter = remember { SimpleDateFormat("HH:mm:ss", Locale.FRANCE) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ObsidianSurface,
        contentColor = TextPrimary,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.Shield,
                    contentDescription = null,
                    tint = EmeraldPrimary,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = stringResource(R.string.blocked_sheet_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary,
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.blocked_sheet_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
            )
            Spacer(Modifier.height(14.dp))

            if (attempts.isEmpty()) {
                Surface(
                    color = ObsidianSurfaceElevated,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = stringResource(R.string.blocked_sheet_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    items(attempts) { attempt ->
                        Surface(
                            color = BlockedRoseContainer.copy(alpha = 0.65f),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, BlockedRose.copy(alpha = 0.35f)),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Warning,
                                    contentDescription = null,
                                    tint = BlockedRose,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = attempt.blockedHost,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = TextPrimary,
                                    )
                                    Text(
                                        text = "${attempt.reason} • depuis ${attempt.sourceSite.displayName}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextSecondary,
                                    )
                                }
                                Text(
                                    text = timeFormatter.format(Date(attempt.timestamp)),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextTertiary,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
