package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.DonutLarge
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.DonutLarge
import androidx.compose.material.icons.outlined.PeopleOutline
import androidx.compose.material.icons.rounded.AddComment
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.GroupAdd
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.AndroidProtectionHelper
import com.example.data.AppRoute
import com.example.data.ChatterRepository
import com.example.data.DirectoryEntry
import com.example.data.MainTab
import com.example.data.UiState
import com.example.data.configureAppCheck
import com.example.data.performSignOut
import com.example.ui.components.AvatarCircle
import com.example.ui.screens.AiStudioScreen
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.CallsScreen
import com.example.ui.screens.ChatDetailScreen
import com.example.ui.screens.ChatInfoScreen
import com.example.ui.screens.ChatsScreen
import com.example.ui.screens.ContactsScreen
import com.example.ui.screens.NewGroupDialog
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.StarredMessagesScreen
import com.example.ui.screens.UpdatesScreen
import com.example.ui.theme.ChatterTheme
import com.example.ui.viewmodel.ChatterAiViewModel
import com.example.ui.viewmodel.ChatterViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Configure Firebase App Check with launch intent before any UI or Firebase calls.
        configureAppCheck(this, intent)
        AndroidProtectionHelper.applyWindowProtections(this)
        enableEdgeToEdge()
        setContent {
            AppRoot()
        }
    }

    override fun onResume() {
        super.onResume()
        AndroidProtectionHelper.applyTapjackingProtection(this)
    }
}

@Composable
private fun AppRoot() {
    val context = LocalContext.current
    val authInitResult = remember(context) {
        runCatching {
            if (com.google.firebase.FirebaseApp.getApps(context).isEmpty()) {
                com.google.firebase.FirebaseApp.initializeApp(context)
            }
            Firebase.auth
        }
    }
    val firebaseAuth = authInitResult.getOrNull()
    if (firebaseAuth == null) {
        ChatterTheme {
            StartupErrorScreen(
                message = authInitResult.exceptionOrNull()?.localizedMessage
                    ?: "Firebase could not initialize on this device."
            )
        }
        return
    }

    var currentUser by remember { mutableStateOf(firebaseAuth.currentUser) }
    DisposableEffect(firebaseAuth) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        firebaseAuth.addAuthStateListener(listener)
        onDispose { firebaseAuth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        ChatterTheme {
            AuthScreen(
                onAuthSuccess = { currentUser = runCatching { firebaseAuth.currentUser }.getOrNull() }
            )
        }
    } else {
        key(user.uid) {
            AuthenticatedChatterApp(user = user)
        }
    }
}

@Composable
private fun StartupErrorScreen(message: String) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "Chatter couldn't start",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AuthenticatedChatterApp(user: FirebaseUser) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) {
        runCatching { CredentialManager.create(context) }.getOrNull()
    }

    val databaseId = stringResource(R.string.firestore_database_id)
    val dbResult = remember(databaseId) {
        runCatching {
            FirebaseFirestore.getInstance(databaseId)
        }
    }
    val firestoreDb = dbResult.getOrNull()
    if (firestoreDb == null) {
        ChatterTheme {
            StartupErrorScreen(
                message = dbResult.exceptionOrNull()?.localizedMessage
                    ?: "Cloud database configuration is missing."
            )
        }
        return
    }

    val viewModel: ChatterViewModel = viewModel(
        key = user.uid,
        factory = viewModelFactory {
            initializer {
                ChatterViewModel(
                    repository = ChatterRepository(firestoreDb),
                    currentUserId = user.uid,
                    initialDisplayName = user.displayName ?: user.email?.substringBefore("@") ?: "Chatter User",
                    initialEmail = user.email ?: "",
                    initialPhotoUrl = user.photoUrl?.toString()
                )
            }
        }
    )

    val aiViewModel: ChatterAiViewModel = viewModel(key = "ai_${user.uid}")

    val darkOverride by viewModel.darkThemeOverride.collectAsStateWithLifecycle()
    val showChatWallpaper by viewModel.showChatWallpaper.collectAsStateWithLifecycle()
    val starredMessagesState by viewModel.starredMessagesState.collectAsStateWithLifecycle()
    val triageMap by aiViewModel.triageMap.collectAsStateWithLifecycle()
    val isTriaging by aiViewModel.isTriaging.collectAsStateWithLifecycle()
    val sortByPriority by aiViewModel.sortByPriority.collectAsStateWithLifecycle()
    val triageError by aiViewModel.triageError.collectAsStateWithLifecycle()
    val catchUpState by aiViewModel.catchUpState.collectAsStateWithLifecycle()
    val smartRepliesMap by aiViewModel.smartRepliesMap.collectAsStateWithLifecycle()
    val isGeneratingReplies by aiViewModel.isGeneratingReplies.collectAsStateWithLifecycle()
    val repliesError by aiViewModel.repliesError.collectAsStateWithLifecycle()
    val isRewriting by aiViewModel.isRewriting.collectAsStateWithLifecycle()
    val decisionState by aiViewModel.decisionState.collectAsStateWithLifecycle()
    val assistantMessages by aiViewModel.assistantMessages.collectAsStateWithLifecycle()
    val isAssistantBusy by aiViewModel.isAssistantBusy.collectAsStateWithLifecycle()
    val assistantError by aiViewModel.assistantError.collectAsStateWithLifecycle()
    val systemDark = isSystemInDarkTheme()
    val isDark = darkOverride ?: systemDark

    ChatterTheme(darkTheme = isDark) {
        val currentTab by viewModel.currentTab.collectAsStateWithLifecycle()
        val currentRoute by viewModel.currentRoute.collectAsStateWithLifecycle()
        val myProfileState by viewModel.myProfileState.collectAsStateWithLifecycle()
        val directoryState by viewModel.directoryState.collectAsStateWithLifecycle()
        val conversationsState by viewModel.conversationsState.collectAsStateWithLifecycle()
        val statusesState by viewModel.statusesState.collectAsStateWithLifecycle()
        val callLogsState by viewModel.callLogsState.collectAsStateWithLifecycle()
        val activeMessagesState by viewModel.activeMessagesState.collectAsStateWithLifecycle()
        val chatSearchQuery by viewModel.chatSearchQuery.collectAsStateWithLifecycle()
        val chatFilter by viewModel.chatFilter.collectAsStateWithLifecycle()
        val contactSearchQuery by viewModel.contactSearchQuery.collectAsStateWithLifecycle()
        val inChatSearchQuery by viewModel.inChatSearchQuery.collectAsStateWithLifecycle()
        val replyingTo by viewModel.replyingTo.collectAsStateWithLifecycle()

        val snackbarHostState = remember { SnackbarHostState() }
        var showMenu by remember { mutableStateOf(false) }
        var showNewGroupDialog by remember { mutableStateOf(false) }

        LaunchedEffect(Unit) {
            viewModel.snackbarMessage.collect { msg ->
                snackbarHostState.showSnackbar(msg)
            }
        }

        val directoryList = (directoryState as? UiState.Success)?.data ?: emptyList()
        val conversationsList = (conversationsState as? UiState.Success)?.data ?: emptyList()
        val totalUnread = remember(conversationsList, user.uid) {
            conversationsList.sumOf { it.unreadCountFor(user.uid) }
        }
        val myProfile = (myProfileState as? UiState.Success)?.data

        val handleSignOut: () -> Unit = {
            viewModel.goOfflineBeforeSignOut()
            val cm = credentialManager
            if (cm != null) {
                performSignOut(
                    credentialManager = cm,
                    scope = scope
                )
            } else {
                runCatching { Firebase.auth.signOut() }
            }
        }

        when (val route = currentRoute) {
            is AppRoute.ChatDetail -> {
                val conv = conversationsList.firstOrNull { it.id == route.conversationId }
                if (conv != null) {
                    ChatDetailScreen(
                        conversation = conv,
                        currentUserId = user.uid,
                        directory = directoryList,
                        messagesState = activeMessagesState,
                        replyingTo = replyingTo,
                        inChatSearchQuery = inChatSearchQuery,
                        onInChatSearchChange = viewModel::updateInChatSearchQuery,
                        onBack = { viewModel.navigateBack() },
                        onOpenInfo = { viewModel.navigateTo(AppRoute.ChatInfo(conv.id)) },
                        onSendMessage = { text, type, attName, attUri, voiceSec ->
                            viewModel.sendMessage(conv, text, type, attName, attUri, voiceSec)
                        },
                        onReplySelect = viewModel::setReplyingTo,
                        onToggleReaction = { msg, emoji -> viewModel.toggleReaction(conv.id, msg, emoji) },
                        onToggleStar = { msg -> viewModel.toggleStar(conv.id, msg) },
                        onDeleteMessage = { msg -> viewModel.deleteMessage(conv.id, msg.id) },
                        onMarkRead = { viewModel.markConversationRead(conv) },
                        onLogCall = { callType ->
                            val peerUid = conv.otherMemberUid(user.uid) ?: conv.id
                            val peerPhoto = conv.otherMemberUid(user.uid)?.let { id ->
                                directoryList.firstOrNull { it.userId == id }?.photoUrl
                            }
                            viewModel.logCall(
                                peerId = peerUid,
                                peerName = conv.displayTitle(user.uid),
                                peerPhotoUrl = peerPhoto,
                                conversationId = conv.id,
                                callType = callType,
                                direction = "outgoing",
                                durationSec = 0L
                            )
                        },
                        onNotify = viewModel::notifyMessage,
                        showWallpaper = showChatWallpaper,
                        catchUpState = catchUpState,
                        smartReplies = smartRepliesMap[conv.id].orEmpty(),
                        isGeneratingReplies = isGeneratingReplies,
                        repliesError = repliesError,
                        isRewriting = isRewriting,
                        onRequestCatchUp = { msgs ->
                            aiViewModel.runThreadCatchUp(
                                conversationTitle = conv.displayTitle(user.uid),
                                currentUserId = user.uid,
                                messages = msgs
                            )
                        },
                        onDismissCatchUp = aiViewModel::dismissCatchUp,
                        onRequestSmartReplies = { msgs ->
                            aiViewModel.loadSmartReplies(
                                conversationId = conv.id,
                                conversationTitle = conv.displayTitle(user.uid),
                                currentUserId = user.uid,
                                messages = msgs
                            )
                        },
                        onClearSmartReplies = { aiViewModel.clearSmartReplies(conv.id) },
                        onRewriteDraft = { draftText, tone, onResult ->
                            aiViewModel.rewriteDraft(
                                draft = draftText,
                                tone = tone,
                                onRewritten = onResult,
                                onError = viewModel::notifyMessage
                            )
                        }
                    )
                } else {
                    LaunchedEffect(route.conversationId) {
                        viewModel.navigateBack()
                    }
                }
            }

            is AppRoute.ChatInfo -> {
                val conv = conversationsList.firstOrNull { it.id == route.conversationId }
                if (conv != null) {
                    ChatInfoScreen(
                        conversation = conv,
                        currentUserId = user.uid,
                        directory = directoryList,
                        onBack = { viewModel.navigateBack() },
                        onTogglePin = { viewModel.togglePin(conv) },
                        onToggleMute = { viewModel.toggleMute(conv) },
                        onUpdateGroup = { title, desc, color, added ->
                            viewModel.updateGroupInfo(conv, title, desc, color, added)
                        },
                        onDeleteConversation = { viewModel.deleteConversation(conv.id) }
                    )
                } else {
                    LaunchedEffect(route.conversationId) { viewModel.navigateBack() }
                }
            }

            is AppRoute.StarredMessages -> {
                LaunchedEffect(Unit) { viewModel.loadStarredMessages() }
                StarredMessagesScreen(
                    currentUserId = user.uid,
                    starredState = starredMessagesState,
                    onBack = { viewModel.navigateBack() },
                    onRefresh = { viewModel.loadStarredMessages() },
                    onOpenConversation = { conv ->
                        viewModel.navigateTo(AppRoute.ChatDetail(conv.id))
                    },
                    onUnstar = { conv, msg ->
                        viewModel.toggleStar(conv.id, msg)
                    }
                )
            }

            is AppRoute.Settings -> {
                val hostActivity = context as? ComponentActivity
                var screenPrivacyEnabled by remember(context) {
                    mutableStateOf(AndroidProtectionHelper.isScreenPrivacyEnabled(context))
                }
                val securitySnapshot = remember(context, screenPrivacyEnabled) {
                    AndroidProtectionHelper.inspectDeviceSecurity(context)
                }
                SettingsScreen(
                    profile = myProfile,
                    fallbackName = viewModel.currentDisplayName(),
                    fallbackEmail = viewModel.currentEmail(),
                    fallbackPhoto = viewModel.currentPhotoUrl(),
                    isDarkTheme = isDark,
                    showChatWallpaper = showChatWallpaper,
                    screenPrivacyEnabled = screenPrivacyEnabled,
                    securitySnapshot = securitySnapshot,
                    onToggleDarkTheme = { viewModel.toggleDarkTheme(isDark) },
                    onToggleChatWallpaper = viewModel::toggleChatWallpaper,
                    onToggleScreenPrivacy = { next ->
                        screenPrivacyEnabled = next
                        if (hostActivity != null) {
                            AndroidProtectionHelper.setScreenPrivacyEnabled(hostActivity, next)
                            viewModel.notifyMessage(
                                if (next) "Screen privacy enabled (screenshots blocked)"
                                else "Screen privacy disabled"
                            )
                        }
                    },
                    onOpenStarredMessages = { viewModel.navigateTo(AppRoute.StarredMessages) },
                    onSaveProfile = { name, about, phone, online ->
                        viewModel.updateProfile(name, about, phone, online)
                    },
                    onSignOut = handleSignOut,
                    onBack = { viewModel.navigateBack() }
                )
            }

            is AppRoute.Home -> {
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val useRail = maxWidth >= 600.dp

                    Scaffold(
                        snackbarHost = { SnackbarHost(snackbarHostState) },
                        contentWindowInsets = WindowInsets(0, 0, 0, 0),
                        topBar = {
                            TopAppBar(
                                title = {
                                    Text(
                                        text = when (currentTab) {
                                            MainTab.CHATS -> stringResource(R.string.app_name)
                                            MainTab.AI -> stringResource(R.string.ai_studio_title)
                                            MainTab.UPDATES -> stringResource(R.string.nav_updates)
                                            MainTab.CALLS -> stringResource(R.string.nav_calls)
                                            MainTab.CONTACTS -> stringResource(R.string.nav_contacts)
                                        },
                                        style = MaterialTheme.typography.headlineMedium,
                                        color = if (currentTab == MainTab.CHATS || currentTab == MainTab.AI) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                        fontWeight = FontWeight.Bold
                                    )
                                },
                                colors = TopAppBarDefaults.topAppBarColors(
                                    containerColor = MaterialTheme.colorScheme.surface
                                ),
                                actions = {
                                    IconButton(
                                        onClick = { viewModel.navigateTo(AppRoute.Settings) },
                                        modifier = Modifier.testTag("top_profile_avatar_button")
                                    ) {
                                        AvatarCircle(
                                            name = viewModel.currentDisplayName(),
                                            photoUrl = viewModel.currentPhotoUrl(),
                                            size = 30.dp,
                                            showOnlineDot = myProfile?.online ?: true
                                        )
                                    }
                                    IconButton(
                                        onClick = { showNewGroupDialog = true },
                                        modifier = Modifier.testTag("top_new_group_button")
                                    ) {
                                        Icon(Icons.Rounded.GroupAdd, contentDescription = "New group")
                                    }
                                    Box {
                                        IconButton(
                                            onClick = { showMenu = true },
                                            modifier = Modifier.testTag("top_menu_button")
                                        ) {
                                            Icon(Icons.Rounded.MoreVert, contentDescription = "More options")
                                        }
                                        DropdownMenu(
                                            expanded = showMenu,
                                            onDismissRequest = { showMenu = false }
                                        ) {
                                            DropdownMenuItem(
                                                text = { Text(stringResource(R.string.new_group)) },
                                                leadingIcon = { Icon(Icons.Rounded.GroupAdd, contentDescription = null) },
                                                onClick = {
                                                    showMenu = false
                                                    showNewGroupDialog = true
                                                }
                                            )
                                            DropdownMenuItem(
                                                text = { Text(stringResource(R.string.message_yourself)) },
                                                leadingIcon = { Icon(Icons.Rounded.BookmarkAdd, contentDescription = null) },
                                                onClick = {
                                                    showMenu = false
                                                    viewModel.openSelfChat()
                                                }
                                            )
                                            DropdownMenuItem(
                                                text = { Text(stringResource(R.string.starred_messages)) },
                                                leadingIcon = { Icon(Icons.Rounded.Star, contentDescription = null) },
                                                onClick = {
                                                    showMenu = false
                                                    viewModel.navigateTo(AppRoute.StarredMessages)
                                                }
                                            )
                                            DropdownMenuItem(
                                                text = { Text(stringResource(R.string.settings_title)) },
                                                leadingIcon = { Icon(Icons.Rounded.Settings, contentDescription = null) },
                                                onClick = {
                                                    showMenu = false
                                                    viewModel.navigateTo(AppRoute.Settings)
                                                }
                                            )
                                        }
                                    }
                                }
                            )
                        },
                        floatingActionButton = {
                            if (currentTab == MainTab.CHATS) {
                                FloatingActionButton(
                                    onClick = { viewModel.selectTab(MainTab.CONTACTS) },
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary,
                                    shape = CircleShape,
                                    modifier = Modifier.testTag("chats_fab")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.AddComment,
                                        contentDescription = "New chat",
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                        },
                        bottomBar = {
                            if (!useRail) {
                                FloatingCapsuleDock(
                                    currentTab = currentTab,
                                    unreadChats = totalUnread,
                                    onSelectTab = viewModel::selectTab
                                )
                            }
                        }
                    ) { innerPadding ->
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding)
                        ) {
                            if (useRail) {
                                NavigationRail(containerColor = MaterialTheme.colorScheme.surface) {
                                    MainTab.entries.forEach { tab ->
                                        val selected = currentTab == tab
                                        NavigationRailItem(
                                            selected = selected,
                                            onClick = { viewModel.selectTab(tab) },
                                            icon = {
                                                TabIconWithBadge(
                                                    tab = tab,
                                                    selected = selected,
                                                    unreadChats = totalUnread
                                                )
                                            },
                                            label = { Text(tab.label) }
                                        )
                                    }
                                }
                            }

                            Box(modifier = Modifier.weight(1f)) {
                                when (currentTab) {
                                    MainTab.CHATS -> ChatsScreen(
                                        currentUserId = user.uid,
                                        conversationsState = conversationsState,
                                        directory = directoryList,
                                        searchQuery = chatSearchQuery,
                                        selectedFilter = chatFilter,
                                        onSearchChange = viewModel::updateChatSearchQuery,
                                        onFilterChange = viewModel::updateChatFilter,
                                        onConversationClick = { conv ->
                                            viewModel.navigateTo(AppRoute.ChatDetail(conv.id))
                                        },
                                        onTogglePin = viewModel::togglePin,
                                        onToggleMute = viewModel::toggleMute,
                                        onDeleteConversation = { viewModel.deleteConversation(it.id) },
                                        onOpenSelfChat = viewModel::openSelfChat,
                                        onOpenDirectChat = viewModel::openDirectChat,
                                        onCreateGroupClick = { showNewGroupDialog = true },
                                        triageMap = triageMap,
                                        isTriaging = isTriaging,
                                        sortByPriority = sortByPriority,
                                        triageError = triageError,
                                        onRunTriage = { convs ->
                                            aiViewModel.runInboxTriage(user.uid, convs) { summary ->
                                                viewModel.notifyMessage(summary)
                                            }
                                        },
                                        onToggleSortByPriority = aiViewModel::toggleSortByPriority
                                    )

                                    MainTab.AI -> AiStudioScreen(
                                        messages = assistantMessages,
                                        isBusy = isAssistantBusy,
                                        assistantError = assistantError,
                                        decisionState = decisionState,
                                        onSendPrompt = aiViewModel::sendAssistantPrompt,
                                        onResetChat = aiViewModel::resetAssistantChat,
                                        onAnalyzeMessage = aiViewModel::analyzeMessage,
                                        onClearDecision = aiViewModel::clearDecision,
                                        onSaveToNotes = { noteText ->
                                            val selfConv = conversationsList.firstOrNull { it.type == "self" }
                                            if (selfConv != null) {
                                                viewModel.sendMessage(selfConv, noteText)
                                                viewModel.notifyMessage("Saved to Saved Messages")
                                            } else {
                                                viewModel.openSelfChat()
                                                viewModel.notifyMessage("Opened Saved Messages")
                                            }
                                        },
                                        onNotify = viewModel::notifyMessage
                                    )

                                    MainTab.UPDATES -> UpdatesScreen(
                                        currentUserId = user.uid,
                                        currentUserName = viewModel.currentDisplayName(),
                                        currentUserPhoto = viewModel.currentPhotoUrl(),
                                        statusesState = statusesState,
                                        onPostStatus = { text, bgIndex ->
                                            viewModel.postStatus(text, bgIndex) {}
                                        },
                                        onMarkViewed = viewModel::markStatusViewed,
                                        onDeleteStatus = viewModel::deleteStatus,
                                        onMessageAuthor = { authorId, authorName ->
                                            val peer = directoryList.firstOrNull { it.userId == authorId }
                                                ?: DirectoryEntry(userId = authorId, displayName = authorName)
                                            viewModel.openDirectChat(peer)
                                        }
                                    )

                                    MainTab.CALLS -> CallsScreen(
                                        currentUserId = user.uid,
                                        callsState = callLogsState,
                                        directory = directoryList,
                                        onLogCall = { peerId, peerName, photoUrl, type, dir, sec ->
                                            viewModel.logCall(
                                                peerId = peerId,
                                                peerName = peerName,
                                                peerPhotoUrl = photoUrl,
                                                callType = type,
                                                direction = dir,
                                                durationSec = sec
                                            )
                                        },
                                        onDeleteCall = viewModel::deleteCallLog,
                                        onOpenCallConversation = { convId ->
                                            viewModel.navigateTo(AppRoute.ChatDetail(convId))
                                        }
                                    )

                                    MainTab.CONTACTS -> ContactsScreen(
                                        currentUserId = user.uid,
                                        directoryState = directoryState,
                                        searchQuery = contactSearchQuery,
                                        onSearchChange = viewModel::updateContactSearchQuery,
                                        onSelectContact = viewModel::openDirectChat,
                                        onOpenSelfChat = viewModel::openSelfChat,
                                        onCreateGroupClick = { showNewGroupDialog = true }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (showNewGroupDialog) {
            NewGroupDialog(
                currentUserId = user.uid,
                directory = directoryList,
                onDismiss = { showNewGroupDialog = false },
                onCreate = { title, desc, color, members ->
                    viewModel.createGroup(title, desc, color, members) {
                        showNewGroupDialog = false
                    }
                }
            )
        }
    }
}

@Composable
private fun FloatingCapsuleDock(
    currentTab: MainTab,
    unreadChats: Int,
    onSelectTab: (MainTab) -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(32.dp),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
            tonalElevation = 8.dp,
            shadowElevation = 10.dp,
            border = BorderStroke(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
            ),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                MainTab.entries.forEach { tab ->
                    val selected = currentTab == tab
                    if (tab == MainTab.AI) {
                        // Signature glowing AI center orb
                        Box(
                            modifier = Modifier
                                .size(50.dp)
                                .clip(CircleShape)
                                .background(
                                    Brush.linearGradient(
                                        colors = listOf(
                                            MaterialTheme.colorScheme.primary,
                                            MaterialTheme.colorScheme.tertiary
                                        )
                                    )
                                )
                                .clickable { onSelectTab(tab) }
                                .testTag("nav_tab_ai"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = "Chatter AI",
                                tint = Color.White,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .clip(RoundedCornerShape(20.dp))
                                .background(
                                    if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                                    else Color.Transparent
                                )
                                .clickable { onSelectTab(tab) }
                                .padding(horizontal = 12.dp, vertical = 7.dp)
                                .testTag("nav_tab_${tab.name.lowercase()}"),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            TabIconWithBadge(
                                tab = tab,
                                selected = selected,
                                unreadChats = unreadChats
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = tab.label,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TabIconWithBadge(
    tab: MainTab,
    selected: Boolean,
    unreadChats: Int
) {
    val icon = when (tab) {
        MainTab.CHATS -> if (selected) Icons.Filled.Chat else Icons.Outlined.ChatBubbleOutline
        MainTab.AI -> if (selected) Icons.Rounded.AutoAwesome else Icons.Outlined.AutoAwesome
        MainTab.UPDATES -> if (selected) Icons.Filled.DonutLarge else Icons.Outlined.DonutLarge
        MainTab.CALLS -> if (selected) Icons.Filled.Call else Icons.Outlined.Call
        MainTab.CONTACTS -> if (selected) Icons.Filled.People else Icons.Outlined.PeopleOutline
    }
    val tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    if (tab == MainTab.CHATS && unreadChats > 0) {
        BadgedBox(
            badge = {
                Badge(
                    containerColor = MaterialTheme.colorScheme.secondary,
                    contentColor = Color.White
                ) {
                    Text(if (unreadChats > 99) "99+" else unreadChats.toString())
                }
            }
        ) {
            Icon(imageVector = icon, contentDescription = tab.label, tint = tint, modifier = Modifier.size(21.dp))
        }
    } else {
        Icon(imageVector = icon, contentDescription = tab.label, tint = tint, modifier = Modifier.size(21.dp))
    }
}
