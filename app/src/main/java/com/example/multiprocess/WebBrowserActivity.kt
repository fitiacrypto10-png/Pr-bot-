package com.example.multiprocess

import android.os.Bundle
import android.os.Process
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.PrSryApplication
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
import com.example.ui.theme.PRScriptBrowserTheme
import com.example.ui.theme.PrSocialBlue
import com.example.ui.theme.RoyaleGold
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

/**
 * Isolated per-process browser Activity base class.
 * Moves the exact live PR.SOCIAL or Instagram WebView from `WebHost`'s hidden overlay
 * into this Activity without losing session, pausing ONLY this slot's bot.
 */
abstract class WebBrowserActivity : ComponentActivity() {

    abstract fun idx(): Int

    private lateinit var host: WebHost
    private var containerRef: FrameLayout? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val slot = idx()
        host = WebHost.get(this, slot)
        host.ensureInitialized()

        val initialSite = when (intent?.getStringExtra(IsolatedBotContract.EXTRA_INITIAL_SITE)) {
            SiteTarget.INSTAGRAM.name -> SiteTarget.INSTAGRAM
            else -> SiteTarget.PR_SOCIAL
        }
        val label = intent?.getStringExtra(IsolatedBotContract.EXTRA_LABEL)?.takeIf { it.isNotBlank() }
            ?: IsolatedBotContract.defaultLabelFor(slot)

        setContent {
            PRScriptBrowserTheme {
                IsolatedBrowserScreen(
                    slotIndex = slot,
                    label = label,
                    dataDirSuffix = host.currentDataDirSuffix(),
                    isolated = PrSryApplication.isDataDirIsolated,
                    pid = Process.myPid(),
                    initialSite = initialSite,
                    onContainerReady = { frame, site ->
                        containerRef = frame
                        host.attachToActivity(this, frame, site)
                    },
                    onSiteSelected = { site ->
                        containerRef?.let { host.switchActivitySite(this, it, site) }
                    },
                    onReload = { site -> host.reloadSite(site) },
                    onClearSlot = { host.clearAll() },
                    onCloseAndResume = { finish() },
                )
            }
        }
    }

    override fun onDestroy() {
        if (::host.isInitialized) {
            host.detachFromActivity()
        }
        containerRef = null
        super.onDestroy()
    }
}

class WebBrowser1 : WebBrowserActivity() { override fun idx(): Int = 1 }
class WebBrowser2 : WebBrowserActivity() { override fun idx(): Int = 2 }
class WebBrowser3 : WebBrowserActivity() { override fun idx(): Int = 3 }
class WebBrowser4 : WebBrowserActivity() { override fun idx(): Int = 4 }

@Composable
private fun IsolatedBrowserScreen(
    slotIndex: Int,
    label: String,
    dataDirSuffix: String,
    isolated: Boolean,
    pid: Int,
    initialSite: SiteTarget,
    onContainerReady: (FrameLayout, SiteTarget) -> Unit,
    onSiteSelected: (SiteTarget) -> Unit,
    onReload: (SiteTarget) -> Unit,
    onClearSlot: () -> Unit,
    onCloseAndResume: () -> Unit,
) {
    var activeSite by remember { mutableStateOf(initialSite) }
    var showClearDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        // Top control bar
        Surface(
            color = ObsidianSurface,
            border = BorderStroke(1.dp, ObsidianBorder),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = onCloseAndResume,
                        modifier = Modifier.testTag("wb_close_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Fermer et reprendre",
                            tint = TextPrimary,
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.titleSmall,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Lock,
                                contentDescription = null,
                                tint = if (isolated) EmeraldPrimary else RoyaleGold,
                                modifier = Modifier.size(11.dp),
                            )
                            Text(
                                text = ":wb$slotIndex · $dataDirSuffix · PID $pid",
                                fontFamily = JetBrainsMonoFontFamily,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isolated) EmeraldText else RoyaleGold,
                                maxLines = 1,
                            )
                        }
                    }
                    IconButton(
                        onClick = { onReload(activeSite) },
                        modifier = Modifier.testTag("wb_reload_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = "Recharger",
                            tint = TextSecondary,
                        )
                    }
                    IconButton(
                        onClick = { showClearDialog = true },
                        modifier = Modifier.testTag("wb_clear_slot_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DeleteOutline,
                            contentDescription = "Vider ce compte",
                            tint = BlockedRose,
                        )
                    }
                }

                Spacer(Modifier.height(4.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SiteTabChip(
                        label = "PR.SOCIAL",
                        selected = activeSite == SiteTarget.PR_SOCIAL,
                        accent = PrSocialBlue,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("wb_tab_pr"),
                        onClick = {
                            activeSite = SiteTarget.PR_SOCIAL
                            onSiteSelected(SiteTarget.PR_SOCIAL)
                        },
                    )
                    SiteTabChip(
                        label = "Instagram",
                        selected = activeSite == SiteTarget.INSTAGRAM,
                        accent = InstagramMagenta,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("wb_tab_ig"),
                        onClick = {
                            activeSite = SiteTarget.INSTAGRAM
                            onSiteSelected(SiteTarget.INSTAGRAM)
                        },
                    )
                }
            }
        }

        // Live WebView container (no reload when attaching/detaching!)
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            AndroidView(
                factory = { ctx ->
                    FrameLayout(ctx).also { frame ->
                        onContainerReady(frame, activeSite)
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
        }

        // Bottom return bar
        Surface(
            color = ObsidianSurface,
            border = BorderStroke(1.dp, ObsidianBorder),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    color = EmeraldContainer,
                    shape = RoundedCornerShape(8.dp),
                ) {
                    Text(
                        text = if (isolated) "Isolé" else "API < 28",
                        style = MaterialTheme.typography.labelSmall,
                        color = EmeraldText,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
                Text(
                    text = "Bot en pause sur ce compte uniquement.",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Button(
                    onClick = onCloseAndResume,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = EmeraldPrimary,
                        contentColor = EmeraldOnPrimary,
                    ),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("wb_resume_close_button"),
                ) {
                    Text(
                        text = "Reprendre",
                        fontWeight = FontWeight.SemiBold,
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
        }
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            containerColor = ObsidianSurface,
            title = { Text("Vider $label ?", color = TextPrimary) },
            text = {
                Text(
                    "Seuls les cookies, le stockage et le cache du processus :wb$slotIndex ($dataDirSuffix) seront effacés. Les 3 autres comptes ne seront pas touchés.",
                    color = TextSecondary,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showClearDialog = false
                        onClearSlot()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = BlockedRose),
                ) {
                    Text("Vider ce compte")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) {
                    Text("Annuler", color = TextSecondary)
                }
            },
        )
    }
}

@Composable
private fun SiteTabChip(
    label: String,
    selected: Boolean,
    accent: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        color = if (selected) accent.copy(alpha = 0.22f) else ObsidianSurfaceElevated,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, if (selected) accent else ObsidianBorder),
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (selected) TextPrimary else TextSecondary,
                )
            }
        }
    }
}
