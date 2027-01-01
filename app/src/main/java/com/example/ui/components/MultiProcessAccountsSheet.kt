package com.example.ui.components

import android.os.Build
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryAlert
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.SiteTarget
import com.example.multiprocess.BackgroundGuide
import com.example.multiprocess.IsolatedBotContract
import com.example.multiprocess.IsolatedBotRunState
import com.example.multiprocess.IsolatedOverlayMode
import com.example.multiprocess.IsolatedSlotSnapshot
import com.example.multiprocess.MemGovState
import com.example.ui.theme.BlockedRose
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
import com.example.ui.theme.RoyaleGold
import com.example.ui.theme.RoyaleGoldBright
import com.example.ui.theme.RoyaleGoldContainer
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MultiProcessAccountsSheet(
    slots: Map<Int, IsolatedSlotSnapshot>,
    overlayMode: IsolatedOverlayMode,
    canDrawOverlays: Boolean,
    isIgnoringBatteryOpt: Boolean,
    onOpenSlotBrowser: (Int, SiteTarget) -> Unit,
    onStartSlot: (Int) -> Unit,
    onPauseSlot: (Int) -> Unit,
    onResumeSlot: (Int) -> Unit,
    onStopSlot: (Int) -> Unit,
    onClearSlot: (Int) -> Unit,
    onStartAll: () -> Unit,
    onStopAll: () -> Unit,
    onPingAll: () -> Unit,
    onOverlayModeChanged: (IsolatedOverlayMode) -> Unit,
    onRequestOverlayPermission: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val orderedSlots = remember(slots) {
        IsolatedBotContract.ALL_SLOTS.map { idx ->
            slots[idx] ?: IsolatedSlotSnapshot(slotIndex = idx)
        }
    }
    val apiSupportsIsolation = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
    val oemGuide = remember { BackgroundGuide.forCurrentDevice() }
    var pendingClearSlot by remember { mutableStateOf<IsolatedSlotSnapshot?>(null) }
    var showGuideDialog by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ObsidianSurface,
        contentColor = TextPrimary,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            contentPadding = PaddingValues(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Header
            item {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Surface(
                        color = EmeraldContainer,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, EmeraldPrimary.copy(alpha = 0.6f)),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Security,
                            contentDescription = null,
                            tint = EmeraldText,
                            modifier = Modifier
                                .padding(9.dp)
                                .size(22.dp),
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Multi-Comptes Isolés (:wb1–:wb4)",
                            style = MaterialTheme.typography.titleLarge,
                            color = TextPrimary,
                        )
                        Text(
                            text = "4 processus Linux distincts · même le Compte 1 (Principal) est isolé.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                        )
                    }
                    IconButton(
                        onClick = onPingAll,
                        modifier = Modifier.testTag("mp_ping_all_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = "Actualiser les 4 processus",
                            tint = RoyaleGoldBright,
                        )
                    }
                }
            }

            // Isolation guarantee / API 24-27 fallback banner
            item {
                Surface(
                    color = if (apiSupportsIsolation) ObsidianBg else BlockedRose.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(
                        1.dp,
                        if (apiSupportsIsolation) EmeraldPrimary.copy(alpha = 0.45f) else BlockedRose.copy(alpha = 0.6f),
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = if (apiSupportsIsolation) Icons.Filled.Lock else Icons.Filled.Warning,
                            contentDescription = null,
                            tint = if (apiSupportsIsolation) EmeraldPrimary else BlockedRose,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = if (apiSupportsIsolation) {
                                "Isolation matérielle active : chaque compte a son propre dossier Chromium (wb1..wb4), son CookieManager et son WebStorage. Les sessions ne se mélangent jamais."
                            } else {
                                "Android < 9 détecté : l'isolation multi-processus Chromium nécessite Android 9+. Seul le Compte 1 est conseillé."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                        )
                    }
                }
            }

            // Global controls & MemGov status
            item {
                val activeCount = orderedSlots.count { it.isActive }
                val latestRam = orderedSlots.firstOrNull { it.memFreeMb > 0 }?.memFreeMb ?: 0
                Surface(
                    color = ObsidianBg,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, ObsidianBorder),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Memory,
                                contentDescription = null,
                                tint = RoyaleGoldBright,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = "MemGov · $activeCount/4 actif(s)" +
                                    if (latestRam > 0) " · $latestRam Mo libres" else "",
                                fontFamily = JetBrainsMonoFontFamily,
                                style = MaterialTheme.typography.labelMedium,
                                color = TextPrimary,
                                modifier = Modifier.weight(1f),
                            )
                        }

                        // Overlay mode switch
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            IsolatedOverlayMode.entries.forEach { mode ->
                                val selected = overlayMode == mode
                                Surface(
                                    color = if (selected) RoyaleGoldContainer else ObsidianSurfaceElevated,
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(
                                        1.dp,
                                        if (selected) RoyaleGold else ObsidianBorder,
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { onOverlayModeChanged(mode) }
                                        .testTag("mp_overlay_${mode.key}"),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = mode.label,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = if (selected) RoyaleGoldBright else TextSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }

                        // Start All / Stop All
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Button(
                                onClick = onStartAll,
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = EmeraldPrimary,
                                    contentColor = EmeraldOnPrimary,
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("mp_start_all_button"),
                            ) {
                                Icon(Icons.Filled.PlayArrow, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(if (apiSupportsIsolation) "Lancer les 4" else "Lancer #1")
                            }
                            OutlinedButton(
                                onClick = onStopAll,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, BlockedRose.copy(alpha = 0.6f)),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("mp_stop_all_button"),
                            ) {
                                Icon(
                                    Icons.Filled.Stop,
                                    null,
                                    tint = BlockedRose,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(4.dp))
                                Text("Tout arrêter", color = BlockedRose)
                            }
                        }

                        // Battery / Overlay quick pills
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (!canDrawOverlays) {
                                OutlinedButton(
                                    onClick = onRequestOverlayPermission,
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, RoyaleGold.copy(alpha = 0.6f)),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("mp_overlay_perm_button"),
                                ) {
                                    Text("Autoriser overlay", color = RoyaleGoldBright, maxLines = 1)
                                }
                            }
                            OutlinedButton(
                                onClick = {
                                    if (!isIgnoringBatteryOpt) onOpenBatterySettings()
                                    else showGuideDialog = true
                                },
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, ObsidianBorder),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("mp_oem_guide_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.BatteryAlert,
                                    contentDescription = null,
                                    tint = if (isIgnoringBatteryOpt) EmeraldPrimary else RoyaleGold,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = if (isIgnoringBatteryOpt) "Guide ${oemGuide.brandTitle.substringBefore(" ")}" else "Batterie libre",
                                    color = TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }

            // 4 Isolated Slot Cards (:wb1..:wb4)
            items(orderedSlots, key = { it.slotIndex }) { slot ->
                IsolatedSlotCard(
                    slot = slot,
                    enabled = apiSupportsIsolation || slot.slotIndex == 1,
                    onOpenBrowser = { site -> onOpenSlotBrowser(slot.slotIndex, site) },
                    onStart = { onStartSlot(slot.slotIndex) },
                    onPause = { onPauseSlot(slot.slotIndex) },
                    onResume = { onResumeSlot(slot.slotIndex) },
                    onStop = { onStopSlot(slot.slotIndex) },
                    onRequestClear = { pendingClearSlot = slot },
                )
            }
        }
    }

    pendingClearSlot?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingClearSlot = null },
            containerColor = ObsidianSurface,
            title = { Text("Vider ${target.label} ?", color = TextPrimary) },
            text = {
                Text(
                    "Seules les données du processus ${target.processSuffix} (${target.dataDirSuffix}) seront supprimées. Les 3 autres comptes resteront intacts.",
                    color = TextSecondary,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onClearSlot(target.slotIndex)
                        pendingClearSlot = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = BlockedRose),
                ) {
                    Text("Vider")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingClearSlot = null }) {
                    Text("Annuler", color = TextSecondary)
                }
            },
        )
    }

    if (showGuideDialog) {
        AlertDialog(
            onDismissRequest = { showGuideDialog = false },
            containerColor = ObsidianSurface,
            title = { Text(oemGuide.brandTitle, color = TextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    oemGuide.steps.forEachIndexed { idx, step ->
                        Text(
                            text = "${idx + 1}. $step",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showGuideDialog = false
                        onOpenBatterySettings()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = EmeraldPrimary,
                        contentColor = EmeraldOnPrimary,
                    ),
                ) {
                    Text("Ouvrir réglages")
                }
            },
            dismissButton = {
                TextButton(onClick = { showGuideDialog = false }) {
                    Text("Fermer", color = TextSecondary)
                }
            },
        )
    }
}

@Composable
private fun IsolatedSlotCard(
    slot: IsolatedSlotSnapshot,
    enabled: Boolean,
    onOpenBrowser: (SiteTarget) -> Unit,
    onStart: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onStop: () -> Unit,
    onRequestClear: () -> Unit,
) {
    val badgeColor: Color
    val badgeBg: Color
    when (slot.runState) {
        IsolatedBotRunState.RUNNING -> {
            badgeColor = EmeraldText
            badgeBg = EmeraldContainer
        }
        IsolatedBotRunState.MEM_YIELD, IsolatedBotRunState.PAUSED -> {
            badgeColor = RoyaleGoldBright
            badgeBg = RoyaleGoldContainer
        }
        IsolatedBotRunState.MANUAL -> {
            badgeColor = PrSocialBlue
            badgeBg = PrSocialBlue.copy(alpha = 0.16f)
        }
        IsolatedBotRunState.ERROR -> {
            badgeColor = BlockedRose
            badgeBg = BlockedRose.copy(alpha = 0.16f)
        }
        IsolatedBotRunState.STOPPED -> {
            badgeColor = TextTertiary
            badgeBg = ObsidianSurfaceElevated
        }
    }

    Surface(
        color = ObsidianBg,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(
            1.dp,
            when {
                slot.runState == IsolatedBotRunState.RUNNING -> EmeraldPrimary.copy(alpha = 0.55f)
                slot.isPrincipal -> RoyaleGold.copy(alpha = 0.45f)
                else -> ObsidianBorder
            },
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("mp_slot_card_${slot.slotIndex}"),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = slot.label,
                        style = MaterialTheme.typography.titleSmall,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${slot.processSuffix} · ${slot.dataDirSuffix}" +
                            if (slot.pid > 0) " · PID ${slot.pid}" else "",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 10.sp,
                        color = if (slot.isolated) EmeraldText else RoyaleGold,
                    )
                }
                Surface(color = badgeBg, shape = RoundedCornerShape(8.dp)) {
                    Text(
                        text = slot.runState.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = badgeColor,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
                IconButton(
                    onClick = onRequestClear,
                    enabled = enabled,
                    modifier = Modifier.testTag("mp_clear_${slot.slotIndex}"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.DeleteOutline,
                        contentDescription = "Vider slot ${slot.slotIndex}",
                        tint = BlockedRose,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            // Session & MemGov chips
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                MiniSessionPill(
                    label = "PR.SOCIAL",
                    connected = slot.prConnected,
                    accent = PrSocialBlue,
                    modifier = Modifier.weight(1f),
                )
                MiniSessionPill(
                    label = "Instagram",
                    connected = slot.igConnected,
                    accent = InstagramMagenta,
                    modifier = Modifier.weight(1f),
                )
                Surface(
                    color = if (slot.memGovState == MemGovState.YIELD) RoyaleGoldContainer else ObsidianSurfaceElevated,
                    shape = RoundedCornerShape(8.dp),
                ) {
                    Text(
                        text = "${slot.tasksDone}/${slot.tasksTarget}",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                    )
                }
            }

            Text(
                text = slot.statusMessage,
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            // Action row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = { onOpenBrowser(SiteTarget.PR_SOCIAL) },
                    enabled = enabled,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, ObsidianBorder),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("mp_login_${slot.slotIndex}"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.OpenInBrowser,
                        contentDescription = null,
                        tint = TextPrimary,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("Connexion", color = TextPrimary, maxLines = 1)
                }

                when (slot.runState) {
                    IsolatedBotRunState.RUNNING -> {
                        OutlinedButton(
                            onClick = onPause,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, RoyaleGold.copy(alpha = 0.65f)),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("mp_pause_${slot.slotIndex}"),
                        ) {
                            Icon(Icons.Filled.Pause, "Pause", tint = RoyaleGoldBright, modifier = Modifier.size(18.dp))
                        }
                        OutlinedButton(
                            onClick = onStop,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, BlockedRose.copy(alpha = 0.65f)),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("mp_stop_${slot.slotIndex}"),
                        ) {
                            Icon(Icons.Filled.Stop, "Arrêter", tint = BlockedRose, modifier = Modifier.size(18.dp))
                        }
                    }
                    IsolatedBotRunState.PAUSED, IsolatedBotRunState.MEM_YIELD -> {
                        Button(
                            onClick = onResume,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = EmeraldPrimary,
                                contentColor = EmeraldOnPrimary,
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("mp_resume_${slot.slotIndex}"),
                        ) {
                            Icon(Icons.Filled.PlayArrow, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Reprendre")
                        }
                    }
                    else -> {
                        Button(
                            onClick = onStart,
                            enabled = enabled,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = EmeraldPrimary,
                                contentColor = EmeraldOnPrimary,
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("mp_start_${slot.slotIndex}"),
                        ) {
                            Icon(Icons.Filled.PlayArrow, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Démarrer")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniSessionPill(
    label: String,
    connected: Boolean,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = if (connected) EmeraldContainer else ObsidianSurfaceElevated,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, if (connected) EmeraldPrimary.copy(alpha = 0.45f) else ObsidianBorder),
        modifier = modifier,
    ) {
        Text(
            text = if (connected) "● $label" else "○ $label",
            fontSize = 10.sp,
            color = if (connected) EmeraldText else accent.copy(alpha = 0.85f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
        )
    }
}
