package com.example.data

import android.content.Context
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlin.math.abs

class ChatterRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")

    private fun sanitizeIdSegment(raw: String): String =
        raw.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(50)

    private fun <T> Flow<T>.logFirestoreErrors(
        uid: String,
        operationType: OperationType,
        path: String
    ): Flow<T> = catch { error ->
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == uid) {
            handleFirestoreError(exceptionToLog, operationType, path)
        }
        throw error
    }

    // --- User Profile & Directory ---

    suspend fun ensureUserProfileSynced(): Result<UserProfile> {
        val user = auth.currentUser
            ?: return Result.failure(IllegalStateException("Not signed in"))
        val uid = user.uid
        val userRef = db.collection("users").document(uid)
        val dirRef = db.collection("directory").document(uid)
        return try {
            val existingUserSnap = userRef.get().await()
            val fallbackName = (user.displayName?.takeIf { it.isNotBlank() }
                ?: user.email?.substringBefore("@")?.takeIf { it.isNotBlank() }
                ?: "Chatter User").take(60)
            val photoUrl = SecurityGuard.sanitizeUri(user.photoUrl?.toString())
            val email = (user.email ?: "").take(200)

            val profile = if (!existingUserSnap.exists()) {
                val payload = mapOf(
                    "userId" to uid,
                    "displayName" to fallbackName,
                    "email" to email,
                    "photoUrl" to photoUrl,
                    "about" to "Hey there! I am using Chatter.",
                    "online" to true,
                    "lastSeenAt" to FieldValue.serverTimestamp(),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                userRef.set(payload).await()
                UserProfile(
                    id = uid,
                    userId = uid,
                    displayName = fallbackName,
                    email = email,
                    photoUrl = photoUrl,
                    about = "Hey there! I am using Chatter.",
                    online = true
                )
            } else {
                val updates = mutableMapOf<String, Any>(
                    "online" to true,
                    "lastSeenAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (photoUrl != null) updates["photoUrl"] = photoUrl
                userRef.update(updates).await()
                existingUserSnap.toObject(
                    UserProfile::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                ) ?: UserProfile(id = uid, userId = uid, displayName = fallbackName, email = email)
            }

            val existingDirSnap = dirRef.get().await()
            if (!existingDirSnap.exists()) {
                val dirPayload = mapOf(
                    "userId" to uid,
                    "displayName" to profile.displayName.ifBlank { fallbackName }.take(60),
                    "photoUrl" to (profile.photoUrl ?: photoUrl),
                    "about" to profile.about.take(140),
                    "online" to true,
                    "visibility" to "public",
                    "lastSeenAt" to FieldValue.serverTimestamp(),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                dirRef.set(dirPayload).await()
            } else {
                val dirUpdates = mutableMapOf<String, Any>(
                    "displayName" to profile.displayName.ifBlank { fallbackName }.take(60),
                    "about" to profile.about.take(140),
                    "online" to true,
                    "visibility" to "public",
                    "lastSeenAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                val resolvedPhoto = profile.photoUrl ?: photoUrl
                if (resolvedPhoto != null) dirUpdates["photoUrl"] = resolvedPhoto
                dirRef.update(dirUpdates).await()
            }
            Result.success(profile)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "users/$uid")
            Result.failure(e)
        }
    }

    fun observeMyProfile(userId: String): Flow<UserProfile?> = flow {
        val uid = auth.currentUser?.uid ?: return@flow
        if (uid != userId) return@flow
        val path = "users/$uid"
        emitAll(
            db.collection("users").document(uid)
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(
                            UserProfile::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    } else null
                }
                .logFirestoreErrors(uid, OperationType.GET, path)
        )
    }

    suspend fun updateProfile(
        displayName: String,
        about: String,
        phone: String?,
        online: Boolean
    ): Result<Unit> {
        val safeName = SecurityGuard.sanitizeText(displayName, 60)
        val safeAbout = SecurityGuard.sanitizeText(about, 140)
        val safePhone = phone?.let { SecurityGuard.sanitizeText(it, 30) }?.takeIf { it.isNotEmpty() }
        if (safeName.isEmpty()) {
            return Result.failure(IllegalArgumentException("Display name cannot be empty."))
        }
        return try {
            val uid = requireUserId()
            val userUpdates = mutableMapOf<String, Any>(
                "displayName" to safeName,
                "about" to safeAbout,
                "online" to online,
                "lastSeenAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (safePhone != null) userUpdates["phone"] = safePhone
            db.collection("users").document(uid).update(userUpdates).await()

            val dirUpdates = mapOf(
                "displayName" to safeName,
                "about" to safeAbout,
                "online" to online,
                "visibility" to "public",
                "lastSeenAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection("directory").document(uid).update(dirUpdates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/${auth.currentUser?.uid}")
            Result.failure(e)
        }
    }

    suspend fun setOnlineStatus(online: Boolean): Result<Unit> {
        return try {
            val uid = requireUserId()
            val updates = mapOf(
                "online" to online,
                "lastSeenAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection("users").document(uid).update(updates).await()
            db.collection("directory").document(uid).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/${auth.currentUser?.uid}")
            Result.failure(e)
        }
    }

    fun observeDirectory(userId: String): Flow<List<DirectoryEntry>> = flow {
        val uid = auth.currentUser?.uid ?: return@flow
        if (uid != userId) return@flow
        val path = "directory"
        emitAll(
            db.collection(path)
                .whereEqualTo("visibility", "public")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        DirectoryEntry::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedBy { it.displayName.lowercase() }
                }
                .logFirestoreErrors(uid, OperationType.LIST, path)
        )
    }

    // --- Conversations ---

    fun observeConversations(userId: String): Flow<List<Conversation>> = flow {
        val uid = auth.currentUser?.uid ?: return@flow
        if (uid != userId) return@flow
        val path = "conversations"
        emitAll(
            db.collection(path)
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        Conversation::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedWith(
                        compareByDescending<Conversation> { it.isPinnedByUser(uid) }
                            .thenByDescending { it.lastMessageAt ?: it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
                    )
                }
                .logFirestoreErrors(uid, OperationType.LIST, path)
        )
    }

    suspend fun openOrCreateSelfConversation(myName: String): Result<String> {
        return try {
            val uid = requireUserId()
            val convId = "self_${sanitizeIdSegment(uid)}"
            val convRef = db.collection("conversations").document(convId)
            val snap = convRef.get().await()
            if (!snap.exists()) {
                val safeName = myName.trim().ifBlank { "You" }.take(80)
                val payload = mapOf(
                    "type" to "self",
                    "title" to "Saved Messages",
                    "description" to "Personal notes, reminders, links & media.",
                    "avatarColor" to 0L,
                    "createdBy" to uid,
                    "memberUids" to listOf(uid),
                    "memberNames" to mapOf(uid to safeName),
                    "lastMessageText" to "Tap to save notes, links, or quick drafts.",
                    "lastMessageSenderId" to uid,
                    "lastMessageSenderName" to safeName,
                    "lastMessageType" to "system",
                    "lastMessageStatus" to "read",
                    "unreadCounts" to mapOf(uid to 0L),
                    "mutedBy" to emptyList<String>(),
                    "pinnedBy" to listOf(uid),
                    "lastMessageAt" to FieldValue.serverTimestamp(),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                convRef.set(payload).await()
            }
            Result.success(convId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "conversations")
            Result.failure(e)
        }
    }

    suspend fun openOrCreateDirectConversation(
        myName: String,
        peer: DirectoryEntry
    ): Result<String> {
        return try {
            val uid = requireUserId()
            if (peer.userId == uid) return openOrCreateSelfConversation(myName)
            val pair = listOf(uid, peer.userId).sorted()
            val convId = "direct_${sanitizeIdSegment(pair[0])}_${sanitizeIdSegment(pair[1])}"
            val convRef = db.collection("conversations").document(convId)
            val snap = convRef.get().await()
            if (!snap.exists()) {
                val safeMyName = myName.trim().ifBlank { "You" }.take(80)
                val safePeerName = peer.displayName.trim().ifBlank { "Chatter User" }.take(80)
                val colorIndex = (abs(peer.userId.hashCode()) % 8).toLong()
                val payload = mapOf(
                    "type" to "direct",
                    "title" to safePeerName,
                    "avatarColor" to colorIndex,
                    "createdBy" to uid,
                    "memberUids" to pair,
                    "memberNames" to mapOf(uid to safeMyName, peer.userId to safePeerName),
                    "lastMessageText" to "Say hi to $safePeerName!",
                    "lastMessageSenderId" to uid,
                    "lastMessageSenderName" to safeMyName,
                    "lastMessageType" to "system",
                    "lastMessageStatus" to "sent",
                    "unreadCounts" to mapOf(uid to 0L, peer.userId to 0L),
                    "mutedBy" to emptyList<String>(),
                    "pinnedBy" to emptyList<String>(),
                    "lastMessageAt" to FieldValue.serverTimestamp(),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                convRef.set(payload).await()
            }
            Result.success(convId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "conversations")
            Result.failure(e)
        }
    }

    suspend fun createGroupConversation(
        groupTitle: String,
        groupDescription: String,
        avatarColor: Long,
        myName: String,
        selectedPeers: List<DirectoryEntry>
    ): Result<String> {
        val safeTitle = SecurityGuard.sanitizeText(groupTitle, 80)
        if (safeTitle.isEmpty()) {
            return Result.failure(IllegalArgumentException("Please enter a group name."))
        }
        val safeDesc = SecurityGuard.sanitizeText(groupDescription, 240)
        return try {
            val uid = requireUserId()
            val safeMyName = myName.trim().ifBlank { "You" }.take(80)
            val memberUids = (listOf(uid) + selectedPeers.map { it.userId }).distinct().take(50)
            val memberNames = mutableMapOf(uid to safeMyName)
            selectedPeers.take(49).forEach { peer ->
                memberNames[peer.userId] = peer.displayName.trim().ifBlank { "Member" }.take(80)
            }
            val unreadCounts = memberUids.associateWith { 0L }
            val convRef = db.collection("conversations").document()
            val payload = mapOf(
                "type" to "group",
                "title" to safeTitle,
                "description" to safeDesc,
                "avatarColor" to avatarColor.coerceIn(0L, 7L),
                "createdBy" to uid,
                "memberUids" to memberUids,
                "memberNames" to memberNames,
                "lastMessageText" to "$safeMyName created \"$safeTitle\"",
                "lastMessageSenderId" to uid,
                "lastMessageSenderName" to safeMyName,
                "lastMessageType" to "system",
                "lastMessageStatus" to "sent",
                "unreadCounts" to unreadCounts,
                "mutedBy" to emptyList<String>(),
                "pinnedBy" to emptyList<String>(),
                "lastMessageAt" to FieldValue.serverTimestamp(),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            convRef.set(payload).await()
            Result.success(convRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "conversations")
            Result.failure(e)
        }
    }

    suspend fun togglePinConversation(conversation: Conversation): Result<Unit> {
        return try {
            val uid = requireUserId()
            val updatedPinned = if (uid in conversation.pinnedBy) {
                conversation.pinnedBy - uid
            } else {
                (conversation.pinnedBy + uid).distinct().take(50)
            }
            db.collection("conversations").document(conversation.id)
                .update(
                    mapOf(
                        "pinnedBy" to updatedPinned,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "conversations/${conversation.id}")
            Result.failure(e)
        }
    }

    suspend fun toggleMuteConversation(conversation: Conversation): Result<Unit> {
        return try {
            val uid = requireUserId()
            val updatedMuted = if (uid in conversation.mutedBy) {
                conversation.mutedBy - uid
            } else {
                (conversation.mutedBy + uid).distinct().take(50)
            }
            db.collection("conversations").document(conversation.id)
                .update(
                    mapOf(
                        "mutedBy" to updatedMuted,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "conversations/${conversation.id}")
            Result.failure(e)
        }
    }

    suspend fun updateGroupInfo(
        conversation: Conversation,
        title: String,
        description: String,
        avatarColor: Long,
        newMembers: List<DirectoryEntry> = emptyList()
    ): Result<Unit> {
        val safeTitle = SecurityGuard.sanitizeText(title, 80)
        if (safeTitle.isEmpty()) {
            return Result.failure(IllegalArgumentException("Group name cannot be empty."))
        }
        val safeDescription = SecurityGuard.sanitizeText(description, 240)
        return try {
            requireUserId()
            val updatedUids = (conversation.memberUids + newMembers.map { it.userId }).distinct().take(50)
            val updatedNames = conversation.memberNames.toMutableMap()
            newMembers.forEach { member ->
                updatedNames[member.userId] = SecurityGuard.sanitizeText(member.displayName, 80).ifBlank { "Member" }
            }
            db.collection("conversations").document(conversation.id)
                .update(
                    mapOf(
                        "title" to safeTitle,
                        "description" to safeDescription,
                        "avatarColor" to avatarColor.coerceIn(0L, 7L),
                        "memberUids" to updatedUids,
                        "memberNames" to updatedNames,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "conversations/${conversation.id}")
            Result.failure(e)
        }
    }

    suspend fun deleteConversation(conversationId: String): Result<Unit> {
        return try {
            requireUserId()
            db.collection("conversations").document(conversationId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "conversations/$conversationId")
            Result.failure(e)
        }
    }

    // --- Messages ---

    fun observeMessages(conversationId: String, userId: String): Flow<List<Message>> = flow {
        val uid = auth.currentUser?.uid ?: return@flow
        if (uid != userId) return@flow
        val path = "conversations/$conversationId/messages"
        emitAll(
            db.collection("conversations").document(conversationId).collection("messages")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        Message::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedBy { it.createdAt ?: Timestamp(0, 0) }
                }
                .logFirestoreErrors(uid, OperationType.LIST, path)
        )
    }

    suspend fun sendMessage(
        conversation: Conversation,
        senderName: String,
        text: String,
        type: String = "text",
        attachmentName: String? = null,
        attachmentUri: String? = null,
        attachmentDataBase64: String? = null,
        voiceDurationSec: Long? = null,
        replyTo: Message? = null
    ): Result<Unit> {
        val trimmedText = SecurityGuard.sanitizeText(text, 2000)
        if (trimmedText.isEmpty() && type == "text") {
            return Result.failure(IllegalArgumentException("Message cannot be empty."))
        }
        val safeAttachmentUri = SecurityGuard.sanitizeUri(attachmentUri)
        val safeAttachmentName = attachmentName?.let { SecurityGuard.sanitizeText(it, 120) }?.takeIf { it.isNotEmpty() }
        val safeAttachmentData = attachmentDataBase64?.takeIf { it.isNotBlank() && it.length <= MAX_ATTACHMENT_BASE64_CHARS }
        if (!attachmentDataBase64.isNullOrBlank() && safeAttachmentData == null) {
            return Result.failure(IllegalArgumentException("Media attachment is too large to send. Try a shorter clip or smaller photo."))
        }
        return try {
            val uid = requireUserId()
            val safeSender = SecurityGuard.sanitizeText(senderName, 80).ifBlank { "You" }
            val convRef = db.collection("conversations").document(conversation.id)
            val msgRef = convRef.collection("messages").document()
            val safeMembers = if (uid in conversation.memberUids) conversation.memberUids else (conversation.memberUids + uid).distinct().take(50)
            val initialStatus = if (conversation.type == "self") "read" else "delivered"

            val payload = mapOf(
                "conversationId" to conversation.id,
                "senderId" to uid,
                "senderName" to safeSender,
                "memberUids" to safeMembers,
                "text" to trimmedText,
                "type" to type,
                "status" to initialStatus,
                "attachmentName" to safeAttachmentName,
                "attachmentUri" to safeAttachmentUri,
                "attachmentDataBase64" to safeAttachmentData,
                "voiceDurationSec" to voiceDurationSec?.coerceIn(0L, 3600L),
                "replyToId" to replyTo?.id?.take(128)?.takeIf { it.isNotBlank() },
                "replyToText" to replyTo?.text?.take(240)?.takeIf { it.isNotBlank() },
                "replyToSender" to replyTo?.senderName?.take(80)?.takeIf { it.isNotBlank() },
                "reactions" to emptyMap<String, String>(),
                "starredBy" to emptyList<String>(),
                "deleted" to false,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }

            msgRef.set(payload).await()

            val preview = when (type) {
                "image" -> if (trimmedText.isNotBlank()) "Photo: $trimmedText" else "Photo"
                "voice" -> "Voice message (${voiceDurationSec ?: 0}s)"
                "call" -> trimmedText.ifBlank { "Call invite" }
                else -> trimmedText
            }.take(300)

            val updatedUnread = conversation.unreadCounts.toMutableMap()
            safeMembers.forEach { memberUid ->
                if (memberUid == uid) {
                    updatedUnread[memberUid] = 0L
                } else {
                    updatedUnread[memberUid] = ((updatedUnread[memberUid] ?: 0L) + 1L).coerceAtMost(999L)
                }
            }

            convRef.update(
                mapOf(
                    "lastMessageText" to preview,
                    "lastMessageSenderId" to uid,
                    "lastMessageSenderName" to safeSender,
                    "lastMessageType" to type,
                    "lastMessageStatus" to initialStatus,
                    "lastMessageAt" to FieldValue.serverTimestamp(),
                    "unreadCounts" to updatedUnread,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "conversations/${conversation.id}/messages")
            Result.failure(e)
        }
    }

    suspend fun markConversationRead(conversation: Conversation): Result<Unit> {
        return try {
            val uid = requireUserId()
            val myUnread = conversation.unreadCountFor(uid)
            val shouldMarkRead = conversation.lastMessageSenderId.isNotBlank() &&
                conversation.lastMessageSenderId != uid &&
                conversation.lastMessageStatus != "read"
            if (myUnread == 0 && !shouldMarkRead) return Result.success(Unit)
            val updatedUnread = conversation.unreadCounts.toMutableMap().apply { put(uid, 0L) }
            val updates = mutableMapOf<String, Any>(
                "unreadCounts" to updatedUnread,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (shouldMarkRead) updates["lastMessageStatus"] = "read"
            db.collection("conversations").document(conversation.id).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "conversations/${conversation.id}")
            Result.failure(e)
        }
    }

    suspend fun toggleReaction(conversationId: String, message: Message, emoji: String): Result<Unit> {
        return try {
            val uid = requireUserId()
            val updated = message.reactions.toMutableMap()
            if (updated[uid] == emoji) {
                updated.remove(uid)
            } else if (updated.size < 50 || updated.containsKey(uid)) {
                updated[uid] = emoji
            }
            db.collection("conversations").document(conversationId)
                .collection("messages").document(message.id)
                .update(
                    mapOf(
                        "reactions" to updated,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "conversations/$conversationId/messages/${message.id}")
            Result.failure(e)
        }
    }

    suspend fun toggleStarMessage(conversationId: String, message: Message): Result<Unit> {
        return try {
            val uid = requireUserId()
            val updated = if (uid in message.starredBy) {
                message.starredBy - uid
            } else {
                (message.starredBy + uid).distinct().take(50)
            }
            db.collection("conversations").document(conversationId)
                .collection("messages").document(message.id)
                .update(
                    mapOf(
                        "starredBy" to updated,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "conversations/$conversationId/messages/${message.id}")
            Result.failure(e)
        }
    }

    suspend fun softDeleteMessage(conversationId: String, messageId: String): Result<Unit> {
        return try {
            requireUserId()
            db.collection("conversations").document(conversationId)
                .collection("messages").document(messageId)
                .update(
                    mapOf(
                        "text" to "This message was deleted",
                        "deleted" to true,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "conversations/$conversationId/messages/$messageId")
            Result.failure(e)
        }
    }

    suspend fun fetchStarredMessages(
        userId: String,
        conversations: List<Conversation>
    ): Result<List<Pair<Conversation, Message>>> {
        return try {
            val uid = requireUserId()
            check(uid == userId) { "User mismatch" }
            val results = mutableListOf<Pair<Conversation, Message>>()
            for (conv in conversations.take(25)) {
                val snap = db.collection("conversations").document(conv.id)
                    .collection("messages")
                    .whereArrayContains("memberUids", uid)
                    .get()
                    .await()
                val msgs = snap.toObjects(
                    Message::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )
                msgs.filter { !it.deleted && it.isStarredByUser(uid) }
                    .forEach { results.add(conv to it) }
            }
            Result.success(
                results.sortedByDescending { it.second.createdAt ?: Timestamp(0, 0) }
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, "conversations/*/messages")
            Result.failure(e)
        }
    }

    // --- Status Updates ---

    fun observeStatuses(userId: String): Flow<List<StatusUpdate>> = flow {
        val uid = auth.currentUser?.uid ?: return@flow
        if (uid != userId) return@flow
        val path = "statuses"
        emitAll(
            db.collection(path)
                .whereEqualTo("visibility", "public")
                .snapshots()
                .map { snapshot ->
                    val cutoffMillis = System.currentTimeMillis() - 24L * 60L * 60L * 1000L
                    snapshot.toObjects(
                        StatusUpdate::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).filter { status ->
                        val ts = status.createdAt?.toDate()?.time ?: System.currentTimeMillis()
                        ts >= cutoffMillis
                    }.sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .logFirestoreErrors(uid, OperationType.LIST, path)
        )
    }

    suspend fun postStatus(
        userName: String,
        userPhotoUrl: String?,
        text: String,
        backgroundColorIndex: Long
    ): Result<Unit> {
        val safeText = SecurityGuard.sanitizeText(text, 280)
        if (safeText.isEmpty()) {
            return Result.failure(IllegalArgumentException("Status text cannot be empty."))
        }
        return try {
            val uid = requireUserId()
            val statusRef = db.collection("statuses").document()
            val payload = mapOf(
                "userId" to uid,
                "userName" to SecurityGuard.sanitizeText(userName, 80).ifBlank { "Chatter User" },
                "userPhotoUrl" to SecurityGuard.sanitizeUri(userPhotoUrl),
                "text" to safeText,
                "backgroundColorIndex" to backgroundColorIndex.coerceIn(0L, 7L),
                "visibility" to "public",
                "viewedBy" to listOf(uid),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            statusRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "statuses")
            Result.failure(e)
        }
    }

    suspend fun markStatusViewed(status: StatusUpdate): Result<Unit> {
        return try {
            val uid = requireUserId()
            if (uid in status.viewedBy || status.viewedBy.size >= 100) return Result.success(Unit)
            val updated = (status.viewedBy + uid).distinct()
            db.collection("statuses").document(status.id)
                .update(
                    mapOf(
                        "viewedBy" to updated,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "statuses/${status.id}")
            Result.failure(e)
        }
    }

    suspend fun deleteStatus(statusId: String): Result<Unit> {
        return try {
            requireUserId()
            db.collection("statuses").document(statusId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "statuses/$statusId")
            Result.failure(e)
        }
    }

    // --- Call Logs (/users/{userId}/calls) ---

    fun observeCallLogs(userId: String): Flow<List<CallLog>> = flow {
        val uid = auth.currentUser?.uid ?: return@flow
        if (uid != userId) return@flow
        val path = "users/$uid/calls"
        emitAll(
            db.collection("users").document(uid).collection("calls")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        CallLog::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .logFirestoreErrors(uid, OperationType.LIST, path)
        )
    }

    suspend fun logCall(
        peerId: String,
        peerName: String,
        peerPhotoUrl: String? = null,
        conversationId: String? = null,
        callType: String = "voice",
        direction: String = "outgoing",
        durationSec: Long = 0L
    ): Result<Unit> {
        return try {
            val uid = requireUserId()
            val callRef = db.collection("users").document(uid).collection("calls").document()
            val payload = mapOf(
                "peerId" to peerId.take(128).ifBlank { "unknown" },
                "peerName" to SecurityGuard.sanitizeText(peerName, 80).ifBlank { "Contact" },
                "peerPhotoUrl" to SecurityGuard.sanitizeUri(peerPhotoUrl),
                "conversationId" to conversationId?.take(128),
                "callType" to if (callType == "video") "video" else "voice",
                "direction" to when (direction) {
                    "incoming", "missed" -> direction
                    else -> "outgoing"
                },
                "durationSec" to durationSec.coerceIn(0L, 86400L),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            callRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "users/${auth.currentUser?.uid}/calls")
            Result.failure(e)
        }
    }

    suspend fun deleteCallLog(callId: String): Result<Unit> {
        return try {
            val uid = requireUserId()
            db.collection("users").document(uid).collection("calls").document(callId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "users/${auth.currentUser?.uid}/calls/$callId")
            Result.failure(e)
        }
    }
}
