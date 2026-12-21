package com.example.ui.screens

import android.annotation.SuppressLint
import android.webkit.WebView
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.delay
import com.example.R
import com.example.browser.RestrictedWebViewFactory
import com.example.browser.WebViewCallbacks
import com.example.domain.SiteTarget
import com.example.ui.MainUiState
import com.example.ui.theme.BlockedRose
import com.example.ui.theme.BlockedRoseContainer
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldOnPrimary
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.EmeraldText
import com.example.ui.theme.InstagramContainer
import com.example.ui.theme.InstagramMagenta
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianSurfaceElevated
import com.example.ui.theme.PrSocialBlue
import com.example.ui.theme.PrSocialBlueContainer
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary

@Composable
fun ConnectionGateScreen(
    uiState: MainUiState,
    onConnectClick: (SiteTarget) -> Unit,
    onUnlockBrowser: () -> Unit,
) {
    val progressFraction by animateFloatAsState(
        targetValue = uiState.connectedCount / 2f,
        animationSpec = spring(dampingRatio = 0.8f),
        label = "gate_progress",
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg)
            .drawBehind {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(PrSocialBlue.copy(alpha = 0.14f), Color.Transparent),
                        center = Offset(size.width * 0.15f, size.height * 0.18f),
                        radius = size.width * 0.7f,
                    )
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(InstagramMagenta.copy(alpha = 0.13f), Color.Transparent),
                        center = Offset(size.width * 0.85f, size.height * 0.25f),
                        radius = size.width * 0.7f,
                    )
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(EmeraldPrimary.copy(alpha = 0.10f), Color.Transparent),
                        center = Offset(size.width * 0.5f, size.height * 0.92f),
                        radius = size.width * 0.65f,
                    )
                )
            }
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 600.dp)
                .align(Alignment.Center)
                .padding(horizontal = 20.dp),
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
            ) {
                Spacer(Modifier.height(14.dp))

                // Sandbox Pill Badge
                Surface(
                    color = EmeraldContainer.copy(alpha = 0.85f),
                    shape = CircleShape,
                    border = BorderStroke(1.dp, EmeraldPrimary.copy(alpha = 0.35f)),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Shield,
                            contentDescription = null,
                            tint = EmeraldPrimary,
                            modifier = Modifier.size(14.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.gate_badge_restricted),
                            style = MaterialTheme.typography.labelMedium,
                            color = EmeraldText,
                        )
                    }
                }

                Spacer(Modifier.height(16.dp))

                // Hero Banner Art
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(156.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(ObsidianSurface),
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.img_gate_hero_1797849646446),
                        contentDescription = stringResource(R.string.hero_banner_desc),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color.Transparent,
                                        ObsidianBg.copy(alpha = 0.35f),
                                        ObsidianBg.copy(alpha = 0.90f),
                                    )
                                )
                            ),
                    )
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        DomainChip(
                            label = "pr.social",
                            accent = PrSocialBlue,
                            connected = uiState.isPrSocialConnected,
                        )
                        Spacer(Modifier.width(8.dp))
                        DomainChip(
                            label = "instagram.com",
                            accent = InstagramMagenta,
                            connected = uiState.isInstagramConnected,
                        )
                    }
                }

                Spacer(Modifier.height(20.dp))

                Text(
                    text = stringResource(R.string.gate_title),
                    style = MaterialTheme.typography.displaySmall,
                    color = TextPrimary,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.gate_subtitle),
                    style = MaterialTheme.typography.bodyLarge,
                    color = TextSecondary,
                )

                Spacer(Modifier.height(18.dp))

                // Progress indicator row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.gate_progress_label, uiState.connectedCount),
                        style = MaterialTheme.typography.titleSmall,
                        color = if (uiState.canUnlockBrowser) EmeraldText else TextSecondary,
                    )
                    Text(
                        text = if (uiState.canUnlockBrowser) "PRÊT" else "VERROUILLÉ",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (uiState.canUnlockBrowser) EmeraldPrimary else TextTertiary,
                    )
                }
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { progressFraction },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(CircleShape),
                    color = EmeraldPrimary,
                    trackColor = ObsidianSurfaceElevated,
                    strokeCap = StrokeCap.Round,
                )

                Spacer(Modifier.height(18.dp))

                // PR.SOCIAL Card
                AccountGateCard(
                    stepNumber = stringResource(R.string.gate_step_pr),
                    title = stringResource(R.string.gate_pr_name),
                    domain = stringResource(R.string.gate_pr_domain),
                    description = stringResource(R.string.gate_pr_desc),
                    accentColor = PrSocialBlue,
                    accentContainer = PrSocialBlueContainer,
                    isConnected = uiState.isPrSocialConnected,
                    icon = {
                        Icon(
                            imageVector = Icons.Filled.Public,
                            contentDescription = null,
                            tint = PrSocialBlue,
                            modifier = Modifier.size(22.dp),
                        )
                    },
                    testTag = "connect_pr_social_button",
                    onClick = { onConnectClick(SiteTarget.PR_SOCIAL) },
                )

                Spacer(Modifier.height(12.dp))

                // Instagram Card
                AccountGateCard(
                    stepNumber = stringResource(R.string.gate_step_ig),
                    title = stringResource(R.string.gate_ig_name),
                    domain = stringResource(R.string.gate_ig_domain),
                    description = stringResource(R.string.gate_ig_desc),
                    accentColor = InstagramMagenta,
                    accentContainer = InstagramContainer,
                    isConnected = uiState.isInstagramConnected,
                    icon = {
                        Icon(
                            imageVector = Icons.Outlined.PhotoCamera,
                            contentDescription = null,
                            tint = InstagramMagenta,
                            modifier = Modifier.size(22.dp),
                        )
                    },
                    testTag = "connect_instagram_button",
                    onClick = { onConnectClick(SiteTarget.INSTAGRAM) },
                )

                Spacer(Modifier.height(16.dp))

                // Security Note
                Surface(
                    color = ObsidianSurface,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, ObsidianBorder),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.VerifiedUser,
                            contentDescription = null,
                            tint = EmeraldPrimary,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = stringResource(R.string.gate_security_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                        )
                    }
                }

                Spacer(Modifier.height(20.dp))
            }

            // Bottom Primary CTA
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 12.dp),
            ) {
                Button(
                    onClick = onUnlockBrowser,
                    enabled = uiState.canUnlockBrowser,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("open_browser_button"),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = EmeraldPrimary,
                        contentColor = EmeraldOnPrimary,
                        disabledContainerColor = ObsidianSurfaceElevated,
                        disabledContentColor = TextTertiary,
                    ),
                ) {
                    Icon(
                        imageVector = if (uiState.canUnlockBrowser) {
                            Icons.AutoMirrored.Filled.ArrowForward
                        } else {
                            Icons.Filled.Lock
                        },
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = stringResource(
                            if (uiState.canUnlockBrowser) R.string.gate_open_browser
                            else R.string.gate_open_browser_locked
                        ),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }
    }
}

@Composable
private fun DomainChip(
    label: String,
    accent: Color,
    connected: Boolean,
) {
    Surface(
        color = ObsidianBg.copy(alpha = 0.85f),
        shape = CircleShape,
        border = BorderStroke(1.dp, if (connected) EmeraldPrimary.copy(alpha = 0.7f) else accent.copy(alpha = 0.5f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(if (connected) EmeraldPrimary else accent),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = TextPrimary,
            )
        }
    }
}

@Composable
private fun AccountGateCard(
    stepNumber: String,
    title: String,
    domain: String,
    description: String,
    accentColor: Color,
    accentContainer: Color,
    isConnected: Boolean,
    icon: @Composable () -> Unit,
    testTag: String,
    onClick: () -> Unit,
) {
    val borderColor = if (isConnected) EmeraldPrimary.copy(alpha = 0.55f) else ObsidianBorder
    Surface(
        color = ObsidianSurface,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(if (isConnected) EmeraldContainer else accentContainer),
                contentAlignment = Alignment.Center,
            ) {
                if (isConnected) {
                    Icon(
                        imageVector = Icons.Filled.CheckCircle,
                        contentDescription = null,
                        tint = EmeraldPrimary,
                        modifier = Modifier.size(24.dp),
                    )
                } else {
                    icon()
                }
            }

            Spacer(Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stepNumber,
                        style = MaterialTheme.typography.labelSmall,
                        color = accentColor,
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                    )
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = domain,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isConnected) EmeraldText else accentColor,
                )
                Spacer(Modifier.height(3.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = if (isConnected) Icons.Filled.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                        contentDescription = null,
                        tint = if (isConnected) EmeraldPrimary else TextTertiary,
                        modifier = Modifier.size(13.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = if (isConnected) {
                            stringResource(R.string.status_connected)
                        } else {
                            description
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isConnected) EmeraldText else TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Spacer(Modifier.width(8.dp))

            if (isConnected) {
                OutlinedButton(
                    onClick = onClick,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, ObsidianBorder),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag(testTag),
                ) {
                    Text(
                        text = stringResource(R.string.action_reconnect),
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary,
                    )
                }
            } else {
                Button(
                    onClick = onClick,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accentColor,
                        contentColor = TextPrimary,
                    ),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag(testTag),
                ) {
                    Text(
                        text = stringResource(R.string.action_connect),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun AccountLoginModal(
    site: SiteTarget,
    isConnected: Boolean,
    lastBlockedHost: String?,
    onUrlLoaded: (SiteTarget, String) -> Unit,
    onBlocked: (SiteTarget, String, String) -> Unit,
    onConsoleLog: (String, String, SiteTarget, String) -> Unit = { _, _, _, _ -> },
    onConfirmSession: (SiteTarget) -> Unit,
    onClose: () -> Unit,
) {
    BackHandler(onBack = onClose)

    var currentUrl by remember(site) { mutableStateOf(site.loginUrl) }
    var progress by remember(site) { mutableIntStateOf(0) }
    var pageCommitted by remember(site) { mutableStateOf(false) }
    var errorMessage by remember(site) { mutableStateOf<String?>(null) }
    var showSlowHint by remember(site) { mutableStateOf(false) }
    var loadAttemptToken by remember(site) { mutableIntStateOf(0) }
    var webViewRef by remember(site) { mutableStateOf<WebView?>(null) }

    val accent = if (site == SiteTarget.PR_SOCIAL) PrSocialBlue else InstagramMagenta

    val reloadUrl: (String) -> Unit = { targetUrl ->
        errorMessage = null
        pageCommitted = false
        showSlowHint = false
        progress = 0
        currentUrl = targetUrl
        loadAttemptToken++
        webViewRef?.apply {
            clearCache(false)
            onResume()
            resumeTimers()
            loadUrl(targetUrl)
        }
    }

    LaunchedEffect(site, loadAttemptToken) {
        delay(12_000L)
        if (!pageCommitted && errorMessage == null) {
            showSlowHint = true
        }
    }

    DisposableEffect(site) {
        onDispose {
            RestrictedWebViewFactory.safeDestroy(webViewRef)
            webViewRef = null
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
    ) {
        // Modal Header
        Surface(
            color = ObsidianSurface,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.testTag("login_close_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = stringResource(R.string.action_close),
                            tint = TextPrimary,
                        )
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = site.displayName,
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary,
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Filled.Lock,
                                contentDescription = stringResource(R.string.browser_lock_desc),
                                tint = EmeraldPrimary,
                                modifier = Modifier.size(12.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = currentUrl,
                                fontFamily = JetBrainsMonoFontFamily,
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    IconButton(
                        onClick = { reloadUrl(currentUrl.ifBlank { site.loginUrl }) },
                        modifier = Modifier.testTag("login_reload_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = stringResource(R.string.browser_reload_desc),
                            tint = TextSecondary,
                        )
                    }
                }

                if (progress in 1..99) {
                    LinearProgressIndicator(
                        progress = { progress / 100f },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.5.dp),
                        color = accent,
                        trackColor = ObsidianSurfaceElevated,
                    )
                }
            }
        }

        // Blocked alert strip
        AnimatedVisibility(
            visible = lastBlockedHost != null,
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            if (lastBlockedHost != null) {
                Surface(
                    color = BlockedRoseContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = stringResource(R.string.browser_blocked_banner, lastBlockedHost),
                        style = MaterialTheme.typography.bodySmall,
                        color = BlockedRose,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
            }
        }

        // Hardened WebView strictly restricted to allowed domains
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(ObsidianBg),
        ) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    val callbacks = WebViewCallbacks(
                        onUrlChanged = { _, url -> currentUrl = url },
                        onProgressChanged = { _, p ->
                            progress = p
                            if (p >= 90) {
                                pageCommitted = true
                                showSlowHint = false
                            }
                        },
                        onNavStateChanged = { _, _, _ -> },
                        onPageFinished = { target, url ->
                            pageCommitted = true
                            showSlowHint = false
                            onUrlLoaded(target, url)
                        },
                        onBlockedNavigation = { target, host, reason -> onBlocked(target, host, reason) },
                        onConsoleLog = onConsoleLog,
                        onPageCommitVisible = { _, _ ->
                            pageCommitted = true
                            showSlowHint = false
                            errorMessage = null
                        },
                        onPageError = { _, message ->
                            errorMessage = message
                            showSlowHint = false
                        },
                    )
                    RestrictedWebViewFactory.create(
                        context = ctx,
                        site = site,
                        attachScriptBridge = false,
                        callbacks = callbacks,
                    ).also {
                        webViewRef = it
                        it.onResume()
                        it.resumeTimers()
                        it.loadUrl(site.loginUrl)
                    }
                },
            )

            // Initial loading backdrop so users never stare at an unexplained blank screen
            if (!pageCommitted && errorMessage == null && !showSlowHint) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(ObsidianBg),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(24.dp),
                    ) {
                        CircularProgressIndicator(
                            color = accent,
                            trackColor = ObsidianSurfaceElevated,
                            modifier = Modifier.size(40.dp),
                        )
                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = stringResource(R.string.login_loading_label, site.displayName),
                            style = MaterialTheme.typography.titleSmall,
                            color = TextPrimary,
                        )
                        if (progress > 0) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "$progress%",
                                fontFamily = JetBrainsMonoFontFamily,
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                            )
                        }
                    }
                }
            }

            // Slow connection helper overlay (non-destructive: offers retry or home URL)
            if (!pageCommitted && errorMessage == null && showSlowHint) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(ObsidianBg.copy(alpha = 0.94f))
                        .padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Surface(
                        color = ObsidianSurface,
                        shape = RoundedCornerShape(18.dp),
                        border = BorderStroke(1.dp, ObsidianBorder),
                        modifier = Modifier.fillMaxWidth().widthIn(max = 420.dp),
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            CircularProgressIndicator(
                                color = accent,
                                trackColor = ObsidianSurfaceElevated,
                                modifier = Modifier.size(32.dp),
                            )
                            Spacer(Modifier.height(12.dp))
                            Text(
                                text = stringResource(R.string.login_slow_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = stringResource(R.string.login_slow_body),
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(Modifier.height(16.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                OutlinedButton(
                                    onClick = { reloadUrl(site.homeUrl) },
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, ObsidianBorder),
                                    modifier = Modifier.weight(1f).height(48.dp).testTag("login_open_home_button"),
                                ) {
                                    Text(
                                        text = stringResource(R.string.login_action_open_home),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Button(
                                    onClick = { reloadUrl(site.loginUrl) },
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = accent,
                                        contentColor = TextPrimary,
                                    ),
                                    modifier = Modifier.weight(1f).height(48.dp).testTag("login_retry_button"),
                                ) {
                                    Text(
                                        text = stringResource(R.string.login_action_retry),
                                        style = MaterialTheme.typography.labelLarge,
                                    )
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            TextButton(
                                onClick = {
                                    showSlowHint = false
                                    pageCommitted = true
                                },
                                modifier = Modifier.height(48.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.login_action_dismiss),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = TextSecondary,
                                )
                            }
                        }
                    }
                }
            }

            // Explicit error overlay with exact cause, Retry and Home fallback
            val currentError = errorMessage
            if (currentError != null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(ObsidianBg)
                        .padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Surface(
                        color = ObsidianSurface,
                        shape = RoundedCornerShape(18.dp),
                        border = BorderStroke(1.dp, BlockedRose.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth().widthIn(max = 420.dp),
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Warning,
                                contentDescription = null,
                                tint = BlockedRose,
                                modifier = Modifier.size(34.dp),
                            )
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = stringResource(R.string.login_error_title, site.displayName),
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = currentError,
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(Modifier.height(16.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                OutlinedButton(
                                    onClick = { reloadUrl(site.homeUrl) },
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, ObsidianBorder),
                                    modifier = Modifier.weight(1f).height(48.dp).testTag("login_error_home_button"),
                                ) {
                                    Text(
                                        text = stringResource(R.string.login_action_open_home),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Button(
                                    onClick = { reloadUrl(site.loginUrl) },
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = accent,
                                        contentColor = TextPrimary,
                                    ),
                                    modifier = Modifier.weight(1f).height(48.dp).testTag("login_error_retry_button"),
                                ) {
                                    Text(
                                        text = stringResource(R.string.login_action_retry),
                                        style = MaterialTheme.typography.labelLarge,
                                    )
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            TextButton(
                                onClick = {
                                    errorMessage = null
                                    pageCommitted = true
                                },
                                modifier = Modifier.height(48.dp).testTag("login_error_show_page_button"),
                            ) {
                                Text(
                                    text = stringResource(R.string.login_action_show_page),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = TextSecondary,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Bottom Verification Footer
        Surface(
            color = ObsidianSurface,
            border = BorderStroke(1.dp, ObsidianBorder),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                Text(
                    text = stringResource(
                        if (isConnected) R.string.login_auto_detected
                        else R.string.login_manual_hint
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isConnected) EmeraldText else TextSecondary,
                )
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = { onConfirmSession(site) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("confirm_session_button"),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isConnected) EmeraldPrimary else accent,
                        contentColor = if (isConnected) EmeraldOnPrimary else TextPrimary,
                    ),
                ) {
                    Icon(
                        imageVector = Icons.Filled.CheckCircle,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.action_verify_session),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }
    }
}
