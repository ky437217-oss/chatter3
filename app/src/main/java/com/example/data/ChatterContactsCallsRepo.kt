package com.example.data

import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

/**
 * Handles owner-scoped saved contacts, exact phone-number discovery (/phoneIndex),
 * and real-time Firestore call room signaling (/callRooms).
 */
class ChatterContactsCallsRepo(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("Please sign in with Google first.")

    // --- Saved Contacts (/users/{uid}/savedContacts) ---

    fun observeSavedContacts(userId: String): Flow<List<SavedContact>> = flow {
        val uid = auth.currentUser?.uid ?: return@flow
        if (uid != userId) return@flow
        emitAll(
            db.collection("users").document(uid).collection("savedContacts")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        SavedContact::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedBy { it.name.lowercase() }
                }
        )
    }

    suspend fun lookupUserByPhone(rawPhone: String): Result<PhoneIndexEntry?> {
        val digits = PhoneUtils.normalizePhoneDigits(rawPhone)
            ?: return Result.failure(IllegalArgumentException("Enter a valid phone number (7–15 digits)."))
        return try {
            requireUserId()
            val snap = db.collection("phoneIndex").document(digits).get().await()
            val entry = if (snap.exists()) {
                snap.toObject(
                    PhoneIndexEntry::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )
            } else null
            Result.success(entry)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, "phoneIndex/$digits")
            Result.failure(e)
        }
    }

    suspend fun publishMyPhoneIndex(
        displayName: String,
        photoUrl: String?,
        about: String,
        online: Boolean,
        rawPhone: String?
    ): Result<Unit> {
        val digits = PhoneUtils.normalizePhoneDigits(rawPhone) ?: return Result.success(Unit)
        return try {
            val uid = requireUserId()
            val payload = mapOf(
                "userId" to uid,
                "displayName" to SecurityGuard.sanitizeText(displayName, 60).ifBlank { "Chatter User" },
                "photoUrl" to SecurityGuard.sanitizeUri(photoUrl),
                "about" to SecurityGuard.sanitizeText(about, 140),
                "online" to online,
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            db.collection("phoneIndex").document(digits).set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "phoneIndex/$digits")
            Result.failure(e)
        }
    }

    suspend fun addSavedContactByNumber(
        name: String,
        rawPhone: String,
        note: String?
    ): Result<SavedContact> {
        val safeName = SecurityGuard.sanitizeText(name, 80)
        if (safeName.isEmpty()) {
            return Result.failure(IllegalArgumentException("Please enter a contact name."))
        }
        val digits = PhoneUtils.normalizePhoneDigits(rawPhone)
            ?: return Result.failure(IllegalArgumentException("Enter a valid phone number (7–15 digits)."))
        val displayPhone = PhoneUtils.formatPhoneForDisplay(rawPhone).ifBlank { digits }
        val safeNote = note?.let { SecurityGuard.sanitizeText(it, 160) }?.takeIf { it.isNotEmpty() }

        return try {
            val uid = requireUserId()
            val matched = runCatching {
                val snap = db.collection("phoneIndex").document(digits).get().await()
                if (snap.exists()) snap.toObject(PhoneIndexEntry::class.java) else null
            }.getOrNull()

            val contactId = "num_$digits"
            val docRef = db.collection("users").document(uid)
                .collection("savedContacts").document(contactId)

            val payload = mapOf(
                "name" to safeName,
                "phoneDisplay" to displayPhone,
                "phoneNormalized" to digits,
                "linkedUserId" to matched?.userId,
                "linkedPhotoUrl" to SecurityGuard.sanitizeUri(matched?.photoUrl),
                "note" to safeNote,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }

            docRef.set(payload).await()
            Result.success(
                SavedContact(
                    id = contactId,
                    name = safeName,
                    phoneDisplay = displayPhone,
                    phoneNormalized = digits,
                    linkedUserId = matched?.userId,
                    linkedPhotoUrl = matched?.photoUrl,
                    note = safeNote
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "users/${auth.currentUser?.uid}/savedContacts")
            Result.failure(e)
        }
    }

    suspend fun deleteSavedContact(contactId: String): Result<Unit> {
        return try {
            val uid = requireUserId()
            db.collection("users").document(uid)
                .collection("savedContacts").document(contactId)
                .delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "users/${auth.currentUser?.uid}/savedContacts/$contactId")
            Result.failure(e)
        }
    }

    // --- Real-Time Call Rooms (/callRooms) ---

    fun observeIncomingCalls(userId: String): Flow<List<CallRoom>> = flow {
        val uid = auth.currentUser?.uid ?: return@flow
        if (uid != userId) return@flow
        emitAll(
            db.collection("callRooms")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        CallRoom::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).filter { room ->
                        room.status == "ringing" && room.calleeId == uid
                    }.sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
        )
    }

    fun observeCallRoom(callRoomId: String, userId: String): Flow<CallRoom?> = flow {
        val uid = auth.currentUser?.uid ?: return@flow
        if (uid != userId) return@flow
        emitAll(
            db.collection("callRooms").document(callRoomId)
                .snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(
                            CallRoom::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    } else null
                }
        )
    }

    suspend fun startCallRoom(
        conversationId: String?,
        callerName: String,
        callerPhotoUrl: String?,
        calleeId: String,
        calleeName: String,
        calleePhotoUrl: String?,
        callType: String
    ): Result<String> {
        val safeType = if (callType == "video") "video" else "voice"
        return try {
            val uid = requireUserId()
            val roomRef = db.collection("callRooms").document()
            val memberUids = if (calleeId == uid) listOf(uid) else listOf(uid, calleeId).distinct()
            val payload = mapOf(
                "conversationId" to conversationId?.take(128),
                "callerId" to uid,
                "callerName" to SecurityGuard.sanitizeText(callerName, 80).ifBlank { "You" },
                "callerPhotoUrl" to SecurityGuard.sanitizeUri(callerPhotoUrl),
                "calleeId" to calleeId.take(128).ifBlank { "unknown" },
                "calleeName" to SecurityGuard.sanitizeText(calleeName, 80).ifBlank { "Contact" },
                "calleePhotoUrl" to SecurityGuard.sanitizeUri(calleePhotoUrl),
                "memberUids" to memberUids,
                "callType" to safeType,
                "status" to "ringing",
                "callerMuted" to false,
                "calleeMuted" to false,
                "callerVideoOn" to (safeType == "video"),
                "calleeVideoOn" to (safeType == "video"),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            roomRef.set(payload).await()
            Result.success(roomRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "callRooms")
            Result.failure(e)
        }
    }

    suspend fun acceptCallRoom(callRoom: CallRoom): Result<Unit> {
        return try {
            requireUserId()
            db.collection("callRooms").document(callRoom.id)
                .update(
                    mapOf(
                        "status" to "active",
                        "answeredAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "callRooms/${callRoom.id}")
            Result.failure(e)
        }
    }

    suspend fun updateCallMediaState(
        callRoom: CallRoom,
        muted: Boolean,
        videoOn: Boolean
    ): Result<Unit> {
        return try {
            val uid = requireUserId()
            val isCaller = callRoom.callerId == uid
            val updates = if (isCaller) {
                mapOf(
                    "callerMuted" to muted,
                    "callerVideoOn" to videoOn,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            } else {
                mapOf(
                    "calleeMuted" to muted,
                    "calleeVideoOn" to videoOn,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            }
            db.collection("callRooms").document(callRoom.id).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "callRooms/${callRoom.id}")
            Result.failure(e)
        }
    }

    suspend fun endCallRoom(callRoom: CallRoom, status: String = "ended"): Result<Unit> {
        val safeStatus = if (status in setOf("declined", "ended", "missed")) status else "ended"
        return try {
            val uid = requireUserId()
            db.collection("callRooms").document(callRoom.id)
                .update(
                    mapOf(
                        "status" to safeStatus,
                        "endedBy" to uid,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "callRooms/${callRoom.id}")
            Result.failure(e)
        }
    }

    // --- WebRTC Signaling (/callRooms/{callId}/signals & /candidates) ---

    suspend fun sendCallSignal(callRoomId: String, type: String, sdp: String): Result<Unit> {
        val safeType = if (type == "answer") "answer" else "offer"
        return try {
            val uid = requireUserId()
            val payload = mapOf(
                "type" to safeType,
                "sdp" to sdp.take(65_000),
                "senderId" to uid,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection("callRooms").document(callRoomId)
                .collection("signals").document(safeType)
                .set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "callRooms/$callRoomId/signals/$safeType")
            Result.failure(e)
        }
    }

    fun observeCallSignals(callRoomId: String, userId: String): Flow<CallSignalPayload> = flow {
        val uid = auth.currentUser?.uid ?: return@flow
        if (uid != userId) return@flow
        emitAll(
            db.collection("callRooms").document(callRoomId)
                .collection("signals")
                .snapshots()
                .map { snapshot ->
                    snapshot.documents.mapNotNull { doc ->
                        val type = doc.getString("type").orEmpty()
                        val sdp = doc.getString("sdp").orEmpty()
                        val senderId = doc.getString("senderId").orEmpty()
                        if (type.isNotBlank() && sdp.isNotBlank() && senderId != uid) {
                            CallSignalPayload(type = type, sdp = sdp, senderId = senderId)
                        } else null
                    }
                }
                .map { list -> list }
                .let { listFlow ->
                    flow {
                        listFlow.collect { list ->
                            list.forEach { emit(it) }
                        }
                    }
                }
        )
    }

    suspend fun addIceCandidate(
        callRoomId: String,
        sdpMid: String,
        sdpMLineIndex: Int,
        candidate: String
    ): Result<Unit> {
        return try {
            val uid = requireUserId()
            val payload = mapOf(
                "senderId" to uid,
                "sdpMid" to sdpMid.take(64),
                "sdpMLineIndex" to sdpMLineIndex,
                "candidate" to candidate.take(2_048),
                "createdAt" to FieldValue.serverTimestamp()
            )
            db.collection("callRooms").document(callRoomId)
                .collection("candidates").document()
                .set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "callRooms/$callRoomId/candidates")
            Result.failure(e)
        }
    }

    fun observeIceCandidates(callRoomId: String, userId: String): Flow<List<IceCandidatePayload>> = flow {
        val uid = auth.currentUser?.uid ?: return@flow
        if (uid != userId) return@flow
        emitAll(
            db.collection("callRooms").document(callRoomId)
                .collection("candidates")
                .snapshots()
                .map { snapshot ->
                    snapshot.documents.mapNotNull { doc ->
                        val senderId = doc.getString("senderId").orEmpty()
                        val candidate = doc.getString("candidate").orEmpty()
                        if (senderId.isNotBlank() && candidate.isNotBlank() && senderId != uid) {
                            IceCandidatePayload(
                                id = doc.id,
                                senderId = senderId,
                                sdpMid = doc.getString("sdpMid").orEmpty(),
                                sdpMLineIndex = (doc.getLong("sdpMLineIndex") ?: 0L).toInt(),
                                candidate = candidate
                            )
                        } else null
                    }
                }
        )
    }
}
