package com.example.ui.components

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.MarkEmailRead
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.browser.AutoRunnerState
import com.example.browser.MultiAccountDiagnosticReport
import com.example.browser.MultiCapacityLevel
import com.example.data.BrowserSlot
import com.example.data.BrowserSlotStatus
import com.example.data.SavedCookieProfile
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
import com.example.ui.theme.RoyaleGold
import com.example.ui.theme.RoyaleGoldBright
import com.example.ui.theme.RoyaleGoldContainer
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.ui.theme.TikTokCyan
import com.example.ui.theme.WarnAmber
import com.example.ui.theme.WarnAmberContainer

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CookieManagerSheet(
    initialSite: SiteTarget = SiteTarget.INSTAGRAM,
    activeBrowserSlot: BrowserSlot = BrowserSlot.PRINCIPAL,
    slotStatuses: Map<BrowserSlot, BrowserSlotStatus> = emptyMap(),
    runningSlots: Set<BrowserSlot> = emptySet(),
    slotRunnerStates: Map<BrowserSlot, AutoRunnerState> = emptyMap(),
    diagnostic: MultiAccountDiagnosticReport? = null,
    onRefreshDiagnostic: () -> Unit = {},
    profiles: List<SavedCookieProfile>,
    onSelectSlot: (BrowserSlot) -> Unit,
    onSetMultiSlotCookie: (BrowserSlot, SiteTarget, String) -> Unit,
    onOpenMultiSlotLogin: (BrowserSlot, SiteTarget) -> Unit = { _, _ -> },
    onOpenMultiSlotVerificationUrl: (BrowserSlot, String) -> Unit = { _, _ -> },
    onClearMultiSlot: (BrowserSlot) -> Unit,
    onStartSlot: (BrowserSlot) -> Unit,
    onStartAllReadySlots: () -> Unit = {},
    onStopAllSlots: () -> Unit = {},
    onToggleSlotRunner: (BrowserSlot) -> Unit = onStartSlot,
    onExportSiteCookies: (SiteTarget, (String) -> Unit) -> Unit,
    onImportAndConnectCookie: (SiteTarget, String, String, Boolean) -> Unit,
    onActivateProfile: (SavedCookieProfile) -> Unit,
    onDeleteProfile: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val clipboard = LocalClipboardManager.current

    // Default to Navigateur 1 when user opens Multi-compte from Principal so the 2 isolated browsers are front and center
    var inspectedSlot by remember(activeBrowserSlot) {
        mutableStateOf(if (activeBrowserSlot.isTemporary) activeBrowserSlot else BrowserSlot.MULTI_1)
    }

    // Per-multi-slot cookie paste fields
    var m1PrInput by remember { mutableStateOf("") }
    var m1IgInput by remember { mutableStateOf("") }
    var m2PrInput by remember { mutableStateOf("") }
    var m2IgInput by remember { mutableStateOf("") }
    var m1PrVerifyUrlInput by remember { mutableStateOf("") }
    var m2PrVerifyUrlInput by remember { mutableStateOf("") }

    // Principal fallback cookie import state
    var selectedPrincipalSite by remember(initialSite) { mutableStateOf(initialSite) }
    var principalLabel by remember { mutableStateOf("") }
    var principalRawCookie by remember { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ObsidianSurface,
        contentColor = TextPrimary,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp),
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
                        color = RoyaleGoldContainer,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, RoyaleGold.copy(alpha = 0.55f)),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Key,
                            contentDescription = null,
                            tint = RoyaleGoldBright,
                            modifier = Modifier
                                .padding(9.dp)
                                .size(20.dp),
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Multi-compte isolé",
                            style = MaterialTheme.typography.titleLarge,
                            color = TextPrimary,
                        )
                        Text(
                            text = "2 navigateurs séparés : connectez-vous normalement ou importez un cookie (au choix).",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                        )
                    }
                }
            }

            // Simultaneous 3-browser runner card (lightweight HTTP/JSON workers)
            item {
                val readyCount = BrowserSlot.entries.count { slotStatuses[it]?.isReady == true }
                val activeRunningCount = runningSlots.size
                Surface(
                    color = if (activeRunningCount > 0) EmeraldContainer.copy(alpha = 0.42f) else ObsidianBg,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(
                        1.dp,
                        if (activeRunningCount > 0) EmeraldPrimary.copy(alpha = 0.65f) else RoyaleGold.copy(alpha = 0.45f),
                    ),
                    modifier = Modifier.fillMaxWidth(),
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
                            Icon(
                                imageVector = Icons.Filled.Bolt,
                                contentDescription = null,
                                tint = if (activeRunningCount > 0) EmeraldPrimary else RoyaleGoldBright,
                                modifier = Modifier.size(18.dp),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Exécution simultanée (${readyCount}/3 prêts)",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = TextPrimary,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = if (activeRunningCount > 0) {
                                        val doneSum = runningSlots.sumOf { slotRunnerStates[it]?.completedTotal ?: 0 }
                                        "$activeRunningCount navigateur(s) en cours · $doneSum tâches validées"
                                    } else {
                                        "Chaque navigateur tourne avec ses propres cookies en parallèle (faible RAM)."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (activeRunningCount > 0) EmeraldText else TextSecondary,
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Button(
                                onClick = onStartAllReadySlots,
                                enabled = readyCount > 0,
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = EmeraldPrimary,
                                    contentColor = EmeraldOnPrimary,
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("multi_start_all_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.PlayArrow,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = if (readyCount > 1) {
                                        "Lancer les $readyCount en même temps"
                                    } else {
                                        "Démarrer ($readyCount prêt)"
                                    },
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (activeRunningCount > 0) {
                                OutlinedButton(
                                    onClick = onStopAllSlots,
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, BlockedRose.copy(alpha = 0.65f)),
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("multi_stop_all_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Stop,
                                        contentDescription = "Tout arrêter",
                                        tint = BlockedRose,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text("Stop", color = BlockedRose)
                                }
                            }
                        }
                    }
                }
            }

            // Device Capacity & Profile Isolation Diagnostic Card
            if (diagnostic != null) {
                item {
                    val accentColor = when (diagnostic.capacityLevel) {
                        MultiCapacityLevel.OPTIMAL -> EmeraldPrimary
                        MultiCapacityLevel.MODERATE -> RoyaleGoldBright
                        MultiCapacityLevel.LIMITED -> WarnAmber
                        MultiCapacityLevel.ISOLATION_UNAVAILABLE -> BlockedRose
                    }
                    val accentContainer = when (diagnostic.capacityLevel) {
                        MultiCapacityLevel.OPTIMAL -> EmeraldContainer.copy(alpha = 0.45f)
                        MultiCapacityLevel.MODERATE -> RoyaleGoldContainer.copy(alpha = 0.35f)
                        MultiCapacityLevel.LIMITED -> WarnAmberContainer.copy(alpha = 0.45f)
                        MultiCapacityLevel.ISOLATION_UNAVAILABLE -> BlockedRoseContainer.copy(alpha = 0.55f)
                    }
                    val readyCountNow = BrowserSlot.entries.count { slotStatuses[it]?.isReady == true }
                    val warnText = diagnostic.warningForCount(maxOf(readyCountNow, runningSlots.size))

                    Surface(
                        color = ObsidianBg,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.5f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("multi_diag_card"),
                    ) {
                        Column(
                            modifier = Modifier.padding(start = 12.dp, top = 10.dp, end = 6.dp, bottom = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = if (diagnostic.multiProfileSupported) Icons.Filled.Shield else Icons.Filled.Warning,
                                    contentDescription = null,
                                    tint = accentColor,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Diagnostic · Max conseillé : ${diagnostic.recommendedMaxParallel}",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = TextPrimary,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Text(
                                        text = diagnostic.isolationLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = accentColor,
                                    )
                                }
                                IconButton(
                                    onClick = onRefreshDiagnostic,
                                    modifier = Modifier.testTag("multi_diag_refresh_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Refresh,
                                        contentDescription = "Actualiser le diagnostic",
                                        tint = TextSecondary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                            Surface(
                                color = accentContainer,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(end = 6.dp),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Memory,
                                        contentDescription = null,
                                        tint = accentColor,
                                        modifier = Modifier.size(15.dp),
                                    )
                                    Text(
                                        text = "${diagnostic.availableRamGbLabel} libres / ${diagnostic.totalRamGbLabel} · ${diagnostic.cpuCores} cœurs · ${diagnostic.capacityLevel.badgeLabel}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = TextPrimary,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            Text(
                                text = warnText ?: diagnostic.adviceMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (warnText != null) WarnAmber else TextSecondary,
                                modifier = Modifier.padding(end = 6.dp),
                            )
                        }
                    }
                }
            }

            // 3-way Browser Selector: Principal (Accueil) | Navigateur 1 | Navigateur 2
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    BrowserSlot.entries.forEach { slot ->
                        val status = slotStatuses[slot]
                        val isInspected = inspectedSlot == slot
                        val isActiveInApp = activeBrowserSlot == slot
                        val isSlotRunning = runningSlots.contains(slot)
                        val slotRunner = slotRunnerStates[slot]
                        val hasExpired = status?.prSessionExpired == true || status?.igSessionExpired == true
                        val statusColor = when {
                            hasExpired -> WarnAmber
                            isSlotRunning -> EmeraldPrimary
                            status?.isReady == true -> EmeraldPrimary
                            isActiveInApp -> RoyaleGoldBright
                            else -> ObsidianBorder
                        }
                        Surface(
                            color = if (isInspected) ObsidianSurfaceElevated else ObsidianBg,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(
                                width = if (isInspected || isSlotRunning) 1.5.dp else 1.dp,
                                color = if (isInspected) RoyaleGold else statusColor.copy(alpha = 0.7f),
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(64.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { inspectedSlot = slot }
                                .testTag("slot_tab_${slot.id.lowercase()}"),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                            ) {
                                Text(
                                    text = slot.shortLabel,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isInspected) TextPrimary else TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Spacer(Modifier.height(3.dp))
                                val badgeText = when {
                                    hasExpired -> "Expiré"
                                    isSlotRunning -> "En cours · ${slotRunner?.completedInSession ?: 0}/${slotRunner?.maxTasksPerSession ?: 45}"
                                    status?.isReady == true && isActiveInApp -> "Vue · Prêt"
                                    status?.isReady == true -> "Prêt (2/2)"
                                    isActiveInApp -> "Actif"
                                    status?.hasAnyData == true -> "1/2"
                                    slot.isTemporary -> "Séparé"
                                    else -> "Accueil"
                                }
                                Text(
                                    text = badgeText,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 10.sp,
                                    color = when {
                                        hasExpired -> WarnAmber
                                        isSlotRunning -> EmeraldPrimary
                                        status?.isReady == true -> EmeraldText
                                        isActiveInApp -> RoyaleGoldBright
                                        else -> TextTertiary
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }

            if (inspectedSlot.isTemporary) {
                val slot = inspectedSlot
                val status = slotStatuses[slot] ?: BrowserSlotStatus(slot = slot)
                val prInput = if (slot == BrowserSlot.MULTI_1) m1PrInput else m2PrInput
                val igInput = if (slot == BrowserSlot.MULTI_1) m1IgInput else m2IgInput
                val verifyUrlInput = if (slot == BrowserSlot.MULTI_1) m1PrVerifyUrlInput else m2PrVerifyUrlInput
                val setPrInput: (String) -> Unit = { v ->
                    if (slot == BrowserSlot.MULTI_1) m1PrInput = v else m2PrInput = v
                }
                val setIgInput: (String) -> Unit = { v ->
                    if (slot == BrowserSlot.MULTI_1) m1IgInput = v else m2IgInput = v
                }
                val setVerifyUrlInput: (String) -> Unit = { v ->
                    if (slot == BrowserSlot.MULTI_1) m1PrVerifyUrlInput = v else m2PrVerifyUrlInput = v
                }

                // Isolation & temporary cookie note
                item {
                    Surface(
                        color = ObsidianBg,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, ObsidianBorder),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = slot.displayName,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = TextPrimary,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Text(
                                        text = "Données isolées · Connexion normale ou par cookie (sessions séparées).",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextSecondary,
                                    )
                                }
                                if (activeBrowserSlot == slot) {
                                    Surface(
                                        color = EmeraldContainer,
                                        shape = CircleShape,
                                        border = BorderStroke(1.dp, EmeraldPrimary.copy(alpha = 0.55f)),
                                    ) {
                                        Text(
                                            text = "ACTIF",
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = EmeraldText,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        )
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                SlotSiteStatusBadge(
                                    label = "PR.SOCIAL",
                                    connected = status.isPrConnected,
                                    expired = status.prSessionExpired,
                                    cookieCount = status.prCookieCount,
                                    accent = PrSocialBlue,
                                    modifier = Modifier.weight(1f),
                                )
                                SlotSiteStatusBadge(
                                    label = "Instagram",
                                    connected = status.isIgConnected,
                                    expired = status.igSessionExpired,
                                    cookieCount = status.igCookieCount,
                                    accent = InstagramMagenta,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }

                // 1) PR.SOCIAL — Session Cookie ONLY (never email/password)
                item {
                    Surface(
                        color = ObsidianBg,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(
                            1.dp,
                            if (status.prSessionExpired) WarnAmber.copy(alpha = 0.7f)
                            else PrSocialBlue.copy(alpha = 0.45f),
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Public,
                                    contentDescription = null,
                                    tint = PrSocialBlue,
                                    modifier = Modifier.size(18.dp),
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "PR.SOCIAL · Connexion ou cookie",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = TextPrimary,
                                    )
                                    Text(
                                        text = if (status.prSessionExpired) {
                                            "Session expirée : reconnectez-vous normalement ou recollez le cookie."
                                        } else {
                                            "Connectez-vous normalement dans ${slot.shortLabel} ou collez un cookie (optionnel)."
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (status.prSessionExpired) WarnAmber else TextSecondary,
                                    )
                                }
                            }

                            Button(
                                onClick = { onOpenMultiSlotLogin(slot, SiteTarget.PR_SOCIAL) },
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = PrSocialBlue,
                                    contentColor = TextPrimary,
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("slot_${slot.id.lowercase()}_pr_login_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.Login,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "Se connecter normalement sur PR.SOCIAL",
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }

                            OutlinedTextField(
                                value = prInput,
                                onValueChange = setPrInput,
                                label = { Text("Optionnel : coller le cookie PR.SOCIAL") },
                                minLines = 2,
                                maxLines = 4,
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = PrSocialBlue,
                                    unfocusedBorderColor = ObsidianBorder,
                                    focusedTextColor = TextPrimary,
                                    unfocusedTextColor = TextPrimary,
                                    focusedLabelColor = PrSocialBlue,
                                    unfocusedLabelColor = TextSecondary,
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("slot_${slot.id.lowercase()}_pr_input"),
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedButton(
                                    onClick = { clipboard.getText()?.text?.let(setPrInput) },
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, ObsidianBorder),
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("slot_${slot.id.lowercase()}_pr_paste"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.ContentPaste,
                                        contentDescription = "Coller",
                                        tint = TextSecondary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text("Coller", color = TextPrimary)
                                }

                                Button(
                                    onClick = {
                                        onSetMultiSlotCookie(slot, SiteTarget.PR_SOCIAL, prInput)
                                        setPrInput("")
                                    },
                                    enabled = prInput.isNotBlank(),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = PrSocialBlue,
                                        contentColor = TextPrimary,
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("slot_${slot.id.lowercase()}_pr_save"),
                                ) {
                                    Text(
                                        text = if (status.prSessionExpired || status.isPrConnected) {
                                            "Recoller cookie PR.SOCIAL"
                                        } else {
                                            "Enregistrer cookie PR.SOCIAL"
                                        },
                                        style = MaterialTheme.typography.labelLarge,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }

                // 1b) PR.SOCIAL Gmail email verification URL (Multi-compte ONLY)
                item {
                    Surface(
                        color = ObsidianBg,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, EmeraldPrimary.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.MarkEmailRead,
                                    contentDescription = null,
                                    tint = EmeraldText,
                                    modifier = Modifier.size(18.dp),
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Vérification email PR.SOCIAL (Gmail)",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = TextPrimary,
                                    )
                                    Text(
                                        text = "Si PR.SOCIAL demande de vérifier votre boîte Gmail à l'inscription, collez ici le lien reçu pour l'ouvrir uniquement dans ${slot.shortLabel}.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextSecondary,
                                    )
                                }
                            }

                            OutlinedTextField(
                                value = verifyUrlInput,
                                onValueChange = setVerifyUrlInput,
                                label = { Text("URL de vérification PR.SOCIAL") },
                                placeholder = { Text("https://pr.social/...") },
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
                                    .testTag("slot_${slot.id.lowercase()}_verify_url_input"),
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedButton(
                                    onClick = { clipboard.getText()?.text?.let(setVerifyUrlInput) },
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, ObsidianBorder),
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("slot_${slot.id.lowercase()}_verify_url_paste"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.ContentPaste,
                                        contentDescription = "Coller le lien de vérification",
                                        tint = TextSecondary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text("Coller", color = TextPrimary)
                                }

                                Button(
                                    onClick = {
                                        onOpenMultiSlotVerificationUrl(slot, verifyUrlInput)
                                        setVerifyUrlInput("")
                                    },
                                    enabled = verifyUrlInput.isNotBlank(),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = EmeraldPrimary,
                                        contentColor = EmeraldOnPrimary,
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("slot_${slot.id.lowercase()}_verify_url_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = "Ouvrir dans ${slot.shortLabel}",
                                        style = MaterialTheme.typography.labelLarge,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }

                // 2) Instagram associé à ce navigateur
                item {
                    Surface(
                        color = ObsidianBg,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(
                            1.dp,
                            if (status.igSessionExpired) WarnAmber.copy(alpha = 0.7f)
                            else InstagramMagenta.copy(alpha = 0.45f),
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.PhotoCamera,
                                    contentDescription = null,
                                    tint = InstagramMagenta,
                                    modifier = Modifier.size(18.dp),
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Instagram · Compte associé (${slot.shortLabel})",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = TextPrimary,
                                    )
                                    Text(
                                        text = if (status.igSessionExpired) {
                                            "Session expirée : reconnectez-vous normalement ou recollez le cookie."
                                        } else {
                                            "Connectez-vous normalement dans ${slot.shortLabel} ou collez un cookie (optionnel)."
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (status.igSessionExpired) WarnAmber else TextSecondary,
                                    )
                                }
                            }

                            Button(
                                onClick = { onOpenMultiSlotLogin(slot, SiteTarget.INSTAGRAM) },
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = InstagramMagenta,
                                    contentColor = TextPrimary,
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("slot_${slot.id.lowercase()}_ig_login_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.Login,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "Se connecter normalement sur Instagram",
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }

                            OutlinedTextField(
                                value = igInput,
                                onValueChange = setIgInput,
                                label = { Text("Optionnel : coller le cookie Instagram") },
                                minLines = 2,
                                maxLines = 4,
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = InstagramMagenta,
                                    unfocusedBorderColor = ObsidianBorder,
                                    focusedTextColor = TextPrimary,
                                    unfocusedTextColor = TextPrimary,
                                    focusedLabelColor = InstagramMagenta,
                                    unfocusedLabelColor = TextSecondary,
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("slot_${slot.id.lowercase()}_ig_input"),
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedButton(
                                    onClick = { clipboard.getText()?.text?.let(setIgInput) },
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, ObsidianBorder),
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("slot_${slot.id.lowercase()}_ig_paste"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.ContentPaste,
                                        contentDescription = "Coller",
                                        tint = TextSecondary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text("Coller", color = TextPrimary)
                                }

                                Button(
                                    onClick = {
                                        onSetMultiSlotCookie(slot, SiteTarget.INSTAGRAM, igInput)
                                        setIgInput("")
                                    },
                                    enabled = igInput.isNotBlank(),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = InstagramMagenta,
                                        contentColor = TextPrimary,
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("slot_${slot.id.lowercase()}_ig_save"),
                                ) {
                                    Text(
                                        text = if (status.igSessionExpired || status.isIgConnected) {
                                            "Recoller cookie Instagram"
                                        } else {
                                            "Enregistrer cookie Instagram"
                                        },
                                        style = MaterialTheme.typography.labelLarge,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }

                // Bottom Slot Controls: Démarrer / Arrêter | Activer | Vider
                item {
                    val slotRunning = runningSlots.contains(slot)
                    val slotState = slotRunnerStates[slot]
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                if (slotRunning) {
                                    onToggleSlotRunner(slot)
                                } else {
                                    onStartSlot(slot)
                                }
                            },
                            enabled = status.isReady || slotRunning,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (slotRunning) BlockedRose else EmeraldPrimary,
                                contentColor = if (slotRunning) TextPrimary else EmeraldOnPrimary,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("slot_${slot.id.lowercase()}_start_button"),
                        ) {
                            Icon(
                                imageVector = if (slotRunning) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = when {
                                    slotRunning -> "Arrêter ${slot.shortLabel} (${slotState?.completedInSession ?: 0}/${slotState?.maxTasksPerSession ?: 45})"
                                    status.isReady -> "Démarrer ${slot.shortLabel} en parallèle"
                                    else -> "Connectez PR.SOCIAL + Instagram pour démarrer"
                                },
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedButton(
                                onClick = {
                                    onSelectSlot(slot)
                                    onDismiss()
                                },
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, RoyaleGold.copy(alpha = 0.55f)),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("slot_${slot.id.lowercase()}_activate_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.SwapHoriz,
                                    contentDescription = null,
                                    tint = RoyaleGoldBright,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = if (activeBrowserSlot == slot) "Déjà actif" else "Basculer dessus",
                                    color = TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }

                            OutlinedButton(
                                onClick = { onClearMultiSlot(slot) },
                                enabled = status.hasAnyData,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, BlockedRose.copy(alpha = 0.55f)),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("slot_${slot.id.lowercase()}_clear_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.DeleteOutline,
                                    contentDescription = "Vider ${slot.shortLabel}",
                                    tint = BlockedRose,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("Vider", color = BlockedRose)
                            }
                        }
                    }
                }
            } else {
                // Compte Principal (Accueil) Tab inside sheet
                val principalStatus = slotStatuses[BrowserSlot.PRINCIPAL] ?: BrowserSlotStatus(BrowserSlot.PRINCIPAL)
                item {
                    Surface(
                        color = ObsidianBg,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(
                            1.dp,
                            if (principalStatus.isReady) EmeraldPrimary.copy(alpha = 0.5f) else ObsidianBorder,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = "Compte Principal (Accueil)",
                                style = MaterialTheme.typography.titleSmall,
                                color = TextPrimary,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = "C'est le compte connecté en premier depuis l'écran d'accueil. Ses données sont séparées des deux navigateurs multi-compte.",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                SlotSiteStatusBadge(
                                    label = "PR.SOCIAL",
                                    connected = principalStatus.isPrConnected,
                                    expired = false,
                                    cookieCount = principalStatus.prCookieCount,
                                    accent = PrSocialBlue,
                                    modifier = Modifier.weight(1f),
                                )
                                SlotSiteStatusBadge(
                                    label = "Instagram",
                                    connected = principalStatus.isIgConnected,
                                    expired = false,
                                    cookieCount = principalStatus.igCookieCount,
                                    accent = InstagramMagenta,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        onSelectSlot(BrowserSlot.PRINCIPAL)
                                        onDismiss()
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, RoyaleGold.copy(alpha = 0.55f)),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("slot_principal_activate_button"),
                                ) {
                                    Text(
                                        text = if (activeBrowserSlot == BrowserSlot.PRINCIPAL) "Principal actif" else "Revenir au Principal",
                                        color = TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                val principalRunning = runningSlots.contains(BrowserSlot.PRINCIPAL)
                                if (principalStatus.isReady || principalRunning) {
                                    Button(
                                        onClick = {
                                            if (principalRunning) {
                                                onToggleSlotRunner(BrowserSlot.PRINCIPAL)
                                            } else {
                                                onStartSlot(BrowserSlot.PRINCIPAL)
                                            }
                                        },
                                        shape = RoundedCornerShape(12.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = if (principalRunning) BlockedRose else EmeraldPrimary,
                                            contentColor = if (principalRunning) TextPrimary else EmeraldOnPrimary,
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("slot_principal_start_button"),
                                    ) {
                                        Icon(
                                            imageVector = if (principalRunning) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text(
                                            text = if (principalRunning) "Arrêter" else "Démarrer",
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Export / Quick cookie import for Principal
                item {
                    val accent = siteAccent(selectedPrincipalSite)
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
                            Text(
                                text = "Outils cookies du Compte Principal",
                                style = MaterialTheme.typography.titleSmall,
                                color = RoyaleGoldBright,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                SiteTarget.entries.forEach { site ->
                                    val selected = selectedPrincipalSite == site
                                    val sAccent = siteAccent(site)
                                    Surface(
                                        color = if (selected) sAccent.copy(alpha = 0.22f) else ObsidianSurfaceElevated,
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(1.dp, if (selected) sAccent else ObsidianBorder),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable { selectedPrincipalSite = site }
                                            .testTag("cookie_site_${site.name.lowercase()}"),
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(
                                                text = site.displayName,
                                                style = MaterialTheme.typography.labelLarge,
                                                color = if (selected) TextPrimary else TextSecondary,
                                                maxLines = 1,
                                            )
                                        }
                                    }
                                }
                            }
                            OutlinedButton(
                                onClick = {
                                    onExportSiteCookies(selectedPrincipalSite) { exported ->
                                        clipboard.setText(AnnotatedString(exported))
                                    }
                                },
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, accent.copy(alpha = 0.6f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("cookie_export_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.ContentCopy,
                                    contentDescription = null,
                                    tint = accent,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "Copier cookies actuels (${selectedPrincipalSite.displayName})",
                                    color = TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            OutlinedTextField(
                                value = principalLabel,
                                onValueChange = { principalLabel = it },
                                label = { Text("Nom du profil (optionnel)") },
                                singleLine = true,
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = accent,
                                    unfocusedBorderColor = ObsidianBorder,
                                    focusedTextColor = TextPrimary,
                                    unfocusedTextColor = TextPrimary,
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("cookie_label_input"),
                            )
                            OutlinedTextField(
                                value = principalRawCookie,
                                onValueChange = { principalRawCookie = it },
                                label = { Text("Coller cookie (${selectedPrincipalSite.displayName})") },
                                minLines = 2,
                                maxLines = 4,
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = accent,
                                    unfocusedBorderColor = ObsidianBorder,
                                    focusedTextColor = TextPrimary,
                                    unfocusedTextColor = TextPrimary,
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("cookie_payload_input"),
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedButton(
                                    onClick = { clipboard.getText()?.text?.let { principalRawCookie = it } },
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, ObsidianBorder),
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("cookie_paste_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.ContentPaste,
                                        contentDescription = "Coller",
                                        tint = TextSecondary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text("Coller", color = TextPrimary)
                                }
                                Button(
                                    onClick = {
                                        onImportAndConnectCookie(
                                            selectedPrincipalSite,
                                            principalLabel,
                                            principalRawCookie,
                                            true,
                                        )
                                        principalRawCookie = ""
                                        principalLabel = ""
                                    },
                                    enabled = principalRawCookie.isNotBlank(),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = EmeraldPrimary,
                                        contentColor = EmeraldOnPrimary,
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("cookie_connect_button"),
                                ) {
                                    Text("Appliquer", style = MaterialTheme.typography.labelLarge)
                                }
                            }
                        }
                    }
                }

                if (profiles.isNotEmpty()) {
                    item {
                        Text(
                            text = "Profils sauvegardés (${profiles.size})",
                            style = MaterialTheme.typography.titleSmall,
                            color = RoyaleGold,
                        )
                    }
                    items(profiles, key = { it.id }) { profile ->
                        val pAccent = siteAccent(profile.site)
                        Surface(
                            color = ObsidianBg,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, ObsidianBorder),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = profile.label,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = "${profile.site.displayName} · ${profile.cookieCount} cookie(s)",
                                        fontFamily = JetBrainsMonoFontFamily,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = pAccent,
                                    )
                                }
                                Button(
                                    onClick = { onActivateProfile(profile) },
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = EmeraldContainer,
                                        contentColor = EmeraldText,
                                    ),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("cookie_switch_${profile.id}"),
                                ) {
                                    Text("Activer", style = MaterialTheme.typography.labelMedium)
                                }
                                IconButton(
                                    onClick = { onDeleteProfile(profile.id) },
                                    modifier = Modifier.testTag("cookie_delete_${profile.id}"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.DeleteOutline,
                                        contentDescription = "Supprimer",
                                        tint = BlockedRose,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SlotSiteStatusBadge(
    label: String,
    connected: Boolean,
    expired: Boolean,
    cookieCount: Int,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    val bgColor = when {
        expired -> WarnAmberContainer
        connected -> EmeraldContainer
        else -> ObsidianSurfaceElevated
    }
    val borderColor = when {
        expired -> WarnAmber.copy(alpha = 0.65f)
        connected -> EmeraldPrimary.copy(alpha = 0.55f)
        else -> ObsidianBorder
    }
    val fgColor = when {
        expired -> WarnAmber
        connected -> EmeraldText
        else -> TextTertiary
    }
    Surface(
        color = bgColor,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = when {
                    expired -> Icons.Filled.Warning
                    connected -> Icons.Filled.CheckCircle
                    else -> Icons.Filled.Key
                },
                contentDescription = null,
                tint = if (!connected && !expired) accent else fgColor,
                modifier = Modifier.size(16.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = TextPrimary,
                    maxLines = 1,
                )
                Text(
                    text = when {
                        expired -> "Expiré · À recoller"
                        connected -> "Prêt ($cookieCount)"
                        else -> "Manquant"
                    },
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 10.sp,
                    color = fgColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private fun siteAccent(site: SiteTarget): Color = when (site) {
    SiteTarget.PR_SOCIAL -> PrSocialBlue
    SiteTarget.INSTAGRAM -> InstagramMagenta
    SiteTarget.TIKTOK -> TikTokCyan
}
