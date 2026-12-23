package com.ava2lon.tapchat.ui.navigation

import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.*
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.*

import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.layout.padding

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FabPosition
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.ava2lon.tapchat.ui.theme.TapChatPalette
import com.ava2lon.tapchat.ui.theme.TapChatPalette.Brand
import com.ava2lon.tapchat.ui.theme.TapChatShape
import com.ava2lon.tapchat.ui.components.TapChatAppBar
import com.ava2lon.tapchat.ui.screens.ChatsScreen
import com.ava2lon.tapchat.ui.screens.ConversationScreen
import com.ava2lon.tapchat.ui.screens.UpdatesScreen
import com.ava2lon.tapchat.ui.screens.CommunitiesScreen
import com.ava2lon.tapchat.ui.screens.CallsScreen
import com.ava2lon.tapchat.ui.screens.SettingsScreen
import com.ava2lon.tapchat.ui.screens.NewConversationScreen
import com.ava2lon.tapchat.ui.screens.GroupInfoScreen
import com.ava2lon.tapchat.ui.screens.MessageSearchScreen
import com.ava2lon.tapchat.ui.screens.ChannelsScreen
import com.ava2lon.tapchat.ui.screens.SavedMessagesScreen
import com.ava2lon.tapchat.ui.screens.ScheduledMessagesScreen
import com.ava2lon.tapchat.ui.screens.StarredMessagesScreen
import com.ava2lon.tapchat.ui.screens.ContactPickerScreen
import com.ava2lon.tapchat.ui.screens.NewGroupScreen
import com.ava2lon.tapchat.ui.screens.StatusViewerScreen
import com.ava2lon.tapchat.ui.screens.ProfileScreen
import com.ava2lon.tapchat.ui.screens.PrivacySettingsScreen
import com.ava2lon.tapchat.ui.screens.EmptyStorageScreen
import com.ava2lon.tapchat.ui.screens.EmptyAppearanceScreen
import com.ava2lon.tapchat.ui.screens.EmptyLanguageScreen
import com.ava2lon.tapchat.ui.screens.EmptyHelpScreen
import com.ava2lon.tapchat.ui.viewmodel.ChatsViewModel
import com.ava2lon.tapchat.ui.viewmodel.ConversationViewModel
import com.ava2lon.tapchat.data.local.TapChatDatabaseProvider
import com.ava2lon.tapchat.data.remote.DirectoryRepository
import com.ava2lon.tapchat.data.remote.MessageRealtimeListener
import com.ava2lon.tapchat.data.remote.MessageSyncRepository
import com.ava2lon.tapchat.data.remote.SupabaseClientProvider

/**
 * Application shell. Owns the bottom navigation tab state and the currently
 * opened conversation, plus secondary destinations (group info, saved/scheduled/
 * starred messages, profile, privacy). When a conversation is open, the tab
 * content is replaced by the conversation screen so navigation feels like
 * WhatsApp.
 *
 * Repositories and ViewModels are created here so they survive navigation
 * between tabs and are scoped to the signed-in account.
 */
@Composable
fun TapChatNavigator(
    accountId: String,
    onNewConversation: () -> Unit,
    onSignOut: () -> Unit,
    initialConversationId: String? = null,
    attachmentPickerApi: AttachmentPickerApi,
    voiceRecordingApi: VoiceRecordingApi,
    onRequestRecordAudioPermission: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val client = remember { SupabaseClientProvider.get() }
    val dao = remember(context) { TapChatDatabaseProvider.get(context).chatDao() }
    val directoryRepository = remember(client, dao) { DirectoryRepository(client, dao) }
    val syncRepository = remember(client, dao) { MessageSyncRepository(client, dao) }
    val realtimeListener = remember(client) { MessageRealtimeListener(client) }

    val chatsViewModel = remember(client, dao, directoryRepository, accountId) {
        ChatsViewModel(dao, directoryRepository, accountId)
    }

    var selectedTab by remember { mutableStateOf(Tab.Chats) }
    var selectedConversationId by remember { mutableStateOf(initialConversationId) }
    var startNewConversation by remember { mutableStateOf(false) }
    var newConversationResult by remember { mutableStateOf<String?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }

    // Secondary destination state
    var showGroupInfo by remember { mutableStateOf(false) }
    var groupInfoName by remember { mutableStateOf("") }
    var groupInfoMembers by remember { mutableStateOf(0) }
    var showSavedMessages by remember { mutableStateOf(false) }
    var showScheduledMessages by remember { mutableStateOf(false) }
    var showStarredMessages by remember { mutableStateOf(false) }
    var showMessageSearch by remember { mutableStateOf(false) }
    var searchConversationId by remember { mutableStateOf<String?>(null) }
    var showChannels by remember { mutableStateOf(false) }
    var showProfile by remember { mutableStateOf(false) }
    var showPrivacy by remember { mutableStateOf(false) }
    var showPhone by remember { mutableStateOf(false) }
    var showEmail by remember { mutableStateOf(false) }
    var showChatSettings by remember { mutableStateOf(false) }
    var showStorage by remember { mutableStateOf(false) }
    var showAppearance by remember { mutableStateOf(false) }
    var showLanguage by remember { mutableStateOf(false) }
    var showHelp by remember { mutableStateOf(false) }
    LaunchedEffect(newConversationResult) {
        newConversationResult?.let { id ->
            selectedConversationId = id
            startNewConversation = false
            newConversationResult = null
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        bottomBar = {
            TapChatBottomNavigation(
                selectedTab = selectedTab,
                onTabSelected = { tab ->
                    selectedTab = tab
                    if (tab != Tab.Chats) selectedConversationId = null
                    startNewConversation = false
                }
            )
        },
        floatingActionButton = {
            if (selectedTab == Tab.Chats && selectedConversationId == null && !startNewConversation) {
                FloatingActionButton(
                    onClick = onNewConversation,
                    containerColor = Brand
                ) {
                    androidx.compose.material3.Icon(
                        imageVector = androidx.compose.material.icons.Icons.Default.Create,
                        contentDescription = "New message",
                        tint = Color.White
                    )
                }
            }
        },
        floatingActionButtonPosition = FabPosition.End,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) }
    ) { paddingValues ->
        if (startNewConversation) {
            NewConversationScreen(
                accountId = accountId,
                viewModel = chatsViewModel,
                onConversationCreated = { id ->
                    newConversationResult = id
                },
                onBack = { startNewConversation = false },
                modifier = Modifier.padding(paddingValues)
            )
            return@Scaffold
        }

        if (selectedConversationId != null) {
            val conversationViewModel = remember(client, dao, directoryRepository, accountId, selectedConversationId!!, syncRepository, realtimeListener, context) {
                ConversationViewModel(
                    dao = dao,
                    accountId = accountId,
                    conversationId = selectedConversationId!!,
                    directoryRepository = directoryRepository,
                    syncRepository = syncRepository,
                    realtimeListener = realtimeListener,
                    context = context
                )
            }
            ConversationScreen(
                accountId = accountId,
                conversationId = selectedConversationId!!,
                onBack = { selectedConversationId = null },
                onSignOut = onSignOut,
                onGroupInfo = { name, members ->
                    selectedConversationId = null
                    groupInfoName = name
                    groupInfoMembers = members
                    showGroupInfo = true
                },
                attachmentPickerApi = attachmentPickerApi,
                voiceRecordingApi = voiceRecordingApi,
                onRequestRecordAudioPermission = onRequestRecordAudioPermission,
                viewModel = conversationViewModel,
                modifier = Modifier.padding(paddingValues)
            )
            return@Scaffold
        }

        if (showGroupInfo) {
            GroupInfoScreen(
                groupName = groupInfoName,
                memberCount = groupInfoMembers,
                onBack = { showGroupInfo = false },
                modifier = Modifier.padding(paddingValues)
            )
            return@Scaffold
        }

        if (showSavedMessages) {
            SavedMessagesScreen(modifier = Modifier.padding(paddingValues))
            return@Scaffold
        }

        if (showScheduledMessages) {
            ScheduledMessagesScreen(modifier = Modifier.padding(paddingValues))
            return@Scaffold
        }

        if (showStarredMessages) {
            StarredMessagesScreen(modifier = Modifier.padding(paddingValues))
            return@Scaffold
        }

        if (showMessageSearch && searchConversationId != null) {
            MessageSearchScreen(
                conversationId = searchConversationId!!,
                onBack = { showMessageSearch = false },
                modifier = Modifier.padding(paddingValues)
            )
            return@Scaffold
        }

        if (showChannels) {
            ChannelsScreen(modifier = Modifier.padding(paddingValues))
            return@Scaffold
        }

        if (showProfile) {
            ProfileScreen(
                onBack = { showProfile = false },
                modifier = Modifier.padding(paddingValues)
            )
            return@Scaffold
        }

        if (showPrivacy) {
            PrivacySettingsScreen(
                onBack = { showPrivacy = false },
                modifier = Modifier.padding(paddingValues)
            )
            return@Scaffold
        }

        if (showPhone) {
            ProfileScreen(
                onBack = { showPhone = false },
                modifier = Modifier.padding(paddingValues)
            )
            return@Scaffold
        }

        if (showEmail) {
            ProfileScreen(
                onBack = { showEmail = false },
                modifier = Modifier.padding(paddingValues)
            )
            return@Scaffold
        }

        if (showChatSettings) {
            SettingsScreen(
                onSignOut = onSignOut,
                modifier = Modifier.padding(paddingValues)
            )
            return@Scaffold
        }

        if (showStorage) {
            EmptyStorageScreen(modifier = Modifier.padding(paddingValues))
            return@Scaffold
        }

        if (showAppearance) {
            EmptyAppearanceScreen(modifier = Modifier.padding(paddingValues))
            return@Scaffold
        }

        if (showLanguage) {
            EmptyLanguageScreen(modifier = Modifier.padding(paddingValues))
            return@Scaffold
        }

        if (showHelp) {
            EmptyHelpScreen(modifier = Modifier.padding(paddingValues))
            return@Scaffold
        }

        when (selectedTab) {
            Tab.Chats -> ChatsScreen(
                accountId = accountId,
                onConversationClicked = { id ->
                    selectedConversationId = id
                },
                onNewConversation = onNewConversation,
                viewModel = chatsViewModel,
                modifier = Modifier.padding(paddingValues)
            )
            Tab.Updates -> UpdatesScreen(accountId = accountId, modifier = Modifier.padding(paddingValues))
            Tab.Communities -> CommunitiesScreen(
                onCreateChannel = { showChannels = true },
                modifier = Modifier.padding(paddingValues)
            )
            Tab.Calls -> CallsScreen(modifier = Modifier.padding(paddingValues))
            Tab.Settings -> SettingsScreen(
                onSignOut = onSignOut,
                onSavedMessages = { showSavedMessages = true },
                onScheduledMessages = { showScheduledMessages = true },
                onStarredMessages = { showStarredMessages = true },
                onProfile = { showProfile = true },
                onPrivacy = { showPrivacy = true },
                onPhone = { showPhone = true },
                onEmail = { showEmail = true },
                onChatSettings = { showChatSettings = true },
                onStorage = { showStorage = true },
                onAppearance = { showAppearance = true },
                onLanguage = { showLanguage = true },
                onHelp = { showHelp = true },
                modifier = Modifier.padding(paddingValues)
            )
        }
    }
}
