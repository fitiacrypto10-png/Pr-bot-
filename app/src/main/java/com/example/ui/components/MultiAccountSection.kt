package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.domain.BrowserProfileSlots
import com.example.domain.BrowserSlotSnapshot
import com.example.domain.SiteTarget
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
import com.example.ui.theme.RoyaleGoldContainer
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.ui.theme.WarnAmber
import java.util.Locale

private fun parseSlotAccent(hex: String): Color = try {
    Color(android.graphics.Color.parseColor(hex))
} catch (_: Exception) {
    EmeraldPrimary
}

/**
 * Compact entry card shown on the Home/Gate screen directly below Instagram (02).
 * Does NOT inline the 4 browsers on Home — tapping "Entrer" opens the spacious
 * full-screen MultiAccountHubScreen.
 */
@Composable
fun MultiAccountEntryCard(
    slots: List<BrowserSlotSnapshot>,
    activatedSlotIds: Set<Int>,
    isRunnerRunning: Boolean,
    onOpenHub: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val readyCount = remember(slots) { slots.count { it.isFullyConnected } }
    val activatedCount = remember(slots, activatedSlotIds) {
        slots.count { it.isFullyConnected && it.slotId in activatedSlotIds }
    }
    val hasActive = activatedCount > 0 || readyCount > 0
    val accent = if (activatedCount > 0) EmeraldPrimary else RoyaleGold
    val statusBadgeText = when {
        activatedCount > 0 && isRunnerRunning -> "$activatedCount actifs · en cours"
        activatedCount > 0 -> "$activatedCount/3 activés"
        readyCount > 0 -> "$readyCount/3 prêts"
        else -> "0/3 prêts"
    }

    Surface(
        color = ObsidianSurface,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(
            width = 1.dp,
            color = if (hasActive) accent.copy(alpha = 0.55f) else ObsidianBorder,
        ),
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onOpenHub)
            .testTag("open_multi_account_hub"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (activatedCount > 0) EmeraldContainer else RoyaleGoldContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Filled.Groups,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(24.dp),
                )
            }

            Spacer(Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.gate_step_multi),
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.labelSmall,
                        color = accent,
                    )
                    Surface(
                        color = if (activatedCount > 0) EmeraldContainer else ObsidianSurfaceElevated,
                        shape = CircleShape,
                    ) {
                        Text(
                            text = statusBadgeText,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (activatedCount > 0) EmeraldText else TextSecondary,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = stringResource(R.string.multi_entry_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    maxLines = 1,
                )
                Text(
                    text = stringResource(R.string.multi_entry_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Spacer(Modifier.width(10.dp))

            Button(
                onClick = onOpenHub,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (activatedCount > 0) EmeraldPrimary else accent,
                    contentColor = ObsidianBg,
                ),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                modifier = Modifier
                    .height(48.dp)
                    .testTag("multi_entry_button"),
            ) {
                Text(
                    text = stringResource(R.string.multi_entry_cta),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
                Spacer(Modifier.width(4.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

/**
 * Dedicated spacious full-screen Multi-Compte workspace opened when tapping the entry card.
 * Displays up to 3 isolated browsers at full width (optimized for 6 Go RAM) with a fast
 * Relais Rapide scheduler that hands off instantly on cooldowns, empty tasks, or 25-min pauses.
 */
@Composable
fun MultiAccountHubScreen(
    slots: List<BrowserSlotSnapshot>,
    activeSlotId: Int,
    activatedSlotIds: Set<Int>,
    multiProfileSupported: Boolean,
    isRunnerRunning: Boolean,
    relayModeEnabled: Boolean = true,
    deviceRamGb: Double = 0.0,
    recommendedMaxSlots: Int = 3,
    relaySwitchCount: Int = 0,
    onToggleRelayMode: (Boolean) -> Unit = {},
    onBack: () -> Unit,
    onSelectSlot: (Int) -> Unit,
    onConnectSlotSite: (Int, SiteTarget) -> Unit,
    onOpenSlotBrowser: (Int) -> Unit,
    onActivateConfiguredSlots: () -> Unit,
    onRenameSlot: (Int, String) -> Unit,
    onResetSlot: (Int) -> Unit,
) {
    BackHandler(onBack = onBack)

    var renamingSlot by remember { mutableStateOf<BrowserSlotSnapshot?>(null) }
    var resettingSlot by remember { mutableStateOf<BrowserSlotSnapshot?>(null) }

    val orderedSlots = remember(slots) { slots.sortedBy { it.slotId } }
    val readySlots = remember(orderedSlots) { orderedSlots.filter { it.isFullyConnected } }
    val readyIds = remember(readySlots) { readySlots.map { it.slotId } }
    val readyCodes = remember(readyIds) { BrowserProfileSlots.formatSlotCodesList(readyIds) }
    val readyCount = readySlots.size

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        // Dedicated full-screen top bar
        Surface(
            color = ObsidianSurface,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("multi_hub_back_button"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.multi_back_desc),
                        tint = TextPrimary,
                    )
                }

                Spacer(Modifier.width(4.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.multi_hub_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        maxLines = 1,
                    )
                    Text(
                        text = "$readyCount / 3 navigateurs prêts",
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (readyCount > 0) EmeraldText else TextSecondary,
                    )
                }

                Surface(
                    color = if (multiProfileSupported) EmeraldContainer else WarnAmber.copy(alpha = 0.16f),
                    shape = CircleShape,
                    border = BorderStroke(
                        1.dp,
                        if (multiProfileSupported) EmeraldPrimary.copy(alpha = 0.45f) else WarnAmber.copy(alpha = 0.55f),
                    ),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = if (multiProfileSupported) Icons.Filled.Shield else Icons.Filled.Warning,
                            contentDescription = null,
                            tint = if (multiProfileSupported) EmeraldText else WarnAmber,
                            modifier = Modifier.size(13.dp),
                        )
                        Text(
                            text = stringResource(
                                if (multiProfileSupported) R.string.multi_isolation_active
                                else R.string.multi_isolation_limited
                            ),
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (multiProfileSupported) EmeraldText else WarnAmber,
                            maxLines = 1,
                        )
                    }
                }
            }
        }

        // Scrollable full-width 4-browser cards
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 620.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Summary Strip showing live slot dots (only configured slots light up!)
                Surface(
                    color = ObsidianSurface,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, ObsidianBorder),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.multi_hub_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            orderedSlots.forEach { slot ->
                                val isReady = slot.isFullyConnected
                                val isActivated = isReady && slot.slotId in activatedSlotIds
                                val accent = parseSlotAccent(slot.definition.accentHex)
                                Surface(
                                    color = when {
                                        isActivated -> EmeraldContainer
                                        isReady -> accent.copy(alpha = 0.2f)
                                        else -> ObsidianBg
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(
                                        1.dp,
                                        when {
                                            isActivated -> EmeraldPrimary
                                            isReady -> accent.copy(alpha = 0.65f)
                                            else -> ObsidianBorder
                                        },
                                    ),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 7.dp),
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(7.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    when {
                                                        isActivated -> EmeraldPrimary
                                                        isReady -> accent
                                                        slot.connectedCount == 1 -> WarnAmber
                                                        else -> TextTertiary.copy(alpha = 0.45f)
                                                    }
                                                ),
                                        )
                                        Spacer(Modifier.width(5.dp))
                                        Text(
                                            text = slot.shortCode,
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (isReady) TextPrimary else TextTertiary,
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (!multiProfileSupported) {
                    Surface(
                        color = WarnAmber.copy(alpha = 0.12f),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, WarnAmber.copy(alpha = 0.38f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = stringResource(R.string.multi_isolation_limited_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = WarnAmber,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                        )
                    }
                }

                // Fast Relay Mode Card + Real Device RAM indicator
                Surface(
                    color = if (relayModeEnabled) EmeraldContainer.copy(alpha = 0.28f) else ObsidianSurface,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(
                        1.dp,
                        if (relayModeEnabled) EmeraldPrimary.copy(alpha = 0.55f) else ObsidianBorder,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(RoundedCornerShape(11.dp))
                                    .background(if (relayModeEnabled) EmeraldPrimary.copy(alpha = 0.22f) else ObsidianSurfaceElevated),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Bolt,
                                    contentDescription = null,
                                    tint = if (relayModeEnabled) EmeraldText else TextSecondary,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.multi_relay_title),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false),
                                    )
                                }
                                Text(
                                    text = stringResource(R.string.multi_relay_subtitle),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextSecondary,
                                )
                            }
                            Spacer(Modifier.width(6.dp))
                            Switch(
                                checked = relayModeEnabled,
                                onCheckedChange = onToggleRelayMode,
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = ObsidianBg,
                                    checkedTrackColor = EmeraldPrimary,
                                    uncheckedThumbColor = TextSecondary,
                                    uncheckedTrackColor = ObsidianSurfaceElevated,
                                ),
                                modifier = Modifier.testTag("relay_mode_switch"),
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Surface(
                                color = ObsidianBg.copy(alpha = 0.65f),
                                shape = CircleShape,
                                border = BorderStroke(1.dp, ObsidianBorder),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Memory,
                                        contentDescription = null,
                                        tint = if (deviceRamGb >= 5.2 || deviceRamGb == 0.0) EmeraldText else WarnAmber,
                                        modifier = Modifier.size(12.dp),
                                    )
                                    val ramLabel = if (deviceRamGb > 0.1) {
                                        String.format(Locale.US, "%.1f Go RAM · Max %d", deviceRamGb, recommendedMaxSlots)
                                    } else {
                                        stringResource(R.string.multi_relay_badge)
                                    }
                                    Text(
                                        text = ramLabel,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (deviceRamGb >= 5.2 || deviceRamGb == 0.0) EmeraldText else WarnAmber,
                                    )
                                }
                            }
                            if (relaySwitchCount > 0) {
                                Surface(
                                    color = EmeraldContainer.copy(alpha = 0.55f),
                                    shape = CircleShape,
                                ) {
                                    Text(
                                        text = "$relaySwitchCount relais",
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = EmeraldText,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                // 3 spacious full-width browser profile cards (optimized for 6 Go RAM)
                orderedSlots.forEach { slot ->
                    FullWidthSlotCard(
                        slot = slot,
                        isActive = slot.slotId == activeSlotId,
                        isActivated = slot.isFullyConnected && slot.slotId in activatedSlotIds,
                        isRunningHere = slot.slotId == activeSlotId && isRunnerRunning,
                        onSelect = { onSelectSlot(slot.slotId) },
                        onConnectSite = { site -> onConnectSlotSite(slot.slotId, site) },
                        onOpen = { onOpenSlotBrowser(slot.slotId) },
                        onRename = { renamingSlot = slot },
                        onReset = { resettingSlot = slot },
                    )
                }

                Text(
                    text = stringResource(R.string.multi_engine_safety_note),
                    style = MaterialTheme.typography.labelSmall,
                    color = TextTertiary,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                )
            }
        }

        // Sticky Dynamic Activation Footer
        Surface(
            color = ObsidianSurface,
            border = BorderStroke(1.dp, ObsidianBorder),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 620.dp)
                    .align(Alignment.CenterHorizontally)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Button(
                    onClick = onActivateConfiguredSlots,
                    enabled = readyCount > 0,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = EmeraldPrimary,
                        contentColor = EmeraldOnPrimary,
                        disabledContainerColor = ObsidianSurfaceElevated,
                        disabledContentColor = TextTertiary,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("activate_configured_slots_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.RocketLaunch,
                        contentDescription = null,
                        modifier = Modifier.size(19.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = when (readyCount) {
                            0 -> stringResource(R.string.multi_activate_empty)
                            1 -> stringResource(R.string.multi_activate_single, readyCodes)
                            else -> stringResource(R.string.multi_activate_plural, readyCount, readyCodes)
                        },
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Text(
                    text = stringResource(R.string.multi_activate_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = TextTertiary,
                )
            }
        }
    }

    // Rename Slot Dialog
    renamingSlot?.let { target ->
        var text by remember(target.slotId) { mutableStateOf(target.displayName) }
        AlertDialog(
            onDismissRequest = { renamingSlot = null },
            containerColor = ObsidianSurfaceElevated,
            title = {
                Text(
                    text = stringResource(R.string.multi_rename_dialog_title, target.shortCode),
                    color = TextPrimary,
                )
            },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { if (it.length <= 24) text = it },
                    label = { Text(stringResource(R.string.multi_rename_label)) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = EmeraldPrimary,
                        unfocusedBorderColor = ObsidianBorder,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                        focusedLabelColor = EmeraldText,
                        unfocusedLabelColor = TextSecondary,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("slot_rename_input"),
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onRenameSlot(target.slotId, text.trim())
                        renamingSlot = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = EmeraldPrimary,
                        contentColor = EmeraldOnPrimary,
                    ),
                    modifier = Modifier.testTag("slot_rename_save"),
                ) {
                    Text(stringResource(R.string.multi_save_action))
                }
            },
            dismissButton = {
                TextButton(onClick = { renamingSlot = null }) {
                    Text(stringResource(R.string.action_cancel), color = TextSecondary)
                }
            },
        )
    }

    // Reset Single Slot Dialog
    resettingSlot?.let { target ->
        AlertDialog(
            onDismissRequest = { resettingSlot = null },
            containerColor = ObsidianSurfaceElevated,
            title = {
                Text(
                    text = stringResource(R.string.multi_reset_dialog_title, target.displayName),
                    color = TextPrimary,
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.multi_reset_dialog_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onResetSlot(target.slotId)
                        resettingSlot = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = BlockedRose,
                        contentColor = TextPrimary,
                    ),
                    modifier = Modifier.testTag("slot_reset_confirm"),
                ) {
                    Text(stringResource(R.string.multi_reset_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { resettingSlot = null }) {
                    Text(stringResource(R.string.action_cancel), color = TextSecondary)
                }
            },
        )
    }
}

@Composable
private fun FullWidthSlotCard(
    slot: BrowserSlotSnapshot,
    isActive: Boolean,
    isActivated: Boolean,
    isRunningHere: Boolean,
    onSelect: () -> Unit,
    onConnectSite: (SiteTarget) -> Unit,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onReset: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val accent = parseSlotAccent(slot.definition.accentHex)

    val statusLabel = when {
        isRunningHere -> stringResource(R.string.multi_running_badge)
        isActivated -> stringResource(R.string.multi_slot_activated)
        slot.isFullyConnected -> stringResource(R.string.multi_slot_ready)
        slot.connectedCount == 1 -> stringResource(R.string.multi_slot_partial)
        else -> stringResource(R.string.multi_slot_empty)
    }
    val statusColor = when {
        isRunningHere || isActivated -> EmeraldText
        slot.isFullyConnected -> accent
        slot.connectedCount == 1 -> WarnAmber
        else -> TextTertiary
    }

    Surface(
        color = when {
            isRunningHere || isActivated -> EmeraldPrimary.copy(alpha = 0.06f)
            isActive -> accent.copy(alpha = 0.05f)
            else -> ObsidianSurface
        },
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(
            width = if (isRunningHere || isActivated || isActive) 1.5.dp else 1.dp,
            color = when {
                isRunningHere || isActivated -> EmeraldPrimary.copy(alpha = 0.72f)
                slot.isFullyConnected -> accent.copy(alpha = 0.55f)
                isActive -> accent.copy(alpha = 0.45f)
                else -> ObsidianBorder
            },
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onSelect)
            .testTag("slot_card_${slot.slotId}"),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Header Row: Badge + Full Name + Status Pill + More Menu
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    color = accent.copy(alpha = if (slot.isFullyConnected || isActive) 0.24f else 0.14f),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, accent.copy(alpha = 0.55f)),
                ) {
                    Text(
                        text = slot.shortCode,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = accent,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }

                Spacer(Modifier.width(10.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = slot.displayName,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Surface(
                            color = statusColor.copy(alpha = 0.16f),
                            shape = CircleShape,
                        ) {
                            Text(
                                text = statusLabel,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = statusColor,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                            )
                        }
                    }

                    val balText = slot.balance?.let { String.format(Locale.US, " · $%.2f", it) } ?: ""
                    val userText = slot.igUsername?.let { "@$it" } ?: "Session isolée"
                    val taskText = if (slot.completedInSession > 0) " · ${slot.completedInSession}/45" else " · Cycle #${slot.cycleNumber}"
                    Text(
                        text = "$userText$balText$taskText",
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 10.5.sp,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier.testTag("slot_more_btn_${slot.slotId}"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.MoreVert,
                            contentDescription = "Options ${slot.displayName}",
                            tint = TextSecondary,
                        )
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                        containerColor = ObsidianSurfaceElevated,
                    ) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.multi_rename_action), color = TextPrimary) },
                            leadingIcon = {
                                Icon(Icons.Filled.Edit, contentDescription = null, tint = TextSecondary)
                            },
                            onClick = {
                                menuExpanded = false
                                onRename()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.multi_reset_action), color = BlockedRose) },
                            leadingIcon = {
                                Icon(Icons.Filled.DeleteOutline, contentDescription = null, tint = BlockedRose)
                            },
                            onClick = {
                                menuExpanded = false
                                onReset()
                            },
                        )
                    }
                }
            }

            // Two spacious full-label account connection buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                FullSlotAccountButton(
                    title = "PR.SOCIAL",
                    connected = slot.prConfirmed,
                    accent = PrSocialBlue,
                    isPr = true,
                    onClick = { onConnectSite(SiteTarget.PR_SOCIAL) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("slot_pr_btn_${slot.slotId}"),
                )
                FullSlotAccountButton(
                    title = "Instagram",
                    connected = slot.igConfirmed,
                    accent = InstagramMagenta,
                    isPr = false,
                    onClick = { onConnectSite(SiteTarget.INSTAGRAM) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("slot_ig_btn_${slot.slotId}"),
                )
            }

            // Open button shown cleanly when both accounts are ready
            if (slot.isFullyConnected) {
                Button(
                    onClick = onOpen,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isActive || isActivated) EmeraldPrimary else accent.copy(alpha = 0.24f),
                        contentColor = if (isActive || isActivated) EmeraldOnPrimary else TextPrimary,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("slot_open_btn_${slot.slotId}"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "${stringResource(R.string.multi_open_slot)} ${slot.displayName}",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun FullSlotAccountButton(
    title: String,
    connected: Boolean,
    accent: Color,
    isPr: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = if (connected) EmeraldContainer.copy(alpha = 0.78f) else accent.copy(alpha = 0.14f),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(
            width = 1.dp,
            color = if (connected) EmeraldPrimary.copy(alpha = 0.55f) else accent.copy(alpha = 0.42f),
        ),
        modifier = modifier
            .minimumInteractiveComponentSize()
            .height(50.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = if (connected) {
                    Icons.Filled.CheckCircle
                } else if (isPr) {
                    Icons.Filled.Public
                } else {
                    Icons.Outlined.PhotoCamera
                },
                contentDescription = "$title ${if (connected) "connecté" else "à connecter"}",
                tint = if (connected) EmeraldText else accent,
                modifier = Modifier.size(17.dp),
            )
            Spacer(Modifier.width(7.dp))
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = if (connected) EmeraldText else TextPrimary,
                    maxLines = 1,
                )
                Text(
                    text = if (connected) "Connecté" else "Connecter",
                    style = MaterialTheme.typography.labelSmall,
                    fontSize = 10.sp,
                    color = if (connected) EmeraldText.copy(alpha = 0.85f) else accent,
                    maxLines = 1,
                )
            }
        }
    }
}
