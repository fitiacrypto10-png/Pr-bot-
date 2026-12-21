package com.example.ui.components

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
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
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.browser.AutoRunnerState
import com.example.browser.AutoTaskEngine
import com.example.browser.RunnerPhase
import com.example.data.ScriptEntity
import com.example.domain.SiteTarget
import com.example.ui.theme.BlockedRose
import com.example.ui.theme.BlockedRoseContainer
import com.example.ui.theme.EmeraldContainer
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
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Capability helper matching the user's Android 10 (API 29) threshold:
 * - API 33+ (Android 13+): Full AGSL RuntimeShader Liquid Glass (refraction, dispersion, Fresnel)
 * - API 29..32 (Android 10-12): Multi-layer optical Canvas Liquid Glass (Fresnel, caustics, specular)
 * - API < 29 (Below Android 10): Classic normal opaque circular bubble
 */
object BubbleCapabilities {
    val isAndroid10OrAbove: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q

    val isAgslSupported: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    fun effectiveLiquidGlass(forceClassic: Boolean): Boolean =
        isAndroid10OrAbove && !forceClassic

    fun rendererBadgeLabel(forceClassic: Boolean): String = when {
        !isAndroid10OrAbove -> "Classique (Android < 10)"
        forceClassic -> "Classique (choix manuel)"
        isAgslSupported -> "Liquid Glass · AGSL"
        else -> "Liquid Glass · Shader GLSL"
    }
}

/**
 * AGSL fragment shader inspired by LiquidGlassKit optical physics:
 * - Convex SDF sphere/droplet normal field
 * - Snell-inspired bevel refraction band
 * - Chromatic RGB dispersion fringe along curved glass edges
 * - Fresnel edge reflection + directional specular glare streak + caustic inner bounce
 */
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

        // Soft ambient drop shadow below droplet
        float shadowDist = length(p - float2(0.0, radius * 0.14));
        float shadowMask = smoothstep(radius * 1.18, radius * 0.65, shadowDist);
        float shadowAlpha = shadowMask * (0.28 + 0.08 * uPulse);

        if (dist > radius) {
            // Subtle outer caustic glow around the glass rim
            float glowBand = exp(-max(dist - radius, 0.0) / (radius * 0.14));
            float glowAlpha = glowBand * (0.18 + 0.22 * uActive + 0.10 * uPulse);
            float3 glowCol = mix(uAccentColor.rgb, float3(0.45, 0.85, 1.0), 0.25) * glowAlpha;
            return half4(glowCol, clamp(shadowAlpha + glowAlpha, 0.0, 0.65));
        }

        // Normalized radial coordinate & convex droplet surface normal
        float2 np = p / radius;
        float r2 = dot(np, np);
        float nz = sqrt(max(1.0 - r2, 0.0));
        float3 normal = normalize(float3(np.x, np.y, nz));
        float3 viewDir = float3(0.0, 0.0, 1.0);

        // Fresnel grazing-angle reflection term
        float ndotv = clamp(dot(normal, viewDir), 0.0, 1.0);
        float fresnel = pow(1.0 - ndotv, 2.75);

        // Curved glass bevel refraction band near rim
        float rimBand = smoothstep(0.50, 0.99, length(np));
        float angle = atan(np.y, np.x) + uTime * 0.35;

        // Chromatic dispersion (prismatic RGB wavelength shift along curved rim)
        float dispR = smoothstep(0.68, 0.985, length(np + normal.xy * 0.055));
        float dispG = smoothstep(0.70, 0.985, length(np));
        float dispB = smoothstep(0.68, 0.985, length(np - normal.xy * 0.055));

        float3 prism = float3(
            0.55 + 0.45 * cos(angle + 0.0),
            0.60 + 0.40 * cos(angle + 2.09),
            0.70 + 0.30 * cos(angle + 4.19)
        );
        float3 chromaticRim = float3(dispR, dispG, dispB) * prism * (0.48 + 0.22 * fresnel);

        // Primary directional specular glare (top-left tilted by drag light vector)
        float3 lightDir1 = normalize(float3(uLightDir.x, uLightDir.y, 0.78));
        float3 halfVec1 = normalize(lightDir1 + viewDir);
        float specSharp = pow(max(dot(normal, halfVec1), 0.0), 46.0);
        float specSoft = pow(max(dot(normal, halfVec1), 0.0), 9.0) * 0.42;

        // Secondary opposite caustic bounce highlight (light exiting bottom-right of droplet)
        float3 lightDir2 = normalize(float3(-uLightDir.x * 0.9, -uLightDir.y * 0.85, 0.48));
        float caustic = pow(max(dot(normal, normalize(lightDir2 + viewDir)), 0.0), 6.0);

        // Translucent frosted obsidian glass body with internal refraction depth
        float3 baseDark = float3(0.055, 0.078, 0.125);
        float3 bodyGrad = mix(baseDark, uAccentColor.rgb * 0.45, 0.24 + 0.26 * rimBand + 0.18 * uActive);
        float internalDepth = smoothstep(0.95, 0.05, length(np));
        float3 glassCol = mix(bodyGrad, baseDark * 0.85, internalDepth * 0.42);

        // Compose final optical glass color
        glassCol += chromaticRim * 0.58;
        glassCol += uAccentColor.rgb * caustic * (0.40 + 0.25 * uPulse);
        glassCol += float3(1.0, 1.0, 1.0) * (specSharp * 0.96 + specSoft);
        glassCol += float3(0.90, 0.96, 1.0) * fresnel * 0.62;

        // Crisp specular hairline edge right inside boundary
        float edgeHairline = smoothstep(0.915, 0.975, length(np)) * (1.0 - smoothstep(0.975, 1.0, length(np)));
        glassCol += float3(1.0, 1.0, 1.0) * edgeHairline * 0.55;

        // Anti-aliased outer glass edge
        float edgeAA = smoothstep(1.0, 0.965, length(np));
        float alpha = (0.72 + 0.22 * fresnel + 0.20 * specSharp) * edgeAA;

        return half4(clamp(glassCol, 0.0, 1.0) * alpha, clamp(alpha, 0.0, 0.97));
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

        // Normalized vertical gradient for glass body sheen
        float ny = fragCoord.y / max(uResolution.y, 1.0);
        float nx = fragCoord.x / max(uResolution.x, 1.0);

        float3 baseGlass = float3(0.055, 0.075, 0.115);
        float sheen = exp(-pow((nx * 0.7 + ny * 0.5 - 0.18) * 3.0, 2.0)) * 0.16;
        float shimmer = exp(-pow((nx - (0.5 + 0.45 * sin(uTime * 0.4))) * 4.0, 2.0)) * (1.0 - ny) * 0.06;

        // Rim distance inside panel border
        float rimMask = smoothstep(-10.0, -0.5, d);
        float outerStroke = smoothstep(-2.4, -0.3, d);

        float3 prism = mix(float3(0.28, 0.62, 1.0), uAccentColor.rgb, clamp(nx, 0.0, 1.0));
        float3 col = baseGlass + float3(sheen + shimmer);
        col += prism * rimMask * 0.22;
        col += float3(0.95, 0.98, 1.0) * outerStroke * (0.28 + 0.30 * (1.0 - ny));

        float alpha = (0.86 + 0.08 * outerStroke) * smoothstep(1.0, -0.5, d);
        return half4(clamp(col, 0.0, 1.0) * alpha, clamp(alpha, 0.0, 0.96));
    }
"""

@Composable
fun FloatingAssistantBubbleOverlay(
    runner: AutoRunnerState,
    activeSite: SiteTarget,
    quickScripts: List<ScriptEntity>,
    forceClassic: Boolean,
    hasBlockedAlert: Boolean,
    onStartRunner: () -> Unit,
    onStopRunner: () -> Unit,
    onSwitchSite: (SiteTarget) -> Unit,
    onRunScript: (ScriptEntity) -> Unit,
    onOpenScripts: () -> Unit,
    onOpenConsole: () -> Unit,
    onHideBubble: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val useLiquidGlass = BubbleCapabilities.effectiveLiquidGlass(forceClassic)
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    val bubbleSizeDp = 64.dp
    val edgeMarginDp = 12.dp
    val bubbleSizePx = with(density) { bubbleSizeDp.toPx() }
    val edgeMarginPx = with(density) { edgeMarginDp.toPx() }

    val offsetX = remember { Animatable(-1f) }
    val offsetY = remember { Animatable(-1f) }
    var isDragging by remember { mutableStateOf(false) }
    var dragVelX by remember { mutableStateOf(0f) }
    var dragVelY by remember { mutableStateOf(0f) }
    var isExpanded by remember { mutableStateOf(false) }

    val isAlert = hasBlockedAlert ||
        runner.phase == RunnerPhase.RATE_LIMITED ||
        runner.phase == RunnerPhase.NEEDS_LOGIN

    val isBatchRest = runner.phase == RunnerPhase.BATCH_COOLDOWN
    val accentColor = when {
        isAlert -> BlockedRose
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

        // First-frame resting position: lower-right edge above bottom toolbar
        LaunchedEffect(safeMaxX, safeMaxY) {
            if (offsetX.value < 0f && maxWidthPx > 0f) {
                offsetX.snapTo(safeMaxX)
                offsetY.snapTo((safeMaxY * 0.72f).coerceIn(edgeMarginPx, safeMaxY))
            } else {
                offsetX.snapTo(offsetX.value.coerceIn(edgeMarginPx, safeMaxX))
                offsetY.snapTo(offsetY.value.coerceIn(edgeMarginPx, safeMaxY))
            }
        }

        val currentX = offsetX.value.coerceIn(edgeMarginPx, safeMaxX)
        val currentY = offsetY.value.coerceIn(edgeMarginPx, safeMaxY)
        val bubbleCenterX = currentX + bubbleSizePx / 2f
        val isOnRightHalf = bubbleCenterX >= maxWidthPx / 2f
        val isOnBottomHalf = (currentY + bubbleSizePx / 2f) >= maxHeightPx * 0.45f

        // Tap-outside scrim when expanded
        AnimatedVisibility(
            visible = isExpanded,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(140)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = if (useLiquidGlass) 0.22f else 0.35f))
                    .pointerInput(Unit) {
                        detectTapGestures { isExpanded = false }
                    },
            )
        }

        // Expanded Quick-Control Panel anchored near the bubble
        AnimatedVisibility(
            visible = isExpanded,
            enter = fadeIn(tween(180)) + scaleIn(
                initialScale = 0.86f,
                transformOrigin = TransformOrigin(
                    pivotFractionX = if (isOnRightHalf) 1f else 0f,
                    pivotFractionY = if (isOnBottomHalf) 1f else 0f,
                ),
                animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMedium),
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
                .padding(horizontal = 14.dp, vertical = 78.dp),
        ) {
            BubbleQuickControlPanel(
                runner = runner,
                activeSite = activeSite,
                quickScripts = quickScripts,
                accentColor = accentColor,
                useLiquidGlass = useLiquidGlass,
                modeBadge = BubbleCapabilities.rendererBadgeLabel(forceClassic),
                onStartRunner = {
                    onStartRunner()
                    isExpanded = false
                },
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

        // Dynamic Liquid Glass stretch/squash physics during drag (only in Liquid Glass mode!)
        val dragSpeed = hypot(dragVelX, dragVelY).coerceAtMost(45f)
        val stretchX = if (useLiquidGlass && isDragging) {
            1f + (abs(dragVelX) / 260f).coerceAtMost(0.14f) - (abs(dragVelY) / 420f).coerceAtMost(0.08f)
        } else 1f
        val stretchY = if (useLiquidGlass && isDragging) {
            1f + (abs(dragVelY) / 260f).coerceAtMost(0.14f) - (abs(dragVelX) / 420f).coerceAtMost(0.08f)
        } else 1f

        val labelText = when {
            isAlert -> "!"
            runner.isRunning -> "${runner.completedInSession}"
            else -> ""
        }

        // Draggable Floating Bubble
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .offset { IntOffset(currentX.roundToInt(), currentY.roundToInt()) }
                .size(bubbleSizeDp)
                .graphicsLayer {
                    scaleX = if (isExpanded) 0.92f else stretchX
                    scaleY = if (isExpanded) 0.92f else stretchY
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
                            scope.launch {
                                offsetX.animateTo(
                                    targetValue = snapTargetX,
                                    animationSpec = if (useLiquidGlass) {
                                        spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMediumLow)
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
                            scope.launch {
                                offsetX.snapTo((offsetX.value + dragAmount.x).coerceIn(edgeMarginPx, safeMaxX))
                                offsetY.snapTo((offsetY.value + dragAmount.y).coerceIn(edgeMarginPx, safeMaxY))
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
                .testTag("floating_assistant_bubble"),
        ) {
            if (useLiquidGlass) {
                LiquidGlassBubbleVisual(
                    accentColor = accentColor,
                    isActive = runner.isRunning || isAlert,
                    lightOffsetX = (-0.52f + (dragVelX / 120f).coerceIn(-0.35f, 0.35f)),
                    lightOffsetY = (-0.64f + (dragVelY / 120f).coerceIn(-0.25f, 0.35f)),
                    isDragging = isDragging || dragSpeed > 2f,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                ClassicBubbleVisual(
                    accentColor = accentColor,
                    isActive = runner.isRunning || isAlert,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            // Crisp Foreground Icon / Live Task Counter
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (isExpanded) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Fermer le menu",
                        tint = TextPrimary,
                        modifier = Modifier.size(22.dp),
                    )
                } else if (isAlert) {
                    Icon(
                        imageVector = Icons.Filled.Warning,
                        contentDescription = "Alerte active",
                        tint = BlockedRose,
                        modifier = Modifier.size(22.dp),
                    )
                } else if (isBatchRest) {
                    Text(
                        text = AutoTaskEngine.formatCountdownMmSs(runner.batchRestRemainingSeconds),
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = WarnAmber,
                    )
                    Text(
                        text = "pause",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 8.sp,
                        color = TextPrimary.copy(alpha = 0.8f),
                    )
                } else if (runner.isRunning) {
                    Text(
                        text = labelText,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = EmeraldText,
                    )
                    Text(
                        text = "/${runner.maxTasksPerSession}",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 9.sp,
                        color = TextPrimary.copy(alpha = 0.8f),
                    )
                } else {
                    Icon(
                        imageVector = Icons.Filled.Bolt,
                        contentDescription = "Contrôles rapides",
                        tint = TextPrimary,
                        modifier = Modifier.size(23.dp),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Box(
                            modifier = Modifier
                                .size(5.dp)
                                .clip(CircleShape)
                                .background(
                                    if (activeSite == SiteTarget.PR_SOCIAL) PrSocialBlue
                                    else PrSocialBlue.copy(alpha = 0.45f)
                                ),
                        )
                        Box(
                            modifier = Modifier
                                .size(5.dp)
                                .clip(CircleShape)
                                .background(
                                    if (activeSite == SiteTarget.INSTAGRAM) InstagramMagenta
                                    else InstagramMagenta.copy(alpha = 0.45f)
                                ),
                        )
                    }
                }
            }
        }
    }
}

/**
 * High-realism Liquid Glass bubble surface:
 * - Android 13+ (API 33+): Real AGSL RuntimeShader (SDF normals, refraction, chromatic dispersion, Fresnel)
 * - Android 10-12 (API 29-32): Multi-layer optical Canvas simulation with Fresnel, prism rim & specular glare
 */
@Composable
private fun LiquidGlassBubbleVisual(
    accentColor: Color,
    isActive: Boolean,
    lightOffsetX: Float,
    lightOffsetY: Float,
    isDragging: Boolean,
    modifier: Modifier = Modifier,
) {
    val infiniteTransition = rememberInfiniteTransition(label = "liquid_glass_anim")
    val time by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 18f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 12000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "glass_time",
    )
    val pulse by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (isActive) 1300 else 2800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "glass_pulse",
    )

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        AgslLiquidGlassSphere(
            accentColor = accentColor,
            isActive = isActive || isDragging,
            lightOffsetX = lightOffsetX,
            lightOffsetY = lightOffsetY,
            time = time,
            pulse = pulse,
            modifier = modifier,
        )
    } else {
        OpenGlLiquidGlassSphere(
            accentColor = accentColor,
            isActive = isActive || isDragging,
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

/**
 * Classic normal opaque circular bubble strictly used when Android < 10 (API < 29)
 * or when the user chooses classic mode manually.
 */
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
    modeBadge: String,
    onStartRunner: () -> Unit,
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

    Box(
        modifier = Modifier
            .widthIn(min = 264.dp, max = 304.dp)
            .clip(RoundedCornerShape(cornerRadius))
            .shadow(elevation = if (useLiquidGlass) 16.dp else 8.dp, shape = RoundedCornerShape(cornerRadius))
            .testTag("bubble_quick_panel"),
    ) {
        // Glass or Classic Background Layer
        if (useLiquidGlass && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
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
        } else if (useLiquidGlass) {
            // Matching optical glass sheen + animated shimmer + prismatic rim for Android 10–12
            val cornerPx = with(density) { cornerRadius.toPx() }
            val inf = rememberInfiniteTransition(label = "panel_gl_shimmer")
            val shimmerPos by inf.animateFloat(
                initialValue = 0.05f,
                targetValue = 0.95f,
                animationSpec = infiniteRepeatable(tween(9000), RepeatMode.Reverse),
                label = "panel_gl_pos",
            )
            Canvas(modifier = Modifier.matchParentSize()) {
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color(0xE8162033),
                            Color(0xDC0E1420),
                            Color(0xEA0B1019),
                        )
                    ),
                    cornerRadius = CornerRadius(cornerPx, cornerPx),
                )
                drawRoundRect(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.14f),
                            accentColor.copy(alpha = 0.12f),
                            Color.Transparent,
                        ),
                        start = Offset(size.width * (shimmerPos - 0.35f), 0f),
                        end = Offset(size.width * (shimmerPos + 0.35f), size.height * 0.65f),
                    ),
                    cornerRadius = CornerRadius(cornerPx, cornerPx),
                )
                drawRoundRect(
                    brush = Brush.sweepGradient(
                        colors = listOf(
                            Color(0x9968D5FF),
                            Color.White.copy(alpha = 0.65f),
                            accentColor.copy(alpha = 0.72f),
                            Color(0x88FF6BB5),
                            Color.White.copy(alpha = 0.45f),
                            Color(0x9968D5FF),
                        ),
                        center = Offset(size.width * 0.5f, size.height * 0.5f),
                    ),
                    cornerRadius = CornerRadius(cornerPx, cornerPx),
                    style = Stroke(width = 1.6.dp.toPx()),
                )
            }
        } else {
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
            // Header row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = runner.phase.label,
                        style = MaterialTheme.typography.titleSmall,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = modeBadge,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 10.sp,
                        color = if (useLiquidGlass) EmeraldText else TextTertiary,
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

            // Compact live metrics
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                MiniMetric(
                    label = "Gain",
                    value = runner.stats.todayGain?.let { String.format(Locale.US, "$%.2f", it) } ?: "—",
                    color = EmeraldText,
                    modifier = Modifier.weight(1f),
                )
                MiniMetric(
                    label = "Session",
                    value = "${runner.completedInSession}/${runner.maxTasksPerSession}",
                    color = TextPrimary,
                    modifier = Modifier.weight(1f),
                )
                MiniMetric(
                    label = "IG",
                    value = runner.igUsername?.let { "@${it.take(8)}" } ?: "—",
                    color = InstagramMagenta,
                    modifier = Modifier.weight(1.2f),
                )
            }

            // Start / Stop Automate CTA
            Button(
                onClick = if (runner.isRunning) onStopRunner else onStartRunner,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (runner.isRunning) BlockedRose else EmeraldPrimary,
                    contentColor = if (runner.isRunning) TextPrimary else EmeraldOnPrimary,
                ),
                contentPadding = PaddingValues(vertical = 10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("bubble_toggle_runner"),
            ) {
                Icon(
                    imageVector = if (runner.isRunning) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = if (runner.isRunning) "Arrêter PR SRY" else "Lancer PR SRY",
                    style = MaterialTheme.typography.labelLarge,
                )
            }

            // Site Switcher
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

            // Up to 3 Quick Script Buttons
            if (quickScripts.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    quickScripts.take(3).forEach { script ->
                        Surface(
                            color = ObsidianBg.copy(alpha = if (useLiquidGlass) 0.52f else 0.9f),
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

            // Utility Footer
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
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
        color = ObsidianBg.copy(alpha = 0.55f),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, ObsidianBorder),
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
        color = if (selected) accent.copy(alpha = 0.22f) else ObsidianBg.copy(alpha = 0.55f),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, if (selected) accent else ObsidianBorder),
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
