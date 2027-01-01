package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import android.os.Build
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.ExecutionLogEntity
import com.example.domain.DomainWhitelist
import com.example.domain.SiteTarget
import com.example.ui.LogFilter
import com.example.ui.MainUiState
import com.example.ui.components.BubbleCapabilities
import com.example.ui.components.PrSryMiniBadge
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
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.ui.theme.TikTokCyan
import com.example.ui.theme.WarnAmber
import com.example.ui.theme.WarnAmberContainer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ConsoleAndAccountsScreen(
    uiState: MainUiState,
    logs: List<ExecutionLogEntity>,
    isIgnoringBatteryOptimizations: Boolean = true,
    onFilterChange: (LogFilter) -> Unit,
    onClearLogs: () -> Unit,
    onReconnectSite: (SiteTarget) -> Unit,
    onOpenCookieManager: (SiteTarget) -> Unit = {},
    onOpenMultiProcessSheet: () -> Unit = {},
    onToggleBubbleEnabled: (Boolean) -> Unit,
    onToggleBubbleForceClassic: (Boolean) -> Unit,
    onOpenBatterySettings: () -> Unit = {},
    onRequestDisconnectAll: () -> Unit,
    onDismissDisconnectDialog: () -> Unit,
    onConfirmDisconnectAll: () -> Unit,
) {
    val filteredLogs = remember(logs, uiState.logFilter) {
        when (uiState.logFilter) {
            LogFilter.ALL -> logs
            LogFilter.SCRIPTS -> logs.filter { it.level == "LOG" || it.level == "INFO" }
            LogFilter.ERRORS -> logs.filter { it.level == "ERROR" || it.level == "WARN" }
            LogFilter.BLOCKED -> logs.filter { it.level == "BLOCKED" }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg),
    ) {
        Surface(
            color = ObsidianSurface,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = stringResource(R.string.console_title),
                                style = MaterialTheme.typography.headlineMedium,
                                color = TextPrimary,
                            )
                            Spacer(Modifier.width(8.dp))
                            PrSryMiniBadge()
                        }
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = stringResource(R.string.console_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                        )
                    }
                    IconButton(
                        onClick = onClearLogs,
                        modifier = Modifier.testTag("clear_logs_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DeleteSweep,
                            contentDescription = stringResource(R.string.console_clear),
                            tint = TextSecondary,
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    Color.Transparent,
                                    RoyaleGold.copy(alpha = 0.45f),
                                    EmeraldPrimary.copy(alpha = 0.50f),
                                    Color.Transparent,
                                ),
                            ),
                        ),
                )
            }
        }

        LazyColumn(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            // Accounts & Whitelist Section
            item {
                Surface(
                    color = ObsidianSurface,
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, ObsidianBorder),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Filled.Shield,
                                contentDescription = null,
                                tint = EmeraldPrimary,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.accounts_section_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary,
                            )
                        }

                        Spacer(Modifier.height(10.dp))

                        AccountStatusRow(
                            label = "PR.SOCIAL",
                            domain = "pr.social",
                            accent = PrSocialBlue,
                            connected = uiState.isPrSocialConnected,
                            onReconnect = { onReconnectSite(SiteTarget.PR_SOCIAL) },
                        )
                        Spacer(Modifier.height(8.dp))
                        AccountStatusRow(
                            label = "Instagram",
                            domain = "instagram.com",
                            accent = InstagramMagenta,
                            connected = uiState.isInstagramConnected,
                            onReconnect = { onReconnectSite(SiteTarget.INSTAGRAM) },
                        )

                        Spacer(Modifier.height(12.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Lock,
                                contentDescription = null,
                                tint = EmeraldPrimary,
                                modifier = Modifier.size(13.dp),
                            )
                            Text(
                                text = "${stringResource(R.string.whitelist_label)} : ${
                                    DomainWhitelist.allowedDomainList.joinToString(", ")
                                } (HTTPS)",
                                style = MaterialTheme.typography.labelSmall,
                                color = EmeraldText,
                                modifier = Modifier.weight(1f),
                            )
                        }

                        Spacer(Modifier.height(12.dp))

                        OutlinedButton(
                            onClick = { onOpenCookieManager(SiteTarget.INSTAGRAM) },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, RoyaleGold.copy(alpha = 0.55f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("console_cookie_manager_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Key,
                                contentDescription = null,
                                tint = RoyaleGold,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Connexion avec cookies",
                                style = MaterialTheme.typography.labelLarge,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        Spacer(Modifier.height(10.dp))

                        OutlinedButton(
                            onClick = onOpenMultiProcessSheet,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, EmeraldPrimary.copy(alpha = 0.55f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("console_multiprocess_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Lock,
                                contentDescription = null,
                                tint = EmeraldPrimary,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Multi-Comptes isolés (:wb1–:wb4)",
                                style = MaterialTheme.typography.labelLarge,
                                color = EmeraldText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        Spacer(Modifier.height(10.dp))

                        OutlinedButton(
                            onClick = onRequestDisconnectAll,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, BlockedRose.copy(alpha = 0.5f)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = BlockedRose),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("disconnect_all_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Logout,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.action_disconnect_all),
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                }
            }

            // Floating Bubble Settings Card
            item {
                val modeBadge = BubbleCapabilities.rendererBadgeLabel(uiState.bubbleForceClassic)
                val supportsGlass = BubbleCapabilities.isAndroid10OrAbove
                Surface(
                    color = ObsidianSurface,
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, ObsidianBorder),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Bulle flottante rapide",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = TextPrimary,
                                )
                                Text(
                                    text = "$modeBadge · Android ${Build.VERSION.RELEASE}",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (BubbleCapabilities.effectiveLiquidGlass(uiState.bubbleForceClassic)) {
                                        EmeraldText
                                    } else TextSecondary,
                                )
                            }
                            Switch(
                                checked = uiState.bubbleEnabled,
                                onCheckedChange = onToggleBubbleEnabled,
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = EmeraldOnPrimary,
                                    checkedTrackColor = EmeraldPrimary,
                                ),
                                modifier = Modifier.testTag("switch_bubble_enabled"),
                            )
                        }
                        if (supportsGlass) {
                            Spacer(Modifier.height(6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "Mode bulle classique",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary,
                                    modifier = Modifier.weight(1f),
                                )
                                Switch(
                                    checked = uiState.bubbleForceClassic,
                                    onCheckedChange = onToggleBubbleForceClassic,
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = EmeraldOnPrimary,
                                        checkedTrackColor = EmeraldPrimary,
                                    ),
                                    modifier = Modifier.testTag("switch_bubble_classic"),
                                )
                            }
                        }
                    }
                }
            }

            // Compatibility & Background Execution Notice Card
            item {
                Surface(
                    color = ObsidianSurface,
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, ObsidianBorder),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Surface(
                                color = EmeraldContainer,
                                shape = CircleShape,
                            ) {
                                Text(
                                    text = "ANDROID 7.0+ (API 24)",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 10.sp,
                                    color = EmeraldText,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                )
                            }
                            Text(
                                text = "Appareil : API ${Build.VERSION.SDK_INT}",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary,
                            )
                        }
                        Text(
                            text = "Arrière-plan (écran verrouillé)",
                            style = MaterialTheme.typography.titleSmall,
                            color = TextPrimary,
                        )
                        Text(
                            text = "Lorsque PR SRY est lancé (cycles de 45 tâches suivis d'une pause de 25 min : 8 min scroll IG + 17 min repos), un service de premier plan avec notification persistante et verrou CPU léger maintient l'exécution même écran verrouillé ou en changeant d'application.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                        )
                        if (!isIgnoringBatteryOptimizations) {
                            Spacer(Modifier.height(4.dp))
                            OutlinedButton(
                                onClick = onOpenBatterySettings,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, WarnAmber.copy(alpha = 0.65f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("console_battery_opt_button"),
                            ) {
                                Text(
                                    text = "Autoriser en mode veille (Batterie sans restriction)",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = WarnAmber,
                                )
                            }
                        } else {
                            Text(
                                text = stringResource(R.string.gate_battery_opt_ok),
                                style = MaterialTheme.typography.labelSmall,
                                color = EmeraldText,
                            )
                        }
                        Text(
                            text = "Limite matérielle : si le téléphone est complètement éteint (hors tension), Android ne peut exécuter aucune application.",
                            style = MaterialTheme.typography.labelSmall,
                            color = WarnAmber,
                        )
                    }
                }
            }

            // Filter Chips Row
            item {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(top = 4.dp),
                ) {
                    items(LogFilter.entries) { filter ->
                        val selected = uiState.logFilter == filter
                        Surface(
                            color = if (selected) EmeraldContainer else ObsidianSurface,
                            shape = CircleShape,
                            border = BorderStroke(
                                1.dp,
                                if (selected) EmeraldPrimary.copy(alpha = 0.65f) else ObsidianBorder,
                            ),
                            modifier = Modifier
                                .height(48.dp)
                                .clip(CircleShape)
                                .clickable { onFilterChange(filter) }
                                .testTag("filter_${filter.name.lowercase()}"),
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 16.dp),
                            ) {
                                Text(
                                    text = filter.label,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (selected) EmeraldText else TextSecondary,
                                )
                            }
                        }
                    }
                }
            }

            if (filteredLogs.isEmpty()) {
                item {
                    Surface(
                        color = ObsidianSurface,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, ObsidianBorder),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Terminal,
                                contentDescription = null,
                                tint = TextTertiary,
                                modifier = Modifier.size(28.dp),
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = stringResource(R.string.console_empty),
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary,
                            )
                        }
                    }
                }
            } else {
                items(filteredLogs, key = { it.id }) { log ->
                    LogEntryRow(log = log)
                }
            }

            item { Spacer(Modifier.height(12.dp)) }
        }
    }

    if (uiState.showDisconnectDialog) {
        AlertDialog(
            onDismissRequest = onDismissDisconnectDialog,
            containerColor = ObsidianSurfaceElevated,
            titleContentColor = TextPrimary,
            textContentColor = TextSecondary,
            title = { Text(stringResource(R.string.disconnect_dialog_title)) },
            text = { Text(stringResource(R.string.disconnect_dialog_body)) },
            confirmButton = {
                TextButton(onClick = onConfirmDisconnectAll) {
                    Text(
                        text = stringResource(R.string.action_confirm_disconnect),
                        color = BlockedRose,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissDisconnectDialog) {
                    Text(
                        text = stringResource(R.string.action_cancel),
                        color = TextSecondary,
                    )
                }
            },
        )
    }
}

@Composable
private fun AccountStatusRow(
    label: String,
    domain: String,
    accent: Color,
    connected: Boolean,
    onReconnect: () -> Unit,
) {
    Surface(
        color = ObsidianBg,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, ObsidianBorder),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(9.dp)
                    .clip(CircleShape)
                    .background(if (connected) EmeraldPrimary else accent),
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary,
                )
                Text(
                    text = domain,
                    fontFamily = JetBrainsMonoFontFamily,
                    style = MaterialTheme.typography.labelSmall,
                    color = accent,
                )
            }
            if (connected) {
                Icon(
                    imageVector = Icons.Filled.CheckCircle,
                    contentDescription = stringResource(R.string.status_connected),
                    tint = EmeraldPrimary,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(4.dp))
            }
            TextButton(
                onClick = onReconnect,
                modifier = Modifier.height(48.dp),
            ) {
                Text(
                    text = stringResource(R.string.action_reconnect),
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary,
                )
            }
        }
    }
}

@Composable
private fun LogEntryRow(log: ExecutionLogEntity) {
    val formatter = remember { SimpleDateFormat("HH:mm:ss", Locale.FRANCE) }
    val (badgeBg, badgeFg) = when (log.level) {
        "INFO" -> EmeraldContainer to EmeraldText
        "LOG" -> ObsidianSurfaceElevated to TextPrimary
        "WARN" -> WarnAmberContainer to WarnAmber
        "ERROR" -> BlockedRoseContainer to BlockedRose
        "BLOCKED" -> BlockedRoseContainer to BlockedRose
        else -> ObsidianSurfaceElevated to TextSecondary
    }

    Surface(
        color = ObsidianSurface,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(
            1.dp,
            if (log.level == "BLOCKED" || log.level == "ERROR") BlockedRose.copy(alpha = 0.35f)
            else ObsidianBorder,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Surface(color = badgeBg, shape = RoundedCornerShape(6.dp)) {
                    Text(
                        text = log.level,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 10.sp,
                        color = badgeFg,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
                Text(
                    text = "${log.source} • ${log.site}",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = formatter.format(Date(log.timestamp)),
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 10.sp,
                    color = TextTertiary,
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = log.message,
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = if (log.level == "BLOCKED" || log.level == "ERROR") BlockedRose else TextPrimary,
            )
        }
    }
}
