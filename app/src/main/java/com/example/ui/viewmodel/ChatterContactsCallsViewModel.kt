package com.example.ui.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.CallRoom
import com.example.data.ChatterContactsCallsRepo
import com.example.data.PhoneIndexEntry
import com.example.data.SavedContact
import com.example.data.SecurityGuard
import com.example.data.UiState
import com.example.data.friendlyFirestoreMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class ChatterContactsCallsViewModel(
    private val repo: ChatterContactsCallsRepo,
    val currentUserId: String
) : ViewModel() {

    val savedContactsState: StateFlow<UiState<List<SavedContact>>> =
        repo.observeSavedContacts(currentUserId)
            .map<List<SavedContact>, UiState<List<SavedContact>>> { UiState.Success(it) }
            .catch { error ->
                if (error is CancellationException) throw error
                Log.w(TAG, "savedContacts error", error)
                emit(UiState.Error(friendlyFirestoreMessage(error)))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val incomingCalls: StateFlow<List<CallRoom>> =
        repo.observeIncomingCalls(currentUserId)
            .catch { error ->
                if (error is CancellationException) throw error
                Log.w(TAG, "incomingCalls error", error)
                emit(emptyList())
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    private val _activeCallRoomId = MutableStateFlow<String?>(null)

    @OptIn(ExperimentalCoroutinesApi::class)
    val activeCallRoom: StateFlow<CallRoom?> = _activeCallRoomId
        .flatMapLatest { roomId ->
            if (roomId.isNullOrBlank()) flowOf(null)
            else repo.observeCallRoom(roomId, currentUserId)
                .catch { error ->
                    if (error is CancellationException) throw error
                    Log.w(TAG, "activeCallRoom error", error)
                    emit(null)
                }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    private val _lookupResult = MutableStateFlow<PhoneIndexEntry?>(null)
    val lookupResult: StateFlow<PhoneIndexEntry?> = _lookupResult.asStateFlow()

    private val _isLookingUp = MutableStateFlow(false)
    val isLookingUp: StateFlow<Boolean> = _isLookingUp.asStateFlow()

    fun clearLookup() {
        _lookupResult.value = null
    }

    fun setActiveCallRoomId(roomId: String?) {
        _activeCallRoomId.value = roomId
    }

    fun publishPhoneIndex(
        displayName: String,
        photoUrl: String?,
        about: String,
        online: Boolean,
        phone: String?
    ) {
        if (phone.isNullOrBlank()) return
        viewModelScope.launch {
            repo.publishMyPhoneIndex(displayName, photoUrl, about, online, phone)
        }
    }

    fun lookupPhone(
        rawPhone: String,
        onError: (String) -> Unit
    ) {
        when (val limit = SecurityGuard.checkRateLimit(SecurityGuard.Action.ADD_CONTACT)) {
            is SecurityGuard.RateLimitResult.Limited -> {
                onError(limit.message)
                return
            }
            SecurityGuard.RateLimitResult.Allowed -> Unit
        }
        viewModelScope.launch {
            _isLookingUp.value = true
            repo.lookupUserByPhone(rawPhone)
                .onSuccess { _lookupResult.value = it }
                .onFailure { onError(friendlyFirestoreMessage(it)) }
            _isLookingUp.value = false
        }
    }

    fun addContactByNumber(
        name: String,
        rawPhone: String,
        note: String?,
        onSuccess: (SavedContact) -> Unit,
        onError: (String) -> Unit
    ) {
        when (val limit = SecurityGuard.checkRateLimit(SecurityGuard.Action.ADD_CONTACT)) {
            is SecurityGuard.RateLimitResult.Limited -> {
                onError(limit.message)
                return
            }
            SecurityGuard.RateLimitResult.Allowed -> Unit
        }
        viewModelScope.launch {
            repo.addSavedContactByNumber(name, rawPhone, note)
                .onSuccess { saved ->
                    _lookupResult.value = null
                    onSuccess(saved)
                }
                .onFailure { onError(friendlyFirestoreMessage(it)) }
        }
    }

    fun deleteSavedContact(contactId: String, onError: (String) -> Unit) {
        viewModelScope.launch {
            repo.deleteSavedContact(contactId)
                .onFailure { onError(friendlyFirestoreMessage(it)) }
        }
    }

    fun startCall(
        conversationId: String?,
        callerName: String,
        callerPhotoUrl: String?,
        calleeId: String,
        calleeName: String,
        calleePhotoUrl: String?,
        callType: String,
        onRoomCreated: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        when (val limit = SecurityGuard.checkRateLimit(SecurityGuard.Action.START_CALL)) {
            is SecurityGuard.RateLimitResult.Limited -> {
                onError(limit.message)
                return
            }
            SecurityGuard.RateLimitResult.Allowed -> Unit
        }
        viewModelScope.launch {
            repo.startCallRoom(
                conversationId = conversationId,
                callerName = callerName,
                callerPhotoUrl = callerPhotoUrl,
                calleeId = calleeId,
                calleeName = calleeName,
                calleePhotoUrl = calleePhotoUrl,
                callType = callType
            ).onSuccess { roomId ->
                _activeCallRoomId.value = roomId
                onRoomCreated(roomId)
            }.onFailure { onError(friendlyFirestoreMessage(it)) }
        }
    }

    fun acceptCall(room: CallRoom, onAccepted: () -> Unit, onError: (String) -> Unit) {
        viewModelScope.launch {
            repo.acceptCallRoom(room)
                .onSuccess {
                    _activeCallRoomId.value = room.id
                    onAccepted()
                }
                .onFailure { onError(friendlyFirestoreMessage(it)) }
        }
    }

    fun declineCall(room: CallRoom) {
        viewModelScope.launch {
            repo.endCallRoom(room, status = "declined")
            if (_activeCallRoomId.value == room.id) {
                _activeCallRoomId.value = null
            }
        }
    }

    fun updateMediaState(room: CallRoom, muted: Boolean, videoOn: Boolean) {
        viewModelScope.launch {
            repo.updateCallMediaState(room, muted, videoOn)
        }
    }

    fun endCall(room: CallRoom, onEnded: () -> Unit) {
        viewModelScope.launch {
            repo.endCallRoom(room, status = "ended")
            if (_activeCallRoomId.value == room.id) {
                _activeCallRoomId.value = null
            }
            onEnded()
        }
    }

    private companion object {
        const val TAG = "ContactsCallsVM"
        const val STOP_TIMEOUT_MS = 5000L
    }
}
