package com.example.data

import android.graphics.Bitmap
import android.os.SystemClock
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val AI_TAG = "ChatterAiService"
private const val PRIMARY_MODEL = "gemini-4-hydrogen"
private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded"
)

data class ChatTriageResult(
    val conversationId: String,
    val score: Int,
    val priority: String,
    val category: String,
    val needsReply: Boolean,
    val reason: String
)

data class ThreadCatchUp(
    val summaryBullets: List<String>,
    val actionItems: List<String>,
    val needsReply: Boolean,
    val urgencyScore: Int,
    val mood: String
)

data class MessageDecision(
    val needsReply: Boolean,
    val urgencyScore: Int,
    val category: String,
    val tone: String,
    val recommendedAction: String,
    val reason: String
)

data class AiChatBubble(
    val id: String,
    val isUser: Boolean,
    val text: String,
    val isStreaming: Boolean = false,
    val hasImage: Boolean = false
)

enum class RewriteTone(val label: String, val instruction: String) {
    FRIENDLY("Friendly", "warm, friendly, and natural"),
    PROFESSIONAL("Pro", "concise, polite, and professional"),
    SHORT("Shorter", "very short and crisp while preserving meaning"),
    HINGLISH("Hinglish", "natural everyday Hinglish (Hindi written in English script)")
}

class ChatterAiService {

    private fun buildTextModel(
        modelName: String,
        level: ThinkingLevel,
        systemText: String
    ): GenerativeModel = Firebase.ai.generativeModel(
        modelName = modelName,
        generationConfig = generationConfig {
            thinkingConfig = thinkingConfig {
                thinkingLevel = level
            }
        },
        systemInstruction = content {
            text(systemText)
        }
    )

    private fun buildJsonModel(
        modelName: String,
        level: ThinkingLevel,
        schema: Schema,
        maxTokens: Int,
        systemText: String? = null
    ): GenerativeModel = Firebase.ai.generativeModel(
        modelName = modelName,
        generationConfig = generationConfig {
            responseMimeType = "application/json"
            responseSchema = schema
            maxOutputTokens = maxTokens
            thinkingConfig = thinkingConfig {
                thinkingLevel = level
            }
        },
        systemInstruction = systemText?.let { instruction ->
            content { text(instruction) }
        }
    )

    // Multi-turn AI assistant & general text generation
    private val assistantSystem =
        "You are Chatter AI, a sharp, friendly built-in messaging assistant inside the Chatter Android app. " +
            "Help users draft replies, organize ideas, translate (including Hindi/Hinglish), plan events, " +
            "and summarize conversations clearly in concise plain text."

    private val primaryAssistantModel by lazy {
        buildTextModel(PRIMARY_MODEL, ThinkingLevel.LOW, assistantSystem)
    }
    private val fallbackAssistantModel by lazy {
        buildTextModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL, assistantSystem)
    }

    // Tone rewriter
    private val rewriterSystem =
        "Rewrite the user's draft message in the requested tone. " +
            "Return ONLY the rewritten message text with no quotes, markdown, or extra commentary."

    private val primaryRewriteModel by lazy {
        buildTextModel(PRIMARY_MODEL, ThinkingLevel.LOW, rewriterSystem)
    }
    private val fallbackRewriteModel by lazy {
        buildTextModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL, rewriterSystem)
    }

    // Translator & Tone Polisher
    private val translatorSystem =
        "You are an expert multilingual translator and message editor. Translate accurately while sounding natural for chat. " +
            "Return ONLY the translated/polished text with no quotes, explanations, or markdown."

    private val primaryTranslateModel by lazy {
        buildTextModel(PRIMARY_MODEL, ThinkingLevel.LOW, translatorSystem)
    }
    private val fallbackTranslateModel by lazy {
        buildTextModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL, translatorSystem)
    }

    // Status Caption Writer
    private val statusWriterSystem =
        "Write one catchy, authentic short status update (max 140 characters) suitable for a colorful mood card in a messaging app. " +
            "Return ONLY the status text with at most 2 fitting emojis and no quotes."

    private val fastStatusModel by lazy {
        buildTextModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL, statusWriterSystem)
    }

    // Fast health check model
    private val healthCheckModel by lazy {
        buildTextModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL, "Reply with the single word OK.")
    }

    // 1. Inbox AI Priority Triage Schema
    private val triageSchema = Schema.obj(
        properties = mapOf(
            "items" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "conversationId" to Schema.string(description = "Exact conversation id from input"),
                        "score" to Schema.integer(description = "Calibrated urgency/priority score from 0 to 100"),
                        "priority" to Schema.enumeration(
                            values = listOf("urgent", "important", "normal", "low"),
                            description = "Priority tier"
                        ),
                        "category" to Schema.enumeration(
                            values = listOf("Work", "Personal", "Plans", "Notes", "Update"),
                            description = "Best category label"
                        ),
                        "needsReply" to Schema.boolean(description = "True if the user should reply soon"),
                        "reason" to Schema.string(description = "Short reason under 8 words")
                    )
                ),
                description = "Priority triage entries for each conversation"
            )
        )
    )

    private val primaryTriageModel by lazy {
        buildJsonModel(
            modelName = PRIMARY_MODEL,
            level = ThinkingLevel.LOW,
            schema = triageSchema,
            maxTokens = 8192,
            systemText = "You triage a messaging inbox. Assign calibrated 0-100 scores, priority tiers, categories, needsReply checks, and short reasons."
        )
    }
    private val fallbackTriageModel by lazy {
        buildJsonModel(
            modelName = FALLBACK_MODEL,
            level = ThinkingLevel.MINIMAL,
            schema = triageSchema,
            maxTokens = 8192,
            systemText = "You triage a messaging inbox. Assign calibrated 0-100 scores, priority tiers, categories, needsReply checks, and short reasons."
        )
    }

    // 2. Thread Catch-Up Schema
    private val catchUpSchema = Schema.obj(
        properties = mapOf(
            "summaryBullets" to Schema.array(
                items = Schema.string(description = "Concise bullet summary point"),
                description = "2 to 4 concise bullet points"
            ),
            "actionItems" to Schema.array(
                items = Schema.string(description = "Specific follow-up or decision"),
                description = "0 to 3 action items extracted from the chat"
            ),
            "needsReply" to Schema.boolean(description = "Whether the current user likely owes a reply"),
            "urgencyScore" to Schema.integer(description = "Urgency score from 0 to 100"),
            "mood" to Schema.enumeration(
                values = listOf("Friendly", "Focused", "Urgent", "Casual", "Celebratory", "Neutral"),
                description = "Overall conversation tone"
            )
        )
    )

    private val primaryCatchUpModel by lazy {
        buildJsonModel(
            modelName = PRIMARY_MODEL,
            level = ThinkingLevel.LOW,
            schema = catchUpSchema,
            maxTokens = 4096
        )
    }
    private val fallbackCatchUpModel by lazy {
        buildJsonModel(
            modelName = FALLBACK_MODEL,
            level = ThinkingLevel.MINIMAL,
            schema = catchUpSchema,
            maxTokens = 4096
        )
    }

    // 3. Smart Replies Schema
    private val smartRepliesSchema = Schema.obj(
        properties = mapOf(
            "replies" to Schema.array(
                items = Schema.string(description = "Short natural chat reply under 14 words"),
                description = "Exactly 3 diverse quick reply options"
            )
        )
    )

    private val primaryRepliesModel by lazy {
        buildJsonModel(
            modelName = PRIMARY_MODEL,
            level = ThinkingLevel.LOW,
            schema = smartRepliesSchema,
            maxTokens = 4096
        )
    }
    private val fallbackRepliesModel by lazy {
        buildJsonModel(
            modelName = FALLBACK_MODEL,
            level = ThinkingLevel.MINIMAL,
            schema = smartRepliesSchema,
            maxTokens = 4096
        )
    }

    // 4. Quick Message Decision / Rubric Check Schema ("Sort, score & decide")
    private val decisionSchema = Schema.obj(
        properties = mapOf(
            "needsReply" to Schema.boolean(description = "Yes/no whether this message warrants a reply"),
            "urgencyScore" to Schema.integer(description = "Calibrated urgency score from 0 to 100"),
            "category" to Schema.enumeration(
                values = listOf("Work", "Personal", "Plans", "Request", "Update", "Reminder"),
                description = "Message category"
            ),
            "tone" to Schema.enumeration(
                values = listOf("Urgent", "Friendly", "Formal", "Casual", "Concerned", "Question"),
                description = "Detected sender tone"
            ),
            "recommendedAction" to Schema.enumeration(
                values = listOf("Reply now", "Reply later today", "Acknowledge with reaction", "Save as note", "No action needed"),
                description = "Best next step"
            ),
            "reason" to Schema.string(description = "Brief 1-sentence justification")
        )
    )

    private val primaryDecisionModel by lazy {
        buildJsonModel(
            modelName = PRIMARY_MODEL,
            level = ThinkingLevel.LOW,
            schema = decisionSchema,
            maxTokens = 4096
        )
    }
    private val fallbackDecisionModel by lazy {
        buildJsonModel(
            modelName = FALLBACK_MODEL,
            level = ThinkingLevel.MINIMAL,
            schema = decisionSchema,
            maxTokens = 4096
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(AI_TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(AI_TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    private suspend fun streamText(model: GenerativeModel, prompt: String): String {
        val buffer = StringBuilder()
        model.generateContentStream(prompt).collect { chunk ->
            val delta = chunk.text
            if (!delta.isNullOrEmpty()) {
                buffer.append(delta)
            }
        }
        return buffer.toString()
    }

    private fun extractJsonObject(raw: String): JSONObject {
        val trimmed = raw.trim()
        val cleaned = if (trimmed.startsWith("```")) {
            trimmed.removePrefix("```json")
                .removePrefix("```")
                .removeSuffix("```")
                .trim()
        } else trimmed
        val start = cleaned.indexOf('{')
        val end = cleaned.lastIndexOf('}')
        val slice = if (start in 0 until end) cleaned.substring(start, end + 1) else cleaned
        return JSONObject(slice)
    }

    suspend fun triageInbox(
        currentUserId: String,
        conversations: List<Conversation>
    ): Map<String, ChatTriageResult> {
        val subset = conversations.take(25)
        if (subset.isEmpty()) return emptyMap()

        val prompt = buildString {
            appendLine("Score, categorize, and prioritize these messaging conversations for the current user:")
            subset.forEach { conv ->
                val title = conv.displayTitle(currentUserId)
                val unread = conv.unreadCountFor(currentUserId)
                val fromOther = conv.lastMessageSenderId.isNotBlank() && conv.lastMessageSenderId != currentUserId
                val snippet = conv.lastMessageText.replace("\n", " ").take(160)
                appendLine(
                    "- id=\"${conv.id}\" type=\"${conv.type}\" title=\"$title\" unread=$unread fromOther=$fromOther last=\"$snippet\""
                )
            }
        }

        val jsonText = runWithFallback(primaryTriageModel, fallbackTriageModel) { model ->
            streamText(model, prompt)
        }
        if (jsonText.isBlank()) throw IllegalStateException("AI returned an empty triage response.")

        val root = extractJsonObject(jsonText)
        val array = root.optJSONArray("items") ?: return emptyMap()
        val results = mutableMapOf<String, ChatTriageResult>()
        for (i in 0 until array.length()) {
            val item = array.getJSONObject(i)
            val id = item.getString("conversationId")
            results[id] = ChatTriageResult(
                conversationId = id,
                score = item.optInt("score", 50).coerceIn(0, 100),
                priority = item.optString("priority", "normal"),
                category = item.optString("category", "Personal"),
                needsReply = item.optBoolean("needsReply", false),
                reason = item.optString("reason", "")
            )
        }
        return results
    }

    suspend fun summarizeThread(
        conversationTitle: String,
        currentUserId: String,
        messages: List<Message>
    ): ThreadCatchUp {
        val recent = messages.filter { !it.deleted }.takeLast(35)
        val prompt = buildString {
            appendLine("Summarize this chat thread \"$conversationTitle\" and check if the current user (labeled YOU) needs to reply.")
            recent.forEach { msg ->
                val who = if (msg.senderId == currentUserId) "YOU" else msg.senderName.ifBlank { "Peer" }
                val body = msg.text.replace("\n", " ").take(240)
                appendLine("$who: $body")
            }
        }

        val jsonText = runWithFallback(primaryCatchUpModel, fallbackCatchUpModel) { model ->
            streamText(model, prompt)
        }
        if (jsonText.isBlank()) throw IllegalStateException("AI returned an empty summary.")

        val json = extractJsonObject(jsonText)
        val bulletsArr = json.optJSONArray("summaryBullets")
        val bullets = if (bulletsArr != null) {
            (0 until bulletsArr.length()).map { bulletsArr.getString(it) }
        } else emptyList()

        val actionsArr = json.optJSONArray("actionItems")
        val actions = if (actionsArr != null) {
            (0 until actionsArr.length()).map { actionsArr.getString(it) }
        } else emptyList()

        return ThreadCatchUp(
            summaryBullets = bullets,
            actionItems = actions,
            needsReply = json.optBoolean("needsReply", false),
            urgencyScore = json.optInt("urgencyScore", 40).coerceIn(0, 100),
            mood = json.optString("mood", "Neutral")
        )
    }

    suspend fun generateSmartReplies(
        conversationTitle: String,
        currentUserId: String,
        messages: List<Message>
    ): List<String> {
        val recent = messages.filter { !it.deleted }.takeLast(12)
        val prompt = buildString {
            appendLine("Generate 3 short, natural reply suggestions for YOU to send next in the chat \"$conversationTitle\".")
            if (recent.isEmpty()) {
                appendLine("The conversation has no messages yet; suggest 3 warm conversation starters.")
            } else {
                recent.forEach { msg ->
                    val who = if (msg.senderId == currentUserId) "YOU" else msg.senderName.ifBlank { "Peer" }
                    appendLine("$who: ${msg.text.replace("\n", " ").take(180)}")
                }
            }
        }

        val jsonText = runWithFallback(primaryRepliesModel, fallbackRepliesModel) { model ->
            streamText(model, prompt)
        }
        if (jsonText.isBlank()) throw IllegalStateException("AI returned no reply suggestions.")

        val arr = extractJsonObject(jsonText).optJSONArray("replies") ?: return emptyList()
        return (0 until arr.length()).map { arr.getString(it).trim() }.filter { it.isNotBlank() }.take(3)
    }

    suspend fun rewriteDraft(draft: String, tone: RewriteTone): String {
        val prompt = "Tone: ${tone.instruction}\nDraft:\n$draft"
        val result = runWithFallback(primaryRewriteModel, fallbackRewriteModel) { model ->
            streamText(model, prompt)
        }.trim()
        if (result.isBlank()) throw IllegalStateException("AI returned an empty rewrite.")
        return result
    }

    suspend fun analyzeMessageDecision(messageText: String): MessageDecision {
        val prompt = "Evaluate this incoming chat message and classify it using the rubric:\n\"$messageText\""
        val jsonText = runWithFallback(primaryDecisionModel, fallbackDecisionModel) { model ->
            streamText(model, prompt)
        }
        if (jsonText.isBlank()) throw IllegalStateException("AI returned an empty check result.")

        val json = extractJsonObject(jsonText)
        return MessageDecision(
            needsReply = json.optBoolean("needsReply", false),
            urgencyScore = json.optInt("urgencyScore", 50).coerceIn(0, 100),
            category = json.optString("category", "Personal"),
            tone = json.optString("tone", "Casual"),
            recommendedAction = json.optString("recommendedAction", "Reply later today"),
            reason = json.optString("reason", "")
        )
    }

    suspend fun streamAssistantTurn(
        history: List<Content>,
        userMessage: String,
        onChunk: (accumulatedText: String) -> Unit
    ): String {
        return runWithFallback(primaryAssistantModel, fallbackAssistantModel) { model ->
            val chat = model.startChat(history = history)
            val buffer = StringBuilder()
            chat.sendMessageStream(userMessage).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                    onChunk(buffer.toString())
                }
            }
            buffer.toString()
        }
    }

    suspend fun streamImageTurn(
        bitmap: Bitmap,
        userPrompt: String,
        onChunk: (accumulatedText: String) -> Unit
    ): String {
        val scaled = scaleBitmapForVision(bitmap, maxSidePx = 1280)
        val safePrompt = userPrompt.ifBlank { "Describe this image clearly and highlight any useful details or text." }
        val payload = content {
            image(scaled)
            text(safePrompt)
        }
        return runWithFallback(primaryAssistantModel, fallbackAssistantModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(payload).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                    onChunk(buffer.toString())
                }
            }
            buffer.toString()
        }
    }

    suspend fun translateText(
        text: String,
        targetLanguage: String,
        tone: RewriteTone?
    ): String {
        val toneHint = tone?.let { "\nTone: ${it.instruction}" } ?: ""
        val prompt = "Target language: $targetLanguage$toneHint\nText:\n$text"
        val result = runWithFallback(primaryTranslateModel, fallbackTranslateModel) { model ->
            streamText(model, prompt)
        }.trim()
        if (result.isBlank()) throw IllegalStateException("AI returned an empty translation.")
        return result
    }

    suspend fun generateStatusCaption(topic: String, mood: String): String {
        val cleanTopic = topic.ifBlank { "my day" }
        val prompt = "Mood: $mood\nTopic: $cleanTopic\nWrite one short, natural status update."
        val result = withTimeout(PRIMARY_TIMEOUT_MS) {
            streamText(fastStatusModel, prompt)
        }.trim().trim('"')
        if (result.isBlank()) throw IllegalStateException("AI returned an empty status caption.")
        return result.take(260)
    }

    suspend fun pingConnection(): Long {
        val startedAt = SystemClock.elapsedRealtime()
        val reply = withTimeout(PRIMARY_TIMEOUT_MS) {
            streamText(healthCheckModel, "Ping")
        }
        if (reply.isBlank()) {
            throw IllegalStateException("Connected, but model returned an empty reply.")
        }
        return (SystemClock.elapsedRealtime() - startedAt).coerceAtLeast(1L)
    }

    private fun scaleBitmapForVision(source: Bitmap, maxSidePx: Int): Bitmap {
        val largest = maxOf(source.width, source.height)
        if (largest <= maxSidePx || largest <= 0) return source
        val ratio = maxSidePx.toFloat() / largest.toFloat()
        val targetW = (source.width * ratio).toInt().coerceAtLeast(1)
        val targetH = (source.height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(source, targetW, targetH, true)
    }

    companion object {
        fun formatAiError(error: Exception, fallbackMessage: String): String {
            val raw = error.localizedMessage ?: error.message.orEmpty()
            val lower = raw.lowercase()
            return when {
                "app check" in lower || "403" in lower || "permission_denied" in lower -> {
                    val provider = AppCheckState.activeProviderName
                    val detail = raw.replace('\n', ' ').trim().take(120)
                    val initErr = AppCheckState.lastInitError?.replace('\n', ' ')?.trim()?.take(100)
                    val detailPart = if (detail.isNotBlank()) " Detail: $detail" else ""
                    val initPart = if (!initErr.isNullOrBlank()) " (Init: $initErr)" else ""
                    "Chatter AI was blocked by Firebase App Check (403) using $provider.$detailPart$initPart"
                }
                "429" in lower || "quota" in lower || "rate limit" in lower ->
                    "AI quota reached for now. Wait a few seconds and tap Retry."
                "network" in lower || "unable to resolve host" in lower || "offline" in lower ->
                    "No internet connection. Reconnect and tap Retry."
                raw.isNotBlank() -> raw
                else -> fallbackMessage
            }
        }
    }
}
