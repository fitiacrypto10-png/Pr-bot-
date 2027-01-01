package com.example.ui.components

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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Key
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.SavedCookieProfile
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
import com.example.ui.theme.RoyaleGoldBright
import com.example.ui.theme.RoyaleGoldContainer
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.ui.theme.TikTokCyan

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CookieManagerSheet(
    initialSite: SiteTarget = SiteTarget.INSTAGRAM,
    isPrConnected: Boolean = false,
    isIgConnected: Boolean = false,
    isTtConnected: Boolean = false,
    profiles: List<SavedCookieProfile>,
    onExportSiteCookies: (SiteTarget, (String) -> Unit) -> Unit,
    onImportAndConnectCookie: (SiteTarget, String, String, Boolean) -> Unit,
    onActivateProfile: (SavedCookieProfile) -> Unit,
    onDeleteProfile: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val clipboard = LocalClipboardManager.current

    val allowedSites = remember { listOf(SiteTarget.PR_SOCIAL, SiteTarget.INSTAGRAM) }
    val visibleProfiles = remember(profiles) { profiles.filter { it.site != SiteTarget.TIKTOK } }
    var selectedSite by remember(initialSite) {
        mutableStateOf(if (initialSite == SiteTarget.TIKTOK) SiteTarget.INSTAGRAM else initialSite)
    }
    var profileLabel by remember { mutableStateOf("") }
    var rawCookie by remember { mutableStateOf("") }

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
                            text = "Connexion avec cookies",
                            style = MaterialTheme.typography.titleLarge,
                            color = TextPrimary,
                        )
                        Text(
                            text = "Si la connexion normale ne marche pas, collez vos cookies PR.SOCIAL ou Instagram.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                        )
                    }
                }
            }

            // Current account connection status
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SiteCookieStatusBadge(
                        label = "PR.SOCIAL",
                        connected = isPrConnected,
                        accent = PrSocialBlue,
                        modifier = Modifier.weight(1f),
                    )
                    SiteCookieStatusBadge(
                        label = "Instagram",
                        connected = isIgConnected,
                        accent = InstagramMagenta,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            // Import / Export Cookie Tools
            item {
                val accent = siteAccent(selectedSite)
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
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            allowedSites.forEach { site ->
                                val selected = selectedSite == site
                                val sAccent = siteAccent(site)
                                Surface(
                                    color = if (selected) sAccent.copy(alpha = 0.22f) else ObsidianSurfaceElevated,
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, if (selected) sAccent else ObsidianBorder),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { selectedSite = site }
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
                                onExportSiteCookies(selectedSite) { exported ->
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
                                text = "Copier cookies actuels (${selectedSite.displayName})",
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        OutlinedTextField(
                            value = profileLabel,
                            onValueChange = { profileLabel = it },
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
                            value = rawCookie,
                            onValueChange = { rawCookie = it },
                            label = { Text("Coller cookie (${selectedSite.displayName})") },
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
                                onClick = { clipboard.getText()?.text?.let { rawCookie = it } },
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
                                        selectedSite,
                                        profileLabel,
                                        rawCookie,
                                        true,
                                    )
                                    rawCookie = ""
                                    profileLabel = ""
                                },
                                enabled = rawCookie.isNotBlank(),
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
                                Text("Connecter", style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }
            }

            if (visibleProfiles.isNotEmpty()) {
                item {
                    Text(
                        text = "Cookies enregistrés (${visibleProfiles.size})",
                        style = MaterialTheme.typography.titleSmall,
                        color = RoyaleGold,
                    )
                }
                items(visibleProfiles, key = { it.id }) { profile ->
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

@Composable
private fun SiteCookieStatusBadge(
    label: String,
    connected: Boolean,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    val bgColor = if (connected) EmeraldContainer else ObsidianSurfaceElevated
    val borderColor = if (connected) EmeraldPrimary.copy(alpha = 0.55f) else ObsidianBorder
    val fgColor = if (connected) EmeraldText else TextTertiary

    Surface(
        color = bgColor,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(
                imageVector = if (connected) Icons.Filled.CheckCircle else Icons.Filled.Key,
                contentDescription = null,
                tint = if (connected) fgColor else accent,
                modifier = Modifier.size(15.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = if (connected) "Prêt" else "Non relié",
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 9.sp,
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
