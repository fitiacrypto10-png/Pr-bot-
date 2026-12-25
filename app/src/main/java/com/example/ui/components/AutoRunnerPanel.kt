package com.example.ui.components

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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.browser.AutoRunnerState
import com.example.browser.AutoTaskEngine
import com.example.browser.RunnerPhase
import com.example.browser.TaskMode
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
import com.example.ui.theme.TikTokCyan
import com.example.ui.theme.WarnAmber
import com.example.ui.theme.WarnAmberContainer
import java.util.Locale

@Composable
fun AutoRunnerBar(
    runner: AutoRunnerState,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onModeChange: (TaskMode) -> Unit,
    onCooldownChange: (Int) -> Unit,
    onRefreshStats: () -> Unit,
) {
    val isAlertPhase = runner.phase == RunnerPhase.RATE_LIMITED || runner.phase == RunnerPhase.NEEDS_LOGIN
    val isBatchRest = runner.phase == RunnerPhase.BATCH_COOLDOWN
    val badgeBg = when {
        isAlertPhase -> BlockedRoseContainer
        isBatchRest -> WarnAmberContainer
        runner.isRunning -> EmeraldContainer
        runner.phase == RunnerPhase.NO_TASKS || runner.phase == RunnerPhase.COMPLETED -> WarnAmberContainer
        else -> ObsidianSurfaceElevated
    }
    val badgeFg = when {
        isAlertPhase -> BlockedRose
        isBatchRest -> WarnAmber
        runner.isRunning -> EmeraldText
        runner.phase == RunnerPhase.NO_TASKS || runner.phase == RunnerPhase.COMPLETED -> WarnAmber
        else -> TextSecondary
    }

    Surface(
        color = ObsidianSurface,
        border = BorderStroke(
            1.dp,
            when {
                isAlertPhase -> BlockedRose.copy(alpha = 0.55f)
                runner.isRunning -> EmeraldPrimary.copy(alpha = 0.45f)
                else -> ObsidianBorder
            },
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Compact Always-Accessible Status Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggleExpand)
                    .padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    color = badgeBg,
                    shape = CircleShape,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = if (isAlertPhase) Icons.Filled.Warning else Icons.Filled.Bolt,
                            contentDescription = null,
                            tint = badgeFg,
                            modifier = Modifier.size(13.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = when {
                                runner.isRunning -> AutoTaskEngine.formatCycleBadge(runner)
                                else -> "PR SRY"
                            },
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 11.sp,
                            color = badgeFg,
                        )
                    }
                }

                Spacer(Modifier.width(8.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (runner.isNightModeActive) "Nuit · ${runner.phase.label}" else runner.phase.label,
                        style = MaterialTheme.typography.titleSmall,
                        color = if (isAlertPhase) BlockedRose else TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = runner.lastDetail,
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Spacer(Modifier.width(6.dp))

                if (runner.isRunning) {
                    Button(
                        onClick = onStop,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = BlockedRose,
                            contentColor = TextPrimary,
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("runner_stop_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Stop,
                            contentDescription = "Arrêter PR SRY",
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Stop", style = MaterialTheme.typography.labelLarge)
                    }
                } else {
                    Button(
                        onClick = onStart,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = EmeraldPrimary,
                            contentColor = EmeraldOnPrimary,
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("runner_start_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PlayArrow,
                            contentDescription = "Démarrer PR SRY",
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Lancer", style = MaterialTheme.typography.labelLarge)
                    }
                }

                IconButton(
                    onClick = onToggleExpand,
                    modifier = Modifier.testTag("runner_expand_button"),
                ) {
                    Icon(
                        imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        contentDescription = if (expanded) "Réduire" else "Ouvrir panneau PR SRY",
                        tint = TextSecondary,
                    )
                }
            }

            // Exact explanation of why the bot is paused (25-task cycle, PR.SOCIAL banner, or IG limit)
            AnimatedVisibility(visible = runner.pauseReason.isNotBlank() && (isBatchRest || isAlertPhase)) {
                Surface(
                    color = WarnAmber.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, WarnAmber.copy(alpha = 0.45f)),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                        .testTag("runner_pause_reason"),
                ) {
                    Text(
                        text = "Pourquoi cette pause ? ${runner.pauseReason}",
                        style = MaterialTheme.typography.labelSmall,
                        color = WarnAmber,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                    )
                }
            }

            // Expandable Dashboard with Stats, IG Username, Mode Selector & Cooldown
            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(ObsidianBg.copy(alpha = 0.7f))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    // Stats Grid
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        val totalPaid = runner.stats.balance ?: runner.stats.todayGain ?: runner.stats.paidTotal
                        StatChip(
                            label = if (runner.stats.baselineEarned != null) "Gagné" else "Solde",
                            value = when {
                                runner.stats.sessionEarned >= 0.0005 ->
                                    String.format(Locale.US, "+$%.3f", runner.stats.sessionEarned)
                                totalPaid != null -> String.format(Locale.US, "$%.2f", totalPaid)
                                else -> "—"
                            },
                            accent = EmeraldText,
                            modifier = Modifier.weight(1f),
                        )
                        StatChip(
                            label = "Payées",
                            value = if (runner.stats.baselineValidated != null) {
                                "+${runner.stats.sessionValidated} (${runner.stats.validated ?: runner.stats.baselineValidated})"
                            } else {
                                "${runner.stats.validated ?: "—"}"
                            },
                            accent = PrSocialBlue,
                            modifier = Modifier.weight(1.05f),
                        )
                        StatChip(
                            label = "En vérif.",
                            value = runner.stats.verifying?.toString() ?: "—",
                            accent = WarnAmber,
                            modifier = Modifier.weight(0.9f),
                        )
                        StatChip(
                            label = "Rejetées",
                            value = if (runner.stats.baselineRejected != null) {
                                "+${runner.stats.sessionRejected} (${runner.stats.rejected ?: runner.stats.baselineRejected})"
                            } else {
                                runner.stats.rejected?.toString() ?: "—"
                            },
                            accent = BlockedRose,
                            modifier = Modifier.weight(0.95f),
                        )
                        val isTikTokActive = runner.activeTargetNetwork == SiteTarget.TIKTOK
                        StatChip(
                            label = if (isTikTokActive) "Réseau" else "IG",
                            value = if (isTikTokActive) {
                                "TikTok"
                            } else {
                                runner.igUsername?.let { "@${it.take(9)}" } ?: "—"
                            },
                            accent = if (isTikTokActive) TikTokCyan else InstagramMagenta,
                            modifier = Modifier.weight(1.05f),
                        )
                    }

                    if (runner.igShieldRemainingSeconds > 0 || runner.followReviewRemainingSeconds > 0) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (runner.igShieldRemainingSeconds > 0) {
                                Surface(
                                    color = BlockedRoseContainer,
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(1.dp, BlockedRose.copy(alpha = 0.45f)),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text(
                                        text = "🛡️ Bouclier IG : ${AutoTaskEngine.formatCountdownMmSs(runner.igShieldRemainingSeconds)}",
                                        fontFamily = JetBrainsMonoFontFamily,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = BlockedRose,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                    )
                                }
                            }
                            if (runner.followReviewRemainingSeconds > 0) {
                                Surface(
                                    color = WarnAmberContainer,
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(1.dp, WarnAmber.copy(alpha = 0.45f)),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text(
                                        text = "⏳ Abo en vérif : ${AutoTaskEngine.formatCountdownMmSs(runner.followReviewRemainingSeconds)}",
                                        fontFamily = JetBrainsMonoFontFamily,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = WarnAmber,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                    )
                                }
                            }
                        }
                    }

                    // Mode selector + refresh stats button
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        TaskMode.entries.forEach { mode ->
                            val selected = runner.mode == mode
                            Surface(
                                color = if (selected) EmeraldContainer else ObsidianSurface,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(
                                    1.dp,
                                    if (selected) EmeraldPrimary.copy(alpha = 0.6f) else ObsidianBorder,
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable(enabled = !runner.isRunning) { onModeChange(mode) }
                                    .testTag("mode_${mode.name.lowercase()}"),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = mode.label,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (selected) EmeraldText else TextSecondary,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }

                        IconButton(
                            onClick = onRefreshStats,
                            modifier = Modifier.testTag("runner_refresh_stats_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = "Actualiser stats et compte IG",
                                tint = TextSecondary,
                            )
                        }
                    }

                    // Pause Cooldown Control
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Pause : ${runner.cooldownSeconds}s",
                            fontFamily = JetBrainsMonoFontFamily,
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary,
                            modifier = Modifier.width(86.dp),
                        )
                        Slider(
                            value = runner.cooldownSeconds.toFloat(),
                            onValueChange = { onCooldownChange(it.toInt()) },
                            valueRange = 6f..30f,
                            enabled = !runner.isRunning,
                            colors = SliderDefaults.colors(
                                thumbColor = EmeraldPrimary,
                                activeTrackColor = EmeraldPrimary,
                                inactiveTrackColor = ObsidianSurfaceElevated,
                            ),
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = "OK ${runner.completedInSession} · Skip ${runner.skippedInSession}",
                            fontFamily = JetBrainsMonoFontFamily,
                            style = MaterialTheme.typography.labelSmall,
                            color = TextTertiary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StatChip(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = ObsidianSurface,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, ObsidianBorder),
        modifier = modifier,
    ) {
        Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = TextTertiary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = value,
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
