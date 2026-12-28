package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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
    isTiktokConnected: Boolean = false,
    onConnectClick: (SiteTarget) -> Unit,
    modifier: Modifier = Modifier,
) {
    val activeCount = (if (isInstagramConnected) 1 else 0) + (if (isTiktokConnected) 1 else 0)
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

        // Active selectable network card (Instagram)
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
            modifier = Modifier.fillMaxWidth(),
        )

        // Selectable TikTok failover network card
        NetworkSelectableCard(
            title = stringResource(R.string.gate_tt_name),
            domain = stringResource(R.string.gate_tt_domain),
            subtitle = stringResource(R.string.gate_tt_desc),
            accentColor = TikTokCyan,
            accentSecondary = TikTokRose,
            containerColor = TikTokContainer,
            isConnected = isTiktokConnected,
            testTag = "connect_tiktok_button",
            icon = {
                Icon(
                    imageVector = Icons.Outlined.PlayArrow,
                    contentDescription = null,
                    tint = TikTokCyan,
                    modifier = Modifier.size(22.dp),
                )
            },
            onClick = { onConnectClick(SiteTarget.TIKTOK) },
            modifier = Modifier.fillMaxWidth(),
        )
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


