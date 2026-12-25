package com.example.ui.components

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow as TextDropShadow
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import com.example.browser.AutoRunnerState
import com.example.browser.AutoTaskEngine
import com.example.browser.RunnerPhase
import com.example.data.ScriptEntity
import com.example.domain.BrowserSlotSnapshot
import com.example.domain.SiteTarget
import com.example.service.BubbleDockShape
import com.example.ui.theme.BlockedRose
import com.example.ui.theme.EmeraldOnPrimary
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
import com.example.ui.theme.WarnAmber
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.highlight.HighlightStyle
import com.kyant.backdrop.shadow.Shadow
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Capability helper matching Android 10 (API 29) threshold:
 * - API 33+ (Android 13+): Kyant0/AndroidLiquidGlass RuntimeShader refraction + AGSL optical physics
 * - API 29..32 (Android 10-12): Multi-layer optical GLSL / frosted lens Liquid Glass
 * - API < 29 (Below Android 10): Classic normal opaque circular bubble
 */
object BubbleCapabilities {
    val isAndroid10OrAbove: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q

    val isAndroid12OrAbove: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    val isAgslSupported: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    fun effectiveLiquidGlass(forceClassic: Boolean): Boolean =
        isAndroid10OrAbove && !forceClassic

    fun effectiveBackdropBlur(forceClassic: Boolean): Boolean =
        isAndroid12OrAbove && !forceClassic

    fun rendererBadgeLabel(forceClassic: Boolean): String = when {
        !isAndroid10OrAbove -> "Classique (Android < 10)"
        forceClassic -> "Classique (choix manuel)"
        isAgslSupported -> "Liquid Glass · AGSL"
        else -> "Liquid Glass · Shader GLSL"
    }
}

private const val LIQUID_GLASS_BUBBLE_AGSL = """
    uniform float2 uResolution;
    uniform float uTime;
    uniform float2 uLightDir;
    uniform float4 uAccentColor;
    uniform float uPulse;
    uniform float uActive;

    half4 main(float2 fragCoord) {
        float2 center = uResolution * 0.5;
        float radius = min(uResolution.x, uResolution.y) * 0.455;
        float2 p = fragCoord - center;
        float dist = length(p);

        float shadowDist = length(p - float2(0.0, radius * 0.14));
        float shadowMask = smoothstep(radius * 1.18, radius * 0.65, shadowDist);
        float shadowAlpha = shadowMask * (0.28 + 0.08 * uPulse);

        if (dist > radius) {
            float glowBand = exp(-max(dist - radius, 0.0) / (radius * 0.14));
            float glowAlpha = glowBand * (0.18 + 0.22 * uActive + 0.10 * uPulse);
            float3 glowCol = mix(uAccentColor.rgb, float3(0.45, 0.85, 1.0), 0.25) * glowAlpha;
            return half4(glowCol, clamp(shadowAlpha + glowAlpha, 0.0, 0.65));
        }

        float2 np = p / radius;
        float r2 = dot(np, np);
        float nz = sqrt(max(1.0 - r2, 0.0));
        float3 normal = normalize(float3(np.x, np.y, nz));
        float3 viewDir = float3(0.0, 0.0, 1.0);

        float ndotv = clamp(dot(normal, viewDir), 0.0, 1.0);
        float fresnel = pow(1.0 - ndotv, 2.75);

        float rimBand = smoothstep(0.50, 0.99, length(np));
        float angle = atan(np.y, np.x) + uTime * 0.35;

        float dispR = smoothstep(0.68, 0.985, length(np + normal.xy * 0.055));
        float dispG = smoothstep(0.70, 0.985, length(np));
        float dispB = smoothstep(0.68, 0.985, length(np - normal.xy * 0.055));

        float3 prism = float3(
            0.55 + 0.45 * cos(angle + 0.0),
            0.60 + 0.40 * cos(angle + 2.09),
            0.70 + 0.30 * cos(angle + 4.19)
        );
        float3 chromaticRim = float3(dispR, dispG, dispB) * prism * (0.48 + 0.22 * fresnel);

        float3 lightDir1 = normalize(float3(uLightDir.x, uLightDir.y, 0.78));
        float3 halfVec1 = normalize(lightDir1 + viewDir);
        float specSharp = pow(max(dot(normal, halfVec1), 0.0), 46.0);
        float specSoft = pow(max(dot(normal, halfVec1), 0.0), 9.0) * 0.42;

        float3 lightDir2 = normalize(float3(-uLightDir.x * 0.9, -uLightDir.y * 0.85, 0.48));
        float caustic = pow(max(dot(normal, normalize(lightDir2 + viewDir)), 0.0), 6.0);

        float3 baseGlass = float3(0.11, 0.16, 0.24);
        float3 bodyGrad = mix(baseGlass, uAccentColor.rgb * 0.48, 0.20 + 0.25 * rimBand + 0.18 * uActive);
        float internalDepth = smoothstep(0.95, 0.05, length(np));
        float3 glassCol = mix(bodyGrad, baseGlass * 0.78, internalDepth * 0.36);

        glassCol += chromaticRim * 0.65;
        glassCol += uAccentColor.rgb * caustic * (0.42 + 0.25 * uPulse);
        glassCol += float3(1.0, 1.0, 1.0) * (specSharp * 0.98 + specSoft * 1.15);
        glassCol += float3(0.92, 0.97, 1.0) * fresnel * 0.68;

        float edgeHairline = smoothstep(0.915, 0.975, length(np)) * (1.0 - smoothstep(0.975, 1.0, length(np)));
        glassCol += float3(1.0, 1.0, 1.0) * edgeHairline * 0.62;

        float edgeAA = smoothstep(1.0, 0.965, length(np));
        float alpha = (0.46 + 0.32 * fresnel + 0.25 * specSharp) * edgeAA;

        return half4(clamp(glassCol, 0.0, 1.0) * alpha, clamp(alpha, 0.0, 0.94));
    }
"""

private const val LIQUID_GLASS_PANEL_AGSL = """
    uniform float2 uResolution;
    uniform float uCornerRadius;
    uniform float uTime;
    uniform float4 uAccentColor;

    float sdRoundRect(float2 p, float2 b, float r) {
        float2 q = abs(p) - b + float2(r);
        return length(max(q, float2(0.0))) + min(max(q.x, q.y), 0.0) - r;
    }

    half4 main(float2 fragCoord) {
        float2 center = uResolution * 0.5;
        float2 p = fragCoord - center;
        float2 halfSize = uResolution * 0.5 - float2(1.5);
        float d = sdRoundRect(p, halfSize, uCornerRadius);

        if (d > 1.0) {
            return half4(0.0);
        }

        float ny = fragCoord.y / max(uResolution.y, 1.0);
        float nx = fragCoord.x / max(uResolution.x, 1.0);

        float3 baseGlass = float3(0.075, 0.105, 0.165);
        float sheen = exp(-pow((nx * 0.7 + ny * 0.5 - 0.18) * 3.0, 2.0)) * 0.20;
        float shimmer = exp(-pow((nx - (0.5 + 0.45 * sin(uTime * 0.4))) * 4.0, 2.0)) * (1.0 - ny) * 0.08;

        float rimMask = smoothstep(-10.0, -0.5, d);
        float outerStroke = smoothstep(-2.4, -0.3, d);

        float3 prism = mix(float3(0.32, 0.68, 1.0), uAccentColor.rgb, clamp(nx, 0.0, 1.0));
        float3 col = baseGlass + float3(sheen + shimmer);
        col += prism * rimMask * 0.26;
        col += float3(0.96, 0.99, 1.0) * outerStroke * (0.34 + 0.34 * (1.0 - ny));

        float alpha = (0.78 + 0.12 * outerStroke) * smoothstep(1.0, -0.5, d);
        return half4(clamp(col, 0.0, 1.0) * alpha, clamp(alpha, 0.0, 0.94));
    }
"""

@Composable
fun FloatingAssistantBubbleOverlay(
    runner: AutoRunnerState,
    activeSite: SiteTarget,
    quickScripts: List<ScriptEntity>,
    forceClassic: Boolean,
    hasBlockedAlert: Boolean,
    backdrop: Backdrop? = null,
    slots: List<BrowserSlotSnapshot> = emptyList(),
    activatedSlotIds: Set<Int> = emptySet(),
    activeSlotId: Int = 1,
    activeSlotBadge: String = "N1",
    activeSlotLabel: String = "Navigateur 1",
    onSelectSlot: (Int) -> Unit = {},
    onOpenHome: () -> Unit = {},
    onStartRunner: () -> Unit,
    onTogglePauseRunner: () -> Unit,
    onStopRunner: () -> Unit,
    onSwitchSite: (SiteTarget) -> Unit,
    onRunScript: (ScriptEntity) -> Unit,
    onOpenScripts: () -> Unit,
    onOpenConsole: () -> Unit,
    onHideBubble: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val useLiquidGlass = BubbleCapabilities.effectiveLiquidGlass(forceClassic)
    val useBackdropBlur = BubbleCapabilities.effectiveBackdropBlur(forceClassic)
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    val bubbleSizeDp = 56.dp
    val edgeMarginDp = 12.dp
    val bubbleSizePx = with(density) { bubbleSizeDp.toPx() }
    val edgeMarginPx = with(density) { edgeMarginDp.toPx() }

    val offsetX = remember { Animatable(-1f) }
    val offsetY = remember { Animatable(-1f) }
    val pressProgress = remember { Animatable(0f) }
    var isDragging by remember { mutableStateOf(false) }
    var dragVelX by remember { mutableFloatStateOf(0f) }
    var dragVelY by remember { mutableFloatStateOf(0f) }
    var isExpanded by remember { mutableStateOf(false) }
    var dockShape by remember { mutableStateOf(BubbleDockShape.EDGE_RIGHT) }
    var panelDragOffsetX by remember { mutableFloatStateOf(0f) }
    var panelDragOffsetY by remember { mutableFloatStateOf(0f) }

    val cornerSpring = spring<androidx.compose.ui.unit.Dp>(
        dampingRatio = 0.64f,
        stiffness = Spring.StiffnessMediumLow,
    )
    val orbR = 28.dp
    val edgeOuterR = 8.dp
    val edgeInnerR = 24.dp
    val cornerMidR = 14.dp
    val targetCorners = when (dockShape) {
        BubbleDockShape.ORB -> listOf(orbR, orbR, orbR, orbR)
        BubbleDockShape.EDGE_LEFT -> listOf(edgeOuterR, edgeInnerR, edgeInnerR, edgeOuterR)
        BubbleDockShape.EDGE_RIGHT -> listOf(edgeInnerR, edgeOuterR, edgeOuterR, edgeInnerR)
        BubbleDockShape.CORNER_TL -> listOf(edgeOuterR, cornerMidR, edgeInnerR, cornerMidR)
        BubbleDockShape.CORNER_TR -> listOf(cornerMidR, edgeOuterR, cornerMidR, edgeInnerR)
        BubbleDockShape.CORNER_BL -> listOf(cornerMidR, edgeInnerR, cornerMidR, edgeOuterR)
        BubbleDockShape.CORNER_BR -> listOf(edgeInnerR, cornerMidR, edgeOuterR, cornerMidR)
    }
    val animTl by animateDpAsState(targetCorners[0], cornerSpring, label = "tl")
    val animTr by animateDpAsState(targetCorners[1], cornerSpring, label = "tr")
    val animBr by animateDpAsState(targetCorners[2], cornerSpring, label = "br")
    val animBl by animateDpAsState(targetCorners[3], cornerSpring, label = "bl")
    val bubbleShape = RoundedCornerShape(
        topStart = animTl,
        topEnd = animTr,
        bottomEnd = animBr,
        bottomStart = animBl,
    )

    val isBatchRest = (runner.phase == RunnerPhase.BATCH_COOLDOWN || runner.phase == RunnerPhase.RATE_LIMITED) &&
        runner.batchRestRemainingSeconds > 0
    val isAlert = hasBlockedAlert ||
        runner.phase == RunnerPhase.NEEDS_LOGIN ||
        (runner.phase == RunnerPhase.RATE_LIMITED && runner.batchRestRemainingSeconds <= 0)
    val accentColor = when {
        isAlert -> BlockedRose
        runner.isPaused -> WarnAmber
        isBatchRest -> WarnAmber
        runner.isRunning -> EmeraldPrimary
        runner.phase == RunnerPhase.NO_TASKS || runner.phase == RunnerPhase.COMPLETED -> WarnAmber
        activeSite == SiteTarget.INSTAGRAM -> InstagramMagenta
        else -> PrSocialBlue
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val maxWidthPx = with(density) { maxWidth.toPx() }
        val maxHeightPx = with(density) { maxHeight.toPx() }
        val safeMaxX = (maxWidthPx - bubbleSizePx - edgeMarginPx).coerceAtLeast(edgeMarginPx)
        val safeMaxY = (maxHeightPx - bubbleSizePx - with(density) { 80.dp.toPx() }).coerceAtLeast(edgeMarginPx)

        LaunchedEffect(safeMaxX, safeMaxY) {
            if (offsetX.value < 0f && maxWidthPx > 0f) {
                offsetX.snapTo(safeMaxX)
                offsetY.snapTo((safeMaxY * 0.72f).coerceIn(edgeMarginPx, safeMaxY))
                dockShape = BubbleDockShape.EDGE_RIGHT
            } else {
                offsetX.snapTo(offsetX.value.coerceIn(edgeMarginPx, safeMaxX))
                offsetY.snapTo(offsetY.value.coerceIn(edgeMarginPx, safeMaxY))
            }
        }

        LaunchedEffect(isExpanded) {
            if (!isExpanded) {
                panelDragOffsetX = 0f
                panelDragOffsetY = 0f
            }
        }

        val currentX = offsetX.value.coerceIn(edgeMarginPx, safeMaxX)
        val currentY = offsetY.value.coerceIn(edgeMarginPx, safeMaxY)
        val bubbleCenterX = currentX + bubbleSizePx / 2f
        val isOnRightHalf = bubbleCenterX >= maxWidthPx / 2f
        val isOnBottomHalf = (currentY + bubbleSizePx / 2f) >= maxHeightPx * 0.45f

        AnimatedVisibility(
            visible = isExpanded,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(140)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = if (useLiquidGlass) 0.14f else 0.35f))
                    .pointerInput(Unit) {
                        detectTapGestures { isExpanded = false }
                    },
            )
        }

        AnimatedVisibility(
            visible = isExpanded,
            enter = fadeIn(tween(180)) + scaleIn(
                initialScale = 0.84f,
                transformOrigin = TransformOrigin(
                    pivotFractionX = if (isOnRightHalf) 1f else 0f,
                    pivotFractionY = if (isOnBottomHalf) 1f else 0f,
                ),
                animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMediumLow),
            ),
            exit = fadeOut(tween(130)) + scaleOut(
                targetScale = 0.90f,
                transformOrigin = TransformOrigin(
                    pivotFractionX = if (isOnRightHalf) 1f else 0f,
                    pivotFractionY = if (isOnBottomHalf) 1f else 0f,
                ),
            ),
            modifier = Modifier
                .align(
                    when {
                        isOnRightHalf && isOnBottomHalf -> Alignment.BottomEnd
                        isOnRightHalf && !isOnBottomHalf -> Alignment.TopEnd
                        !isOnRightHalf && isOnBottomHalf -> Alignment.BottomStart
                        else -> Alignment.TopStart
                    }
                )
                .offset { IntOffset(panelDragOffsetX.roundToInt(), panelDragOffsetY.roundToInt()) }
                .padding(horizontal = 14.dp, vertical = 78.dp),
        ) {
            BubbleQuickControlPanel(
                runner = runner,
                activeSite = activeSite,
                quickScripts = quickScripts,
                accentColor = accentColor,
                useLiquidGlass = useLiquidGlass,
                backdrop = if (useBackdropBlur) backdrop else null,
                modeBadge = BubbleCapabilities.rendererBadgeLabel(forceClassic),
                slots = slots,
                activatedSlotIds = activatedSlotIds,
                activeSlotId = activeSlotId,
                activeSlotBadge = activeSlotBadge,
                activeSlotLabel = activeSlotLabel,
                onSelectSlot = onSelectSlot,
                onOpenHome = {
                    onOpenHome()
                    isExpanded = false
                },
                onDragPanel = { dx, dy ->
                    panelDragOffsetX = (panelDragOffsetX + dx).coerceIn(-maxWidthPx * 0.45f, maxWidthPx * 0.45f)
                    panelDragOffsetY = (panelDragOffsetY + dy).coerceIn(-maxHeightPx * 0.45f, maxHeightPx * 0.45f)
                },
                onStartRunner = {
                    onStartRunner()
                    isExpanded = false
                },
                onTogglePauseRunner = onTogglePauseRunner,
                onStopRunner = onStopRunner,
                onSwitchSite = { site ->
                    onSwitchSite(site)
                    isExpanded = false
                },
                onRunScript = { script ->
                    onRunScript(script)
                    isExpanded = false
                },
                onOpenScripts = {
                    onOpenScripts()
                    isExpanded = false
                },
                onOpenConsole = {
                    onOpenConsole()
                    isExpanded = false
                },
                onHideBubble = {
                    isExpanded = false
                    onHideBubble()
                },
                onClose = { isExpanded = false },
            )
        }

        val dragSpeed = hypot(dragVelX, dragVelY).coerceAtMost(45f)
        val swell = lerp(1f, 1.14f, pressProgress.value)
        val stretchX = if (useLiquidGlass && isDragging) {
            swell * (1f + (abs(dragVelX) / 220f).coerceAtMost(0.16f) - (abs(dragVelY) / 380f).coerceAtMost(0.09f))
        } else swell
        val stretchY = if (useLiquidGlass && isDragging) {
            swell * (1f + (abs(dragVelY) / 220f).coerceAtMost(0.16f) - (abs(dragVelX) / 380f).coerceAtMost(0.09f))
        } else swell

        val labelText = when {
            isAlert -> "!"
            runner.isRunning -> "${runner.completedInSession}"
            else -> ""
        }

        // Draggable Floating Bubble using Kyant0/AndroidLiquidGlass backdrop when provided
        val baseModifier = Modifier
            .offset { IntOffset(currentX.roundToInt(), currentY.roundToInt()) }
            .size(bubbleSizeDp)
            .graphicsLayer {
                scaleX = if (isExpanded) 0.90f else stretchX
                scaleY = if (isExpanded) 0.90f else stretchY
            }
            .pointerInput(Unit) {
                while (true) {
                    awaitPointerEventScope {
                        awaitFirstDown(requireUnconsumed = false)
                        if (useLiquidGlass) {
                            scope.launch { pressProgress.animateTo(1f, spring(0.5f, 340f, 0.001f)) }
                        }
                        waitForUpOrCancellation()
                        scope.launch { pressProgress.animateTo(0f, spring(0.5f, 260f, 0.001f)) }
                    }
                }
            }
            .pointerInput(safeMaxX, safeMaxY) {
                detectDragGestures(
                    onDragStart = { isDragging = true },
                    onDragEnd = {
                        isDragging = false
                        dragVelX = 0f
                        dragVelY = 0f
                        val snapTargetX = if (offsetX.value + bubbleSizePx / 2f >= maxWidthPx / 2f) {
                            safeMaxX
                        } else {
                            edgeMarginPx
                        }
                        dockShape = BubbleDockShape.resolve(
                            x = snapTargetX.roundToInt(),
                            y = offsetY.value.roundToInt(),
                            screenWidth = maxWidthPx.roundToInt(),
                            screenHeight = maxHeightPx.roundToInt(),
                            viewSizePx = bubbleSizePx.roundToInt(),
                            edgeThresholdPx = with(density) { 24.dp.roundToPx() },
                            cornerThresholdPx = with(density) { 104.dp.roundToPx() },
                        )
                        scope.launch {
                            offsetX.animateTo(
                                targetValue = snapTargetX,
                                animationSpec = if (useLiquidGlass) {
                                    spring(dampingRatio = 0.56f, stiffness = Spring.StiffnessMediumLow)
                                } else {
                                    tween(durationMillis = 180)
                                },
                            )
                        }
                    },
                    onDragCancel = {
                        isDragging = false
                        dragVelX = 0f
                        dragVelY = 0f
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        dragVelX = dragAmount.x
                        dragVelY = dragAmount.y
                        val nextX = (offsetX.value + dragAmount.x).coerceIn(edgeMarginPx, safeMaxX)
                        val nextY = (offsetY.value + dragAmount.y).coerceIn(edgeMarginPx, safeMaxY)
                        dockShape = BubbleDockShape.resolve(
                            x = nextX.roundToInt(),
                            y = nextY.roundToInt(),
                            screenWidth = maxWidthPx.roundToInt(),
                            screenHeight = maxHeightPx.roundToInt(),
                            viewSizePx = bubbleSizePx.roundToInt(),
                            edgeThresholdPx = with(density) { 30.dp.roundToPx() },
                            cornerThresholdPx = with(density) { 104.dp.roundToPx() },
                        )
                        scope.launch {
                            offsetX.snapTo(nextX)
                            offsetY.snapTo(nextY)
                        }
                    },
                )
            }
            .clickable(onClick = { isExpanded = !isExpanded })
            .semantics {
                contentDescription = if (useLiquidGlass) {
                    "Bulle flottante Liquid Glass"
                } else {
                    "Bulle flottante classique"
                }
            }
            .testTag("floating_assistant_bubble")

        Box(
            contentAlignment = Alignment.Center,
            modifier = if (useBackdropBlur && backdrop != null) {
                baseModifier.drawBackdrop(
                    backdrop = backdrop,
                    shape = { bubbleShape },
                    onDrawBackdrop = { drawBackdrop ->
                        val zoom = if (isDragging) 1.34f else 1.26f
                        scale(scale = zoom) {
                            drawBackdrop()
                        }
                    },
                    effects = {
                        vibrancy()
                        blur(1.4f.dp.toPx())
                        lens(
                            refractionHeight = 25f.dp.toPx(),
                            refractionAmount = 34f.dp.toPx(),
                            depthEffect = true,
                            chromaticAberration = true,
                        )
                    },
                    highlight = { Highlight(style = HighlightStyle.Default(angle = 45f, falloff = 1.4f)) },
                    shadow = { Shadow.Default },
                    onDrawSurface = {
                        drawRect(accentColor.copy(alpha = if (runner.isRunning) 0.12f else 0.05f))
                    },
                )
            } else {
                baseModifier
            },
        ) {
            if (useLiquidGlass && (!useBackdropBlur || backdrop == null)) {
                LiquidGlassBubbleVisual(
                    accentColor = accentColor,
                    isActive = runner.isRunning || isAlert,
                    lightOffsetX = (-0.52f + (dragVelX / 120f).coerceIn(-0.35f, 0.35f)),
                    lightOffsetY = (-0.64f + (dragVelY / 120f).coerceIn(-0.25f, 0.35f)),
                    isDragging = isDragging || dragSpeed > 2f,
                    modifier = Modifier.fillMaxSize(),
                )
            } else if (!useLiquidGlass) {
                ClassicBubbleVisual(
                    accentColor = accentColor,
                    isActive = runner.isRunning || isAlert,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            // Crisp Foreground Icon / Live Task Counter floating directly inside the crystal glass
            val mainTextShadow = TextDropShadow(
                color = Color.Black.copy(alpha = 0.78f),
                offset = Offset(0f, 1.5f),
                blurRadius = 6f,
            )
            val subTextShadow = TextDropShadow(
                color = Color.Black.copy(alpha = 0.72f),
                offset = Offset(0f, 1f),
                blurRadius = 4f,
            )
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                if (!isExpanded) {
                    Text(
                        text = activeSlotBadge,
                        style = TextStyle(
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 7.sp,
                            lineHeight = 7.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary.copy(alpha = 0.94f),
                            shadow = subTextShadow,
                        ),
                        maxLines = 1,
                    )
                }
                when {
                    isExpanded -> {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Fermer le menu",
                            tint = TextPrimary,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    isAlert -> {
                        Icon(
                            imageVector = Icons.Filled.Warning,
                            contentDescription = "Alerte active",
                            tint = BlockedRose,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    runner.isPaused -> {
                        Icon(
                            imageVector = Icons.Filled.Pause,
                            contentDescription = "En pause",
                            tint = WarnAmber,
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = if (runner.batchRestRemainingSeconds > 0) {
                                AutoTaskEngine.formatCountdownMmSs(runner.batchRestRemainingSeconds)
                            } else {
                                "pause"
                            },
                            style = TextStyle(
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 7.5.sp,
                                lineHeight = 8.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = WarnAmber,
                                shadow = subTextShadow,
                            ),
                            maxLines = 1,
                        )
                    }
                    isBatchRest -> {
                        Text(
                            text = AutoTaskEngine.formatCountdownMmSs(runner.batchRestRemainingSeconds),
                            style = TextStyle(
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 10.5.sp,
                                lineHeight = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = WarnAmber,
                                shadow = mainTextShadow,
                            ),
                            maxLines = 1,
                        )
                        Text(
                            text = "pause",
                            style = TextStyle(
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 7.5.sp,
                                lineHeight = 8.5.sp,
                                color = TextPrimary.copy(alpha = 0.92f),
                                shadow = subTextShadow,
                            ),
                            maxLines = 1,
                        )
                    }
                    runner.isRunning || runner.completedInSession > 0 -> {
                        Text(
                            text = "${runner.completedInSession}",
                            style = TextStyle(
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 15.5.sp,
                                lineHeight = 15.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (runner.isRunning) EmeraldText else TextPrimary,
                                shadow = mainTextShadow,
                            ),
                            maxLines = 1,
                        )
                        Text(
                            text = when {
                                !runner.cycleArmed -> "libre"
                                runner.waitingForPrPauseAfter50 || runner.completedInSession > AutoTaskEngine.CYCLE_TOTAL_TASKS ->
                                    "/${AutoTaskEngine.CYCLE_TOTAL_TASKS}+"
                                else -> "/${AutoTaskEngine.CYCLE_TOTAL_TASKS}"
                            },
                            style = TextStyle(
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 8.sp,
                                lineHeight = 8.5.sp,
                                color = TextPrimary.copy(alpha = 0.90f),
                                shadow = subTextShadow,
                            ),
                            maxLines = 1,
                        )
                    }
                    runner.stats.todayCount != null -> {
                        Text(
                            text = "${runner.stats.todayCount}",
                            style = TextStyle(
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 15.sp,
                                lineHeight = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary,
                                shadow = mainTextShadow,
                            ),
                            maxLines = 1,
                        )
                        Text(
                            text = "auj.",
                            style = TextStyle(
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 7.5.sp,
                                lineHeight = 8.5.sp,
                                color = EmeraldText,
                                shadow = subTextShadow,
                            ),
                            maxLines = 1,
                        )
                    }
                    else -> {
                        Text(
                            text = "${runner.completedTotal}",
                            style = TextStyle(
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 15.sp,
                                lineHeight = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary,
                                shadow = mainTextShadow,
                            ),
                            maxLines = 1,
                        )
                        Text(
                            text = "/${runner.maxTasksPerSession}",
                            style = TextStyle(
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 8.sp,
                                lineHeight = 8.5.sp,
                                color = TextPrimary.copy(alpha = 0.88f),
                                shadow = subTextShadow,
                            ),
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LiquidGlassBubbleVisual(
    accentColor: Color,
    isActive: Boolean,
    lightOffsetX: Float,
    lightOffsetY: Float,
    isDragging: Boolean,
    modifier: Modifier = Modifier,
) {
    val shouldAnimate = isActive || isDragging
    val time: Float
    val pulse: Float
    if (shouldAnimate) {
        val infiniteTransition = rememberInfiniteTransition(label = "liquid_glass_anim")
        time = infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 18f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 12000, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "glass_time",
        ).value
        pulse = infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1400, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "glass_pulse",
        ).value
    } else {
        // Crisp luminous resting crystal pose so the WebView receives full GPU/frame headroom
        time = 3.2f
        pulse = 0.55f
    }

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        AgslLiquidGlassSphere(
            accentColor = accentColor,
            isActive = shouldAnimate,
            lightOffsetX = lightOffsetX,
            lightOffsetY = lightOffsetY,
            time = time,
            pulse = pulse,
            modifier = modifier,
        )
    } else {
        OpenGlLiquidGlassSphere(
            accentColor = accentColor,
            isActive = shouldAnimate,
            lightOffsetX = lightOffsetX,
            lightOffsetY = lightOffsetY,
            modifier = modifier,
        )
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun AgslLiquidGlassSphere(
    accentColor: Color,
    isActive: Boolean,
    lightOffsetX: Float,
    lightOffsetY: Float,
    time: Float,
    pulse: Float,
    modifier: Modifier = Modifier,
) {
    val shader = remember { RuntimeShader(LIQUID_GLASS_BUBBLE_AGSL) }
    val brush = remember(shader) { ShaderBrush(shader) }

    Canvas(modifier = modifier) {
        shader.setFloatUniform("uResolution", size.width, size.height)
        shader.setFloatUniform("uTime", time)
        shader.setFloatUniform("uLightDir", lightOffsetX, lightOffsetY)
        shader.setFloatUniform(
            "uAccentColor",
            accentColor.red,
            accentColor.green,
            accentColor.blue,
            accentColor.alpha,
        )
        shader.setFloatUniform("uPulse", pulse)
        shader.setFloatUniform("uActive", if (isActive) 1f else 0f)
        drawRect(brush = brush)
    }
}

@Composable
private fun ClassicBubbleVisual(
    accentColor: Color,
    isActive: Boolean,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .padding(4.dp)
            .shadow(elevation = 6.dp, shape = CircleShape)
            .clip(CircleShape)
            .background(ObsidianSurfaceElevated)
            .padding(2.dp),
    ) {
        Surface(
            shape = CircleShape,
            color = ObsidianSurface,
            border = BorderStroke(
                width = if (isActive) 2.dp else 1.5.dp,
                color = if (isActive) accentColor else ObsidianBorder,
            ),
            modifier = Modifier.fillMaxSize(),
        ) {}
    }
}

@Composable
private fun BubbleQuickControlPanel(
    runner: AutoRunnerState,
    activeSite: SiteTarget,
    quickScripts: List<ScriptEntity>,
    accentColor: Color,
    useLiquidGlass: Boolean,
    backdrop: Backdrop?,
    modeBadge: String,
    slots: List<BrowserSlotSnapshot>,
    activatedSlotIds: Set<Int>,
    activeSlotId: Int,
    activeSlotBadge: String,
    activeSlotLabel: String,
    onSelectSlot: (Int) -> Unit,
    onOpenHome: () -> Unit,
    onDragPanel: (Float, Float) -> Unit,
    onStartRunner: () -> Unit,
    onTogglePauseRunner: () -> Unit,
    onStopRunner: () -> Unit,
    onSwitchSite: (SiteTarget) -> Unit,
    onRunScript: (ScriptEntity) -> Unit,
    onOpenScripts: () -> Unit,
    onOpenConsole: () -> Unit,
    onHideBubble: () -> Unit,
    onClose: () -> Unit,
) {
    val cornerRadius = 22.dp
    val density = LocalDensity.current

    val panelModifier = Modifier
        .widthIn(min = 264.dp, max = 304.dp)
        .let { base ->
            if (useLiquidGlass && backdrop != null) {
                base.drawBackdrop(
                    backdrop = backdrop,
                    shape = { RoundedCornerShape(cornerRadius) },
                    onDrawBackdrop = { drawBackdrop ->
                        scale(scale = 1.18f) {
                            drawBackdrop()
                        }
                    },
                    effects = {
                        vibrancy()
                        blur(3.5f.dp.toPx())
                        lens(
                            refractionHeight = 22f.dp.toPx(),
                            refractionAmount = 34f.dp.toPx(),
                            depthEffect = true,
                            chromaticAberration = true,
                        )
                    },
                    highlight = { Highlight(style = HighlightStyle.Default(angle = 45f, falloff = 1.5f)) },
                    shadow = { Shadow.Default },
                    onDrawSurface = {
                        drawRect(ObsidianBg.copy(alpha = 0.24f))
                    },
                )
            } else if (useLiquidGlass) {
                base.clip(RoundedCornerShape(cornerRadius))
            } else {
                base
                    .clip(RoundedCornerShape(cornerRadius))
                    .shadow(elevation = 8.dp, shape = RoundedCornerShape(cornerRadius))
            }
        }
        .testTag("bubble_quick_panel")

    Box(modifier = panelModifier) {
        if (backdrop == null && useLiquidGlass && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val panelShader = remember { RuntimeShader(LIQUID_GLASS_PANEL_AGSL) }
            val panelBrush = remember(panelShader) { ShaderBrush(panelShader) }
            val cornerPx = with(density) { cornerRadius.toPx() }
            val inf = rememberInfiniteTransition(label = "panel_glass")
            val t by inf.animateFloat(
                initialValue = 0f,
                targetValue = 12f,
                animationSpec = infiniteRepeatable(tween(9000), RepeatMode.Reverse),
                label = "panel_time",
            )
            Canvas(modifier = Modifier.matchParentSize()) {
                panelShader.setFloatUniform("uResolution", size.width, size.height)
                panelShader.setFloatUniform("uCornerRadius", cornerPx)
                panelShader.setFloatUniform("uTime", t)
                panelShader.setFloatUniform(
                    "uAccentColor",
                    accentColor.red,
                    accentColor.green,
                    accentColor.blue,
                    accentColor.alpha,
                )
                drawRoundRect(
                    brush = panelBrush,
                    cornerRadius = CornerRadius(cornerPx, cornerPx),
                )
            }
        } else if (backdrop == null && useLiquidGlass) {
            val cornerPx = with(density) { cornerRadius.toPx() }
            val inf = rememberInfiniteTransition(label = "panel_gl_shimmer")
            val shimmerPos by inf.animateFloat(
                initialValue = 0.05f,
                targetValue = 0.95f,
                animationSpec = infiniteRepeatable(tween(9000), RepeatMode.Reverse),
                label = "panel_gl_pos",
            )
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .drawWithCache {
                        val cr = CornerRadius(cornerPx, cornerPx)
                        val baseBrush = Brush.verticalGradient(
                            colors = listOf(
                                Color(0xD81A273D),
                                Color(0xCC111928),
                                Color(0xDC0C121D),
                            )
                        )
                        val sweepBrush = Brush.sweepGradient(
                            colors = listOf(
                                Color(0xAA68D5FF),
                                Color.White.copy(alpha = 0.72f),
                                accentColor.copy(alpha = 0.75f),
                                Color(0x99FF6BB5),
                                Color.White.copy(alpha = 0.50f),
                                Color(0xAA68D5FF),
                            ),
                            center = Offset(size.width * 0.5f, size.height * 0.5f),
                        )
                        val strokeStyle = Stroke(width = 1.5.dp.toPx())
                        onDrawBehind {
                            drawRoundRect(brush = baseBrush, cornerRadius = cr)
                            drawRoundRect(
                                brush = Brush.linearGradient(
                                    colors = listOf(
                                        Color.White.copy(alpha = 0.22f),
                                        accentColor.copy(alpha = 0.14f),
                                        Color.Transparent,
                                    ),
                                    start = Offset(size.width * (shimmerPos - 0.35f), 0f),
                                    end = Offset(size.width * (shimmerPos + 0.35f), size.height * 0.65f),
                                ),
                                cornerRadius = cr,
                            )
                            drawRoundRect(brush = sweepBrush, cornerRadius = cr, style = strokeStyle)
                        }
                    },
            )
        } else if (!useLiquidGlass) {
            Surface(
                color = ObsidianSurfaceElevated,
                shape = RoundedCornerShape(cornerRadius),
                border = BorderStroke(1.dp, ObsidianBorder),
                modifier = Modifier.matchParentSize(),
            ) {}
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .pointerInput(Unit) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            onDragPanel(dragAmount.x, dragAmount.y)
                        }
                    },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = runner.phase.label,
                            style = MaterialTheme.typography.titleSmall,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Surface(
                            color = accentColor.copy(alpha = 0.22f),
                            shape = CircleShape,
                            border = BorderStroke(1.dp, accentColor.copy(alpha = 0.55f)),
                        ) {
                            val badgeCounter = AutoTaskEngine.formatCycleBadge(runner)
                            Text(
                                text = badgeCounter,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                            )
                        }
                    }
                    val userSuffix = runner.igUsername?.let { " · @$it" } ?: ""
                    val balSuffix = (runner.stats.balance ?: runner.stats.paidTotal)?.let {
                        String.format(Locale.US, " · $%.2f", it)
                    } ?: ""
                    Text(
                        text = "$activeSlotBadge · $activeSlotLabel$userSuffix$balSuffix",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 10.sp,
                        color = if (useLiquidGlass) EmeraldText else TextTertiary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = onClose) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Fermer",
                        tint = TextSecondary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            val visibleSlots = remember(slots, activatedSlotIds, activeSlotId) {
                slots.filter { it.slotId in activatedSlotIds || it.isFullyConnected || it.slotId == activeSlotId }
                    .sortedBy { it.slotId }
                    .ifEmpty { slots.sortedBy { it.slotId }.take(1) }
            }
            if (visibleSlots.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    visibleSlots.forEach { slot ->
                        val isCurrent = slot.slotId == activeSlotId
                        val isRunningHere = isCurrent && runner.isRunning
                        val isActivated = slot.isFullyConnected && slot.slotId in activatedSlotIds
                        val slotAccent = try {
                            Color(android.graphics.Color.parseColor(slot.definition.accentHex))
                        } catch (_: Exception) {
                            EmeraldPrimary
                        }
                        Surface(
                            color = when {
                                isCurrent -> slotAccent.copy(alpha = 0.24f)
                                isActivated -> slotAccent.copy(alpha = 0.12f)
                                else -> ObsidianBg.copy(alpha = 0.48f)
                            },
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(
                                width = if (isCurrent) 1.5.dp else 1.dp,
                                color = when {
                                    isRunningHere -> EmeraldPrimary
                                    isCurrent || isActivated -> slotAccent
                                    else -> Color.White.copy(alpha = 0.16f)
                                },
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onSelectSlot(slot.slotId) }
                                .testTag("bubble_slot_${slot.slotId}"),
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                            ) {
                                Text(
                                    text = slot.shortCode,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isCurrent) TextPrimary else TextSecondary,
                                    maxLines = 1,
                                )
                                Text(
                                    text = when {
                                        isRunningHere -> "● ${runner.completedInSession}"
                                        isCurrent && runner.isPaused -> "⏸"
                                        isActivated -> "ACTIF"
                                        else -> "${slot.connectedCount}/2"
                                    },
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 8.5.sp,
                                    color = when {
                                        isRunningHere || isActivated || slot.isFullyConnected -> EmeraldText
                                        else -> TextTertiary
                                    },
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }

            val displayPaid = runner.stats.balance ?: runner.stats.paidTotal ?: runner.stats.todayGain
            val paidValueText = when {
                runner.stats.sessionEarned >= 0.0005 ->
                    String.format(Locale.US, "+$%.3f", runner.stats.sessionEarned)
                displayPaid != null -> String.format(Locale.US, "$%.2f", displayPaid)
                else -> "—"
            }
            val validatedValueText = if (runner.stats.baselineValidated != null) {
                "+${runner.stats.sessionValidated} (${runner.stats.validated ?: runner.stats.baselineValidated})"
            } else {
                "${runner.stats.validated ?: "—"}"
            }
            val verifyingValueText = when {
                runner.stats.verifying == null -> "—"
                runner.stats.sessionVerifyingDelta > 0 ->
                    "+${runner.stats.sessionVerifyingDelta} (${runner.stats.verifying})"
                runner.stats.sessionVerifyingDelta < 0 ->
                    "${runner.stats.sessionVerifyingDelta} (${runner.stats.verifying})"
                else -> runner.stats.verifying.toString()
            }
            val rejectedValueText = if (runner.stats.baselineRejected != null) {
                "+${runner.stats.sessionRejected} (${runner.stats.rejected ?: runner.stats.baselineRejected})"
            } else {
                runner.stats.rejected?.toString() ?: "—"
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                MiniMetric(
                    label = if (runner.stats.baselineEarned != null) "Gagné" else "Payé",
                    value = paidValueText,
                    color = EmeraldText,
                    modifier = Modifier.weight(1f),
                )
                MiniMetric(
                    label = "Payées",
                    value = validatedValueText,
                    color = PrSocialBlue,
                    modifier = Modifier.weight(1f),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                MiniMetric(
                    label = "En vérif.",
                    value = verifyingValueText,
                    color = WarnAmber,
                    modifier = Modifier.weight(1f),
                )
                MiniMetric(
                    label = "Rejetées",
                    value = rejectedValueText,
                    color = BlockedRose,
                    modifier = Modifier.weight(1f),
                )
            }

            if (runner.pauseReason.isNotBlank() && (runner.phase == RunnerPhase.BATCH_COOLDOWN || runner.phase == RunnerPhase.RATE_LIMITED)) {
                Surface(
                    color = WarnAmber.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, WarnAmber.copy(alpha = 0.48f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("bubble_pause_reason"),
                ) {
                    Text(
                        text = "Pourquoi ? ${runner.pauseReason}",
                        style = MaterialTheme.typography.labelSmall,
                        color = WarnAmber,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                    )
                }
            }

            if (runner.isRunning) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = onTogglePauseRunner,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (runner.isPaused) EmeraldPrimary else WarnAmber,
                            contentColor = ObsidianBg,
                        ),
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("bubble_pause_runner"),
                    ) {
                        Icon(
                            imageVector = if (runner.isPaused) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                            contentDescription = if (runner.isPaused) "Reprendre les tâches" else "Mettre en pause",
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = if (runner.isPaused) "Reprendre" else "Pause",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Button(
                        onClick = onStopRunner,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = BlockedRose,
                            contentColor = TextPrimary,
                        ),
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("bubble_toggle_runner"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Stop,
                            contentDescription = "Arrêter les tâches",
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "Arrêter",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            } else {
                Button(
                    onClick = onStartRunner,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = EmeraldPrimary,
                        contentColor = EmeraldOnPrimary,
                    ),
                    contentPadding = PaddingValues(vertical = 10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("bubble_toggle_runner"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Lancer PR SRY",
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                QuickSitePill(
                    label = "PR.SOCIAL",
                    accent = PrSocialBlue,
                    selected = activeSite == SiteTarget.PR_SOCIAL,
                    onClick = { onSwitchSite(SiteTarget.PR_SOCIAL) },
                    modifier = Modifier.weight(1f),
                )
                QuickSitePill(
                    label = "Instagram",
                    accent = InstagramMagenta,
                    selected = activeSite == SiteTarget.INSTAGRAM,
                    onClick = { onSwitchSite(SiteTarget.INSTAGRAM) },
                    modifier = Modifier.weight(1f),
                )
            }

            if (quickScripts.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    quickScripts.take(3).forEach { script ->
                        Surface(
                            color = ObsidianBg.copy(alpha = if (useLiquidGlass) 0.45f else 0.9f),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, ObsidianBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onRunScript(script) },
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.PlayArrow,
                                    contentDescription = null,
                                    tint = EmeraldPrimary,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = script.name,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = onOpenHome,
                    modifier = Modifier.testTag("bubble_home_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Home,
                        contentDescription = "Accueil",
                        tint = TextSecondary,
                        modifier = Modifier.size(20.dp),
                    )
                }
                IconButton(onClick = onOpenScripts) {
                    Icon(
                        imageVector = Icons.Filled.Code,
                        contentDescription = "Scripts",
                        tint = TextSecondary,
                        modifier = Modifier.size(20.dp),
                    )
                }
                IconButton(onClick = onOpenConsole) {
                    Icon(
                        imageVector = Icons.Filled.Terminal,
                        contentDescription = "Console",
                        tint = TextSecondary,
                        modifier = Modifier.size(20.dp),
                    )
                }
                IconButton(onClick = onHideBubble) {
                    Icon(
                        imageVector = Icons.Filled.VisibilityOff,
                        contentDescription = "Masquer la bulle",
                        tint = TextTertiary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun MiniMetric(
    label: String,
    value: String,
    color: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = ObsidianBg.copy(alpha = 0.45f),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
        modifier = modifier,
    ) {
        Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = TextTertiary,
                maxLines = 1,
            )
            Text(
                text = value,
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = color,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun QuickSitePill(
    label: String,
    accent: Color,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = if (selected) accent.copy(alpha = 0.25f) else ObsidianBg.copy(alpha = 0.45f),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, if (selected) accent else Color.White.copy(alpha = 0.14f)),
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (selected) TextPrimary else TextSecondary,
                maxLines = 1,
            )
        }
    }
}
