package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.EmeraldText
import com.example.ui.theme.InstagramMagenta
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.MidnightVelvet
import com.example.ui.theme.MotionCyan
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianSurfaceElevated
import com.example.ui.theme.PrSocialBlue
import com.example.ui.theme.RoyaleGold
import com.example.ui.theme.RoyaleGoldBright
import com.example.ui.theme.RoyaleGoldContainer
import com.example.ui.theme.SpaceGroteskFontFamily
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.highlight.HighlightStyle
import com.kyant.backdrop.shadow.Shadow
import kotlinx.coroutines.delay
import kotlin.math.cos
import kotlin.math.sin

private data class LuminousMote(
    val xFraction: Float,
    val yOffset: Float,
    val radiusDp: Float,
    val speedFactor: Float,
    val alpha: Float,
    val driftPhase: Float,
    val isEmerald: Boolean,
)

@Composable
fun PrSryAuroraBackdrop(
    animateMotion: Boolean,
    screenBackdrop: LayerBackdrop?,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .then(if (screenBackdrop != null) Modifier.layerBackdrop(screenBackdrop) else Modifier)
            .background(MidnightVelvet)
            .drawWithCache {
                val blueAura = Brush.radialGradient(
                    colors = listOf(PrSocialBlue.copy(alpha = 0.22f), Color.Transparent),
                    center = Offset(size.width * 0.14f, size.height * 0.14f),
                    radius = size.width * 0.78f,
                )
                val goldAura = Brush.radialGradient(
                    colors = listOf(RoyaleGold.copy(alpha = 0.18f), Color.Transparent),
                    center = Offset(size.width * 0.88f, size.height * 0.22f),
                    radius = size.width * 0.68f,
                )
                val emeraldAura = Brush.radialGradient(
                    colors = listOf(EmeraldPrimary.copy(alpha = 0.18f), Color.Transparent),
                    center = Offset(size.width * 0.50f, size.height * 0.86f),
                    radius = size.width * 0.74f,
                )
                val magentaAccent = Brush.radialGradient(
                    colors = listOf(InstagramMagenta.copy(alpha = 0.10f), Color.Transparent),
                    center = Offset(size.width * 0.18f, size.height * 0.64f),
                    radius = size.width * 0.55f,
                )
                onDrawBehind {
                    drawCircle(brush = blueAura)
                    drawCircle(brush = goldAura)
                    drawCircle(brush = emeraldAura)
                    drawCircle(brush = magentaAccent)
                }
            },
    ) {
        if (animateMotion) {
            KineticMoteField(modifier = Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun KineticMoteField(modifier: Modifier = Modifier) {
    var ready by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(220)
        ready = true
    }
    if (!ready) return

    val motes = remember {
        listOf(
            LuminousMote(0.10f, 0.18f, 1.8f, 0.85f, 0.48f, 0.4f, false),
            LuminousMote(0.24f, 0.62f, 2.2f, 1.05f, 0.40f, 1.5f, true),
            LuminousMote(0.38f, 0.34f, 1.6f, 0.72f, 0.42f, 2.6f, false),
            LuminousMote(0.55f, 0.78f, 2.4f, 0.90f, 0.46f, 0.9f, true),
            LuminousMote(0.71f, 0.24f, 1.9f, 1.12f, 0.38f, 3.4f, false),
            LuminousMote(0.84f, 0.56f, 2.1f, 0.80f, 0.44f, 2.1f, true),
            LuminousMote(0.92f, 0.88f, 1.5f, 0.98f, 0.36f, 4.2f, false),
            LuminousMote(0.46f, 0.92f, 2.0f, 0.76f, 0.40f, 5.1f, true),
        )
    }

    val infinite = rememberInfiniteTransition(label = "pr_sry_motes")
    val phase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 15000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "mote_phase",
    )

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas
        motes.forEach { mote ->
            // Gentle upward drift for luxury kinetic feel
            val yFrac = (1f - ((mote.yOffset + phase * mote.speedFactor) % 1f))
            val drift = sin((phase * 6.283f + mote.driftPhase).toDouble()).toFloat() * 12.dp.toPx()
            val x = (mote.xFraction * w + drift).coerceIn(0f, w)
            val y = yFrac * h
            val baseColor = if (mote.isEmerald) EmeraldPrimary else RoyaleGoldBright
            val r = mote.radiusDp.dp.toPx()
            drawCircle(
                color = baseColor.copy(alpha = mote.alpha * 0.26f),
                radius = r * 2.8f,
                center = Offset(x, y),
            )
            drawCircle(
                color = baseColor.copy(alpha = mote.alpha),
                radius = r,
                center = Offset(x, y),
            )
        }
    }
}

@Composable
fun PrSryMotionHeader(
    isRunnerRunning: Boolean,
    canUnlockBrowser: Boolean,
    isNormalMode: Boolean,
    screenBackdrop: Backdrop?,
    modifier: Modifier = Modifier,
) {
    val entrance = remember { Animatable(if (isNormalMode) 1f else 0f) }
    LaunchedEffect(isNormalMode) {
        if (isNormalMode) {
            entrance.snapTo(1f)
        } else {
            entrance.animateTo(1f, spring(dampingRatio = 0.74f, stiffness = 280f))
        }
    }

    val motionEnabled = !isNormalMode
    val infinite = if (motionEnabled) rememberInfiniteTransition(label = "pr_sry_header") else null

    val orbitDeg by (infinite?.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 7200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "crest_orbit",
    ) ?: remember { mutableStateOf(0f) })

    val shimmerShift by (infinite?.animateFloat(
        initialValue = -0.35f,
        targetValue = 1.35f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "wordmark_shimmer",
    ) ?: remember { mutableStateOf(0.5f) })

    val pulsePhase by (infinite?.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "beacon_pulse",
    ) ?: remember { mutableStateOf(0f) })

    Row(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                val p = entrance.value
                alpha = p.coerceIn(0f, 1f)
                translationY = (1f - p) * 14.dp.toPx()
            },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f),
        ) {
            // Kinetic Orbital Emblem "PR"
            Box(
                modifier = Modifier.size(46.dp),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val strokePx = 2.dp.toPx()
                    val inset = strokePx * 0.75f
                    val arcSize = Size(size.width - inset * 2f, size.height - inset * 2f)
                    val topLeft = Offset(inset, inset)

                    // Subtle dark backing ring
                    drawCircle(
                        color = ObsidianSurfaceElevated,
                        radius = size.minDimension * 0.45f,
                    )
                    drawCircle(
                        color = RoyaleGold.copy(alpha = 0.20f),
                        radius = size.minDimension * 0.48f,
                        style = Stroke(width = 1.dp.toPx()),
                    )

                    // Dual orbital kinetic arcs
                    rotate(degrees = orbitDeg) {
                        drawArc(
                            brush = Brush.sweepGradient(
                                listOf(RoyaleGoldBright, RoyaleGold, Color.Transparent),
                            ),
                            startAngle = -35f,
                            sweepAngle = 128f,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = strokePx, cap = StrokeCap.Round),
                        )
                        drawArc(
                            brush = Brush.sweepGradient(
                                listOf(EmeraldPrimary, MotionCyan, Color.Transparent),
                            ),
                            startAngle = 145f,
                            sweepAngle = 128f,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = strokePx, cap = StrokeCap.Round),
                        )
                    }
                }

                Text(
                    text = stringResource(R.string.gate_brand_pr),
                    style = TextStyle(
                        fontFamily = SpaceGroteskFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        letterSpacing = 0.6.sp,
                        color = TextPrimary,
                    ),
                )
            }

            Spacer(Modifier.width(12.dp))

            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.gate_brand_pr),
                        style = TextStyle(
                            fontFamily = SpaceGroteskFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 25.sp,
                            letterSpacing = (-0.4).sp,
                            color = TextPrimary,
                        ),
                    )
                    Spacer(Modifier.width(6.dp))
                    val sryBrush = if (motionEnabled) {
                        val offsetX = shimmerShift * 260f
                        Brush.linearGradient(
                            colors = listOf(
                                RoyaleGold,
                                RoyaleGoldBright,
                                EmeraldPrimary,
                                MotionCyan,
                                RoyaleGold,
                            ),
                            start = Offset(offsetX - 110f, 0f),
                            end = Offset(offsetX + 110f, 48f),
                        )
                    } else {
                        Brush.linearGradient(
                            colors = listOf(RoyaleGoldBright, EmeraldPrimary),
                        )
                    }
                    Text(
                        text = stringResource(R.string.gate_brand_sry),
                        style = TextStyle(
                            fontFamily = SpaceGroteskFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 25.sp,
                            letterSpacing = 0.8.sp,
                            brush = sryBrush,
                        ),
                    )
                }

                Spacer(Modifier.height(2.dp))

                Row(verticalAlignment = Alignment.CenterVertically) {
                    // Micro kinetic signal bars
                    SignalBarsMark(
                        animateMotion = motionEnabled,
                        phase = pulsePhase,
                        activeColor = if (canUnlockBrowser) EmeraldPrimary else RoyaleGold,
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.gate_brand_tagline),
                        style = TextStyle(
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Medium,
                            fontSize = 10.sp,
                            letterSpacing = 0.9.sp,
                            color = TextSecondary,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        Spacer(Modifier.width(8.dp))

        // Live Status Pill
        val statusColor = when {
            isRunnerRunning -> EmeraldPrimary
            canUnlockBrowser -> EmeraldText
            else -> RoyaleGold
        }
        val statusLabel = when {
            isRunnerRunning -> "ACTIF"
            canUnlockBrowser -> "PRÊT"
            else -> "2 SITES"
        }

        val pillModifier = if (screenBackdrop != null) {
            Modifier.drawBackdrop(
                backdrop = screenBackdrop,
                shape = { CircleShape },
                effects = {
                    vibrancy()
                    blur(14f.dp.toPx())
                    lens(
                        refractionHeight = 7f.dp.toPx(),
                        refractionAmount = 14f.dp.toPx(),
                        depthEffect = true,
                        chromaticAberration = true,
                    )
                },
                highlight = { Highlight(style = HighlightStyle.Default(angle = 45f, falloff = 2f)) },
                shadow = { Shadow.Default },
                onDrawSurface = {
                    drawRect(ObsidianSurface.copy(alpha = 0.66f))
                },
            )
        } else {
            Modifier
                .clip(CircleShape)
                .background(ObsidianSurfaceElevated)
                .border(1.dp, statusColor.copy(alpha = 0.55f), CircleShape)
        }

        Box(modifier = pillModifier.padding(horizontal = 11.dp, vertical = 7.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier.size(12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    if (motionEnabled) {
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .graphicsLayer {
                                    val s = 0.65f + pulsePhase * 0.85f
                                    scaleX = s
                                    scaleY = s
                                    alpha = (1f - pulsePhase) * 0.65f
                                }
                                .clip(CircleShape)
                                .background(statusColor),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(statusColor),
                    )
                }
                Spacer(Modifier.width(6.dp))
                Text(
                    text = statusLabel,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = statusColor,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun SignalBarsMark(
    animateMotion: Boolean,
    phase: Float,
    activeColor: Color,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.Bottom,
        modifier = Modifier.height(10.dp),
    ) {
        val barFractions = if (animateMotion) {
            listOf(
                0.45f + 0.55f * kotlin.math.abs(sin((phase * 6.283f).toDouble()).toFloat()),
                0.45f + 0.55f * kotlin.math.abs(sin((phase * 6.283f + 1.2f).toDouble()).toFloat()),
                0.45f + 0.55f * kotlin.math.abs(sin((phase * 6.283f + 2.4f).toDouble()).toFloat()),
            )
        } else {
            listOf(0.55f, 0.90f, 0.70f)
        }
        barFractions.forEach { frac ->
            Box(
                modifier = Modifier
                    .width(2.2.dp)
                    .height((10f * frac).dp)
                    .clip(CircleShape)
                    .background(activeColor),
            )
        }
    }
}

@Composable
fun PrSryHeroFrame(
    animateMotion: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(22.dp)
    val angleDeg by (if (animateMotion) {
        rememberInfiniteTransition(label = "hero_border").animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 8500, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "hero_sweep",
        )
    } else {
        remember { mutableStateOf(35f) }
    })

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(ObsidianSurface)
            .drawWithContent {
                drawContent()
                val strokeWidth = 1.5.dp.toPx()
                val radiusPx = 22.dp.toPx()
                val rad = Math.toRadians(angleDeg.toDouble())
                val cx = size.width * 0.5f
                val cy = size.height * 0.5f
                val span = size.maxDimension * 0.72f
                val dx = (cos(rad) * span).toFloat()
                val dy = (sin(rad) * span).toFloat()
                val borderBrush = Brush.linearGradient(
                    colors = listOf(
                        RoyaleGoldBright.copy(alpha = 0.85f),
                        EmeraldPrimary.copy(alpha = 0.78f),
                        MotionCyan.copy(alpha = 0.55f),
                        InstagramMagenta.copy(alpha = 0.45f),
                        RoyaleGold.copy(alpha = 0.30f),
                    ),
                    start = Offset(cx - dx, cy - dy),
                    end = Offset(cx + dx, cy + dy),
                )
                drawRoundRect(
                    brush = borderBrush,
                    topLeft = Offset(strokeWidth * 0.5f, strokeWidth * 0.5f),
                    size = Size(size.width - strokeWidth, size.height - strokeWidth),
                    cornerRadius = CornerRadius(radiusPx, radiusPx),
                    style = Stroke(width = strokeWidth),
                )
            },
        content = content,
    )
}

@Composable
fun PrSryCtaShimmerOverlay(
    enabled: Boolean,
    animateMotion: Boolean,
    modifier: Modifier = Modifier,
) {
    if (!enabled || !animateMotion) return
    val infinite = rememberInfiniteTransition(label = "cta_shimmer")
    val sweep by infinite.animateFloat(
        initialValue = -0.45f,
        targetValue = 1.45f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "cta_beam",
    )

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas
        val center = sweep * w
        val bandHalf = w * 0.22f
        val beamBrush = Brush.linearGradient(
            colors = listOf(
                Color.Transparent,
                Color.White.copy(alpha = 0.24f),
                RoyaleGoldBright.copy(alpha = 0.20f),
                Color.Transparent,
            ),
            start = Offset(center - bandHalf, 0f),
            end = Offset(center + bandHalf, h),
        )
        drawRect(brush = beamBrush)
    }
}

@Composable
fun PrSryMiniBadge(modifier: Modifier = Modifier) {
    Surface(
        color = RoyaleGoldContainer.copy(alpha = 0.90f),
        shape = CircleShape,
        border = BorderStroke(1.dp, RoyaleGold.copy(alpha = 0.48f)),
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(EmeraldPrimary),
            )
            Spacer(Modifier.width(5.dp))
            Text(
                text = "PR SRY",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = RoyaleGoldBright,
                letterSpacing = 0.8.sp,
            )
        }
    }
}

@Composable
fun Modifier.staggeredEntrance(
    index: Int,
    animateMotion: Boolean,
): Modifier {
    if (!animateMotion) return this
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay((index * 45L).coerceAtMost(240L))
        progress.animateTo(
            targetValue = 1f,
            animationSpec = spring(dampingRatio = 0.78f, stiffness = 310f),
        )
    }
    return this.graphicsLayer {
        val p = progress.value
        alpha = p.coerceIn(0f, 1f)
        translationY = (1f - p) * 16.dp.toPx()
    }
}
