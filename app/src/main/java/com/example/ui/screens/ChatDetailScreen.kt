package com.example.ui.screens

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Mood
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.R
import com.example.data.Conversation
import com.example.data.DirectoryEntry
import com.example.data.MAX_VOICE_NOTE_SECONDS
import com.example.data.MediaPayloadHelper
import com.example.data.Message
import com.example.data.RecordedVoiceNote
import com.example.data.RewriteTone
import com.example.data.ThreadCatchUp
import com.example.data.UiState
import com.example.data.VoiceNotePlayer
import com.example.data.VoiceNoteRecorder
import com.example.ui.components.AvatarCircle
import com.example.ui.components.ErrorStatePane
import com.example.ui.components.LoadingCenter
import com.example.ui.components.MessageStatusTick
import com.example.ui.components.formatClockTime
import com.example.ui.components.formatDateSeparator
import com.example.ui.components.formatDuration
import com.example.ui.components.isSameDay
import com.example.ui.theme.AvatarPalette
import com.example.ui.theme.ChatterThemeExtras
import com.example.ui.theme.ReplyAccentCoral
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

private val QUICK_REACTIONS = listOf("❤️", "😂", "👍", "😮", "😢", "🙏")
private val EMOJI_SHORTCUTS = listOf("😀", "😂", "❤️", "👍", "🔥", "🎉", "🙏", "👏")
private val DIRECT_STARTERS = listOf("Hey! 👋", "How's it going?", "Got a quick minute?")
private val SELF_STARTERS = listOf("Shopping list:", "Reminder:", "Quick idea:")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatDetailScreen(
    conversation: Conversation,
    currentUserId: String,
    directory: List<DirectoryEntry>,
    messagesState: UiState<List<Message>>,
    replyingTo: Message?,
    inChatSearchQuery: String,
    onInChatSearchChange: (String) -> Unit,
    onBack: () -> Unit,
    onOpenInfo: () -> Unit,
    onSendMessage: (
        text: String,
        type: String,
        attachmentName: String?,
        attachmentUri: String?,
        voiceDurationSec: Long?,
        attachmentDataBase64: String?
    ) -> Unit,
    onReplySelect: (Message?) -> Unit,
    onToggleReaction: (Message, String) -> Unit,
    onToggleStar: (Message) -> Unit,
    onDeleteMessage: (Message) -> Unit,
    onMarkRead: () -> Unit,
    onLogCall: (callType: String) -> Unit,
    onNotify: (String) -> Unit,
    showWallpaper: Boolean = true,
    catchUpState: UiState<ThreadCatchUp>? = null,
    smartReplies: List<String> = emptyList(),
    isGeneratingReplies: Boolean = false,
    repliesError: String? = null,
    isRewriting: Boolean = false,
    onRequestCatchUp: (List<Message>) -> Unit = {},
    onDismissCatchUp: () -> Unit = {},
    onRequestSmartReplies: (List<Message>) -> Unit = {},
    onClearSmartReplies: () -> Unit = {},
    onRewriteDraft: (String, RewriteTone, (String) -> Unit) -> Unit = { _, _, _ -> }
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val palette = ChatterThemeExtras.palette
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    var draft by remember { mutableStateOf("") }
    var searchExpanded by remember { mutableStateOf(false) }
    var selectedMessage by remember { mutableStateOf<Message?>(null) }
    var showVoiceRecorder by remember { mutableStateOf(false) }
    var showEmojiBar by remember { mutableStateOf(false) }
    var showRewriteBar by remember { mutableStateOf(false) }
    var showQuickMediaCaption by remember { mutableStateOf<Uri?>(null) }
    var mediaCaption by remember { mutableStateOf("") }
    var isCompressingPhoto by remember { mutableStateOf(false) }
    var photoError by remember { mutableStateOf<String?>(null) }
    var viewingPhotoMessage by remember { mutableStateOf<Message?>(null) }

    val voicePlayer = remember(context) { VoiceNotePlayer(context.applicationContext) }
    var playingMessageId by remember { mutableStateOf<String?>(null) }
    DisposableEffect(voicePlayer) {
        onDispose {
            voicePlayer.stop()
            playingMessageId = null
        }
    }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            mediaCaption = ""
            photoError = null
            showQuickMediaCaption = uri
        }
    }

    val title = conversation.displayTitle(currentUserId)
    val peerUid = conversation.otherMemberUid(currentUserId)
    val peer = remember(directory, peerUid) {
        peerUid?.let { uid -> directory.firstOrNull { it.userId == uid } }
    }
    val subtitle = when (conversation.type) {
        "self" -> "Notes & saved messages"
        "group" -> "${conversation.memberUids.size} members"
        else -> if (peer?.online == true) "Online" else "Tap for contact info"
    }

    LaunchedEffect(conversation.id, conversation.unreadCountFor(currentUserId), conversation.lastMessageSenderId) {
        onMarkRead()
    }

    val messageList = (messagesState as? UiState.Success)?.data ?: emptyList()
    val displayedMessages = remember(messageList, inChatSearchQuery) {
        val q = inChatSearchQuery.trim().lowercase()
        if (q.isEmpty()) messageList
        else messageList.filter { it.text.lowercase().contains(q) || it.senderName.lowercase().contains(q) }
    }

    val showScrollDown by remember {
        derivedStateOf {
            val total = listState.layoutInfo.totalItemsCount
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            total > 4 && lastVisible < total - 2
        }
    }

    LaunchedEffect(displayedMessages.size) {
        if (displayedMessages.isNotEmpty() && inChatSearchQuery.isBlank()) {
            listState.animateScrollToItem(displayedMessages.lastIndex)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .imePadding()
    ) {
        // Top Bar
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            tonalElevation = 2.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.windowInsetsPadding(WindowInsets.statusBars)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(64.dp)
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("chat_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(onClick = onOpenInfo)
                            .padding(horizontal = 4.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AvatarCircle(
                            name = title,
                            photoUrl = peer?.photoUrl,
                            colorIndex = conversation.avatarColor.toInt(),
                            size = 40.dp,
                            isGroup = conversation.type == "group",
                            isSelf = conversation.type == "self",
                            showOnlineDot = peer?.online == true && conversation.type == "direct"
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (peer?.online == true && conversation.type == "direct") {
                                    palette.onlineDot
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (conversation.type != "self") {
                        IconButton(onClick = {
                            onLogCall("video")
                            onSendMessage("Started a video call invite", "call", null, null, null, null)
                        }) {
                            Icon(Icons.Rounded.Videocam, contentDescription = "Video call invite")
                        }
                        IconButton(onClick = {
                            onLogCall("voice")
                            onSendMessage("Started a voice call invite", "call", null, null, null, null)
                        }) {
                            Icon(Icons.Rounded.Call, contentDescription = "Voice call invite")
                        }
                    }
                    IconButton(
                        onClick = { onRequestCatchUp(messageList) },
                        enabled = messageList.isNotEmpty(),
                        modifier = Modifier.testTag("chat_ai_catch_up_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = "AI Catch-up summary",
                            tint = if (messageList.isNotEmpty()) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                        )
                    }
                    IconButton(onClick = {
                        searchExpanded = !searchExpanded
                        if (!searchExpanded) onInChatSearchChange("")
                    }) {
                        Icon(Icons.Rounded.Search, contentDescription = "Search in chat")
                    }
                }

                AnimatedVisibility(visible = searchExpanded) {
                    OutlinedTextField(
                        value = inChatSearchQuery,
                        onValueChange = onInChatSearchChange,
                        placeholder = { Text("Search messages in this chat") },
                        singleLine = true,
                        trailingIcon = {
                            IconButton(onClick = {
                                onInChatSearchChange("")
                                searchExpanded = false
                            }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Close search")
                            }
                        },
                        shape = RoundedCornerShape(24.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.colorScheme.surface,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                            focusedBorderColor = Color.Transparent,
                            unfocusedBorderColor = Color.Transparent
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }
        }

        // Wallpaper + Messages List
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            if (showWallpaper) {
                Image(
                    painter = painterResource(id = R.drawable.img_chat_aurora_bg_1798022588076),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(palette.chatWallpaperScrim)
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                )
            }

            when (messagesState) {
                is UiState.Loading -> LoadingCenter()
                is UiState.Error -> ErrorStatePane(message = messagesState.message)
                is UiState.Success -> {
                    if (displayedMessages.isEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Surface(
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                                shape = RoundedCornerShape(18.dp),
                                tonalElevation = 2.dp
                            ) {
                                Text(
                                    text = if (inChatSearchQuery.isNotBlank()) {
                                        "No messages match \"$inChatSearchQuery\"."
                                    } else {
                                        "Send your first message below — it syncs live in real time."
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp)
                                )
                            }
                            if (inChatSearchQuery.isBlank()) {
                                Spacer(modifier = Modifier.height(14.dp))
                                val starters = if (conversation.type == "self") SELF_STARTERS else DIRECT_STARTERS
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.padding(horizontal = 4.dp)
                                ) {
                                    starters.forEach { starter ->
                                        Surface(
                                            color = MaterialTheme.colorScheme.primaryContainer,
                                            shape = RoundedCornerShape(20.dp),
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .heightIn(min = 40.dp)
                                                .clickable {
                                                    if (conversation.type == "self") {
                                                        draft = "$starter "
                                                    } else {
                                                        onSendMessage(starter, "text", null, null, null, null)
                                                    }
                                                }
                                        ) {
                                            Text(
                                                text = starter,
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            itemsIndexed(
                                items = displayedMessages,
                                key = { index, msg -> msg.id.ifBlank { "msg_$index" } }
                            ) { index, message ->
                                val prev = displayedMessages.getOrNull(index - 1)
                                val showDateHeader = prev == null || !isSameDay(prev.createdAt, message.createdAt)
                                val isMine = message.senderId == currentUserId
                                val showSenderLabel = conversation.type == "group" && !isMine &&
                                    (prev == null || prev.senderId != message.senderId || showDateHeader)

                                if (showDateHeader) {
                                    DateSeparatorPill(formatDateSeparator(message.createdAt))
                                }

                                MessageBubble(
                                    message = message,
                                    isMine = isMine,
                                    showSenderLabel = showSenderLabel,
                                    currentUserId = currentUserId,
                                    isPlayingVoice = playingMessageId == message.id,
                                    onToggleVoicePlay = {
                                        val audioData = message.attachmentDataBase64
                                        if (audioData.isNullOrBlank()) {
                                            onNotify("This older voice note has no audio data.")
                                        } else {
                                            voicePlayer.toggle(
                                                messageId = message.id,
                                                base64Audio = audioData,
                                                onStarted = { playingMessageId = message.id },
                                                onCompleted = {
                                                    if (playingMessageId == message.id) playingMessageId = null
                                                },
                                                onError = { err ->
                                                    if (playingMessageId == message.id) playingMessageId = null
                                                    onNotify(err)
                                                }
                                            )
                                        }
                                    },
                                    onLongClick = { selectedMessage = message },
                                    onClick = {
                                        if (message.type == "image" && !message.deleted) {
                                            viewingPhotoMessage = message
                                        } else {
                                            selectedMessage = message
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }

            if (showScrollDown) {
                SmallFloatingActionButton(
                    onClick = {
                        scope.launch {
                            if (displayedMessages.isNotEmpty()) {
                                listState.animateScrollToItem(displayedMessages.lastIndex)
                            }
                        }
                    },
                    containerColor = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    shape = CircleShape,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(14.dp)
                ) {
                    Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Scroll to latest")
                }
            }
        }

        // Composer Bar
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            tonalElevation = 2.dp,
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
        ) {
            Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                AnimatedVisibility(visible = replyingTo != null) {
                    replyingTo?.let { reply ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 6.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                                .padding(start = 12.dp, top = 6.dp, bottom = 6.dp, end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(4.dp)
                                    .height(34.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(ReplyAccentCoral)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (reply.senderId == currentUserId) "You" else reply.senderName,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = ReplyAccentCoral,
                                    maxLines = 1
                                )
                                Text(
                                    text = reply.text.ifBlank { reply.type },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(onClick = { onReplySelect(null) }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Cancel reply")
                            }
                        }
                    }
                }

                // AI Smart Replies & Rewrite quick bar
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 6.dp)
                ) {
                    item(key = "ai_smart_replies_trigger") {
                        AssistChip(
                            onClick = { onRequestSmartReplies(messageList) },
                            enabled = !isGeneratingReplies,
                            leadingIcon = {
                                if (isGeneratingReplies) {
                                    CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(14.dp))
                                } else {
                                    Icon(
                                        Icons.Rounded.AutoAwesome,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            },
                            label = {
                                Text(
                                    text = if (isGeneratingReplies) "Thinking…" else stringResource(R.string.ai_smart_replies),
                                    style = MaterialTheme.typography.labelMedium
                                )
                            },
                            modifier = Modifier.testTag("chat_smart_replies_button")
                        )
                    }
                    if (draft.isNotBlank()) {
                        item(key = "ai_rewrite_trigger") {
                            AssistChip(
                                onClick = { showRewriteBar = !showRewriteBar },
                                enabled = !isRewriting,
                                leadingIcon = {
                                    if (isRewriting) {
                                        CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(14.dp))
                                    } else {
                                        Icon(
                                            Icons.Rounded.AutoFixHigh,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                },
                                label = {
                                    Text(
                                        text = if (isRewriting) "Rewriting…" else stringResource(R.string.ai_rewrite),
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                },
                                modifier = Modifier.testTag("chat_rewrite_toggle")
                            )
                        }
                    }
                    items(smartReplies.size) { idx ->
                        val suggestion = smartReplies[idx]
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clickable {
                                    draft = suggestion
                                    onClearSmartReplies()
                                }
                        ) {
                            Text(
                                text = suggestion,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                            )
                        }
                    }
                }

                if (!repliesError.isNullOrBlank()) {
                    Text(
                        text = repliesError,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(bottom = 4.dp, start = 4.dp)
                    )
                }

                AnimatedVisibility(visible = showRewriteBar && draft.isNotBlank()) {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 6.dp)
                    ) {
                        items(RewriteTone.entries.size) { idx ->
                            val tone = RewriteTone.entries[idx]
                            AssistChip(
                                onClick = {
                                    onRewriteDraft(draft, tone) { rewritten ->
                                        draft = rewritten.take(2000)
                                        showRewriteBar = false
                                    }
                                },
                                enabled = !isRewriting,
                                label = { Text("✨ ${tone.label}", style = MaterialTheme.typography.labelMedium) }
                            )
                        }
                    }
                }

                AnimatedVisibility(visible = showEmojiBar) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 6.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(MaterialTheme.colorScheme.surface)
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        EMOJI_SHORTCUTS.forEach { emoji ->
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .clickable {
                                        if (draft.length + emoji.length <= 2000) {
                                            draft += emoji
                                        }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(text = emoji, style = MaterialTheme.typography.titleMedium)
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Bottom
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(26.dp),
                        modifier = Modifier
                            .weight(1f)
                            .shadow(1.dp, RoundedCornerShape(26.dp))
                    ) {
                        Row(
                            verticalAlignment = Alignment.Bottom,
                            modifier = Modifier.padding(start = 4.dp, end = 4.dp)
                        ) {
                            IconButton(
                                onClick = { showEmojiBar = !showEmojiBar },
                                modifier = Modifier.testTag("chat_emoji_toggle")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Mood,
                                    contentDescription = "Toggle quick emojis",
                                    tint = if (showEmojiBar) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            OutlinedTextField(
                                value = draft,
                                onValueChange = { if (it.length <= 2000) draft = it },
                                placeholder = {
                                    Text(stringResource(R.string.message_hint))
                                },
                                maxLines = 5,
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = Color.Transparent,
                                    unfocusedBorderColor = Color.Transparent,
                                    focusedContainerColor = Color.Transparent,
                                    unfocusedContainerColor = Color.Transparent
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("chat_message_input")
                            )
                            IconButton(
                                onClick = {
                                    photoPicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PhotoLibrary,
                                    contentDescription = "Attach photo",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    val hasText = draft.isNotBlank()
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .size(50.dp)
                            .clip(CircleShape)
                            .clickable {
                                if (hasText) {
                                    val outgoing = draft
                                    draft = ""
                                    showEmojiBar = false
                                    onSendMessage(outgoing, "text", null, null, null, null)
                                } else {
                                    showVoiceRecorder = true
                                }
                            }
                            .testTag("chat_send_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            AnimatedContent(
                                targetState = hasText,
                                transitionSpec = { (fadeIn() + scaleIn()) togetherWith (fadeOut() + scaleOut()) },
                                label = "send_mic_icon"
                            ) { showSend ->
                                Icon(
                                    imageVector = if (showSend) Icons.AutoMirrored.Rounded.Send else Icons.Rounded.Mic,
                                    contentDescription = if (showSend) "Send message" else "Send voice note",
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Message Actions Bottom Sheet
    selectedMessage?.let { msg ->
        val isMine = msg.senderId == currentUserId
        val isStarred = msg.isStarredByUser(currentUserId)
        ModalBottomSheet(onDismissRequest = { selectedMessage = null }) {
            Column(modifier = Modifier.padding(bottom = 24.dp)) {
                if (!msg.deleted) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        QUICK_REACTIONS.forEach { emoji ->
                            val active = msg.reactions[currentUserId] == emoji
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (active) MaterialTheme.colorScheme.primaryContainer
                                        else MaterialTheme.colorScheme.surfaceContainer
                                    )
                                    .clickable {
                                        onToggleReaction(msg, emoji)
                                        selectedMessage = null
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(text = emoji, style = MaterialTheme.typography.titleLarge)
                            }
                        }
                    }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                    ListItem(
                        headlineContent = { Text("Reply") },
                        leadingContent = { Icon(Icons.AutoMirrored.Rounded.Reply, contentDescription = null) },
                        modifier = Modifier.clickable {
                            onReplySelect(msg)
                            selectedMessage = null
                        }
                    )
                    ListItem(
                        headlineContent = { Text(if (isStarred) "Unstar message" else "Star message") },
                        leadingContent = {
                            Icon(
                                if (isStarred) Icons.Rounded.StarOutline else Icons.Rounded.Star,
                                contentDescription = null
                            )
                        },
                        modifier = Modifier.clickable {
                            onToggleStar(msg)
                            selectedMessage = null
                        }
                    )
                    ListItem(
                        headlineContent = { Text("Copy text") },
                        leadingContent = { Icon(Icons.Rounded.ContentCopy, contentDescription = null) },
                        modifier = Modifier.clickable {
                            com.example.data.AndroidProtectionHelper.copyTextSecurely(
                                context = context,
                                label = "Chatter message",
                                text = msg.text
                            )
                            onNotify("Copied to clipboard")
                            selectedMessage = null
                        }
                    )
                }
                if (isMine && !msg.deleted) {
                    ListItem(
                        headlineContent = { Text("Delete message", color = MaterialTheme.colorScheme.error) },
                        leadingContent = {
                            Icon(
                                Icons.Rounded.DeleteOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error
                            )
                        },
                        modifier = Modifier.clickable {
                            onDeleteMessage(msg)
                            selectedMessage = null
                        }
                    )
                }
            }
        }
    }

    // Photo Picker Caption Dialog
    showQuickMediaCaption?.let { uri ->
        AlertDialog(
            onDismissRequest = {
                if (!isCompressingPhoto) {
                    showQuickMediaCaption = null
                    photoError = null
                }
            },
            title = { Text("Send photo") },
            text = {
                Column {
                    AsyncImage(
                        model = uri,
                        contentDescription = "Selected photo preview",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(180.dp)
                            .clip(RoundedCornerShape(14.dp))
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedTextField(
                        value = mediaCaption,
                        onValueChange = { if (it.length <= 300) mediaCaption = it },
                        placeholder = { Text("Add a caption...") },
                        singleLine = true,
                        enabled = !isCompressingPhoto,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = if (isCompressingPhoto) "Compressing photo for fast transfer…"
                        else "Compressed & sent securely via Chatter.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    photoError?.let { err ->
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = !isCompressingPhoto,
                    onClick = {
                        isCompressingPhoto = true
                        photoError = null
                        val fileLabel = uri.lastPathSegment?.take(80) ?: "photo.jpg"
                        val captionText = mediaCaption.ifBlank { "Shared a photo" }
                        scope.launch {
                            val encoded = MediaPayloadHelper.compressPhotoToBase64(context, uri)
                            isCompressingPhoto = false
                            if (encoded == null) {
                                photoError = "Could not compress this image. Try a smaller photo."
                            } else {
                                onSendMessage(
                                    captionText,
                                    "image",
                                    fileLabel,
                                    uri.toString().take(500),
                                    null,
                                    encoded
                                )
                                showQuickMediaCaption = null
                                photoError = null
                            }
                        }
                    }
                ) {
                    if (isCompressingPhoto) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Sending…")
                    } else {
                        Text("Send")
                    }
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !isCompressingPhoto,
                    onClick = {
                        showQuickMediaCaption = null
                        photoError = null
                    }
                ) {
                    Text("Cancel")
                }
            }
        )
    }

    // Real AAC Voice Note Recorder Dialog
    if (showVoiceRecorder) {
        VoiceNoteComposerDialog(
            onDismiss = { showVoiceRecorder = false },
            onSendVoice = { note ->
                onSendMessage(
                    "Voice note",
                    "voice",
                    "voice_note.m4a",
                    null,
                    note.durationSec,
                    note.base64Data
                )
                showVoiceRecorder = false
            }
        )
    }

    // Full-screen Photo Lightbox Viewer
    viewingPhotoMessage?.let { photoMsg ->
        val photoBytes = remember(photoMsg.attachmentDataBase64) {
            MediaPayloadHelper.decodeBase64Bytes(photoMsg.attachmentDataBase64)
        }
        val photoModel: Any? = photoBytes ?: photoMsg.attachmentUri?.takeIf { it.isNotBlank() }
        Dialog(
            onDismissRequest = { viewingPhotoMessage = null },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.96f))
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .navigationBarsPadding()
            ) {
                if (photoModel != null) {
                    AsyncImage(
                        model = photoModel,
                        contentDescription = photoMsg.attachmentName ?: "Full-screen photo",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(vertical = 64.dp)
                    )
                } else {
                    Text(
                        text = "Photo preview unavailable.",
                        color = Color.White.copy(alpha = 0.8f),
                        modifier = Modifier.align(Alignment.Center)
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(
                            text = if (photoMsg.senderId == currentUserId) "You" else photoMsg.senderName,
                            color = Color.White,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = formatClockTime(photoMsg.createdAt),
                            color = Color.White.copy(alpha = 0.7f),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    IconButton(
                        onClick = { viewingPhotoMessage = null },
                        modifier = Modifier.testTag("photo_viewer_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close photo",
                            tint = Color.White
                        )
                    }
                }
                if (photoMsg.text.isNotBlank() && photoMsg.text != "Shared a photo") {
                    Surface(
                        color = Color.Black.copy(alpha = 0.6f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = 20.dp, vertical = 18.dp)
                    ) {
                        Text(
                            text = photoMsg.text,
                            color = Color.White,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                        )
                    }
                }
            }
        }
    }

    // AI Catch-Up Summary Bottom Sheet
    catchUpState?.let { state ->
        ModalBottomSheet(onDismissRequest = onDismissCatchUp) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "AI Catch-Up",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                }

                when (state) {
                    is UiState.Loading -> {
                        Row(
                            modifier = Modifier.padding(vertical = 18.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator(strokeWidth = 2.5.dp, modifier = Modifier.size(22.dp))
                            Spacer(modifier = Modifier.width(12.dp))
                            Text("Summarizing recent messages…")
                        }
                    }
                    is UiState.Error -> {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = state.message,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(14.dp)
                            )
                        }
                    }
                    is UiState.Success -> {
                        val summary = state.data
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                color = if (summary.needsReply) MaterialTheme.colorScheme.errorContainer
                                else MaterialTheme.colorScheme.primaryContainer,
                                shape = RoundedCornerShape(18.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = if (summary.needsReply) Icons.Rounded.Schedule else Icons.Rounded.CheckCircle,
                                        contentDescription = null,
                                        tint = if (summary.needsReply) MaterialTheme.colorScheme.onErrorContainer
                                        else MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = if (summary.needsReply) "Reply needed" else "All caught up",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (summary.needsReply) MaterialTheme.colorScheme.onErrorContainer
                                        else MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                            }
                            Text(
                                text = "${summary.mood} • Urgency ${summary.urgencyScore}/100",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        LinearProgressIndicator(
                            progress = { summary.urgencyScore / 100f },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp))
                        )
                        if (summary.summaryBullets.isNotEmpty()) {
                            Text(
                                text = "Highlights",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            summary.summaryBullets.forEach { bullet ->
                                Text(
                                    text = "• $bullet",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                        if (summary.actionItems.isNotEmpty()) {
                            Text(
                                text = "Action items",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            summary.actionItems.forEach { item ->
                                Text(
                                    text = "☐ $item",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.primary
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
private fun DateSeparatorPill(label: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.90f),
            shape = RoundedCornerShape(12.dp),
            tonalElevation = 1.dp
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageBubble(
    message: Message,
    isMine: Boolean,
    showSenderLabel: Boolean,
    currentUserId: String,
    isPlayingVoice: Boolean,
    onToggleVoicePlay: () -> Unit,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val palette = ChatterThemeExtras.palette
    val bubbleColor = if (isMine) palette.outgoingBubble else palette.incomingBubble
    val textColor = if (isMine) palette.outgoingBubbleText else palette.incomingBubbleText
    val shape = RoundedCornerShape(
        topStart = if (isMine) 16.dp else 4.dp,
        topEnd = if (isMine) 4.dp else 16.dp,
        bottomStart = 16.dp,
        bottomEnd = 16.dp
    )

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isMine) Alignment.End else Alignment.Start
    ) {
        Surface(
            color = bubbleColor,
            shape = shape,
            shadowElevation = 1.dp,
            modifier = Modifier
                .widthIn(max = 300.dp)
                .clip(shape)
                .combinedClickable(onClick = onClick, onLongClick = onLongClick)
        ) {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                if (showSenderLabel) {
                    val senderColor = AvatarPalette[abs(message.senderId.hashCode()) % AvatarPalette.size]
                    Text(
                        text = message.senderName,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = senderColor,
                        modifier = Modifier.padding(bottom = 2.dp)
                    )
                }

                if (!message.replyToText.isNullOrBlank() && !message.deleted) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 6.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color.Black.copy(alpha = if (palette.isDark) 0.25f else 0.06f))
                            .padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .height(26.dp)
                                .background(ReplyAccentCoral)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Column {
                            Text(
                                text = message.replyToSender ?: "Message",
                                style = MaterialTheme.typography.labelSmall,
                                color = ReplyAccentCoral,
                                maxLines = 1
                            )
                            Text(
                                text = message.replyToText,
                                style = MaterialTheme.typography.bodySmall,
                                color = textColor.copy(alpha = 0.8f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                when {
                    message.deleted -> {
                        Text(
                            text = "This message was deleted",
                            style = MaterialTheme.typography.bodyMedium,
                            fontStyle = FontStyle.Italic,
                            color = palette.chatMeta
                        )
                    }
                    message.type == "image" -> {
                        val imageBytes = remember(message.attachmentDataBase64) {
                            MediaPayloadHelper.decodeBase64Bytes(message.attachmentDataBase64)
                        }
                        val imageModel: Any? = imageBytes ?: message.attachmentUri?.takeIf { it.isNotBlank() }
                        if (imageModel != null) {
                            AsyncImage(
                                model = imageModel,
                                contentDescription = message.attachmentName ?: "Photo attachment",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(180.dp)
                                    .clip(RoundedCornerShape(10.dp))
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                        }
                        Text(
                            text = message.text.ifBlank { "Photo" },
                            style = MaterialTheme.typography.bodyLarge,
                            color = textColor
                        )
                    }
                    message.type == "voice" -> {
                        val hasAudio = !message.attachmentDataBase64.isNullOrBlank()
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(vertical = 2.dp)
                        ) {
                            IconButton(
                                onClick = onToggleVoicePlay,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("voice_play_button_${message.id}")
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (hasAudio) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = if (isPlayingVoice) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                        contentDescription = if (isPlayingVoice) "Pause voice note" else "Play voice note",
                                        tint = Color.White,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                            Icon(
                                imageVector = Icons.Rounded.GraphicEq,
                                contentDescription = null,
                                tint = if (isPlayingVoice) ReplyAccentCoral else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(26.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = formatDuration(message.voiceDurationSec ?: 0L),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = textColor
                                )
                                Text(
                                    text = when {
                                        isPlayingVoice -> "Playing…"
                                        hasAudio -> "Voice note"
                                        else -> "No audio data"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = palette.chatMeta
                                )
                            }
                        }
                    }
                    message.type == "call" -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = if (message.text.contains("video", true)) Icons.Rounded.Videocam else Icons.Rounded.Call,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = message.text,
                                style = MaterialTheme.typography.bodyMedium,
                                color = textColor,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                    else -> {
                        Text(
                            text = message.text,
                            style = MaterialTheme.typography.bodyLarge,
                            color = textColor
                        )
                    }
                }

                Spacer(modifier = Modifier.height(2.dp))
                Row(
                    modifier = Modifier.align(Alignment.End),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (message.isStarredByUser(currentUserId)) {
                        Icon(
                            imageVector = Icons.Rounded.Star,
                            contentDescription = "Starred",
                            tint = palette.chatMeta,
                            modifier = Modifier.size(12.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                    }
                    Text(
                        text = formatClockTime(message.createdAt),
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.chatMeta
                    )
                    if (isMine) {
                        Spacer(modifier = Modifier.width(4.dp))
                        MessageStatusTick(status = message.status, size = 14.dp)
                    }
                }
            }
        }

        if (message.reactions.isNotEmpty() && !message.deleted) {
            val grouped = message.reactions.values.groupingBy { it }.eachCount()
            Row(
                modifier = Modifier.padding(top = 2.dp, start = 6.dp, end = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                grouped.forEach { (emoji, count) ->
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(12.dp),
                        shadowElevation = 1.dp
                    ) {
                        Text(
                            text = if (count > 1) "$emoji $count" else emoji,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VoiceNoteComposerDialog(
    onDismiss: () -> Unit,
    onSendVoice: (RecordedVoiceNote) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val recorder = remember(context) { VoiceNoteRecorder(context.applicationContext) }

    var hasMicPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var isRecording by remember { mutableStateOf(false) }
    var isEncoding by remember { mutableStateOf(false) }
    var elapsedSec by remember { mutableLongStateOf(0L) }
    var errorText by remember { mutableStateOf<String?>(null) }

    val startRecording: () -> Unit = {
        errorText = null
        val res = recorder.start()
        if (res.isSuccess) {
            elapsedSec = 0L
            isRecording = true
        } else {
            isRecording = false
            errorText = "Could not start microphone. Check mic access and try again."
        }
    }

    val stopAndSend: () -> Unit = {
        if (!isEncoding && isRecording) {
            isRecording = false
            isEncoding = true
            errorText = null
            scope.launch {
                val res = recorder.stopAndEncode()
                isEncoding = false
                res.onSuccess { note ->
                    onSendVoice(note)
                }.onFailure { err ->
                    errorText = err.localizedMessage ?: "Recording failed. Please try again."
                }
            }
        }
    }

    val micPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasMicPermission = granted
        if (granted) {
            startRecording()
        } else {
            errorText = "Microphone permission is required to record voice notes."
        }
    }

    LaunchedEffect(Unit) {
        if (hasMicPermission) {
            startRecording()
        } else {
            micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    LaunchedEffect(isRecording) {
        if (isRecording) {
            while (isRecording && elapsedSec < MAX_VOICE_NOTE_SECONDS) {
                delay(1_000L)
                elapsedSec += 1L
            }
            if (isRecording && elapsedSec >= MAX_VOICE_NOTE_SECONDS) {
                stopAndSend()
            }
        }
    }

    DisposableEffect(recorder) {
        onDispose {
            recorder.stopAndDiscard()
        }
    }

    AlertDialog(
        onDismissRequest = {
            if (!isEncoding) {
                recorder.stopAndDiscard()
                onDismiss()
            }
        },
        title = { Text("Voice note") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Surface(
                    shape = CircleShape,
                    color = if (isRecording) MaterialTheme.colorScheme.errorContainer
                    else MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(68.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (isEncoding) {
                            CircularProgressIndicator(strokeWidth = 2.5.dp, modifier = Modifier.size(28.dp))
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Mic,
                                contentDescription = null,
                                tint = if (isRecording) MaterialTheme.colorScheme.error
                                else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(34.dp)
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = formatDuration(elapsedSec),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = when {
                        isEncoding -> "Encoding voice note…"
                        isRecording -> "Recording live audio (max ${MAX_VOICE_NOTE_SECONDS}s)…"
                        !hasMicPermission -> "Tap Allow mic to start recording."
                        else -> "Ready to record."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                errorText?.let { err ->
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            when {
                !hasMicPermission -> Button(onClick = { micPermLauncher.launch(Manifest.permission.RECORD_AUDIO) }) {
                    Text("Allow mic")
                }
                isRecording -> Button(enabled = !isEncoding, onClick = stopAndSend) {
                    Text("Send note")
                }
                else -> Button(enabled = !isEncoding, onClick = startRecording) {
                    Text("Record again")
                }
            }
        },
        dismissButton = {
            TextButton(
                enabled = !isEncoding,
                onClick = {
                    recorder.stopAndDiscard()
                    onDismiss()
                }
            ) {
                Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Cancel")
            }
        }
    )
}
