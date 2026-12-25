package com.example.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.data.StatusUpdate
import com.example.data.UiState
import com.example.ui.components.AvatarCircle
import com.example.ui.components.ErrorStatePane
import com.example.ui.components.LoadingCenter
import com.example.ui.components.formatRelativeTimestamp
import com.example.ui.theme.StatusBackgrounds
import com.example.ui.theme.StatusRingSeen
import com.example.ui.theme.StatusRingUnread

@Composable
fun UpdatesScreen(
    currentUserId: String,
    currentUserName: String,
    currentUserPhoto: String?,
    statusesState: UiState<List<StatusUpdate>>,
    onPostStatus: (text: String, bgIndex: Long) -> Unit,
    onMarkViewed: (StatusUpdate) -> Unit,
    onDeleteStatus: (String) -> Unit,
    onMessageAuthor: (userId: String, userName: String) -> Unit,
    isGeneratingCaption: Boolean = false,
    onGenerateCaption: (topic: String, mood: String, onResult: (String) -> Unit) -> Unit = { _, _, _ -> }
) {
    var showComposer by remember { mutableStateOf(false) }
    var viewingStatus by remember { mutableStateOf<StatusUpdate?>(null) }
    var pendingDeleteStatus by remember { mutableStateOf<StatusUpdate?>(null) }

    when (statusesState) {
        is UiState.Loading -> LoadingCenter()
        is UiState.Error -> ErrorStatePane(message = statusesState.message)
        is UiState.Success -> {
            val allStatuses = statusesState.data
            val myStatuses = remember(allStatuses, currentUserId) {
                allStatuses.filter { it.userId == currentUserId }
            }
            val otherRecent = remember(allStatuses, currentUserId) {
                allStatuses.filter { it.userId != currentUserId && currentUserId !in it.viewedBy }
            }
            val otherViewed = remember(allStatuses, currentUserId) {
                allStatuses.filter { it.userId != currentUserId && currentUserId in it.viewedBy }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 96.dp)
            ) {
                item {
                    Text(
                        text = "Status",
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                    )
                }

                // My Status Row
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (myStatuses.isNotEmpty()) viewingStatus = myStatuses.first()
                                else showComposer = true
                            }
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                            .testTag("my_status_row"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(modifier = Modifier.size(58.dp)) {
                            AvatarCircle(
                                name = currentUserName,
                                photoUrl = currentUserPhoto,
                                size = 52.dp,
                                ringColor = if (myStatuses.isNotEmpty()) StatusRingUnread else null
                            )
                            if (myStatuses.isEmpty()) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .size(22.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.surface)
                                        .padding(2.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primary),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        Icons.Rounded.Add,
                                        contentDescription = "Add status",
                                        tint = Color.White,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "My status",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = if (myStatuses.isNotEmpty()) {
                                    "${myStatuses.size} active • ${formatRelativeTimestamp(myStatuses.first().createdAt)}"
                                } else {
                                    "Tap to post a 24h status update"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { showComposer = true }) {
                            Icon(
                                Icons.Rounded.Edit,
                                contentDescription = "Compose status",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }

                if (myStatuses.isNotEmpty()) {
                    item {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(myStatuses, key = { it.id }) { status ->
                                StatusPreviewChip(
                                    status = status,
                                    onClick = { viewingStatus = status }
                                )
                            }
                        }
                    }
                }

                if (otherRecent.isNotEmpty()) {
                    item {
                        Text(
                            text = "Recent updates",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 6.dp)
                        )
                    }
                    items(otherRecent, key = { it.id }) { status ->
                        StatusUpdateRow(
                            status = status,
                            ringColor = StatusRingUnread,
                            onClick = {
                                onMarkViewed(status)
                                viewingStatus = status
                            }
                        )
                    }
                }

                if (otherViewed.isNotEmpty()) {
                    item {
                        Text(
                            text = "Viewed updates",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 6.dp)
                        )
                    }
                    items(otherViewed, key = { it.id }) { status ->
                        StatusUpdateRow(
                            status = status,
                            ringColor = StatusRingSeen,
                            onClick = { viewingStatus = status }
                        )
                    }
                }

                if (otherRecent.isEmpty() && otherViewed.isEmpty() && myStatuses.isEmpty()) {
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 32.dp, vertical = 48.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = stringResource(R.string.empty_status_title),
                                style = MaterialTheme.typography.titleLarge,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = stringResource(R.string.empty_status_subtitle),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(18.dp))
                            Button(
                                onClick = { showComposer = true },
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.testTag("post_first_status_button")
                            ) {
                                Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Post status")
                            }
                        }
                    }
                }
            }
        }
    }

    if (showComposer) {
        StatusComposerDialog(
            isGeneratingCaption = isGeneratingCaption,
            onGenerateCaption = onGenerateCaption,
            onDismiss = { showComposer = false },
            onPost = { text, bgIndex ->
                onPostStatus(text, bgIndex)
                showComposer = false
            }
        )
    }

    viewingStatus?.let { status ->
        StatusViewerDialog(
            status = status,
            isMine = status.userId == currentUserId,
            onDismiss = { viewingStatus = null },
            onDelete = {
                pendingDeleteStatus = status
                viewingStatus = null
            },
            onReply = {
                viewingStatus = null
                onMessageAuthor(status.userId, status.userName)
            }
        )
    }

    pendingDeleteStatus?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDeleteStatus = null },
            title = { Text("Delete status?") },
            text = { Text("This removes your active status update for everyone.") },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteStatus(target.id)
                        pendingDeleteStatus = null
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
                TextButton(onClick = { pendingDeleteStatus = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun StatusPreviewChip(
    status: StatusUpdate,
    onClick: () -> Unit
) {
    val gradient = StatusBackgrounds[status.backgroundColorIndex.toInt().coerceIn(0, StatusBackgrounds.lastIndex)]
    Box(
        modifier = Modifier
            .width(140.dp)
            .height(92.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Brush.linearGradient(gradient))
            .clickable(onClick = onClick)
            .padding(10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = status.text,
            color = Color.White,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun StatusUpdateRow(
    status: StatusUpdate,
    ringColor: Color,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AvatarCircle(
            name = status.userName,
            photoUrl = status.userPhotoUrl,
            size = 48.dp,
            ringColor = ringColor
        )
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = status.userName,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = formatRelativeTimestamp(status.createdAt),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Text(
            text = status.text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.width(96.dp)
        )
    }
}

@Composable
private fun StatusComposerDialog(
    isGeneratingCaption: Boolean,
    onGenerateCaption: (topic: String, mood: String, onResult: (String) -> Unit) -> Unit,
    onDismiss: () -> Unit,
    onPost: (String, Long) -> Unit
) {
    var text by remember { mutableStateOf("") }
    var bgIndex by remember { mutableIntStateOf(0) }
    var selectedMood by remember { mutableStateOf("Vibe") }
    val moods = listOf("Vibe", "Funny", "Grateful", "Hustle", "Chill")
    val gradient = StatusBackgrounds[bgIndex.coerceIn(0, StatusBackgrounds.lastIndex)]

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New status update") },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(150.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(Brush.linearGradient(gradient))
                        .padding(16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = text.ifBlank { "Your status preview appears here" },
                        color = Color.White.copy(alpha = if (text.isBlank()) 0.65f else 1f),
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = { if (it.length <= 280) text = it },
                    placeholder = { Text("What's on your mind? (or tap AI Write)") },
                    maxLines = 3,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("status_text_input")
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LazyRow(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(moods) { mood ->
                            AssistChip(
                                onClick = { selectedMood = mood },
                                label = {
                                    Text(
                                        text = mood,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = if (selectedMood == mood) FontWeight.Bold else FontWeight.Normal
                                    )
                                }
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    TextButton(
                        onClick = {
                            onGenerateCaption(text, selectedMood) { generated ->
                                text = generated
                            }
                        },
                        enabled = !isGeneratingCaption,
                        modifier = Modifier.testTag("status_ai_write_button")
                    ) {
                        if (isGeneratingCaption) {
                            CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                        } else {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("AI")
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    itemsIndexed(StatusBackgrounds) { index, colors ->
                        val selected = index == bgIndex
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(48.dp)
                                .clip(CircleShape)
                                .clickable { bgIndex = index },
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(Brush.linearGradient(colors))
                                    .border(
                                        width = if (selected) 2.5.dp else 0.dp,
                                        color = if (selected) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                                        shape = CircleShape
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                if (selected) {
                                    Icon(
                                        Icons.Rounded.Check,
                                        contentDescription = "Selected background",
                                        tint = Color.White,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onPost(text, bgIndex.toLong()) },
                enabled = text.isNotBlank(),
                modifier = Modifier.testTag("status_post_confirm")
            ) {
                Text("Share")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun StatusViewerDialog(
    status: StatusUpdate,
    isMine: Boolean,
    onDismiss: () -> Unit,
    onDelete: () -> Unit,
    onReply: () -> Unit
) {
    val progress = remember { Animatable(0f) }
    val gradient = StatusBackgrounds[status.backgroundColorIndex.toInt().coerceIn(0, StatusBackgrounds.lastIndex)]

    LaunchedEffect(status.id) {
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 6000, easing = LinearEasing)
        )
        onDismiss()
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.linearGradient(gradient))
                .clickable(onClick = onDismiss)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(16.dp)
        ) {
            Column(modifier = Modifier.align(Alignment.TopCenter)) {
                LinearProgressIndicator(
                    progress = { progress.value },
                    color = Color.White,
                    trackColor = Color.White.copy(alpha = 0.3f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                )
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AvatarCircle(
                        name = status.userName,
                        photoUrl = status.userPhotoUrl,
                        size = 40.dp
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isMine) "My status" else status.userName,
                            color = Color.White,
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = formatRelativeTimestamp(status.createdAt),
                            color = Color.White.copy(alpha = 0.8f),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    if (isMine) {
                        IconButton(onClick = onDelete) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete status", tint = Color.White)
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close", tint = Color.White)
                    }
                }
            }

            Text(
                text = status.text,
                color = Color.White,
                style = MaterialTheme.typography.headlineMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 24.dp)
            )

            Surface(
                color = Color.Black.copy(alpha = 0.28f),
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 12.dp)
                    .heightIn(min = 48.dp)
                    .clickable(enabled = !isMine, onClick = onReply)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (isMine) Icons.Rounded.Visibility else Icons.Rounded.Edit,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isMine) "${status.viewedBy.size} view(s)" else "Reply in chat",
                        color = Color.White,
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
    }
}
