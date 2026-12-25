package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.GroupAdd
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.ChatFilter
import com.example.data.ChatTriageResult
import com.example.data.Conversation
import com.example.data.DirectoryEntry
import com.example.data.UiState
import com.example.ui.components.AvatarCircle
import com.example.ui.components.ErrorStatePane
import com.example.ui.components.LoadingCenter
import com.example.ui.components.MessageStatusTick
import com.example.ui.components.formatRelativeTimestamp
import com.example.ui.theme.ChatterThemeExtras

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatsScreen(
    currentUserId: String,
    conversationsState: UiState<List<Conversation>>,
    directory: List<DirectoryEntry>,
    searchQuery: String,
    selectedFilter: ChatFilter,
    onSearchChange: (String) -> Unit,
    onFilterChange: (ChatFilter) -> Unit,
    onConversationClick: (Conversation) -> Unit,
    onTogglePin: (Conversation) -> Unit,
    onToggleMute: (Conversation) -> Unit,
    onDeleteConversation: (Conversation) -> Unit,
    onOpenSelfChat: () -> Unit,
    onCreateGroupClick: () -> Unit,
    onOpenDirectChat: (DirectoryEntry) -> Unit = {},
    triageMap: Map<String, ChatTriageResult> = emptyMap(),
    isTriaging: Boolean = false,
    sortByPriority: Boolean = false,
    triageError: String? = null,
    onRunTriage: (List<Conversation>) -> Unit = {},
    onToggleSortByPriority: () -> Unit = {}
) {
    var actionTarget by remember { mutableStateOf<Conversation?>(null) }
    var deleteConfirmTarget by remember { mutableStateOf<Conversation?>(null) }

    val onlineMap = remember(directory) {
        directory.associateBy({ it.userId }, { it.online })
    }
    val photoMap = remember(directory) {
        directory.associateBy({ it.userId }, { it.photoUrl })
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Search Bar
        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchChange,
            placeholder = {
                Text(
                    text = stringResource(R.string.search_chats_hint),
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = "Search chats",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { onSearchChange("") }) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Clear search"
                        )
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(26.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                focusedBorderColor = Color.Transparent,
                unfocusedBorderColor = Color.Transparent
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp)
                .testTag("search_chats_input")
        )

        // Filter Chips + AI Triage Controls
        val allConversations = (conversationsState as? UiState.Success)?.data ?: emptyList()
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item(key = "ai_triage_chip") {
                FilterChip(
                    selected = isTriaging,
                    onClick = { onRunTriage(allConversations) },
                    enabled = allConversations.isNotEmpty() && !isTriaging,
                    leadingIcon = {
                        if (isTriaging) {
                            CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(14.dp))
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    },
                    label = {
                        Text(
                            text = if (isTriaging) "Scoring…" else stringResource(R.string.ai_triage_button),
                            style = MaterialTheme.typography.labelMedium
                        )
                    },
                    shape = RoundedCornerShape(20.dp),
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        labelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        iconColor = MaterialTheme.colorScheme.onSecondaryContainer
                    ),
                    modifier = Modifier.testTag("chat_ai_triage_button")
                )
            }
            if (triageMap.isNotEmpty()) {
                item(key = "ai_priority_sort_chip") {
                    FilterChip(
                        selected = sortByPriority,
                        onClick = onToggleSortByPriority,
                        label = {
                            Text(
                                text = stringResource(R.string.ai_priority_sort),
                                style = MaterialTheme.typography.labelMedium
                            )
                        },
                        shape = RoundedCornerShape(20.dp),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.tertiaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onTertiaryContainer
                        ),
                        modifier = Modifier.testTag("chat_ai_priority_sort")
                    )
                }
            }
            items(ChatFilter.entries) { filter ->
                val selected = filter == selectedFilter
                FilterChip(
                    selected = selected,
                    onClick = { onFilterChange(filter) },
                    label = {
                        Text(
                            text = filter.label,
                            style = MaterialTheme.typography.labelMedium
                        )
                    },
                    shape = RoundedCornerShape(20.dp),
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = selected,
                        borderColor = MaterialTheme.colorScheme.outlineVariant
                    ),
                    modifier = Modifier.testTag("chat_filter_${filter.name.lowercase()}")
                )
            }
        }

        if (!triageError.isNullOrBlank()) {
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
            ) {
                Text(
                    text = triageError,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
        }

        when (conversationsState) {
            is UiState.Loading -> LoadingCenter()
            is UiState.Error -> ErrorStatePane(message = conversationsState.message)
            is UiState.Success -> {
                val filtered = remember(
                    conversationsState.data,
                    searchQuery,
                    selectedFilter,
                    currentUserId,
                    triageMap,
                    sortByPriority
                ) {
                    val q = searchQuery.trim().lowercase()
                    val matching = conversationsState.data.filter { conv ->
                        val matchesFilter = when (selectedFilter) {
                            ChatFilter.ALL -> true
                            ChatFilter.UNREAD -> conv.unreadCountFor(currentUserId) > 0
                            ChatFilter.GROUPS -> conv.type == "group"
                            ChatFilter.DIRECT -> conv.type == "direct" || conv.type == "self"
                        }
                        val matchesQuery = q.isEmpty() ||
                            conv.displayTitle(currentUserId).lowercase().contains(q) ||
                            conv.lastMessageText.lowercase().contains(q) ||
                            (triageMap[conv.id]?.category?.lowercase()?.contains(q) == true)
                        matchesFilter && matchesQuery
                    }
                    if (sortByPriority && triageMap.isNotEmpty()) {
                        matching.sortedByDescending { triageMap[it.id]?.score ?: 0 }
                    } else matching
                }

                if (conversationsState.data.isEmpty()) {
                    EmptyChatsState(
                        onOpenSelfChat = onOpenSelfChat,
                        onCreateGroupClick = onCreateGroupClick
                    )
                } else if (filtered.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "No matching conversations.",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    val activeContacts = remember(directory, currentUserId) {
                        directory.filter { it.userId != currentUserId }.take(12)
                    }
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(top = 4.dp, bottom = 112.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Squircle People & Actions Strip
                        item(key = "active_people_strip") {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                item(key = "bubble_notes") {
                                    QuickPeopleBubble(
                                        label = "Notes",
                                        onClick = onOpenSelfChat,
                                        avatar = {
                                            AvatarCircle(
                                                name = "Notes",
                                                isSelf = true,
                                                size = 52.dp
                                            )
                                        }
                                    )
                                }
                                item(key = "bubble_new_room") {
                                    QuickPeopleBubble(
                                        label = "Room",
                                        onClick = onCreateGroupClick,
                                        avatar = {
                                            AvatarCircle(
                                                name = "Room",
                                                isGroup = true,
                                                colorIndex = 2,
                                                size = 52.dp
                                            )
                                        }
                                    )
                                }
                                itemsIndexed(
                                    items = activeContacts,
                                    key = { index, it -> it.userId.ifBlank { "contact_$index" } }
                                ) { _, entry ->
                                    QuickPeopleBubble(
                                        label = entry.displayName.substringBefore(" "),
                                        onClick = { onOpenDirectChat(entry) },
                                        avatar = {
                                            AvatarCircle(
                                                name = entry.displayName,
                                                photoUrl = entry.photoUrl,
                                                size = 52.dp,
                                                showOnlineDot = entry.online,
                                                ringColor = if (entry.online) MaterialTheme.colorScheme.tertiary else null
                                            )
                                        }
                                    )
                                }
                            }
                        }

                        itemsIndexed(
                            items = filtered,
                            key = { index, it -> it.id.ifBlank { "conv_$index" } }
                        ) { _, conversation ->
                            val peerUid = conversation.otherMemberUid(currentUserId)
                            ConversationRow(
                                conversation = conversation,
                                currentUserId = currentUserId,
                                peerPhotoUrl = peerUid?.let { photoMap[it] },
                                peerOnline = peerUid?.let { onlineMap[it] } ?: false,
                                triage = triageMap[conversation.id],
                                onClick = { onConversationClick(conversation) },
                                onLongClick = { actionTarget = conversation }
                            )
                        }
                    }
                }
            }
        }
    }

    actionTarget?.let { conv ->
        ModalBottomSheet(onDismissRequest = { actionTarget = null }) {
            Column(modifier = Modifier.padding(bottom = 24.dp)) {
                Text(
                    text = conv.displayTitle(currentUserId),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)
                )
                ListItem(
                    headlineContent = {
                        Text(if (conv.isPinnedByUser(currentUserId)) "Unpin chat" else "Pin chat")
                    },
                    leadingContent = {
                        Icon(Icons.Rounded.PushPin, contentDescription = null)
                    },
                    modifier = Modifier.clickable {
                        onTogglePin(conv)
                        actionTarget = null
                    }
                )
                ListItem(
                    headlineContent = {
                        Text(if (conv.isMutedByUser(currentUserId)) "Unmute notifications" else "Mute notifications")
                    },
                    leadingContent = {
                        Icon(Icons.Outlined.NotificationsOff, contentDescription = null)
                    },
                    modifier = Modifier.clickable {
                        onToggleMute(conv)
                        actionTarget = null
                    }
                )
                if (conv.createdBy == currentUserId || conv.type == "self") {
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
                        modifier = Modifier.clickable {
                            deleteConfirmTarget = conv
                            actionTarget = null
                        }
                    )
                }
            }
        }
    }

    deleteConfirmTarget?.let { conv ->
        AlertDialog(
            onDismissRequest = { deleteConfirmTarget = null },
            title = { Text("Delete conversation?") },
            text = {
                Text("This removes \"${conv.displayTitle(currentUserId)}\" from your chat list.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteConversation(conv)
                        deleteConfirmTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteConfirmTarget = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ConversationRow(
    conversation: Conversation,
    currentUserId: String,
    peerPhotoUrl: String?,
    peerOnline: Boolean,
    triage: ChatTriageResult? = null,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val palette = ChatterThemeExtras.palette
    val unread = conversation.unreadCountFor(currentUserId)
    val isPinned = conversation.isPinnedByUser(currentUserId)
    val isMuted = conversation.isMutedByUser(currentUserId)
    val title = conversation.displayTitle(currentUserId)
    val isMine = conversation.lastMessageSenderId == currentUserId && conversation.lastMessageType != "system"

    val shape = RoundedCornerShape(22.dp)
    Surface(
        shape = shape,
        color = if (unread > 0) {
            MaterialTheme.colorScheme.surface
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        border = BorderStroke(
            width = if (unread > 0) 1.5.dp else 1.dp,
            color = if (unread > 0) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
            } else {
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
            }
        ),
        tonalElevation = if (unread > 0) 3.dp else 0.dp,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp)
            .clip(shape)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .testTag("conversation_row_${conversation.id}")
    ) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AvatarCircle(
            name = title,
            photoUrl = peerPhotoUrl,
            colorIndex = conversation.avatarColor.toInt(),
            size = 54.dp,
            isGroup = conversation.type == "group",
            isSelf = conversation.type == "self",
            showOnlineDot = peerOnline && conversation.type == "direct"
        )
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = if (unread > 0) FontWeight.SemiBold else FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = formatRelativeTimestamp(conversation.lastMessageAt ?: conversation.updatedAt),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (unread > 0) palette.unreadBadge else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = if (unread > 0) FontWeight.SemiBold else FontWeight.Normal
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isMine) {
                    MessageStatusTick(status = conversation.lastMessageStatus, size = 16.dp)
                    Spacer(modifier = Modifier.width(4.dp))
                }
                when (conversation.lastMessageType) {
                    "image" -> {
                        Icon(
                            imageVector = Icons.Rounded.PhotoCamera,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                    }
                    "voice" -> {
                        Icon(
                            imageVector = Icons.Rounded.Mic,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                    }
                    "call" -> {
                        Icon(
                            imageVector = Icons.Rounded.Videocam,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                    }
                }
                val preview = if (conversation.type == "group" &&
                    conversation.lastMessageType != "system" &&
                    conversation.lastMessageSenderName.isNotBlank() &&
                    !isMine
                ) {
                    "${conversation.lastMessageSenderName}: ${conversation.lastMessageText}"
                } else {
                    conversation.lastMessageText
                }
                Text(
                    text = preview,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (unread > 0) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = if (unread > 0) FontWeight.Medium else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (isMuted) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Icon(
                        imageVector = Icons.Outlined.NotificationsOff,
                        contentDescription = "Muted",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                }
                if (isPinned) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Icon(
                        imageVector = Icons.Rounded.PushPin,
                        contentDescription = "Pinned",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                }
                if (unread > 0) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(palette.unreadBadge)
                            .padding(horizontal = 7.dp, vertical = 2.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (unread > 99) "99+" else unread.toString(),
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
            if (triage != null) {
                Spacer(modifier = Modifier.height(6.dp))
                val badgeBg = when (triage.priority) {
                    "urgent" -> MaterialTheme.colorScheme.errorContainer
                    "important" -> MaterialTheme.colorScheme.tertiaryContainer
                    else -> MaterialTheme.colorScheme.secondaryContainer
                }
                val badgeFg = when (triage.priority) {
                    "urgent" -> MaterialTheme.colorScheme.onErrorContainer
                    "important" -> MaterialTheme.colorScheme.onTertiaryContainer
                    else -> MaterialTheme.colorScheme.onSecondaryContainer
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(color = badgeBg, shape = RoundedCornerShape(8.dp)) {
                        Text(
                            text = "${triage.priority.replaceFirstChar { it.uppercase() }} • ${triage.score}",
                            style = MaterialTheme.typography.labelSmall,
                            color = badgeFg,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = triage.category,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                    if (triage.needsReply) {
                        Text(
                            text = "Reply needed",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }
    }
    }
}

@Composable
private fun EmptyChatsState(
    onOpenSelfChat: () -> Unit,
    onCreateGroupClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier
                .fillMaxWidth()
                .height(180.dp)
        ) {
            Image(
                painter = painterResource(id = R.drawable.img_empty_inbox_indigo_1798022588595),
                contentDescription = "Empty inbox illustration",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
        Spacer(modifier = Modifier.height(20.dp))
        Text(
            text = stringResource(R.string.empty_chats_title),
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.empty_chats_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(24.dp))
        Button(
            onClick = onOpenSelfChat,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .testTag("empty_message_yourself_button")
        ) {
            Icon(Icons.Rounded.BookmarkAdd, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(stringResource(R.string.message_yourself))
        }
        Spacer(modifier = Modifier.height(10.dp))
        OutlinedButton(
            onClick = onCreateGroupClick,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .testTag("empty_new_group_button")
        ) {
            Icon(Icons.Rounded.GroupAdd, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(stringResource(R.string.new_group))
        }
    }
}

@Composable
private fun QuickPeopleBubble(
    label: String,
    onClick: () -> Unit,
    avatar: @Composable () -> Unit
) {
    Column(
        modifier = Modifier
            .width(62.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        avatar()
        Spacer(modifier = Modifier.height(5.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}
