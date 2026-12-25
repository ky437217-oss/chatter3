package com.example.ui.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AppRoute
import com.example.data.CallLog
import com.example.data.ChatFilter
import com.example.data.ChatterRepository
import com.example.data.Conversation
import com.example.data.DirectoryEntry
import com.example.data.MainTab
import com.example.data.Message
import com.example.data.SecurityGuard
import com.example.data.StatusUpdate
import com.example.data.UiState
import com.example.data.UserProfile
import com.example.data.friendlyFirestoreMessage
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class ChatterViewModel(
    private val repository: ChatterRepository,
    val currentUserId: String,
    initialDisplayName: String,
    initialEmail: String,
    initialPhotoUrl: String?
) : ViewModel() {

    private val _currentTab = MutableStateFlow(MainTab.CHATS)
    val currentTab: StateFlow<MainTab> = _currentTab.asStateFlow()

    private val _routeStack = MutableStateFlow<List<AppRoute>>(listOf(AppRoute.Home))
    val currentRoute: StateFlow<AppRoute> = _routeStack
        .map { it.lastOrNull() ?: AppRoute.Home }
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppRoute.Home)

    private val _chatSearchQuery = MutableStateFlow("")
    val chatSearchQuery: StateFlow<String> = _chatSearchQuery.asStateFlow()

    private val _chatFilter = MutableStateFlow(ChatFilter.ALL)
    val chatFilter: StateFlow<ChatFilter> = _chatFilter.asStateFlow()

    private val _contactSearchQuery = MutableStateFlow("")
    val contactSearchQuery: StateFlow<String> = _contactSearchQuery.asStateFlow()

    private val _activeConversationId = MutableStateFlow<String?>(null)
    val activeConversationId: StateFlow<String?> = _activeConversationId.asStateFlow()

    private val _replyingTo = MutableStateFlow<Message?>(null)
    val replyingTo: StateFlow<Message?> = _replyingTo.asStateFlow()

    private val _inChatSearchQuery = MutableStateFlow("")
    val inChatSearchQuery: StateFlow<String> = _inChatSearchQuery.asStateFlow()

    private val _darkThemeOverride = MutableStateFlow<Boolean?>(null)
    val darkThemeOverride: StateFlow<Boolean?> = _darkThemeOverride.asStateFlow()

    private val _showChatWallpaper = MutableStateFlow(true)
    val showChatWallpaper: StateFlow<Boolean> = _showChatWallpaper.asStateFlow()

    private val _starredMessagesState = MutableStateFlow<UiState<List<Pair<Conversation, Message>>>>(UiState.Loading)
    val starredMessagesState: StateFlow<UiState<List<Pair<Conversation, Message>>>> = _starredMessagesState.asStateFlow()

    private val _snackbarMessage = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val snackbarMessage: SharedFlow<String> = _snackbarMessage.asSharedFlow()

    private val _fallbackName = MutableStateFlow(initialDisplayName.ifBlank { "Chatter User" })
    private val _fallbackPhoto = MutableStateFlow(initialPhotoUrl)
    private val _fallbackEmail = MutableStateFlow(initialEmail)

    private fun <T> unwrapAndCatch(tag: String): (Throwable) -> UiState<T> = { error ->
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val rootError = firestoreError ?: error
        Log.w(TAG, "Stream error in $tag", rootError)
        UiState.Error(friendlyFirestoreMessage(rootError))
    }

    val myProfileState: StateFlow<UiState<UserProfile?>> = repository.observeMyProfile(currentUserId)
        .map<UserProfile?, UiState<UserProfile?>> { UiState.Success(it) }
        .catch { error -> emit(unwrapAndCatch<UserProfile?>("profile")(error)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val directoryState: StateFlow<UiState<List<DirectoryEntry>>> = repository.observeDirectory(currentUserId)
        .map<List<DirectoryEntry>, UiState<List<DirectoryEntry>>> { UiState.Success(it) }
        .catch { error -> emit(unwrapAndCatch<List<DirectoryEntry>>("directory")(error)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val conversationsState: StateFlow<UiState<List<Conversation>>> = repository.observeConversations(currentUserId)
        .map<List<Conversation>, UiState<List<Conversation>>> { UiState.Success(it) }
        .catch { error -> emit(unwrapAndCatch<List<Conversation>>("conversations")(error)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val statusesState: StateFlow<UiState<List<StatusUpdate>>> = repository.observeStatuses(currentUserId)
        .map<List<StatusUpdate>, UiState<List<StatusUpdate>>> { UiState.Success(it) }
        .catch { error -> emit(unwrapAndCatch<List<StatusUpdate>>("statuses")(error)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val callLogsState: StateFlow<UiState<List<CallLog>>> = repository.observeCallLogs(currentUserId)
        .map<List<CallLog>, UiState<List<CallLog>>> { UiState.Success(it) }
        .catch { error -> emit(unwrapAndCatch<List<CallLog>>("callLogs")(error)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    @OptIn(ExperimentalCoroutinesApi::class)
    val activeMessagesState: StateFlow<UiState<List<Message>>> = _activeConversationId
        .flatMapLatest { convId ->
            if (convId.isNullOrBlank()) {
                flowOf(UiState.Success(emptyList()))
            } else {
                repository.observeMessages(convId, currentUserId)
                    .map<List<Message>, UiState<List<Message>>> { UiState.Success(it) }
                    .catch { error -> emit(unwrapAndCatch<List<Message>>("messages")(error)) }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    init {
        viewModelScope.launch {
            repository.ensureUserProfileSynced()
                .onFailure { error ->
                    _snackbarMessage.tryEmit(friendlyFirestoreMessage(error))
                }
        }
    }

    fun currentDisplayName(): String {
        val loaded = (myProfileState.value as? UiState.Success)?.data?.displayName
        return loaded?.takeIf { it.isNotBlank() } ?: _fallbackName.value
    }

    fun currentPhotoUrl(): String? {
        val loaded = (myProfileState.value as? UiState.Success)?.data?.photoUrl
        return loaded ?: _fallbackPhoto.value
    }

    fun currentEmail(): String {
        val loaded = (myProfileState.value as? UiState.Success)?.data?.email
        return loaded?.takeIf { it.isNotBlank() } ?: _fallbackEmail.value
    }

    fun selectTab(tab: MainTab) {
        _currentTab.value = tab
    }

    fun navigateTo(route: AppRoute) {
        if (route is AppRoute.ChatDetail) {
            _activeConversationId.value = route.conversationId
            _replyingTo.value = null
            _inChatSearchQuery.value = ""
        }
        val current = _routeStack.value
        if (current.lastOrNull() != route) {
            _routeStack.value = current + route
        }
    }

    fun navigateBack(): Boolean {
        val current = _routeStack.value
        return if (current.size > 1) {
            val popped = current.last()
            val next = current.dropLast(1)
            _routeStack.value = next
            if (popped is AppRoute.ChatDetail) {
                _replyingTo.value = null
                _inChatSearchQuery.value = ""
                val nextChat = next.filterIsInstance<AppRoute.ChatDetail>().lastOrNull()
                _activeConversationId.value = nextChat?.conversationId
            }
            true
        } else {
            false
        }
    }

    fun popToHome() {
        _routeStack.value = listOf(AppRoute.Home)
        _activeConversationId.value = null
        _replyingTo.value = null
        _inChatSearchQuery.value = ""
    }

    fun updateChatSearchQuery(query: String) {
        _chatSearchQuery.value = query
    }

    fun updateChatFilter(filter: ChatFilter) {
        _chatFilter.value = filter
    }

    fun updateContactSearchQuery(query: String) {
        _contactSearchQuery.value = query
    }

    fun updateInChatSearchQuery(query: String) {
        _inChatSearchQuery.value = query
    }

    fun setReplyingTo(message: Message?) {
        _replyingTo.value = message
    }

    fun toggleDarkTheme(currentlyDark: Boolean) {
        _darkThemeOverride.value = !currentlyDark
    }

    fun toggleChatWallpaper() {
        _showChatWallpaper.value = !_showChatWallpaper.value
    }

    fun loadStarredMessages() {
        val convs = (conversationsState.value as? UiState.Success)?.data ?: emptyList()
        _starredMessagesState.value = UiState.Loading
        viewModelScope.launch {
            repository.fetchStarredMessages(currentUserId, convs)
                .onSuccess { list ->
                    _starredMessagesState.value = UiState.Success(list)
                }
                .onFailure { error ->
                    _starredMessagesState.value = UiState.Error(friendlyFirestoreMessage(error))
                }
        }
    }

    fun openSelfChat() {
        viewModelScope.launch {
            repository.openOrCreateSelfConversation(currentDisplayName())
                .onSuccess { convId -> navigateTo(AppRoute.ChatDetail(convId)) }
                .onFailure { _snackbarMessage.tryEmit(friendlyFirestoreMessage(it)) }
        }
    }

    fun openDirectChat(peer: DirectoryEntry) {
        viewModelScope.launch {
            repository.openOrCreateDirectConversation(currentDisplayName(), peer)
                .onSuccess { convId -> navigateTo(AppRoute.ChatDetail(convId)) }
                .onFailure { _snackbarMessage.tryEmit(friendlyFirestoreMessage(it)) }
        }
    }

    fun createGroup(
        title: String,
        description: String,
        avatarColor: Long,
        selectedPeers: List<DirectoryEntry>,
        onSuccess: (String) -> Unit
    ) {
        when (val limit = SecurityGuard.checkRateLimit(SecurityGuard.Action.CREATE_GROUP)) {
            is SecurityGuard.RateLimitResult.Limited -> {
                _snackbarMessage.tryEmit(limit.message)
                return
            }
            SecurityGuard.RateLimitResult.Allowed -> Unit
        }
        viewModelScope.launch {
            repository.createGroupConversation(
                groupTitle = title,
                groupDescription = description,
                avatarColor = avatarColor,
                myName = currentDisplayName(),
                selectedPeers = selectedPeers
            ).onSuccess { convId ->
                onSuccess(convId)
                navigateTo(AppRoute.ChatDetail(convId))
            }.onFailure {
                _snackbarMessage.tryEmit(friendlyFirestoreMessage(it))
            }
        }
    }

    fun sendMessage(
        conversation: Conversation,
        text: String,
        type: String = "text",
        attachmentName: String? = null,
        attachmentUri: String? = null,
        voiceDurationSec: Long? = null,
        attachmentDataBase64: String? = null
    ) {
        when (val limit = SecurityGuard.checkRateLimit(SecurityGuard.Action.SEND_MESSAGE)) {
            is SecurityGuard.RateLimitResult.Limited -> {
                _snackbarMessage.tryEmit(limit.message)
                return
            }
            SecurityGuard.RateLimitResult.Allowed -> Unit
        }
        val reply = _replyingTo.value
        viewModelScope.launch {
            repository.sendMessage(
                conversation = conversation,
                senderName = currentDisplayName(),
                text = text,
                type = type,
                attachmentName = attachmentName,
                attachmentUri = attachmentUri,
                attachmentDataBase64 = attachmentDataBase64,
                voiceDurationSec = voiceDurationSec,
                replyTo = reply
            ).onSuccess {
                _replyingTo.value = null
            }.onFailure {
                _snackbarMessage.tryEmit(friendlyFirestoreMessage(it))
            }
        }
    }

    fun markConversationRead(conversation: Conversation) {
        viewModelScope.launch {
            repository.markConversationRead(conversation)
        }
    }

    fun togglePin(conversation: Conversation) {
        viewModelScope.launch {
            repository.togglePinConversation(conversation)
                .onFailure { _snackbarMessage.tryEmit(friendlyFirestoreMessage(it)) }
        }
    }

    fun toggleMute(conversation: Conversation) {
        viewModelScope.launch {
            repository.toggleMuteConversation(conversation)
                .onFailure { _snackbarMessage.tryEmit(friendlyFirestoreMessage(it)) }
        }
    }

    fun updateGroupInfo(
        conversation: Conversation,
        title: String,
        description: String,
        avatarColor: Long,
        newMembers: List<DirectoryEntry> = emptyList(),
        onDone: () -> Unit = {}
    ) {
        viewModelScope.launch {
            repository.updateGroupInfo(conversation, title, description, avatarColor, newMembers)
                .onSuccess {
                    _snackbarMessage.tryEmit("Group updated")
                    onDone()
                }
                .onFailure { _snackbarMessage.tryEmit(friendlyFirestoreMessage(it)) }
        }
    }

    fun deleteConversation(conversationId: String) {
        viewModelScope.launch {
            repository.deleteConversation(conversationId)
                .onSuccess {
                    _snackbarMessage.tryEmit("Chat deleted")
                    popToHome()
                }
                .onFailure { _snackbarMessage.tryEmit(friendlyFirestoreMessage(it)) }
        }
    }

    fun toggleReaction(conversationId: String, message: Message, emoji: String) {
        viewModelScope.launch {
            repository.toggleReaction(conversationId, message, emoji)
                .onFailure { _snackbarMessage.tryEmit(friendlyFirestoreMessage(it)) }
        }
    }

    fun toggleStar(conversationId: String, message: Message) {
        viewModelScope.launch {
            repository.toggleStarMessage(conversationId, message)
                .onSuccess {
                    if (currentRoute.value is AppRoute.StarredMessages) {
                        loadStarredMessages()
                    }
                }
                .onFailure { _snackbarMessage.tryEmit(friendlyFirestoreMessage(it)) }
        }
    }

    fun deleteMessage(conversationId: String, messageId: String) {
        viewModelScope.launch {
            repository.softDeleteMessage(conversationId, messageId)
                .onFailure { _snackbarMessage.tryEmit(friendlyFirestoreMessage(it)) }
        }
    }

    fun postStatus(text: String, backgroundColorIndex: Long, onSuccess: () -> Unit) {
        when (val limit = SecurityGuard.checkRateLimit(SecurityGuard.Action.POST_STATUS)) {
            is SecurityGuard.RateLimitResult.Limited -> {
                _snackbarMessage.tryEmit(limit.message)
                return
            }
            SecurityGuard.RateLimitResult.Allowed -> Unit
        }
        viewModelScope.launch {
            repository.postStatus(
                userName = currentDisplayName(),
                userPhotoUrl = currentPhotoUrl(),
                text = text,
                backgroundColorIndex = backgroundColorIndex
            ).onSuccess {
                _snackbarMessage.tryEmit("Status posted for 24 hours")
                onSuccess()
            }.onFailure {
                _snackbarMessage.tryEmit(friendlyFirestoreMessage(it))
            }
        }
    }

    fun markStatusViewed(status: StatusUpdate) {
        viewModelScope.launch {
            repository.markStatusViewed(status)
        }
    }

    fun deleteStatus(statusId: String) {
        viewModelScope.launch {
            repository.deleteStatus(statusId)
                .onSuccess { _snackbarMessage.tryEmit("Status removed") }
                .onFailure { _snackbarMessage.tryEmit(friendlyFirestoreMessage(it)) }
        }
    }

    fun logCall(
        peerId: String,
        peerName: String,
        peerPhotoUrl: String? = null,
        conversationId: String? = null,
        callType: String = "voice",
        direction: String = "outgoing",
        durationSec: Long = 0L
    ) {
        viewModelScope.launch {
            repository.logCall(
                peerId = peerId,
                peerName = peerName,
                peerPhotoUrl = peerPhotoUrl,
                conversationId = conversationId,
                callType = callType,
                direction = direction,
                durationSec = durationSec
            ).onSuccess {
                _snackbarMessage.tryEmit("Call logged to history")
            }.onFailure {
                _snackbarMessage.tryEmit(friendlyFirestoreMessage(it))
            }
        }
    }

    fun deleteCallLog(callId: String) {
        viewModelScope.launch {
            repository.deleteCallLog(callId)
                .onFailure { _snackbarMessage.tryEmit(friendlyFirestoreMessage(it)) }
        }
    }

    fun updateProfile(
        displayName: String,
        about: String,
        phone: String?,
        online: Boolean,
        onSuccess: () -> Unit = {}
    ) {
        when (val limit = SecurityGuard.checkRateLimit(SecurityGuard.Action.PROFILE_UPDATE)) {
            is SecurityGuard.RateLimitResult.Limited -> {
                _snackbarMessage.tryEmit(limit.message)
                return
            }
            SecurityGuard.RateLimitResult.Allowed -> Unit
        }
        viewModelScope.launch {
            repository.updateProfile(displayName, about, phone, online)
                .onSuccess {
                    _snackbarMessage.tryEmit("Profile saved")
                    onSuccess()
                }
                .onFailure { _snackbarMessage.tryEmit(friendlyFirestoreMessage(it)) }
        }
    }

    fun goOfflineBeforeSignOut() {
        viewModelScope.launch {
            repository.setOnlineStatus(false)
        }
    }

    fun notifyMessage(msg: String) {
        _snackbarMessage.tryEmit(msg)
    }

    private companion object {
        const val TAG = "ChatterVM"
        const val STOP_TIMEOUT_MS = 5000L
    }
}
