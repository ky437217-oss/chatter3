package com.example.ui.screens

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.AiChatBubble
import com.example.data.AndroidProtectionHelper
import com.example.data.AppCheckState
import com.example.data.MessageDecision
import com.example.data.RewriteTone
import com.example.data.UiState
import java.util.Locale

private val AI_STARTERS = listOf(
    "Draft a polite late reply",
    "Translate 'See you at 7!' to Hinglish",
    "Plan a quick weekend hangout",
    "Write a birthday wish for a close friend"
)

private val SAMPLE_DECISION_PROMPTS = listOf(
    "Hey, can you confirm the slides before 5pm today? Client asked urgently.",
    "Haha nice photo from yesterday!",
    "Just letting you know I reached home safely."
)

@Composable
fun AiStudioScreen(
    messages: List<AiChatBubble>,
    isBusy: Boolean,
    assistantError: String?,
    canRetry: Boolean = false,
    connectionState: UiState<Long>? = null,
    translationState: UiState<String>? = null,
    decisionState: UiState<MessageDecision>?,
    onSendPrompt: (String) -> Unit,
    onSendImagePrompt: (Bitmap, String) -> Unit = { _, _ -> },
    onRetryLastPrompt: () -> Unit = {},
    onCheckConnection: () -> Unit = {},
    onResetChat: () -> Unit,
    onTranslate: (String, String, RewriteTone?) -> Unit = { _, _, _ -> },
    onClearTranslation: () -> Unit = {},
    onAnalyzeMessage: (String) -> Unit,
    onClearDecision: () -> Unit,
    onSaveToNotes: (String) -> Unit,
    onNotify: (String) -> Unit
) {
    val context = LocalContext.current
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    var ttsReady by remember { mutableStateOf(false) }
    val tts = remember(context) {
        var instance: TextToSpeech? = null
        runCatching {
            instance = TextToSpeech(context.applicationContext) { status ->
                val ready = status == TextToSpeech.SUCCESS
                mainHandler.post {
                    ttsReady = ready
                    if (ready) {
                        runCatching { instance?.language = Locale.getDefault() }
                    }
                }
            }
        }
        instance
    }
    DisposableEffect(tts) {
        onDispose {
            mainHandler.removeCallbacksAndMessages(null)
            runCatching {
                tts?.stop()
                tts?.shutdown()
            }
        }
    }

    val speakText: (String) -> Unit = { raw ->
        if (ttsReady && tts != null) {
            runCatching {
                tts.speak(raw.take(800), TextToSpeech.QUEUE_FLUSH, null, "chatter_ai_tts")
            }.onFailure {
                onNotify("Speech playback unavailable on this device")
            }
        } else {
            onNotify("Text-to-speech is not ready on this device")
        }
    }

    var selectedMode by remember { mutableIntStateOf(0) } // 0 = Assistant, 1 = Translate, 2 = Check
    val modes = listOf("Assistant", "Translate", "Check")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
    ) {
        SingleChoiceSegmentedButtonRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            modes.forEachIndexed { index, label ->
                val icon = when (index) {
                    0 -> Icons.Rounded.AutoAwesome
                    1 -> Icons.Rounded.Translate
                    else -> Icons.Rounded.Schedule
                }
                SegmentedButton(
                    selected = selectedMode == index,
                    onClick = { selectedMode = index },
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = modes.size),
                    icon = {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    modifier = Modifier.testTag("ai_mode_$index")
                ) {
                    Text(label, maxLines = 1)
                }
            }
        }

        AnimatedContent(
            targetState = selectedMode,
            label = "ai_studio_mode",
            modifier = Modifier.weight(1f)
        ) { mode ->
            when (mode) {
                0 -> AiAssistantPane(
                    messages = messages,
                    isBusy = isBusy,
                    error = assistantError,
                    canRetry = canRetry,
                    connectionState = connectionState,
                    onSendPrompt = onSendPrompt,
                    onSendImagePrompt = onSendImagePrompt,
                    onRetryLastPrompt = onRetryLastPrompt,
                    onCheckConnection = onCheckConnection,
                    onResetChat = onResetChat,
                    onSaveToNotes = onSaveToNotes,
                    onSpeak = speakText,
                    onNotify = onNotify
                )
                1 -> AiTranslatePane(
                    translationState = translationState,
                    onTranslate = onTranslate,
                    onClear = onClearTranslation,
                    onSaveToNotes = onSaveToNotes,
                    onSpeak = speakText,
                    onNotify = onNotify
                )
                else -> MessageDecisionPane(
                    decisionState = decisionState,
                    onAnalyzeMessage = onAnalyzeMessage,
                    onClearDecision = onClearDecision
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AiAssistantPane(
    messages: List<AiChatBubble>,
    isBusy: Boolean,
    error: String?,
    canRetry: Boolean,
    connectionState: UiState<Long>?,
    onSendPrompt: (String) -> Unit,
    onSendImagePrompt: (Bitmap, String) -> Unit,
    onRetryLastPrompt: () -> Unit,
    onCheckConnection: () -> Unit,
    onResetChat: () -> Unit,
    onSaveToNotes: (String) -> Unit,
    onSpeak: (String) -> Unit,
    onNotify: (String) -> Unit
) {
    val context = LocalContext.current
    val listState = rememberLazyListState()
    var prompt by remember { mutableStateOf("") }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            val bitmap = decodeBitmapFromUri(context, uri)
            if (bitmap != null) {
                val question = prompt.trim()
                prompt = ""
                onSendImagePrompt(bitmap, question)
            } else {
                onNotify("Could not read that image. Try another photo.")
            }
        }
    }

    val speechLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
            if (!spoken.isNullOrBlank()) {
                prompt = if (prompt.isBlank()) spoken else "$prompt $spoken"
            }
        }
    }

    LaunchedEffect(messages.size, messages.lastOrNull()?.text?.length) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Live Firebase AI Logic health bar + reset control
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                color = when (connectionState) {
                    is UiState.Success -> MaterialTheme.colorScheme.primaryContainer
                    is UiState.Error -> MaterialTheme.colorScheme.errorContainer
                    else -> MaterialTheme.colorScheme.surfaceContainerLow
                },
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clickable(enabled = connectionState !is UiState.Loading) { onCheckConnection() }
                    .testTag("ai_connection_chip")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    when (connectionState) {
                        is UiState.Loading -> CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(14.dp)
                        )
                        is UiState.Success -> Icon(
                            Icons.Rounded.VerifiedUser,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                        is UiState.Error -> Icon(
                            Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp),
                            tint = MaterialTheme.colorScheme.error
                        )
                        null -> Icon(
                            Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = when (connectionState) {
                            is UiState.Loading -> "Testing AI…"
                            is UiState.Success -> "AI Live • ${connectionState.data} ms"
                            is UiState.Error -> "AI offline • Tap to retry"
                            null -> "Test AI connection"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (connectionState is UiState.Error) MaterialTheme.colorScheme.onErrorContainer
                        else MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            if (messages.isNotEmpty()) {
                TextButton(
                    onClick = onResetChat,
                    enabled = !isBusy,
                    modifier = Modifier.testTag("ai_reset_chat_button")
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("New thread")
                }
            }
        }

        if (connectionState is UiState.Error) {
            val siteKey = stringResource(R.string.recaptcha_site_key)
            Surface(
                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.78f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
            ) {
                Column(modifier = Modifier.padding(10.dp)) {
                    Text(
                        text = connectionState.message,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.bodySmall
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(
                            onClick = {
                                val report = buildAppCheckReport(context.packageName, siteKey, connectionState.message)
                                AndroidProtectionHelper.copyTextSecurely(context, "Chatter AI Diagnostics", report)
                                onNotify("Copied App Check config details")
                            },
                            modifier = Modifier.testTag("ai_copy_config_button")
                        ) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Copy config")
                        }
                    }
                }
            }
        }

        if (messages.isEmpty()) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                colors = listOf(
                                    MaterialTheme.colorScheme.primary,
                                    MaterialTheme.colorScheme.tertiary
                                )
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = "Chatter AI",
                        tint = Color.White,
                        modifier = Modifier.size(34.dp)
                    )
                }
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = "Meet Chatter AI",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Ask questions, analyze photos, dictate prompts by voice, listen aloud, or translate into Hinglish.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(20.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AI_STARTERS.forEach { starter ->
                        AssistChip(
                            onClick = { onSendPrompt(starter) },
                            label = { Text(starter) },
                            leadingIcon = {
                                Icon(
                                    Icons.Rounded.AutoAwesome,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        )
                    }
                }
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(messages, key = { it.id }) { bubble ->
                    AiMessageCard(
                        bubble = bubble,
                        onCopy = {
                            AndroidProtectionHelper.copyTextSecurely(
                                context = context,
                                label = "Chatter AI",
                                text = bubble.text
                            )
                            onNotify("Copied AI response")
                        },
                        onSpeak = { onSpeak(bubble.text) },
                        onSaveToNotes = { onSaveToNotes(bubble.text) }
                    )
                }
            }
        }

        if (!error.isNullOrBlank()) {
            val isAppCheckError = error.contains("App Check", ignoreCase = true) ||
                error.contains("403", ignoreCase = true) ||
                error.contains("reCAPTCHA", ignoreCase = true)
            val siteKey = stringResource(R.string.recaptcha_site_key)
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
            ) {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                    Text(
                        text = error,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.bodySmall
                    )
                    if (canRetry || isAppCheckError) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            if (isAppCheckError) {
                                TextButton(
                                    onClick = {
                                        val report = buildAppCheckReport(context.packageName, siteKey, error)
                                        AndroidProtectionHelper.copyTextSecurely(context, "Chatter AI Diagnostics", report)
                                        onNotify("Copied App Check config details")
                                    },
                                    modifier = Modifier.testTag("ai_error_copy_config_button")
                                ) {
                                    Text("Copy config")
                                }
                            }
                            if (canRetry) {
                                TextButton(
                                    onClick = onRetryLastPrompt,
                                    modifier = Modifier.testTag("ai_retry_button")
                                ) {
                                    Text("Retry")
                                }
                            }
                        }
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            IconButton(
                onClick = {
                    photoPicker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                enabled = !isBusy,
                modifier = Modifier.testTag("ai_photo_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.AddPhotoAlternate,
                    contentDescription = "Analyze photo with AI",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
            OutlinedTextField(
                value = prompt,
                onValueChange = { if (it.length <= 2000) prompt = it },
                placeholder = { Text(stringResource(R.string.ai_prompt_hint)) },
                maxLines = 4,
                shape = RoundedCornerShape(24.dp),
                trailingIcon = {
                    IconButton(
                        onClick = {
                            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                putExtra(
                                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                                )
                                putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak to Chatter AI")
                            }
                            runCatching { speechLauncher.launch(intent) }
                                .onFailure { onNotify("Voice dictation unavailable on this device") }
                        },
                        modifier = Modifier.testTag("ai_voice_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Mic,
                            contentDescription = "Speak prompt",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    focusedBorderColor = Color.Transparent,
                    unfocusedBorderColor = Color.Transparent
                ),
                modifier = Modifier
                    .weight(1f)
                    .testTag("ai_prompt_input")
            )
            Spacer(modifier = Modifier.width(6.dp))
            Surface(
                shape = CircleShape,
                color = if (prompt.isNotBlank() && !isBusy) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.surfaceContainerHighest,
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable(enabled = prompt.isNotBlank() && !isBusy) {
                        val outgoing = prompt
                        prompt = ""
                        onSendPrompt(outgoing)
                    }
                    .testTag("ai_send_button")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (isBusy) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(20.dp),
                            color = MaterialTheme.colorScheme.primary
                        )
                    } else {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Send,
                            contentDescription = "Send to Chatter AI",
                            tint = if (prompt.isNotBlank()) MaterialTheme.colorScheme.onPrimary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AiMessageCard(
    bubble: AiChatBubble,
    onCopy: () -> Unit,
    onSpeak: () -> Unit,
    onSaveToNotes: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (bubble.isUser) Alignment.End else Alignment.Start
    ) {
        Surface(
            color = if (bubble.isUser) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow
            },
            shape = RoundedCornerShape(
                topStart = if (bubble.isUser) 18.dp else 6.dp,
                topEnd = if (bubble.isUser) 6.dp else 18.dp,
                bottomStart = 18.dp,
                bottomEnd = 18.dp
            ),
            tonalElevation = if (bubble.isUser) 0.dp else 1.dp,
            modifier = Modifier.widthIn(max = 320.dp)
        ) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                if (bubble.isUser && bubble.hasImage) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Image,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Photo attached",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                }
                if (!bubble.isUser) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.SmartToy,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Chatter AI",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                }
                if (bubble.text.isEmpty() && bubble.isStreaming) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Thinking…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    Text(
                        text = bubble.text,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (bubble.isUser) MaterialTheme.colorScheme.onPrimaryContainer
                        else MaterialTheme.colorScheme.onSurface
                    )
                }
                if (!bubble.isUser && !bubble.isStreaming && bubble.text.isNotBlank()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        IconButton(onClick = onCopy) {
                            Icon(
                                imageVector = Icons.Rounded.ContentCopy,
                                contentDescription = "Copy response",
                                modifier = Modifier.size(18.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = onSpeak) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                                contentDescription = "Read aloud",
                                modifier = Modifier.size(18.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = onSaveToNotes) {
                            Icon(
                                imageVector = Icons.Rounded.BookmarkAdd,
                                contentDescription = "Save to Saved Messages",
                                modifier = Modifier.size(18.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MessageDecisionPane(
    decisionState: UiState<MessageDecision>?,
    onAnalyzeMessage: (String) -> Unit,
    onClearDecision: () -> Unit
) {
    var inputText by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Sort, score & decide",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "Paste any incoming message to get a fast yes/no reply check, calibrated urgency score (0–100), tone, category, and recommended next step.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        OutlinedTextField(
            value = inputText,
            onValueChange = { if (it.length <= 1000) inputText = it },
            placeholder = { Text("Paste a message to check…") },
            minLines = 3,
            maxLines = 6,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("ai_decision_input")
        )

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            SAMPLE_DECISION_PROMPTS.forEach { sample ->
                AssistChip(
                    onClick = { inputText = sample },
                    label = { Text(sample.take(28) + if (sample.length > 28) "…" else "") }
                )
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = { onAnalyzeMessage(inputText) },
                enabled = inputText.isNotBlank() && decisionState !is UiState.Loading,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("ai_analyze_button")
            ) {
                Icon(Icons.Rounded.Schedule, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Analyze message")
            }
            if (decisionState != null) {
                TextButton(
                    onClick = {
                        inputText = ""
                        onClearDecision()
                    },
                    modifier = Modifier.height(48.dp)
                ) {
                    Text("Clear")
                }
            }
        }

        when (decisionState) {
            null -> Unit
            is UiState.Loading -> {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(20.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(strokeWidth = 2.5.dp, modifier = Modifier.size(22.dp))
                        Spacer(modifier = Modifier.width(12.dp))
                        Text("Scoring urgency and checking reply priority…")
                    }
                }
            }
            is UiState.Error -> {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = decisionState.message,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
            is UiState.Success -> {
                val d = decisionState.data
                val scoreColor = when {
                    d.urgencyScore >= 75 -> MaterialTheme.colorScheme.error
                    d.urgencyScore >= 45 -> MaterialTheme.colorScheme.tertiary
                    else -> MaterialTheme.colorScheme.primary
                }
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                color = if (d.needsReply) MaterialTheme.colorScheme.errorContainer
                                else MaterialTheme.colorScheme.primaryContainer,
                                shape = RoundedCornerShape(20.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = if (d.needsReply) Icons.Rounded.Schedule else Icons.Rounded.CheckCircle,
                                        contentDescription = null,
                                        tint = if (d.needsReply) MaterialTheme.colorScheme.onErrorContainer
                                        else MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = if (d.needsReply) "Needs reply: YES" else "Needs reply: NO",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = if (d.needsReply) MaterialTheme.colorScheme.onErrorContainer
                                        else MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                            }
                            Text(
                                text = "${d.urgencyScore}/100",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = scoreColor
                            )
                        }

                        LinearProgressIndicator(
                            progress = { d.urgencyScore / 100f },
                            color = scoreColor,
                            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp))
                        )

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            DecisionTag("Category: ${d.category}")
                            DecisionTag("Tone: ${d.tone}")
                            DecisionTag("Next: ${d.recommendedAction}")
                        }

                        if (d.reason.isNotBlank()) {
                            Text(
                                text = d.reason,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(24.dp))
    }
}

@Composable
private fun DecisionTag(text: String) {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        shape = RoundedCornerShape(10.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}

private fun decodeBitmapFromUri(context: android.content.Context, uri: Uri): Bitmap? {
    return runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val maxSide = maxOf(info.size.width, info.size.height)
                if (maxSide > 1280) {
                    val sample = (maxSide / 1280).coerceAtLeast(1)
                    decoder.setTargetSampleSize(sample)
                }
            }
        } else {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                return@runCatching null
            }
            val maxSide = maxOf(bounds.outWidth, bounds.outHeight)
            var sampleSize = 1
            while (maxSide / sampleSize > 1280) {
                sampleSize *= 2
            }
            val decodeOptions = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
            }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOptions)
            }
        }
    }.getOrNull()
}

private fun buildAppCheckReport(
    packageName: String,
    siteKey: String,
    errorMessage: String
): String {
    val initErr = AppCheckState.lastInitError?.takeIf { it.isNotBlank() } ?: "none"
    return buildString {
        appendLine("Chatter AI / App Check Diagnostics")
        appendLine("Package: $packageName")
        appendLine("Firebase Project: gen-lang-client-0071947037")
        appendLine("App Check Provider: ${AppCheckState.activeProviderName}")
        appendLine("Init Error: $initErr")
        appendLine("reCAPTCHA Site Key: $siteKey")
        appendLine("Last Error: $errorMessage")
    }.trim()
}
