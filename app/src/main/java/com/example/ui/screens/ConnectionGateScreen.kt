package com.example.ui.screens

import android.annotation.SuppressLint
import android.os.Build
import android.webkit.WebView
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Tune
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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.viewinterop.AndroidView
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
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.highlight.HighlightStyle
import com.kyant.backdrop.shadow.Shadow
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun ConnectionGateScreen(
    uiState: MainUiState,
    isRunnerRunning: Boolean = false,
    backdropEffectsEnabled: Boolean = true,
    onConnectClick: (SiteTarget) -> Unit,
    onStartFromGate: () -> Unit,
    onUnlockBrowser: () -> Unit,
) {
    val progressFraction by animateFloatAsState(
        targetValue = uiState.connectedCount / 2f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 260f),
        label = "gate_progress",
    )

    val screenBackdrop = rememberLayerBackdrop()
    val heroBackdrop = rememberLayerBackdrop()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg),
    ) {
        // Luminous atmospheric layer sampled cleanly by Kyant0/AndroidLiquidGlass drawBackdrop
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(if (backdropEffectsEnabled) Modifier.layerBackdrop(screenBackdrop) else Modifier)
                .background(ObsidianBg)
                .drawBehind {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(PrSocialBlue.copy(alpha = 0.26f), Color.Transparent),
                            center = Offset(size.width * 0.14f, size.height * 0.18f),
                            radius = size.width * 0.72f,
                        )
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(InstagramMagenta.copy(alpha = 0.22f), Color.Transparent),
                            center = Offset(size.width * 0.86f, size.height * 0.26f),
                            radius = size.width * 0.72f,
                        )
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(EmeraldPrimary.copy(alpha = 0.18f), Color.Transparent),
                            center = Offset(size.width * 0.50f, size.height * 0.88f),
                            radius = size.width * 0.68f,
                        )
                    )
                },
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .widthIn(max = 600.dp)
                .align(Alignment.Center)
                .padding(horizontal = 20.dp),
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
            ) {
                Spacer(Modifier.height(12.dp))

                // Liquid Glass Sandbox Pill Badge
                Box(
                    modifier = Modifier
                        .drawBackdrop(
                            backdrop = screenBackdrop,
                            shape = { CircleShape },
                            effects = {
                                vibrancy()
                                blur(16f.dp.toPx())
                                lens(
                                    refractionHeight = 8f.dp.toPx(),
                                    refractionAmount = 14f.dp.toPx(),
                                    depthEffect = true,
                                    chromaticAberration = true,
                                )
                            },
                            highlight = { Highlight(style = HighlightStyle.Default(angle = 45f, falloff = 2f)) },
                            shadow = { Shadow.Default },
                            onDrawSurface = {
                                drawRect(EmeraldContainer.copy(alpha = 0.65f))
                                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
                                    drawRect(
                                        Brush.verticalGradient(
                                            listOf(
                                                Color.White.copy(alpha = 0.16f),
                                                Color.Transparent,
                                            )
                                        )
                                    )
                                }
                            },
                        )
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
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

                Spacer(Modifier.height(14.dp))

                // Hero Banner Art with real Liquid Glass refracting DomainChips on top
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(152.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(ObsidianSurface),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .then(if (backdropEffectsEnabled) Modifier.layerBackdrop(heroBackdrop) else Modifier),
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
                                            ObsidianBg.copy(alpha = 0.30f),
                                            ObsidianBg.copy(alpha = 0.88f),
                                        )
                                    )
                                ),
                        )
                    }
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        DomainChip(
                            backdrop = heroBackdrop,
                            label = "pr.social",
                            accent = PrSocialBlue,
                            connected = uiState.isPrSocialConnected,
                        )
                        Spacer(Modifier.width(8.dp))
                        DomainChip(
                            backdrop = heroBackdrop,
                            label = "instagram.com",
                            accent = InstagramMagenta,
                            connected = uiState.isInstagramConnected,
                        )
                    }
                }

                Spacer(Modifier.height(18.dp))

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

                Spacer(Modifier.height(16.dp))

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
                        text = when {
                            isRunnerRunning -> "ACTIF EN ARRIÈRE-PLAN"
                            uiState.canUnlockBrowser -> "PRÊT"
                            else -> "VERROUILLÉ"
                        },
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

                Spacer(Modifier.height(16.dp))

                // PR.SOCIAL Card (01) with Liquid Glass backdrop + jelly touch physics
                AccountGateCard(
                    backdrop = screenBackdrop,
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

                // Instagram Card (02) with Liquid Glass backdrop + jelly touch physics
                AccountGateCard(
                    backdrop = screenBackdrop,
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

                Spacer(Modifier.height(14.dp))

                // Liquid Glass Security Note
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .drawBackdrop(
                            backdrop = screenBackdrop,
                            shape = { RoundedCornerShape(14.dp) },
                            effects = {
                                vibrancy()
                                blur(16f.dp.toPx())
                                lens(
                                    refractionHeight = 8f.dp.toPx(),
                                    refractionAmount = 16f.dp.toPx(),
                                    depthEffect = true,
                                    chromaticAberration = false,
                                )
                            },
                            highlight = { Highlight(style = HighlightStyle.Default(angle = 45f, falloff = 2f)) },
                            onDrawSurface = {
                                drawRect(ObsidianSurface.copy(alpha = 0.62f))
                                drawFallbackGlassRim(14.dp, EmeraldPrimary.copy(alpha = 0.35f))
                            },
                        )
                        .padding(horizontal = 14.dp, vertical = 11.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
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

                Spacer(Modifier.height(14.dp))
            }

            // Bottom Primary CTA: Démarrer PR SRY (auto-starts script runner in background)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp, bottom = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val scope = rememberCoroutineScope()
                val ctaPressProgress = remember { Animatable(0f) }

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .drawBackdrop(
                            backdrop = screenBackdrop,
                            shape = { RoundedCornerShape(18.dp) },
                            effects = {
                                vibrancy()
                                blur(20f.dp.toPx())
                                lens(
                                    refractionHeight = 12f.dp.toPx(),
                                    refractionAmount = 24f.dp.toPx(),
                                    depthEffect = true,
                                    chromaticAberration = true,
                                )
                            },
                            highlight = { Highlight(style = HighlightStyle.Default(angle = 42f, falloff = 1.8f)) },
                            shadow = { Shadow.Default },
                            layerBlock = {
                                val p = ctaPressProgress.value
                                val s = lerp(1f, 1.035f, p)
                                scaleX = s
                                scaleY = s
                            },
                            onDrawSurface = {
                                val tint = if (uiState.canUnlockBrowser) {
                                    EmeraldPrimary.copy(alpha = 0.88f)
                                } else {
                                    ObsidianSurfaceElevated.copy(alpha = 0.72f)
                                }
                                drawRect(tint)
                                drawRect(
                                    Brush.verticalGradient(
                                        listOf(
                                            Color.White.copy(alpha = if (uiState.canUnlockBrowser) 0.28f else 0.12f),
                                            Color.Transparent,
                                        )
                                    )
                                )
                                drawFallbackGlassRim(
                                    corner = 18.dp,
                                    accent = if (uiState.canUnlockBrowser) EmeraldText else ObsidianBorder,
                                )
                            },
                        )
                        .clip(RoundedCornerShape(18.dp))
                        .pointerInput(uiState.canUnlockBrowser) {
                            while (true) {
                                awaitPointerEventScope {
                                    awaitFirstDown(requireUnconsumed = false)
                                    if (uiState.canUnlockBrowser) {
                                        scope.launch {
                                            ctaPressProgress.animateTo(1f, spring(0.5f, 320f, 0.001f))
                                        }
                                    }
                                    waitForUpOrCancellation()
                                    scope.launch {
                                        ctaPressProgress.animateTo(0f, spring(0.52f, 260f, 0.001f))
                                    }
                                }
                            }
                        }
                        .clickable(enabled = uiState.canUnlockBrowser) {
                            if (isRunnerRunning) {
                                onUnlockBrowser()
                            } else {
                                onStartFromGate()
                            }
                        }
                        .testTag("open_browser_button"),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            imageVector = if (uiState.canUnlockBrowser) {
                                Icons.Filled.PlayArrow
                            } else {
                                Icons.Filled.Lock
                            },
                            contentDescription = null,
                            tint = if (uiState.canUnlockBrowser) EmeraldOnPrimary else TextTertiary,
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = when {
                                isRunnerRunning -> "Retour au navigateur (PR SRY actif)"
                                uiState.canUnlockBrowser -> stringResource(R.string.gate_start_pr_sry)
                                else -> stringResource(R.string.gate_open_browser_locked)
                            },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (uiState.canUnlockBrowser) EmeraldOnPrimary else TextTertiary,
                        )
                    }
                }

                if (uiState.canUnlockBrowser && !isRunnerRunning) {
                    TextButton(
                        onClick = onUnlockBrowser,
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("open_browser_only_button"),
                    ) {
                        Text(
                            text = stringResource(R.string.gate_open_browser_only),
                            style = MaterialTheme.typography.labelMedium,
                            color = TextSecondary,
                        )
                    }
                }
            }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawFallbackGlassRim(
    corner: Dp,
    accent: Color,
) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
        val radiusPx = corner.toPx()
        drawRoundRect(
            brush = Brush.linearGradient(
                listOf(
                    Color.White.copy(alpha = 0.42f),
                    accent.copy(alpha = 0.48f),
                    Color.White.copy(alpha = 0.14f),
                )
            ),
            cornerRadius = CornerRadius(radiusPx, radiusPx),
            style = Stroke(width = 1.2.dp.toPx()),
        )
    }
}

@Composable
private fun DomainChip(
    backdrop: Backdrop,
    label: String,
    accent: Color,
    connected: Boolean,
) {
    Box(
        modifier = Modifier
            .drawBackdrop(
                backdrop = backdrop,
                shape = { CircleShape },
                effects = {
                    vibrancy()
                    blur(12f.dp.toPx())
                    lens(
                        refractionHeight = 6f.dp.toPx(),
                        refractionAmount = 14f.dp.toPx(),
                        depthEffect = true,
                        chromaticAberration = true,
                    )
                },
                highlight = { Highlight.Default },
                onDrawSurface = {
                    drawRect(ObsidianBg.copy(alpha = 0.56f))
                    drawFallbackGlassRim(20.dp, if (connected) EmeraldPrimary else accent)
                },
            )
            .padding(horizontal = 10.dp, vertical = 5.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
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
    backdrop: Backdrop,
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
    val scope = rememberCoroutineScope()
    val pressProgress = remember { Animatable(0f) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .drawBackdrop(
                backdrop = backdrop,
                shape = { RoundedCornerShape(18.dp) },
                effects = {
                    vibrancy()
                    blur(20f.dp.toPx())
                    lens(
                        refractionHeight = 10f.dp.toPx(),
                        refractionAmount = 20f.dp.toPx(),
                        depthEffect = true,
                        chromaticAberration = true,
                    )
                },
                highlight = {
                    Highlight(
                        style = HighlightStyle.Default(angle = 45f, falloff = 2f)
                    )
                },
                shadow = { Shadow.Default },
                layerBlock = {
                    val p = pressProgress.value
                    val s = lerp(1f, 1.022f, p)
                    scaleX = s
                    scaleY = s
                },
                onDrawSurface = {
                    drawRect(ObsidianSurface.copy(alpha = if (isConnected) 0.62f else 0.54f))
                    drawRect(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.14f),
                                Color.Transparent,
                                accentColor.copy(alpha = 0.08f),
                            )
                        )
                    )
                    drawFallbackGlassRim(18.dp, if (isConnected) EmeraldPrimary else accentColor)
                },
            )
            .pointerInput(Unit) {
                while (true) {
                    awaitPointerEventScope {
                        awaitFirstDown(requireUnconsumed = false)
                        scope.launch {
                            pressProgress.animateTo(1f, spring(0.5f, 300f, 0.001f))
                        }
                        waitForUpOrCancellation()
                        scope.launch {
                            pressProgress.animateTo(0f, spring(0.55f, 260f, 0.001f))
                        }
                    }
                }
            },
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
    useSoftwareRendering: Boolean = false,
    lastBlockedHost: String?,
    onUrlLoaded: (SiteTarget, String) -> Unit,
    onBlocked: (SiteTarget, String, String) -> Unit,
    onConsoleLog: (String, String, SiteTarget, String) -> Unit = { _, _, _, _ -> },
    onToggleSoftwareMode: (Boolean) -> Unit = {},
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
    var webViewGeneration by remember(site) { mutableIntStateOf(0) }
    var rendererDead by remember(site) { mutableStateOf(false) }
    var rendererCrashCount by remember(site) { mutableIntStateOf(0) }
    var pendingStartUrl by remember(site) { mutableStateOf(site.loginUrl) }
    var webViewRef by remember(site) { mutableStateOf<WebView?>(null) }
    var lastSoftwareMode by remember(site) { mutableStateOf(useSoftwareRendering) }

    val accent = if (site == SiteTarget.PR_SOCIAL) PrSocialBlue else InstagramMagenta

    // Cleanly recreate WebView when toggling compatibility software rendering mode
    LaunchedEffect(useSoftwareRendering) {
        if (lastSoftwareMode != useSoftwareRendering) {
            lastSoftwareMode = useSoftwareRendering
            pendingStartUrl = RestrictedWebViewFactory.cleanRecoveryUrl(site, currentUrl)
            pageCommitted = false
            showSlowHint = false
            errorMessage = null
            loadAttemptToken++
            webViewGeneration++
        }
    }

    val reloadUrl: (String) -> Unit = { targetUrl ->
        errorMessage = null
        pageCommitted = false
        showSlowHint = false
        progress = 0
        currentUrl = targetUrl
        pendingStartUrl = targetUrl
        loadAttemptToken++
        if (rendererDead) {
            rendererDead = false
            rendererCrashCount = 0
            webViewGeneration++
        } else {
            webViewRef?.apply {
                onResume()
                resumeTimers()
                loadUrl(targetUrl)
            } ?: run {
                webViewGeneration++
            }
        }
    }

    LaunchedEffect(site, loadAttemptToken) {
        delay(8_000L)
        if (!pageCommitted && errorMessage == null) {
            showSlowHint = true
        }
    }

    DisposableEffect(site, webViewGeneration) {
        onDispose {
            RestrictedWebViewFactory.safeDestroy(webViewRef, rendererGone = rendererDead)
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
                        onClick = { onToggleSoftwareMode(!useSoftwareRendering) },
                        modifier = Modifier.testTag("login_compat_toggle"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Tune,
                            contentDescription = stringResource(R.string.browser_compat_mode_title),
                            tint = if (useSoftwareRendering) EmeraldPrimary else TextSecondary,
                        )
                    }

                    IconButton(
                        onClick = {
                            val clean = RestrictedWebViewFactory.cleanRecoveryUrl(
                                site,
                                currentUrl.ifBlank { site.loginUrl },
                            )
                            reloadUrl(clean)
                        },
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
            key(site, webViewGeneration) {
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
                            onRendererGone = { _, _ ->
                                val dead = webViewRef
                                webViewRef = null
                                RestrictedWebViewFactory.safeDestroy(dead, rendererGone = true)
                                rendererCrashCount++
                                if (!useSoftwareRendering && rendererCrashCount <= 1) {
                                    pendingStartUrl = RestrictedWebViewFactory.cleanRecoveryUrl(site, currentUrl)
                                    pageCommitted = false
                                    showSlowHint = false
                                    errorMessage = null
                                    onToggleSoftwareMode(true)
                                } else if (rendererCrashCount <= 2) {
                                    pendingStartUrl = RestrictedWebViewFactory.cleanRecoveryUrl(site, currentUrl)
                                    pageCommitted = false
                                    showSlowHint = false
                                    errorMessage = null
                                    webViewGeneration++
                                } else {
                                    rendererDead = true
                                    errorMessage = "Le moteur web s'est arrêté de façon répétée. Appuyez sur Réessayer."
                                    showSlowHint = false
                                }
                            },
                        )
                        RestrictedWebViewFactory.create(
                            context = ctx,
                            site = site,
                            attachScriptBridge = false,
                            useSoftwareRendering = useSoftwareRendering,
                            callbacks = callbacks,
                        ).also {
                            webViewRef = it
                            it.onResume()
                            it.resumeTimers()
                            it.loadUrl(pendingStartUrl)
                        }
                    },
                )
            }

            // Initial loading backdrop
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

            // Slow connection / black-screen helper overlay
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
                            Spacer(Modifier.height(14.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                OutlinedButton(
                                    onClick = { onToggleSoftwareMode(!useSoftwareRendering) },
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, EmeraldPrimary.copy(alpha = 0.5f)),
                                    contentPadding = PaddingValues(horizontal = 8.dp),
                                    modifier = Modifier.weight(1f).height(48.dp).testTag("login_compat_button"),
                                ) {
                                    Text(
                                        text = stringResource(R.string.browser_compat_mode_action),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = EmeraldText,
                                        maxLines = 1,
                                    )
                                }
                                OutlinedButton(
                                    onClick = { reloadUrl(site.homeUrl) },
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, ObsidianBorder),
                                    contentPadding = PaddingValues(horizontal = 8.dp),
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
                                    onClick = {
                                        reloadUrl(RestrictedWebViewFactory.cleanRecoveryUrl(site, site.loginUrl))
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = accent,
                                        contentColor = TextPrimary,
                                    ),
                                    contentPadding = PaddingValues(horizontal = 8.dp),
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

            // Explicit error overlay with Retry & Home fallback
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
