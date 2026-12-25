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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.GroupAdd
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.data.Conversation
import com.example.data.DirectoryEntry
import com.example.ui.components.AvatarCircle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatInfoScreen(
    conversation: Conversation,
    currentUserId: String,
    directory: List<DirectoryEntry>,
    onBack: () -> Unit,
    onTogglePin: () -> Unit,
    onToggleMute: () -> Unit,
    onUpdateGroup: (title: String, description: String, avatarColor: Long, newMembers: List<DirectoryEntry>) -> Unit,
    onDeleteConversation: () -> Unit
) {
    BackHandler { onBack() }

    val title = conversation.displayTitle(currentUserId)
    val peerUid = conversation.otherMemberUid(currentUserId)
    val peer = remember(directory, peerUid) { peerUid?.let { id -> directory.firstOrNull { it.userId == id } } }

    var showEditGroup by remember { mutableStateOf(false) }
    var showAddMembers by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        TopAppBar(
            title = { Text(if (conversation.type == "group") "Group info" else "Chat info") },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                }
            },
            actions = {
                if (conversation.type == "group") {
                    IconButton(onClick = { showEditGroup = true }) {
                        Icon(Icons.Rounded.Edit, contentDescription = "Edit group")
                    }
                }
            }
        )

        LazyColumn(modifier = Modifier.fillMaxSize()) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 24.dp, horizontal = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    AvatarCircle(
                        name = title,
                        photoUrl = peer?.photoUrl,
                        colorIndex = conversation.avatarColor.toInt(),
                        size = 88.dp,
                        isGroup = conversation.type == "group",
                        isSelf = conversation.type == "self",
                        showOnlineDot = peer?.online == true && conversation.type == "direct"
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = title,
                        style = MaterialTheme.typography.headlineSmall,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = when (conversation.type) {
                            "group" -> "${conversation.memberUids.size} members"
                            "self" -> "Personal notes & drafts"
                            else -> peer?.about ?: "Chatter user"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    if (!conversation.description.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Text(
                                text = conversation.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
            }

            item {
                ListItem(
                    headlineContent = { Text("Pin conversation") },
                    leadingContent = { Icon(Icons.Rounded.PushPin, contentDescription = null) },
                    trailingContent = {
                        Switch(
                            checked = conversation.isPinnedByUser(currentUserId),
                            onCheckedChange = { onTogglePin() }
                        )
                    }
                )
                ListItem(
                    headlineContent = { Text("Mute notifications") },
                    leadingContent = { Icon(Icons.Outlined.NotificationsOff, contentDescription = null) },
                    trailingContent = {
                        Switch(
                            checked = conversation.isMutedByUser(currentUserId),
                            onCheckedChange = { onToggleMute() }
                        )
                    }
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
            }

            if (conversation.type == "group") {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Members (${conversation.memberUids.size})",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        TextButton(onClick = { showAddMembers = true }) {
                            Icon(Icons.Rounded.GroupAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Add")
                        }
                    }
                }

                items(conversation.memberUids, key = { it }) { memberUid ->
                    val name = conversation.memberNames[memberUid] ?: if (memberUid == currentUserId) "You" else "Member"
                    val entry = directory.firstOrNull { it.userId == memberUid }
                    ListItem(
                        headlineContent = {
                            Text(if (memberUid == currentUserId) "$name (You)" else name)
                        },
                        supportingContent = {
                            Text(if (memberUid == conversation.createdBy) "Group creator" else entry?.about ?: "Member")
                        },
                        leadingContent = {
                            AvatarCircle(
                                name = name,
                                photoUrl = entry?.photoUrl,
                                size = 40.dp,
                                showOnlineDot = entry?.online == true
                            )
                        }
                    )
                }
            }

            if (conversation.createdBy == currentUserId || conversation.type == "self") {
                item {
                    HorizontalDivider(
                        modifier = Modifier.padding(top = 12.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                    )
                    ListItem(
                        headlineContent = {
                            Text("Delete chat", color = MaterialTheme.colorScheme.error)
                        },
                        leadingContent = {
                            Icon(
                                Icons.Rounded.DeleteOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error
                            )
                        },
                        modifier = Modifier.clickable { showDeleteConfirm = true }
                    )
                }
            }
        }
    }

    if (showEditGroup) {
        var titleDraft by remember { mutableStateOf(conversation.title) }
        var descDraft by remember { mutableStateOf(conversation.description ?: "") }
        AlertDialog(
            onDismissRequest = { showEditGroup = false },
            title = { Text("Edit group info") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = titleDraft,
                        onValueChange = { if (it.length <= 80) titleDraft = it },
                        label = { Text("Group name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = descDraft,
                        onValueChange = { if (it.length <= 240) descDraft = it },
                        label = { Text("Description") },
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onUpdateGroup(titleDraft, descDraft, conversation.avatarColor, emptyList())
                        showEditGroup = false
                    },
                    enabled = titleDraft.isNotBlank()
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showEditGroup = false }) { Text("Cancel") }
            }
        )
    }

    if (showAddMembers) {
        val candidates = remember(directory, conversation.memberUids) {
            directory.filter { it.userId !in conversation.memberUids }
        }
        var picked by remember { mutableStateOf(setOf<String>()) }
        AlertDialog(
            onDismissRequest = { showAddMembers = false },
            title = { Text("Add members") },
            text = {
                if (candidates.isEmpty()) {
                    Text("Everyone in the Chatter directory is already in this group.")
                } else {
                    LazyColumn(modifier = Modifier.height(220.dp)) {
                        items(candidates, key = { it.userId }) { entry ->
                            val checked = entry.userId in picked
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        picked = if (checked) picked - entry.userId else picked + entry.userId
                                    }
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AvatarCircle(name = entry.displayName, photoUrl = entry.photoUrl, size = 34.dp)
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(entry.displayName, modifier = Modifier.weight(1f))
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = { isChecked ->
                                        picked = if (isChecked) picked + entry.userId else picked - entry.userId
                                    }
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val added = candidates.filter { it.userId in picked }
                        onUpdateGroup(conversation.title, conversation.description ?: "", conversation.avatarColor, added)
                        showAddMembers = false
                    },
                    enabled = picked.isNotEmpty()
                ) {
                    Text("Add")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddMembers = false }) { Text("Close") }
            }
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Delete chat?") },
            text = { Text("This removes the conversation and its messages.") },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirm = false
                        onDeleteConversation()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancel") }
            }
        )
    }
}
