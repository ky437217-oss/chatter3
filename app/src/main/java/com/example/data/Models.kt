package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val email: String = "",
    val photoUrl: String? = null,
    val about: String = "Hey there! I am using Chatter.",
    val phone: String? = null,
    val online: Boolean = true,
    @ServerTimestamp val lastSeenAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class DirectoryEntry(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val photoUrl: String? = null,
    val about: String = "Hey there! I am using Chatter.",
    val online: Boolean = true,
    val visibility: String = "public",
    @ServerTimestamp val lastSeenAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class Conversation(
    @DocumentId val id: String = "",
    val type: String = "direct",
    val title: String = "",
    val description: String? = null,
    val avatarColor: Long = 0L,
    val createdBy: String = "",
    val memberUids: List<String> = emptyList(),
    val memberNames: Map<String, String> = emptyMap(),
    val lastMessageText: String = "",
    val lastMessageSenderId: String = "",
    val lastMessageSenderName: String = "",
    val lastMessageType: String = "system",
    val lastMessageStatus: String = "sent",
    val unreadCounts: Map<String, Long> = emptyMap(),
    val mutedBy: List<String> = emptyList(),
    val pinnedBy: List<String> = emptyList(),
    @ServerTimestamp val lastMessageAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun displayTitle(currentUserId: String): String {
        return when (type) {
            "self" -> "Saved Messages"
            "group" -> title.ifBlank { "Group Chat" }
            else -> {
                val otherUid = memberUids.firstOrNull { it != currentUserId }
                memberNames[otherUid]?.takeIf { it.isNotBlank() } ?: title.ifBlank { "Chat" }
            }
        }
    }

    fun otherMemberUid(currentUserId: String): String? {
        return if (type == "direct") memberUids.firstOrNull { it != currentUserId } else null
    }

    fun unreadCountFor(userId: String): Int {
        return (unreadCounts[userId] ?: 0L).toInt().coerceAtLeast(0)
    }

    fun isPinnedByUser(userId: String): Boolean = userId in pinnedBy
    fun isMutedByUser(userId: String): Boolean = userId in mutedBy
}

@Keep
@IgnoreExtraProperties
data class Message(
    @DocumentId val id: String = "",
    val conversationId: String = "",
    val senderId: String = "",
    val senderName: String = "",
    val memberUids: List<String> = emptyList(),
    val text: String = "",
    val type: String = "text",
    val status: String = "sent",
    val attachmentName: String? = null,
    val attachmentUri: String? = null,
    val voiceDurationSec: Long? = null,
    val replyToId: String? = null,
    val replyToText: String? = null,
    val replyToSender: String? = null,
    val reactions: Map<String, String> = emptyMap(),
    val starredBy: List<String> = emptyList(),
    val deleted: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun isStarredByUser(userId: String): Boolean = userId in starredBy
}

@Keep
@IgnoreExtraProperties
data class StatusUpdate(
    @DocumentId val id: String = "",
    val userId: String = "",
    val userName: String = "",
    val userPhotoUrl: String? = null,
    val text: String = "",
    val backgroundColorIndex: Long = 0L,
    val visibility: String = "public",
    val viewedBy: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CallLog(
    @DocumentId val id: String = "",
    val peerId: String = "",
    val peerName: String = "",
    val peerPhotoUrl: String? = null,
    val conversationId: String? = null,
    val callType: String = "voice",
    val direction: String = "outgoing",
    val durationSec: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

enum class ChatFilter(val label: String) {
    ALL("All"),
    UNREAD("Unread"),
    GROUPS("Groups"),
    DIRECT("Direct")
}

enum class MainTab(val label: String) {
    CHATS("Inbox"),
    AI("AI"),
    UPDATES("Pulse"),
    CALLS("Calls"),
    CONTACTS("People")
}

sealed interface AppRoute {
    data object Home : AppRoute
    data class ChatDetail(val conversationId: String) : AppRoute
    data class ChatInfo(val conversationId: String) : AppRoute
    data object Settings : AppRoute
    data object StarredMessages : AppRoute
}
