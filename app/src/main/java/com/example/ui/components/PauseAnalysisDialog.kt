package com.example.ui.components

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.browser.AutoRunnerState
import com.example.browser.AutoTaskEngine
import com.example.browser.PrPauseAnalysisSummary
import com.example.browser.PrPauseEvent
import com.example.ui.theme.BlockedRose
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldOnPrimary
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.EmeraldText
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun PauseAnalysisDialog(
    runner: AutoRunnerState,
    onClearAnalysis: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val summary = runner.pauseAnalysis
    val reportText = remember(summary) { summary.buildReportText() }
    var copiedFeedback by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            color = ObsidianSurface,
            shape = RoundedCornerShape(24.dp),
            border = BorderStroke(1.dp, ObsidianBorder),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 24.dp)
                .testTag("pause_analysis_dialog"),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        color = EmeraldContainer,
                        shape = CircleShape,
                        modifier = Modifier.size(38.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Analytics,
                            contentDescription = null,
                            tint = EmeraldText,
                            modifier = Modifier
                                .padding(9.dp)
                                .size(20.dp),
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Analyse pauses PR.SOCIAL",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = when {
                                !runner.isRunning -> "En veille · ${summary.totalPauses} pause(s) enregistrée(s)"
                                !runner.cycleArmed -> "Mode libre · ${runner.tasksSinceLastPrPause} tâche(s) avant pause"
                                runner.waitingForPrPauseAfter50 -> "Prolongé (${AutoTaskEngine.formatCycleBadge(runner)}) · attente pause"
                                else -> "Cycle #${runner.cycleNumber} · ${AutoTaskEngine.formatCycleBadge(runner)}"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (!runner.cycleArmed && runner.isRunning) WarnAmber else EmeraldText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Fermer le rapport",
                            tint = TextSecondary,
                        )
                    }
                }

                // 2x2 Summary KPIs
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    AnalysisKpiTile(
                        label = "Pauses vues",
                        value = "${summary.totalPauses}",
                        accent = WarnAmber,
                        modifier = Modifier.weight(1f),
                    )
                    AnalysisKpiTile(
                        label = "Moy. avant pause",
                        value = summary.averageTasksBeforePause?.let {
                            String.format(Locale.US, "%.1f t.", it)
                        } ?: "—",
                        accent = EmeraldText,
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    AnalysisKpiTile(
                        label = "Record sans pause",
                        value = "${summary.maxTasksWithoutPause}",
                        accent = PrSocialBlue,
                        modifier = Modifier.weight(1f),
                    )
                    AnalysisKpiTile(
                        label = "Pauses 5 min (IG)",
                        value = "${summary.midPausesExecuted}",
                        accent = TextPrimary,
                        modifier = Modifier.weight(1f),
                    )
                }

                // Automatic diagnostic box
                Surface(
                    color = ObsidianBg,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, EmeraldPrimary.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = summary.diagnosticLine(),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        modifier = Modifier.padding(10.dp),
                    )
                }

                // Scrollable pause history
                if (summary.events.isNotEmpty()) {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 220.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(summary.events.asReversed(), key = { "${it.index}_${it.timestampMs}" }) { ev ->
                            PauseEventCard(event = ev)
                        }
                    }
                } else {
                    Surface(
                        color = ObsidianSurfaceElevated,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = "Aucune pause enregistrée. Lancez PR SRY : il tourne en mode libre sans compter le cycle jusqu'à la première pause réelle de PR.SOCIAL, puis calibre les cycles de 50 tâches (pause 5 min scroll IG à 25).",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextTertiary,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = {
                            clipboard.setText(AnnotatedString(reportText))
                            copiedFeedback = true
                        },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, ObsidianBorder),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("analysis_copy_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ContentCopy,
                            contentDescription = "Copier le rapport",
                            tint = if (copiedFeedback) EmeraldText else TextPrimary,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (copiedFeedback) "Copié !" else "Copier",
                            color = if (copiedFeedback) EmeraldText else TextPrimary,
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                        )
                    }
                    Button(
                        onClick = {
                            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, "Rapport d'analyse PR.SOCIAL")
                                putExtra(Intent.EXTRA_TEXT, reportText)
                            }
                            val chooser = Intent.createChooser(sendIntent, "Partager le rapport PR.SOCIAL")
                            try {
                                context.startActivity(chooser)
                            } catch (_: Exception) {
                                clipboard.setText(AnnotatedString(reportText))
                                copiedFeedback = true
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = EmeraldPrimary,
                            contentColor = EmeraldOnPrimary,
                        ),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("analysis_share_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Share,
                            contentDescription = "Partager le rapport",
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Partager",
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(
                        onClick = {
                            copiedFeedback = false
                            onClearAnalysis()
                        },
                        enabled = summary.totalPauses > 0 || summary.maxTasksWithoutPause > 0,
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("analysis_clear_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DeleteOutline,
                            contentDescription = null,
                            tint = if (summary.totalPauses > 0 || summary.maxTasksWithoutPause > 0) BlockedRose else TextTertiary,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "Effacer",
                            color = if (summary.totalPauses > 0 || summary.maxTasksWithoutPause > 0) BlockedRose else TextTertiary,
                        )
                    }
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.height(48.dp),
                    ) {
                        Text("Fermer", color = TextSecondary)
                    }
                }
            }
        }
    }
}

@Composable
private fun AnalysisKpiTile(
    label: String,
    value: String,
    accent: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = ObsidianSurfaceElevated,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, ObsidianBorder),
        modifier = modifier,
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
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
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun PauseEventCard(event: PrPauseEvent) {
    val fmt = remember { SimpleDateFormat("dd/MM HH:mm", Locale.FRANCE) }
    val timeText = if (event.timestampMs > 0L) fmt.format(Date(event.timestampMs)) else "—"
    Surface(
        color = ObsidianSurfaceElevated,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, WarnAmber.copy(alpha = 0.28f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "#${event.index} · ${if (event.wasCycleArmed) "Cycle #${event.cycleNumber}" else "Mode libre"} · $timeText",
                    style = MaterialTheme.typography.labelSmall,
                    color = WarnAmber,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "${event.tasksSinceLastPause} t.",
                    fontFamily = JetBrainsMonoFontFamily,
                    style = MaterialTheme.typography.labelSmall,
                    color = EmeraldText,
                    fontWeight = FontWeight.Bold,
                )
            }
            Text(
                text = "${event.durationText} [${event.durationSource}] → attente ${PrPauseAnalysisSummary.formatDurationShort(event.bufferedWaitSeconds)} · ${event.scopeLabelFr()}",
                style = MaterialTheme.typography.labelSmall,
                color = TextPrimary,
            )
            if (event.elapsedSinceLastEventMinutes > 0 || event.lastHourCountAtPause != null) {
                val extra = buildString {
                    if (event.elapsedSinceLastEventMinutes > 0) append("${event.elapsedSinceLastEventMinutes} min")
                    event.lastHourCountAtPause?.let {
                        if (isNotEmpty()) append(" · ")
                        append("$it/h")
                    }
                    event.todayCountAtPause?.let {
                        if (isNotEmpty()) append(" · ")
                        append("$it auj.")
                    }
                }
                Text(
                    text = extra,
                    fontFamily = JetBrainsMonoFontFamily,
                    style = MaterialTheme.typography.labelSmall,
                    color = TextTertiary,
                )
            }
            if (event.rawHint.isNotBlank()) {
                Text(
                    text = "« ${event.rawHint} »",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
