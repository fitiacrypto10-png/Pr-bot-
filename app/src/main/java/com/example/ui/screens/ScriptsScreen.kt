package com.example.ui.screens

import com.example.BuildConfig
import android.app.Activity
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SystemUpdateAlt
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.browser.AdminSecurity
import com.example.data.ScriptEntity
import com.example.domain.ScriptTarget
import com.example.service.CreatorLinks
import com.example.ui.components.PrSryMiniBadge
import kotlinx.coroutines.delay
import com.example.ui.theme.BlockedRose
import com.example.ui.theme.BlockedRoseContainer
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldOnPrimary
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.EmeraldText
import com.example.ui.theme.InstagramContainer
import com.example.ui.theme.InstagramMagenta
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianSurfaceElevated
import com.example.ui.theme.PrSocialBlue
import com.example.ui.theme.PrSocialBlueContainer
import com.example.ui.theme.RoyaleGold
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.ui.theme.TikTokContainer
import com.example.ui.theme.TikTokCyan
import com.example.ui.theme.WarnAmber
import com.example.ui.theme.WarnAmberContainer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ScriptsScreen(
    scripts: List<ScriptEntity>,
    isAdminUnlocked: Boolean,
    updateFeedUrl: String,
    domScriptsPaused: Boolean = true,
    onToggleDomScriptsPaused: (Boolean) -> Unit = {},
    autoUpdatePaused: Boolean = false,
    onToggleAutoUpdatePaused: (Boolean) -> Unit = {},
    onUnlockAdmin: (String) -> Boolean,
    onLockAdmin: () -> Unit,
    onSaveUpdateFeedUrl: (String) -> Boolean,
    onCreateNew: (prefillCode: String) -> Unit,
    onEdit: (ScriptEntity) -> Unit,
    onRun: (ScriptEntity) -> Unit,
    onToggleEnabled: (ScriptEntity) -> Unit,
    onDuplicate: (ScriptEntity) -> Unit,
    onDelete: (ScriptEntity) -> Unit,
    onShowMessage: (String) -> Unit,
) {
    val context = LocalContext.current
    var pendingDeleteScript by remember { mutableStateOf<ScriptEntity?>(null) }
    var showUpdateConfigDialog by remember { mutableStateOf(false) }

    // Block screenshots & screen recordings while viewing/editing protected scripts
    DisposableEffect(isAdminUnlocked, context) {
        val window = (context as? Activity)?.window
        if (isAdminUnlocked && window != null) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        onDispose {
            if (isAdminUnlocked && window != null) {
                window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
        }
    }

    if (!isAdminUnlocked) {
        AdminScriptsLockView(
            onUnlockAdmin = onUnlockAdmin,
            onContactCreator = {
                try {
                    context.startActivity(
                        Intent(Intent.ACTION_VIEW, Uri.parse(CreatorLinks.FACEBOOK_URL)).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                    )
                } catch (_: Exception) {
                    onShowMessage("Impossible d'ouvrir le lien du créateur")
                }
            },
        )
        return
    }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri != null) {
            val content = readTextFromUri(context, uri)
            if (content != null) {
                onCreateNew(content)
            } else {
                onShowMessage("Impossible de lire le fichier sélectionné")
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg),
    ) {
        // Header
        Surface(
            color = ObsidianSurface,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.scripts_title),
                            style = MaterialTheme.typography.headlineMedium,
                            color = TextPrimary,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(
                            onClick = { showUpdateConfigDialog = true },
                            modifier = Modifier.testTag("admin_update_config_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.SystemUpdateAlt,
                                contentDescription = "Configurer lien GitHub de mise à jour",
                                tint = EmeraldPrimary,
                                modifier = Modifier.size(21.dp),
                            )
                        }
                        IconButton(
                            onClick = onLockAdmin,
                            modifier = Modifier.testTag("admin_lock_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Lock,
                                contentDescription = stringResource(R.string.scripts_admin_lock_action),
                                tint = RoyaleGold,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                        PrSryMiniBadge()
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.scripts_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                    )
                    Spacer(Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onClick = { onCreateNew("") },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("new_script_button"),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = EmeraldPrimary,
                            contentColor = EmeraldOnPrimary,
                        ),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Add,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.scripts_new),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }

                    OutlinedButton(
                        onClick = {
                            filePicker.launch(arrayOf("text/*", "application/javascript", "application/json"))
                        },
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("import_script_button"),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, ObsidianBorder),
                        contentPadding = PaddingValues(horizontal = 14.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.FileOpen,
                            contentDescription = null,
                            tint = TextPrimary,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.scripts_import_file),
                            style = MaterialTheme.typography.labelLarge,
                            color = TextPrimary,
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))

                Surface(
                    color = if (domScriptsPaused) WarnAmberContainer.copy(alpha = 0.48f) else EmeraldContainer.copy(alpha = 0.55f),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(
                        1.dp,
                        if (domScriptsPaused) WarnAmber.copy(alpha = 0.55f) else EmeraldPrimary.copy(alpha = 0.55f),
                    ),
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
                                text = if (domScriptsPaused) {
                                    "Scripts DOM en pause (isolés)"
                                } else {
                                    "Scripts DOM actifs (Principal + Multi IG)"
                                },
                                style = MaterialTheme.typography.titleSmall,
                                color = TextPrimary,
                            )
                            Text(
                                text = if (domScriptsPaused) {
                                    "Les scripts DOM sont suspendus."
                                } else {
                                    "Principal : scripts complets · Multi 1 & 2 : Python (lien/vérif) + scripts IG isolés."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Switch(
                            checked = domScriptsPaused,
                            onCheckedChange = onToggleDomScriptsPaused,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = ObsidianBg,
                                checkedTrackColor = WarnAmber,
                                uncheckedThumbColor = EmeraldOnPrimary,
                                uncheckedTrackColor = EmeraldPrimary,
                            ),
                            modifier = Modifier.testTag("scripts_pause_dom_switch"),
                        )
                    }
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

        if (scripts.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(EmeraldContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Code,
                            contentDescription = null,
                            tint = EmeraldPrimary,
                            modifier = Modifier.size(32.dp),
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = stringResource(R.string.scripts_empty_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = TextPrimary,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = stringResource(R.string.scripts_empty_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                    )
                }
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(scripts, key = { it.id }) { script ->
                    ScriptCard(
                        script = script,
                        onRun = { onRun(script) },
                        onEdit = { onEdit(script) },
                        onToggleEnabled = { onToggleEnabled(script) },
                        onDuplicate = { onDuplicate(script) },
                        onDelete = { pendingDeleteScript = script },
                    )
                }
                item { Spacer(Modifier.height(12.dp)) }
            }
        }
    }

    pendingDeleteScript?.let { script ->
        AlertDialog(
            onDismissRequest = { pendingDeleteScript = null },
            containerColor = ObsidianSurfaceElevated,
            titleContentColor = TextPrimary,
            textContentColor = TextSecondary,
            title = { Text(stringResource(R.string.delete_dialog_title)) },
            text = { Text(stringResource(R.string.delete_dialog_body, script.name)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDelete(script)
                        pendingDeleteScript = null
                    }
                ) {
                    Text(
                        text = stringResource(R.string.action_delete),
                        color = BlockedRose,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteScript = null }) {
                    Text(
                        text = stringResource(R.string.action_cancel),
                        color = TextSecondary,
                    )
                }
            },
        )
    }

    if (showUpdateConfigDialog) {
        var urlInput by remember(updateFeedUrl) { mutableStateOf(updateFeedUrl) }
        AlertDialog(
            onDismissRequest = { showUpdateConfigDialog = false },
            containerColor = ObsidianSurfaceElevated,
            titleContentColor = TextPrimary,
            textContentColor = TextSecondary,
            title = { Text("Source GitHub (Mises à jour)") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Version installée : v${BuildConfig.VERSION_NAME} (versionCode ${BuildConfig.VERSION_CODE}). Pour éviter que le lien ne se réaffiche après installation, augmentez versionCode dans la nouvelle APK et dans update.json.",
                        style = MaterialTheme.typography.bodySmall,
                        color = EmeraldText,
                    )
                    Text(
                        text = "Collez le lien GitHub de votre fichier update.json (lien blob ou raw.githubusercontent.com). Il doit contenir votre lien MediaFire.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                    )
                    OutlinedTextField(
                        value = urlInput,
                        onValueChange = { urlInput = it },
                        label = { Text("Lien GitHub update.json") },
                        placeholder = { Text("https://raw.githubusercontent.com/.../update.json") },
                        singleLine = true,
                        colors = editorFieldColors(),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("admin_update_url_input"),
                    )
                    Surface(
                        color = if (autoUpdatePaused) WarnAmberContainer.copy(alpha = 0.45f) else EmeraldContainer.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(
                            1.dp,
                            if (autoUpdatePaused) WarnAmber.copy(alpha = 0.55f) else EmeraldPrimary.copy(alpha = 0.55f),
                        ),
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
                                    text = "Mises à jour auto en pause",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = TextPrimary,
                                )
                                Text(
                                    text = if (autoUpdatePaused) {
                                        "Les anciennes versions restent accessibles sans blocage."
                                    } else {
                                        "Vérification automatique active au lancement."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary,
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Switch(
                                checked = autoUpdatePaused,
                                onCheckedChange = onToggleAutoUpdatePaused,
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = ObsidianBg,
                                    checkedTrackColor = WarnAmber,
                                    uncheckedThumbColor = EmeraldOnPrimary,
                                    uncheckedTrackColor = EmeraldPrimary,
                                ),
                                modifier = Modifier.testTag("admin_update_pause_switch"),
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (onSaveUpdateFeedUrl(urlInput)) {
                            showUpdateConfigDialog = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = EmeraldPrimary,
                        contentColor = EmeraldOnPrimary,
                    ),
                    modifier = Modifier.testTag("admin_update_url_save"),
                ) {
                    Text("Enregistrer & tester")
                }
            },
            dismissButton = {
                TextButton(onClick = { showUpdateConfigDialog = false }) {
                    Text(stringResource(R.string.action_cancel), color = TextSecondary)
                }
            },
        )
    }
}

@Composable
private fun AdminScriptsLockView(
    onUnlockAdmin: (String) -> Boolean,
    onContactCreator: () -> Unit,
) {
    var password by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var failedAttempts by remember { mutableIntStateOf(0) }
    var lockoutUntilMs by remember { mutableLongStateOf(0L) }
    var lockoutRemainingSec by remember { mutableIntStateOf(0) }

    LaunchedEffect(lockoutUntilMs) {
        while (lockoutUntilMs > System.currentTimeMillis()) {
            lockoutRemainingSec = ((lockoutUntilMs - System.currentTimeMillis() + 999L) / 1000L).toInt()
            delay(500L)
        }
        lockoutRemainingSec = 0
    }

    val wrongPasswordMsg = stringResource(R.string.scripts_admin_wrong_password)
    val submit: () -> Unit = {
        if (lockoutRemainingSec <= 0) {
            if (onUnlockAdmin(password)) {
                password = ""
                errorMessage = null
                failedAttempts = 0
            } else {
                failedAttempts++
                password = ""
                if (failedAttempts >= AdminSecurity.MAX_ATTEMPTS_BEFORE_LOCK) {
                    lockoutUntilMs = System.currentTimeMillis() + AdminSecurity.LOCKOUT_DURATION_MS
                    failedAttempts = 0
                    errorMessage = null
                } else {
                    errorMessage = wrongPasswordMsg
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(
                    Brush.linearGradient(
                        listOf(ObsidianSurfaceElevated, EmeraldContainer),
                    ),
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Filled.Lock,
                contentDescription = null,
                tint = RoyaleGold,
                modifier = Modifier.size(34.dp),
            )
        }

        Spacer(Modifier.height(18.dp))

        Text(
            text = stringResource(R.string.scripts_admin_lock_title),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = TextPrimary,
            textAlign = TextAlign.Center,
        )

        Spacer(Modifier.height(8.dp))

        Text(
            text = stringResource(R.string.scripts_admin_lock_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary,
            textAlign = TextAlign.Center,
        )

        Spacer(Modifier.height(24.dp))

        Surface(
            color = ObsidianSurface,
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.dp, ObsidianBorder),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                OutlinedTextField(
                    value = password,
                    onValueChange = {
                        password = it
                        errorMessage = null
                    },
                    label = { Text(stringResource(R.string.scripts_admin_password_label)) },
                    singleLine = true,
                    enabled = lockoutRemainingSec <= 0,
                    visualTransformation = if (passwordVisible) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                    trailingIcon = {
                        IconButton(
                            onClick = { passwordVisible = !passwordVisible },
                            modifier = Modifier.testTag("admin_password_visibility"),
                        ) {
                            Icon(
                                imageVector = if (passwordVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                contentDescription = if (passwordVisible) "Masquer le code" else "Afficher le code",
                                tint = TextSecondary,
                            )
                        }
                    },
                    colors = editorFieldColors(),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("admin_password_input"),
                )

                if (lockoutRemainingSec > 0) {
                    Text(
                        text = stringResource(R.string.scripts_admin_locked_out, lockoutRemainingSec),
                        style = MaterialTheme.typography.bodySmall,
                        color = WarnAmber,
                    )
                } else if (errorMessage != null) {
                    Text(
                        text = errorMessage.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = BlockedRose,
                    )
                }

                Button(
                    onClick = submit,
                    enabled = lockoutRemainingSec <= 0 && password.isNotEmpty(),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = EmeraldPrimary,
                        contentColor = EmeraldOnPrimary,
                        disabledContainerColor = ObsidianSurfaceElevated,
                        disabledContentColor = TextTertiary,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("admin_unlock_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.LockOpen,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.scripts_admin_unlock),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }

        Spacer(Modifier.height(18.dp))

        // Creator Copyright & Ownership Card
        Surface(
            color = ObsidianSurface,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, RoyaleGold.copy(alpha = 0.35f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Shield,
                        contentDescription = null,
                        tint = RoyaleGold,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = stringResource(R.string.creator_rights_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = RoyaleGold,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Text(
                    text = stringResource(R.string.creator_rights_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
                OutlinedButton(
                    onClick = onContactCreator,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, RoyaleGold.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("contact_creator_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.OpenInNew,
                        contentDescription = null,
                        tint = RoyaleGold,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.creator_rights_contact),
                        color = RoyaleGold,
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ScriptCard(
    script: ScriptEntity,
    onRun: () -> Unit,
    onEdit: () -> Unit,
    onToggleEnabled: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
) {
    val target = ScriptTarget.fromKey(script.targetSite)
    val (targetBg, targetFg) = when (target) {
        ScriptTarget.PR_SOCIAL -> PrSocialBlueContainer to PrSocialBlue
        ScriptTarget.INSTAGRAM -> InstagramContainer to InstagramMagenta
        ScriptTarget.TIKTOK -> TikTokContainer to TikTokCyan
        ScriptTarget.BOTH -> EmeraldContainer to EmeraldText
    }
    val formatter = remember { SimpleDateFormat("HH:mm", Locale.FRANCE) }

    Surface(
        color = ObsidianSurface,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, if (script.isEnabled) ObsidianBorder else ObsidianBg),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = script.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        SmallPill(text = target.displayLabel, bg = targetBg, fg = targetFg)
                        if (script.runOnPageLoad) {
                            SmallPill(text = "DÉMAR.", bg = WarnAmberContainer, fg = WarnAmber)
                        }
                        if (script.delayMs > 0) {
                            SmallPill(
                                text = "${script.delayMs}ms",
                                bg = ObsidianSurfaceElevated,
                                fg = TextSecondary,
                            )
                        }
                        script.lastStatus?.let { status ->
                            val isOk = status == "OK"
                            SmallPill(
                                text = if (script.lastRunAt != null) {
                                    "$status ${formatter.format(Date(script.lastRunAt))}"
                                } else status,
                                bg = if (isOk) EmeraldContainer else BlockedRoseContainer,
                                fg = if (isOk) EmeraldText else BlockedRose,
                            )
                        }
                    }
                }
                Switch(
                    checked = script.isEnabled,
                    onCheckedChange = { onToggleEnabled() },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = EmeraldOnPrimary,
                        checkedTrackColor = EmeraldPrimary,
                        uncheckedThumbColor = TextTertiary,
                        uncheckedTrackColor = ObsidianSurfaceElevated,
                    ),
                    modifier = Modifier.testTag("toggle_script_${script.id}"),
                )
            }

            Spacer(Modifier.height(10.dp))

            // Monospace Code Preview
            Surface(
                color = ObsidianBg,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, ObsidianBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onEdit),
            ) {
                Text(
                    text = script.code.lines().take(3).joinToString("\n").ifBlank { "// Code vide" },
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp,
                    color = TextSecondary,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(10.dp),
                )
            }

            Spacer(Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Button(
                    onClick = onRun,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = EmeraldPrimary,
                        contentColor = EmeraldOnPrimary,
                    ),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("run_script_${script.id}"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Exécuter",
                        style = MaterialTheme.typography.labelLarge,
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onEdit,
                        modifier = Modifier.testTag("edit_script_${script.id}"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Edit,
                            contentDescription = "Modifier",
                            tint = TextSecondary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    IconButton(
                        onClick = onDuplicate,
                        modifier = Modifier.testTag("duplicate_script_${script.id}"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ContentCopy,
                            contentDescription = stringResource(R.string.script_duplicate),
                            tint = TextSecondary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier.testTag("delete_script_${script.id}"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Delete,
                            contentDescription = stringResource(R.string.script_delete),
                            tint = BlockedRose,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SmallPill(text: String, bg: Color, fg: Color) {
    Surface(
        color = bg,
        shape = CircleShape,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = fg,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

@Composable
fun ScriptEditorModal(
    initialScript: ScriptEntity,
    onSave: (ScriptEntity, runAfterSave: Boolean) -> Unit,
    onDismiss: () -> Unit,
    onShowMessage: (String) -> Unit,
) {
    BackHandler(onBack = onDismiss)

    val context = LocalContext.current
    var name by remember(initialScript) { mutableStateOf(initialScript.name) }
    var target by remember(initialScript) { mutableStateOf(ScriptTarget.fromKey(initialScript.targetSite)) }
    var code by remember(initialScript) { mutableStateOf(initialScript.code) }
    var delayText by remember(initialScript) { mutableStateOf(initialScript.delayMs.toString()) }
    var runOnLoad by remember(initialScript) { mutableStateOf(initialScript.runOnPageLoad) }
    var isEnabled by remember(initialScript) { mutableStateOf(initialScript.isEnabled) }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri != null) {
            readTextFromUri(context, uri)?.let { content ->
                code = content
                onShowMessage("Fichier importé")
            }
        }
    }

    val isEditingExisting = initialScript.id != 0L
    val canSave = name.isNotBlank() && code.isNotBlank()

    fun buildEntity(): ScriptEntity = initialScript.copy(
        name = name.trim(),
        targetSite = target.storageKey,
        code = code,
        isEnabled = isEnabled,
        runOnPageLoad = runOnLoad,
        delayMs = delayText.toLongOrNull()?.coerceIn(0L, 30_000L) ?: 0L,
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
    ) {
        // Editor Header
        Surface(
            color = ObsidianSurface,
            border = BorderStroke(1.dp, ObsidianBorder),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("editor_close_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = stringResource(R.string.action_close),
                        tint = TextPrimary,
                    )
                }
                Text(
                    text = stringResource(
                        if (isEditingExisting) R.string.script_editor_edit_title
                        else R.string.script_editor_new_title
                    ),
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary,
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        val clipText = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()
                        if (!clipText.isNullOrBlank()) {
                            code = clipText
                            onShowMessage("Code collé depuis le presse-papiers")
                        } else {
                            onShowMessage("Presse-papiers vide")
                        }
                    },
                    modifier = Modifier.testTag("editor_paste_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.ContentPaste,
                        contentDescription = stringResource(R.string.scripts_paste_clipboard),
                        tint = EmeraldPrimary,
                    )
                }
                IconButton(
                    onClick = {
                        filePicker.launch(arrayOf("text/*", "application/javascript"))
                    },
                    modifier = Modifier.testTag("editor_import_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.FileOpen,
                        contentDescription = stringResource(R.string.scripts_import_file),
                        tint = TextSecondary,
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(R.string.script_field_name)) },
                placeholder = { Text(stringResource(R.string.script_field_name_hint)) },
                singleLine = true,
                colors = editorFieldColors(),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("editor_name_input"),
            )

            // Target Site Selector
            Column {
                Text(
                    text = stringResource(R.string.script_field_target),
                    style = MaterialTheme.typography.titleSmall,
                    color = TextSecondary,
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ScriptTarget.entries.forEach { option ->
                        val selected = target == option
                        val accent = when (option) {
                            ScriptTarget.PR_SOCIAL -> PrSocialBlue
                            ScriptTarget.INSTAGRAM -> InstagramMagenta
                            ScriptTarget.TIKTOK -> TikTokCyan
                            ScriptTarget.BOTH -> EmeraldPrimary
                        }
                        Surface(
                            color = if (selected) accent.copy(alpha = 0.2f) else ObsidianSurface,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, if (selected) accent else ObsidianBorder),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { target = option }
                                .testTag("target_${option.storageKey.lowercase()}"),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = option.displayLabel,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (selected) accent else TextSecondary,
                                )
                            }
                        }
                    }
                }
            }

            // Code Input
            OutlinedTextField(
                value = code,
                onValueChange = { code = it },
                label = { Text(stringResource(R.string.script_field_code)) },
                placeholder = {
                    Text(
                        text = stringResource(R.string.script_field_code_hint),
                        fontFamily = JetBrainsMonoFontFamily,
                    )
                },
                textStyle = TextStyle(
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = TextPrimary,
                ),
                minLines = 10,
                maxLines = 20,
                colors = editorFieldColors(),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("editor_code_input"),
            )

            OutlinedTextField(
                value = delayText,
                onValueChange = { delayText = it.filter { ch -> ch.isDigit() }.take(5) },
                label = { Text(stringResource(R.string.script_field_delay)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                colors = editorFieldColors(),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            )

            Surface(
                color = ObsidianSurface,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, ObsidianBorder),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.script_autorun_label),
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextPrimary,
                            modifier = Modifier.weight(1f),
                        )
                        Switch(
                            checked = runOnLoad,
                            onCheckedChange = { runOnLoad = it },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = EmeraldOnPrimary,
                                checkedTrackColor = EmeraldPrimary,
                            ),
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.script_enabled_label),
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextPrimary,
                            modifier = Modifier.weight(1f),
                        )
                        Switch(
                            checked = isEnabled,
                            onCheckedChange = { isEnabled = it },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = EmeraldOnPrimary,
                                checkedTrackColor = EmeraldPrimary,
                            ),
                        )
                    }
                }
            }
        }

        // Bottom Actions
        Surface(
            color = ObsidianSurface,
            border = BorderStroke(1.dp, ObsidianBorder),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = { if (canSave) onSave(buildEntity(), false) },
                    enabled = canSave,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, ObsidianBorder),
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("editor_save_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Save,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.script_save))
                }
                Button(
                    onClick = { if (canSave) onSave(buildEntity(), true) },
                    enabled = canSave,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = EmeraldPrimary,
                        contentColor = EmeraldOnPrimary,
                        disabledContainerColor = ObsidianSurfaceElevated,
                        disabledContentColor = TextTertiary,
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("editor_save_run_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.script_run_now))
                }
            }
        }
    }
}

@Composable
private fun editorFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = EmeraldPrimary,
    unfocusedBorderColor = ObsidianBorder,
    focusedLabelColor = EmeraldText,
    unfocusedLabelColor = TextSecondary,
    cursorColor = EmeraldPrimary,
    focusedTextColor = TextPrimary,
    unfocusedTextColor = TextPrimary,
    focusedContainerColor = ObsidianSurface,
    unfocusedContainerColor = ObsidianSurface,
)

private fun readTextFromUri(context: Context, uri: Uri): String? {
    return try {
        context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
    } catch (_: Exception) {
        null
    }
}
