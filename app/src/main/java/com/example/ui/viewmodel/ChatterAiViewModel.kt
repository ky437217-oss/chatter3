package com.example.ui.viewmodel

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AiChatBubble
import com.example.data.ChatTriageResult
import com.example.data.ChatterAiService
import com.example.data.Conversation
import com.example.data.Message
import com.example.data.MessageDecision
import com.example.data.RewriteTone
import com.example.data.SecurityGuard
import com.example.data.ThreadCatchUp
import com.example.data.UiState
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.content
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

class ChatterAiViewModel(
    private val aiService: ChatterAiService = ChatterAiService()
) : ViewModel() {

    private var appContext: Context? = null
    private var persistenceUserId: String? = null
    private var lastFailedPrompt: String? = null

    // 1. Inbox AI Priority Triage ("Sort, score & decide")
    private val _triageMap = MutableStateFlow<Map<String, ChatTriageResult>>(emptyMap())
    val triageMap: StateFlow<Map<String, ChatTriageResult>> = _triageMap.asStateFlow()

    private val _isTriaging = MutableStateFlow(false)
    val isTriaging: StateFlow<Boolean> = _isTriaging.asStateFlow()

    private val _sortByPriority = MutableStateFlow(false)
    val sortByPriority: StateFlow<Boolean> = _sortByPriority.asStateFlow()

    private val _triageError = MutableStateFlow<String?>(null)
    val triageError: StateFlow<String?> = _triageError.asStateFlow()

    // 2. Thread Catch-Up Summary
    private val _catchUpState = MutableStateFlow<UiState<ThreadCatchUp>?>(null)
    val catchUpState: StateFlow<UiState<ThreadCatchUp>?> = _catchUpState.asStateFlow()

    // 3. Smart Replies (scoped by conversation id)
    private val _smartRepliesMap = MutableStateFlow<Map<String, List<String>>>(emptyMap())
    val smartRepliesMap: StateFlow<Map<String, List<String>>> = _smartRepliesMap.asStateFlow()

    private val _isGeneratingReplies = MutableStateFlow(false)
    val isGeneratingReplies: StateFlow<Boolean> = _isGeneratingReplies.asStateFlow()

    private val _repliesError = MutableStateFlow<String?>(null)
    val repliesError: StateFlow<String?> = _repliesError.asStateFlow()

    // 4. Tone Rewriter
    private val _isRewriting = MutableStateFlow(false)
    val isRewriting: StateFlow<Boolean> = _isRewriting.asStateFlow()

    // 5. AI Studio Message Checker ("Sort, score & decide")
    private val _decisionState = MutableStateFlow<UiState<MessageDecision>?>(null)
    val decisionState: StateFlow<UiState<MessageDecision>?> = _decisionState.asStateFlow()

    // 6. AI Studio Multi-turn Assistant Chat (persisted locally per user)
    private val assistantHistory = mutableListOf<Content>()
    private val _assistantMessages = MutableStateFlow<List<AiChatBubble>>(emptyList())
    val assistantMessages: StateFlow<List<AiChatBubble>> = _assistantMessages.asStateFlow()

    private val _isAssistantBusy = MutableStateFlow(false)
    val isAssistantBusy: StateFlow<Boolean> = _isAssistantBusy.asStateFlow()

    private val _assistantError = MutableStateFlow<String?>(null)
    val assistantError: StateFlow<String?> = _assistantError.asStateFlow()

    private val _canRetryAssistant = MutableStateFlow(false)
    val canRetryAssistant: StateFlow<Boolean> = _canRetryAssistant.asStateFlow()

    // 7. Translator & Tone Polisher
    private val _translationState = MutableStateFlow<UiState<String>?>(null)
    val translationState: StateFlow<UiState<String>?> = _translationState.asStateFlow()

    // 8. Real Firebase AI Connection Check
    private val _aiConnectionState = MutableStateFlow<UiState<Long>?>(null)
    val aiConnectionState: StateFlow<UiState<Long>?> = _aiConnectionState.asStateFlow()

    // 9. Status Caption AI Generator
    private val _isGeneratingStatus = MutableStateFlow(false)
    val isGeneratingStatus: StateFlow<Boolean> = _isGeneratingStatus.asStateFlow()

    fun attachPersistence(context: Context, userId: String) {
        if (persistenceUserId == userId && appContext != null) return
        appContext = context.applicationContext
        persistenceUserId = userId
        restoreHistory()
    }

    fun toggleSortByPriority() {
        _sortByPriority.value = !_sortByPriority.value
    }

    fun clearTriageError() {
        _triageError.value = null
    }

    fun dismissCatchUp() {
        _catchUpState.value = null
    }

    fun clearSmartReplies(conversationId: String) {
        _smartRepliesMap.value = _smartRepliesMap.value - conversationId
        _repliesError.value = null
    }

    fun clearDecision() {
        _decisionState.value = null
    }

    fun clearTranslation() {
        _translationState.value = null
    }

    fun resetAssistantChat() {
        assistantHistory.clear()
        _assistantMessages.value = emptyList()
        _assistantError.value = null
        _canRetryAssistant.value = false
        lastFailedPrompt = null
        persistHistory()
    }

    fun checkAiConnection() {
        if (_aiConnectionState.value is UiState.Loading) return
        viewModelScope.launch {
            _aiConnectionState.value = UiState.Loading
            try {
                val latencyMs = aiService.pingConnection()
                _aiConnectionState.value = UiState.Success(latencyMs)
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "AI connection check timed out", e)
                _aiConnectionState.value = UiState.Error("Timed out contacting Firebase AI Logic.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "AI connection check failed", e)
                _aiConnectionState.value = UiState.Error(
                    ChatterAiService.formatAiError(e, "Could not reach Chatter AI.")
                )
            }
        }
    }

    fun runInboxTriage(
        currentUserId: String,
        conversations: List<Conversation>,
        onDone: (String) -> Unit = {}
    ) {
        if (conversations.isEmpty() || _isTriaging.value) return
        when (val limit = SecurityGuard.checkRateLimit(SecurityGuard.Action.AI_REQUEST)) {
            is SecurityGuard.RateLimitResult.Limited -> {
                _triageError.value = limit.message
                return
            }
            SecurityGuard.RateLimitResult.Allowed -> Unit
        }
        viewModelScope.launch {
            _isTriaging.value = true
            _triageError.value = null
            try {
                val results = aiService.triageInbox(currentUserId, conversations)
                _triageMap.value = results
                _sortByPriority.value = true
                val urgentCount = results.values.count { it.priority == "urgent" || it.needsReply }
                onDone("Sorted ${results.size} chats • $urgentCount need attention")
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Inbox triage timed out", e)
                _triageError.value = "AI triage timed out. Please try again."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Inbox triage failed", e)
                _triageError.value = ChatterAiService.formatAiError(e, "AI triage failed.")
            } finally {
                _isTriaging.value = false
            }
        }
    }

    fun runThreadCatchUp(
        conversationTitle: String,
        currentUserId: String,
        messages: List<Message>
    ) {
        when (val limit = SecurityGuard.checkRateLimit(SecurityGuard.Action.AI_REQUEST)) {
            is SecurityGuard.RateLimitResult.Limited -> {
                _catchUpState.value = UiState.Error(limit.message)
                return
            }
            SecurityGuard.RateLimitResult.Allowed -> Unit
        }
        viewModelScope.launch {
            _catchUpState.value = UiState.Loading
            try {
                val summary = aiService.summarizeThread(conversationTitle, currentUserId, messages)
                _catchUpState.value = UiState.Success(summary)
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Thread catch-up timed out", e)
                _catchUpState.value = UiState.Error("Catch-up timed out. Please try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Thread catch-up failed", e)
                _catchUpState.value = UiState.Error(
                    ChatterAiService.formatAiError(e, "Could not summarize this chat.")
                )
            }
        }
    }

    fun loadSmartReplies(
        conversationId: String,
        conversationTitle: String,
        currentUserId: String,
        messages: List<Message>
    ) {
        if (_isGeneratingReplies.value) return
        when (val limit = SecurityGuard.checkRateLimit(SecurityGuard.Action.AI_REQUEST)) {
            is SecurityGuard.RateLimitResult.Limited -> {
                _repliesError.value = limit.message
                return
            }
            SecurityGuard.RateLimitResult.Allowed -> Unit
        }
        viewModelScope.launch {
            _isGeneratingReplies.value = true
            _repliesError.value = null
            try {
                val replies = aiService.generateSmartReplies(conversationTitle, currentUserId, messages)
                _smartRepliesMap.value = _smartRepliesMap.value + (conversationId to replies)
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Smart replies timed out", e)
                _repliesError.value = "Smart replies timed out. Try again."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Smart replies failed", e)
                _repliesError.value = ChatterAiService.formatAiError(e, "Failed to generate replies.")
            } finally {
                _isGeneratingReplies.value = false
            }
        }
    }

    fun rewriteDraft(
        draft: String,
        tone: RewriteTone,
        onRewritten: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        if (draft.isBlank() || _isRewriting.value) return
        when (val limit = SecurityGuard.checkRateLimit(SecurityGuard.Action.AI_REQUEST)) {
            is SecurityGuard.RateLimitResult.Limited -> {
                onError(limit.message)
                return
            }
            SecurityGuard.RateLimitResult.Allowed -> Unit
        }
        viewModelScope.launch {
            _isRewriting.value = true
            try {
                val updated = aiService.rewriteDraft(draft, tone)
                onRewritten(updated)
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Rewrite timed out", e)
                onError("Rewrite timed out. Please try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Rewrite failed", e)
                onError(ChatterAiService.formatAiError(e, "Could not rewrite draft."))
            } finally {
                _isRewriting.value = false
            }
        }
    }

    fun runTranslation(text: String, targetLanguage: String, tone: RewriteTone?) {
        val clean = SecurityGuard.sanitizeText(text, 2000)
        if (clean.isEmpty()) return
        when (val limit = SecurityGuard.checkRateLimit(SecurityGuard.Action.AI_REQUEST)) {
            is SecurityGuard.RateLimitResult.Limited -> {
                _translationState.value = UiState.Error(limit.message)
                return
            }
            SecurityGuard.RateLimitResult.Allowed -> Unit
        }
        viewModelScope.launch {
            _translationState.value = UiState.Loading
            try {
                val output = aiService.translateText(clean, targetLanguage, tone)
                _translationState.value = UiState.Success(output)
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Translation timed out", e)
                _translationState.value = UiState.Error("Translation timed out. Please try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Translation failed", e)
                _translationState.value = UiState.Error(
                    ChatterAiService.formatAiError(e, "Translation failed.")
                )
            }
        }
    }

    fun generatePulseCaption(
        topic: String,
        mood: String,
        onResult: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        if (_isGeneratingStatus.value) return
        when (val limit = SecurityGuard.checkRateLimit(SecurityGuard.Action.AI_REQUEST)) {
            is SecurityGuard.RateLimitResult.Limited -> {
                onError(limit.message)
                return
            }
            SecurityGuard.RateLimitResult.Allowed -> Unit
        }
        viewModelScope.launch {
            _isGeneratingStatus.value = true
            try {
                val caption = aiService.generateStatusCaption(topic.trim(), mood)
                onResult(caption)
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Status caption timed out", e)
                onError("AI caption timed out. Try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Status caption failed", e)
                onError(ChatterAiService.formatAiError(e, "Could not generate status."))
            } finally {
                _isGeneratingStatus.value = false
            }
        }
    }

    fun analyzeMessage(messageText: String) {
        if (messageText.isBlank()) return
        when (val limit = SecurityGuard.checkRateLimit(SecurityGuard.Action.AI_REQUEST)) {
            is SecurityGuard.RateLimitResult.Limited -> {
                _decisionState.value = UiState.Error(limit.message)
                return
            }
            SecurityGuard.RateLimitResult.Allowed -> Unit
        }
        viewModelScope.launch {
            _decisionState.value = UiState.Loading
            try {
                val result = aiService.analyzeMessageDecision(messageText.trim())
                _decisionState.value = UiState.Success(result)
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Message check timed out", e)
                _decisionState.value = UiState.Error("Analysis timed out. Please try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Message check failed", e)
                _decisionState.value = UiState.Error(
                    ChatterAiService.formatAiError(e, "Could not analyze message.")
                )
            }
        }
    }

    fun retryLastAssistantPrompt() {
        val prompt = lastFailedPrompt ?: return
        sendAssistantPrompt(prompt)
    }

    fun sendAssistantPrompt(
        prompt: String,
        onCompleteNotify: ((title: String, body: String) -> Unit)? = null
    ) {
        val trimmed = SecurityGuard.sanitizeText(prompt, 2000)
        if (trimmed.isEmpty() || _isAssistantBusy.value) return
        when (val limit = SecurityGuard.checkRateLimit(SecurityGuard.Action.AI_REQUEST)) {
            is SecurityGuard.RateLimitResult.Limited -> {
                _assistantError.value = limit.message
                _canRetryAssistant.value = false
                return
            }
            SecurityGuard.RateLimitResult.Allowed -> Unit
        }

        val userBubble = AiChatBubble(
            id = UUID.randomUUID().toString(),
            isUser = true,
            text = trimmed
        )
        val aiBubbleId = UUID.randomUUID().toString()
        val placeholderAi = AiChatBubble(
            id = aiBubbleId,
            isUser = false,
            text = "",
            isStreaming = true
        )

        _assistantMessages.value = _assistantMessages.value + userBubble + placeholderAi
        _assistantError.value = null
        _canRetryAssistant.value = false
        lastFailedPrompt = null
        _isAssistantBusy.value = true

        viewModelScope.launch {
            try {
                val finalReply = aiService.streamAssistantTurn(
                    history = assistantHistory.toList(),
                    userMessage = trimmed
                ) { accumulated ->
                    _assistantMessages.value = _assistantMessages.value.map { bubble ->
                        if (bubble.id == aiBubbleId) {
                            bubble.copy(text = accumulated, isStreaming = true)
                        } else bubble
                    }
                }
                if (finalReply.isNotBlank()) {
                    assistantHistory.add(content("user") { text(trimmed) })
                    assistantHistory.add(content("model") { text(finalReply) })
                    _assistantMessages.value = _assistantMessages.value.map { bubble ->
                        if (bubble.id == aiBubbleId) {
                            bubble.copy(text = finalReply, isStreaming = false)
                        } else bubble
                    }
                    persistHistory()
                    onCompleteNotify?.invoke("Chatter AI replied", finalReply.take(120))
                } else {
                    _assistantMessages.value = _assistantMessages.value.filterNot { it.id == aiBubbleId }
                    lastFailedPrompt = trimmed
                    _canRetryAssistant.value = true
                    _assistantError.value = "Chatter AI returned an empty response."
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "AI assistant timed out", e)
                _assistantMessages.value = _assistantMessages.value.filterNot { it.id == aiBubbleId }
                lastFailedPrompt = trimmed
                _canRetryAssistant.value = true
                _assistantError.value = "Request timed out. Please try again."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "AI assistant failed", e)
                _assistantMessages.value = _assistantMessages.value.filterNot { it.id == aiBubbleId }
                lastFailedPrompt = trimmed
                _canRetryAssistant.value = true
                _assistantError.value = ChatterAiService.formatAiError(e, "AI assistant failed.")
            } finally {
                _isAssistantBusy.value = false
            }
        }
    }

    fun sendAssistantImagePrompt(
        bitmap: Bitmap,
        prompt: String,
        onCompleteNotify: ((title: String, body: String) -> Unit)? = null
    ) {
        if (_isAssistantBusy.value) return
        when (val limit = SecurityGuard.checkRateLimit(SecurityGuard.Action.AI_REQUEST)) {
            is SecurityGuard.RateLimitResult.Limited -> {
                _assistantError.value = limit.message
                return
            }
            SecurityGuard.RateLimitResult.Allowed -> Unit
        }
        val cleanPrompt = SecurityGuard.sanitizeText(prompt, 1000)
            .ifBlank { "Describe this photo and extract any helpful text or details." }

        val userBubble = AiChatBubble(
            id = UUID.randomUUID().toString(),
            isUser = true,
            text = cleanPrompt,
            hasImage = true
        )
        val aiBubbleId = UUID.randomUUID().toString()
        val placeholderAi = AiChatBubble(
            id = aiBubbleId,
            isUser = false,
            text = "",
            isStreaming = true
        )

        _assistantMessages.value = _assistantMessages.value + userBubble + placeholderAi
        _assistantError.value = null
        _canRetryAssistant.value = false
        _isAssistantBusy.value = true

        viewModelScope.launch {
            try {
                val finalReply = aiService.streamImageTurn(
                    bitmap = bitmap,
                    userPrompt = cleanPrompt
                ) { accumulated ->
                    _assistantMessages.value = _assistantMessages.value.map { bubble ->
                        if (bubble.id == aiBubbleId) {
                            bubble.copy(text = accumulated, isStreaming = true)
                        } else bubble
                    }
                }
                if (finalReply.isNotBlank()) {
                    assistantHistory.add(content("user") { text("[Photo] $cleanPrompt") })
                    assistantHistory.add(content("model") { text(finalReply) })
                    _assistantMessages.value = _assistantMessages.value.map { bubble ->
                        if (bubble.id == aiBubbleId) {
                            bubble.copy(text = finalReply, isStreaming = false)
                        } else bubble
                    }
                    persistHistory()
                    onCompleteNotify?.invoke("Chatter AI analyzed photo", finalReply.take(120))
                } else {
                    _assistantMessages.value = _assistantMessages.value.filterNot { it.id == aiBubbleId }
                    _assistantError.value = "Chatter AI returned an empty response."
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "AI image analysis timed out", e)
                _assistantMessages.value = _assistantMessages.value.filterNot { it.id == aiBubbleId }
                _assistantError.value = "Photo analysis timed out. Please try again."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "AI image analysis failed", e)
                _assistantMessages.value = _assistantMessages.value.filterNot { it.id == aiBubbleId }
                _assistantError.value = ChatterAiService.formatAiError(e, "Could not analyze photo.")
            } finally {
                _isAssistantBusy.value = false
            }
        }
    }

    private fun persistHistory() {
        val ctx = appContext ?: return
        val uid = persistenceUserId ?: return
        runCatching {
            val prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val recent = _assistantMessages.value.filter { !it.isStreaming && it.text.isNotBlank() }.takeLast(40)
            val array = JSONArray()
            recent.forEach { bubble ->
                array.put(
                    JSONObject().apply {
                        put("id", bubble.id)
                        put("isUser", bubble.isUser)
                        put("text", bubble.text)
                        put("hasImage", bubble.hasImage)
                    }
                )
            }
            prefs.edit().putString("history_$uid", array.toString()).apply()
        }
    }

    private fun restoreHistory() {
        val ctx = appContext ?: return
        val uid = persistenceUserId ?: return
        runCatching {
            val prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val raw = prefs.getString("history_$uid", null) ?: return
            val array = JSONArray(raw)
            val restored = mutableListOf<AiChatBubble>()
            val restoredContent = mutableListOf<Content>()
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                val text = obj.optString("text")
                if (text.isBlank()) continue
                val isUser = obj.optBoolean("isUser", false)
                val hasImage = obj.optBoolean("hasImage", false)
                restored.add(
                    AiChatBubble(
                        id = obj.optString("id", UUID.randomUUID().toString()),
                        isUser = isUser,
                        text = text,
                        isStreaming = false,
                        hasImage = hasImage
                    )
                )
                restoredContent.add(content(if (isUser) "user" else "model") { text(text) })
            }
            assistantHistory.clear()
            assistantHistory.addAll(restoredContent)
            _assistantMessages.value = restored
        }
    }

    private companion object {
        const val TAG = "ChatterAiVM"
        const val PREFS_NAME = "chatter_ai_history"
    }
}
