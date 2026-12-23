package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.DeviceSecuritySnapshot
import com.example.data.UserProfile
import com.example.ui.components.AvatarCircle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    profile: UserProfile?,
    fallbackName: String,
    fallbackEmail: String,
    fallbackPhoto: String?,
    isDarkTheme: Boolean,
    showChatWallpaper: Boolean = true,
    screenPrivacyEnabled: Boolean = false,
    securitySnapshot: DeviceSecuritySnapshot? = null,
    onToggleDarkTheme: () -> Unit,
    onToggleChatWallpaper: () -> Unit = {},
    onToggleScreenPrivacy: (Boolean) -> Unit = {},
    onOpenStarredMessages: () -> Unit = {},
    onSaveProfile: (displayName: String, about: String, phone: String?, online: Boolean) -> Unit,
    onSignOut: () -> Unit,
    onBack: () -> Unit
) {
    BackHandler { onBack() }

    val displayName = profile?.displayName?.ifBlank { fallbackName } ?: fallbackName
    val about = profile?.about ?: stringResource(R.string.about_default)
    val email = profile?.email?.ifBlank { fallbackEmail } ?: fallbackEmail
    val photoUrl = profile?.photoUrl ?: fallbackPhoto
    val online = profile?.online ?: true
    val phone = profile?.phone

    var showEditProfile by remember { mutableStateOf(false) }
    var showSignOutConfirm by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        TopAppBar(
            title = { Text(stringResource(R.string.settings_title)) },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                }
            }
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
        ) {
            // Profile card
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showEditProfile = true }
                    .padding(horizontal = 20.dp, vertical = 18.dp)
                    .testTag("settings_profile_row"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AvatarCircle(
                    name = displayName,
                    photoUrl = photoUrl,
                    size = 64.dp,
                    showOnlineDot = online
                )
                Spacer(modifier = Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = displayName,
                        style = MaterialTheme.typography.titleLarge
                    )
                    Text(
                        text = about,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (email.isNotBlank()) {
                        Text(
                            text = email,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(onClick = { showEditProfile = true }) {
                    Icon(Icons.Rounded.Edit, contentDescription = "Edit profile")
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

            ListItem(
                headlineContent = { Text(stringResource(R.string.starred_messages)) },
                supportingContent = { Text("Jump to important saved messages across chats") },
                leadingContent = { Icon(Icons.Rounded.Star, contentDescription = null) },
                modifier = Modifier
                    .clickable(onClick = onOpenStarredMessages)
                    .testTag("settings_starred_row")
            )

            ListItem(
                headlineContent = { Text("Dark appearance") },
                supportingContent = { Text("Switch between Lavender Mist and Midnight Obsidian") },
                leadingContent = { Icon(Icons.Rounded.DarkMode, contentDescription = null) },
                trailingContent = {
                    Switch(
                        checked = isDarkTheme,
                        onCheckedChange = { onToggleDarkTheme() },
                        modifier = Modifier.testTag("dark_theme_switch")
                    )
                }
            )

            ListItem(
                headlineContent = { Text("Aurora chat glow") },
                supportingContent = { Text("Show subtle soft aurora mesh behind message bubbles") },
                leadingContent = { Icon(Icons.Rounded.Wallpaper, contentDescription = null) },
                trailingContent = {
                    Switch(
                        checked = showChatWallpaper,
                        onCheckedChange = { onToggleChatWallpaper() },
                        modifier = Modifier.testTag("wallpaper_switch")
                    )
                }
            )

            ListItem(
                headlineContent = { Text("Active online status") },
                supportingContent = { Text("Show cyan presence dot when active on Chatter") },
                leadingContent = { Icon(Icons.Rounded.Visibility, contentDescription = null) },
                trailingContent = {
                    Switch(
                        checked = online,
                        onCheckedChange = { next ->
                            onSaveProfile(displayName, about, phone, next)
                        }
                    )
                }
            )

            ListItem(
                headlineContent = { Text("Screen privacy") },
                supportingContent = { Text("Block screenshots, screen recording, and Recents previews") },
                leadingContent = { Icon(Icons.Rounded.Security, contentDescription = null) },
                trailingContent = {
                    Switch(
                        checked = screenPrivacyEnabled,
                        onCheckedChange = onToggleScreenPrivacy,
                        modifier = Modifier.testTag("screen_privacy_switch")
                    )
                }
            )

            if (securitySnapshot != null) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .testTag("android_protection_card")
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Rounded.Security,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = "Android protection",
                                style = MaterialTheme.typography.titleSmall
                            )
                        }
                        SecurityStatusRow("HTTPS-only network policy", securitySnapshot.httpsOnly)
                        SecurityStatusRow("Auto-backup disabled", securitySnapshot.backupDisabled)
                        SecurityStatusRow("Overlay & tapjacking guard", securitySnapshot.tapjackingProtected)
                        SecurityStatusRow("App Check attestation wired", securitySnapshot.appCheckConfigured)
                        SecurityStatusRow(
                            if (securitySnapshot.sensitiveClipboard) "Sensitive clipboard masking (Android 13+)"
                            else "Clipboard masking (requires Android 13+)",
                            securitySnapshot.sensitiveClipboard
                        )
                        val envLabel = when {
                            securitySnapshot.hasRootIndicators -> "Environment: root indicators detected"
                            securitySnapshot.isEmulator -> "Environment: emulator / test device"
                            securitySnapshot.isDebuggableBuild -> "Environment: debug build"
                            else -> "Environment: standard release device"
                        }
                        Text(
                            text = envLabel,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = "Your email and optional phone label stay private inside your owner-only profile and are never shared in the public directory.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

            ListItem(
                headlineContent = {
                    Text(
                        text = stringResource(R.string.sign_out),
                        color = MaterialTheme.colorScheme.error
                    )
                },
                leadingContent = {
                    Icon(
                        Icons.AutoMirrored.Rounded.Logout,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error
                    )
                },
                modifier = Modifier
                    .clickable { showSignOutConfirm = true }
                    .testTag("settings_sign_out_row")
            )
        }
    }

    if (showEditProfile) {
        var nameDraft by remember { mutableStateOf(displayName) }
        var aboutDraft by remember { mutableStateOf(about) }
        var phoneDraft by remember { mutableStateOf(phone ?: "") }

        AlertDialog(
            onDismissRequest = { showEditProfile = false },
            title = { Text("Edit profile") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = nameDraft,
                        onValueChange = { if (it.length <= 60) nameDraft = it },
                        label = { Text("Display name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = aboutDraft,
                        onValueChange = { if (it.length <= 140) aboutDraft = it },
                        label = { Text("About") },
                        maxLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(listOf("Available", "At work", "Coffee break", "In a meeting", "Busy")) { preset ->
                            AssistChip(
                                onClick = { aboutDraft = preset },
                                label = { Text(preset, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = phoneDraft,
                        onValueChange = { if (it.length <= 30) phoneDraft = it },
                        label = { Text("Phone label (private, optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onSaveProfile(nameDraft, aboutDraft, phoneDraft.ifBlank { null }, online)
                        showEditProfile = false
                    },
                    enabled = nameDraft.isNotBlank()
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showEditProfile = false }) { Text("Cancel") }
            }
        )
    }

    if (showSignOutConfirm) {
        AlertDialog(
            onDismissRequest = { showSignOutConfirm = false },
            title = { Text("Sign out?") },
            text = { Text("You can sign back in with Google anytime to resume your chats.") },
            confirmButton = {
                Button(onClick = {
                    showSignOutConfirm = false
                    onSignOut()
                }) { Text(stringResource(R.string.sign_out)) }
            },
            dismissButton = {
                TextButton(onClick = { showSignOutConfirm = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun SecurityStatusRow(label: String, active: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            imageVector = if (active) Icons.Rounded.CheckCircle else Icons.Rounded.Info,
            contentDescription = null,
            tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

