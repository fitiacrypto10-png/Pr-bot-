package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Tag
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.domain.SiteTarget
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.EmeraldText
import com.example.ui.theme.InstagramContainer
import com.example.ui.theme.InstagramMagenta
import com.example.ui.theme.InstagramSunset
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianSurfaceElevated
import com.example.ui.theme.RoyaleGold
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.ui.theme.TikTokContainer
import com.example.ui.theme.TikTokCyan
import com.example.ui.theme.TikTokRose
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.highlight.HighlightStyle

@Composable
fun SocialNetworksSection(
    backdrop: Backdrop?,
    isInstagramConnected: Boolean,
    isTikTokConnected: Boolean,
    onConnectClick: (SiteTarget) -> Unit,
    modifier: Modifier = Modifier,
) {
    val activeCount = (if (isInstagramConnected) 1 else 0) + (if (isTikTokConnected) 1 else 0)
    val outerShape = RoundedCornerShape(20.dp)
    val borderColor = if (activeCount > 0) {
        EmeraldPrimary.copy(alpha = 0.48f)
    } else {
        ObsidianBorder
    }

    val containerModifier = if (backdrop != null) {
        modifier
            .fillMaxWidth()
            .drawBackdrop(
                backdrop = backdrop,
                shape = { outerShape },
                effects = {
                    vibrancy()
                    blur(18f.dp.toPx())
                    lens(
                        refractionHeight = 10f.dp.toPx(),
                        refractionAmount = 18f.dp.toPx(),
                        depthEffect = true,
                        chromaticAberration = false,
                    )
                },
                highlight = { Highlight(style = HighlightStyle.Default(angle = 45f, falloff = 2f)) },
                onDrawSurface = {
                    drawRect(ObsidianSurface.copy(alpha = 0.72f))
                },
            )
            .border(1.dp, borderColor, outerShape)
    } else {
        modifier
            .fillMaxWidth()
            .clip(outerShape)
            .background(ObsidianSurface)
            .border(1.dp, borderColor, outerShape)
    }

    Column(
        modifier = containerModifier.padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Section Header: 02 · Choisir les réseaux sociaux à connecter
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                color = if (activeCount > 0) EmeraldContainer else ObsidianSurfaceElevated,
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(
                    1.dp,
                    if (activeCount > 0) EmeraldPrimary.copy(alpha = 0.55f) else RoyaleGold.copy(alpha = 0.35f),
                ),
            ) {
                Text(
                    text = stringResource(R.string.gate_step_ig),
                    fontFamily = JetBrainsMonoFontFamily,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (activeCount > 0) EmeraldText else RoyaleGold,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.gate_networks_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(R.string.gate_networks_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            Surface(
                color = if (activeCount > 0) EmeraldContainer else ObsidianSurfaceElevated,
                shape = CircleShape,
                border = BorderStroke(
                    1.dp,
                    if (activeCount > 0) EmeraldPrimary.copy(alpha = 0.5f) else ObsidianBorder,
                ),
            ) {
                Text(
                    text = stringResource(R.string.gate_networks_active_badge, activeCount),
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (activeCount > 0) EmeraldText else TextSecondary,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }

        // Active selectable network cards (Instagram + TikTok)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            NetworkSelectableCard(
                title = stringResource(R.string.gate_ig_name),
                domain = stringResource(R.string.gate_ig_domain),
                subtitle = stringResource(R.string.gate_ig_desc),
                accentColor = InstagramMagenta,
                accentSecondary = InstagramSunset,
                containerColor = InstagramContainer,
                isConnected = isInstagramConnected,
                testTag = "connect_instagram_button",
                icon = {
                    Icon(
                        imageVector = Icons.Outlined.PhotoCamera,
                        contentDescription = null,
                        tint = InstagramMagenta,
                        modifier = Modifier.size(22.dp),
                    )
                },
                onClick = { onConnectClick(SiteTarget.INSTAGRAM) },
                modifier = Modifier.weight(1f),
            )

            NetworkSelectableCard(
                title = stringResource(R.string.gate_tt_name),
                domain = stringResource(R.string.gate_tt_domain),
                subtitle = stringResource(R.string.gate_tt_desc),
                accentColor = TikTokCyan,
                accentSecondary = TikTokRose,
                containerColor = TikTokContainer,
                isConnected = isTikTokConnected,
                testTag = "connect_tiktok_button",
                icon = {
                    TikTokNoteIcon(size = 22.dp)
                },
                onClick = { onConnectClick(SiteTarget.TIKTOK) },
                modifier = Modifier.weight(1f),
            )
        }

        // Subtle roadmap strip: Coming Soon locked platforms (non-clickable, no dead-end taps)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.Lock,
                    contentDescription = null,
                    tint = TextTertiary,
                    modifier = Modifier.size(12.dp),
                )
                Text(
                    text = stringResource(R.string.gate_networks_coming_soon_label),
                    style = MaterialTheme.typography.labelSmall,
                    color = TextTertiary,
                    fontWeight = FontWeight.Medium,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ComingSoonNetworkTile(
                    label = "X",
                    icon = Icons.Outlined.Tag,
                    modifier = Modifier.weight(1f),
                )
                ComingSoonNetworkTile(
                    label = "YouTube",
                    icon = Icons.Outlined.PlayArrow,
                    modifier = Modifier.weight(1f),
                )
                ComingSoonNetworkTile(
                    label = "Facebook",
                    monogram = "f",
                    modifier = Modifier.weight(1f),
                )
                ComingSoonNetworkTile(
                    label = "Telegram",
                    icon = Icons.AutoMirrored.Outlined.Send,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        // Concise readiness note for TikTok
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(TikTokContainer.copy(alpha = 0.65f))
                .border(1.dp, TikTokCyan.copy(alpha = 0.22f), RoundedCornerShape(12.dp))
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TikTokNoteIcon(size = 15.dp)
            Spacer(Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.gate_networks_tiktok_note),
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
                lineHeight = 16.sp,
            )
        }
    }
}

@Composable
private fun NetworkSelectableCard(
    title: String,
    domain: String,
    subtitle: String,
    accentColor: Color,
    accentSecondary: Color,
    containerColor: Color,
    isConnected: Boolean,
    testTag: String,
    icon: @Composable () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(16.dp)
    val borderColor = if (isConnected) {
        EmeraldPrimary.copy(alpha = 0.72f)
    } else {
        accentColor.copy(alpha = 0.34f)
    }

    Surface(
        color = ObsidianBg.copy(alpha = 0.88f),
        shape = shape,
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier
            .clip(shape)
            .clickable(onClick = onClick)
            .testTag(testTag),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    containerColor,
                                    accentSecondary.copy(alpha = 0.16f),
                                ),
                            ),
                        )
                        .border(1.dp, accentColor.copy(alpha = 0.35f), RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    icon()
                }

                AnimatedVisibility(
                    visible = isConnected,
                    enter = fadeIn() + scaleIn(initialScale = 0.7f),
                ) {
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(EmeraldContainer)
                            .border(1.dp, EmeraldPrimary.copy(alpha = 0.7f), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CheckCircle,
                            contentDescription = stringResource(R.string.status_connected),
                            tint = EmeraldPrimary,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = domain,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 10.sp,
                    color = if (isConnected) EmeraldText else accentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    fontSize = 11.sp,
                    color = TextTertiary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 14.sp,
                )
            }

            Spacer(Modifier.height(2.dp))

            // Full-width tactile pill inside card (card itself exceeds 48.dp height easily)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(
                        if (isConnected) EmeraldContainer
                        else accentColor.copy(alpha = 0.14f),
                    )
                    .border(
                        1.dp,
                        if (isConnected) EmeraldPrimary.copy(alpha = 0.55f)
                        else accentColor.copy(alpha = 0.45f),
                        RoundedCornerShape(10.dp),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (isConnected) {
                        stringResource(R.string.status_connected)
                    } else {
                        stringResource(R.string.action_connect)
                    },
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isConnected) EmeraldText else TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun ComingSoonNetworkTile(
    label: String,
    icon: ImageVector? = null,
    monogram: String? = null,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = ObsidianBg.copy(alpha = 0.55f),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, ObsidianBorder.copy(alpha = 0.7f)),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(ObsidianSurfaceElevated.copy(alpha = 0.7f)),
                contentAlignment = Alignment.Center,
            ) {
                if (icon != null) {
                    Icon(
                        imageVector = icon,
                        contentDescription = label,
                        tint = TextTertiary.copy(alpha = 0.65f),
                        modifier = Modifier.size(14.dp),
                    )
                } else if (monogram != null) {
                    Text(
                        text = monogram,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = TextTertiary.copy(alpha = 0.7f),
                    )
                }
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontSize = 10.sp,
                color = TextTertiary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stringResource(R.string.gate_networks_soon_chip),
                fontSize = 9.sp,
                color = TextTertiary.copy(alpha = 0.72f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Crisp duotone TikTok musical-note icon drawn via Canvas with chromatic cyan/rose split.
 */
@Composable
fun TikTokNoteIcon(
    size: Dp = 22.dp,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.size(size)) {
        val offset = this.size.minDimension * 0.055f
        drawNoteGlyph(color = TikTokCyan, shift = Offset(-offset, -offset * 0.6f))
        drawNoteGlyph(color = TikTokRose, shift = Offset(offset, offset * 0.6f))
        drawNoteGlyph(color = Color.White, shift = Offset.Zero)
    }
}

private fun DrawScope.drawNoteGlyph(color: Color, shift: Offset) {
    val w = size.width
    val h = size.height
    val strokeW = w * 0.145f

    // Vertical stem + top flag curve
    val path = Path().apply {
        moveTo(w * 0.56f + shift.x, h * 0.16f + shift.y)
        lineTo(w * 0.56f + shift.x, h * 0.69f + shift.y)
        cubicTo(
            w * 0.56f + shift.x, h * 0.84f + shift.y,
            w * 0.41f + shift.x, h * 0.88f + shift.y,
            w * 0.30f + shift.x, h * 0.82f + shift.y,
        )
        cubicTo(
            w * 0.20f + shift.x, h * 0.76f + shift.y,
            w * 0.20f + shift.x, h * 0.59f + shift.y,
            w * 0.33f + shift.x, h * 0.55f + shift.y,
        )
        cubicTo(
            w * 0.40f + shift.x, h * 0.53f + shift.y,
            w * 0.46f + shift.x, h * 0.55f + shift.y,
            w * 0.48f + shift.x, h * 0.57f + shift.y,
        )
    }
    drawPath(
        path = path,
        color = color,
        style = Stroke(width = strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round),
    )

    // Upper wave flag
    val flag = Path().apply {
        moveTo(w * 0.56f + shift.x, h * 0.18f + shift.y)
        cubicTo(
            w * 0.58f + shift.x, h * 0.30f + shift.y,
            w * 0.67f + shift.x, h * 0.37f + shift.y,
            w * 0.79f + shift.x, h * 0.37f + shift.y,
        )
    }
    drawPath(
        path = flag,
        color = color,
        style = Stroke(width = strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round),
    )
}
