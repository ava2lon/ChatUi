package com.ava2lon.tapchat.ui.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Create
import androidx.compose.material3.FabPosition
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.ava2lon.tapchat.data.local.TapChatDatabaseProvider
import com.ava2lon.tapchat.data.remote.DirectoryRepository
import com.ava2lon.tapchat.data.remote.MessageRealtimeListener
import com.ava2lon.tapchat.data.remote.MessageSyncRepository
import com.ava2lon.tapchat.data.remote.SupabaseClientProvider
import com.ava2lon.tapchat.ui.screens.CallsScreen
import com.ava2lon.tapchat.ui.screens.ChatsScreen
import com.ava2lon.tapchat.ui.screens.CommunitiesScreen
import com.ava2lon.tapchat.ui.screens.ConversationScreen
import com.ava2lon.tapchat.ui.screens.NewConversationScreen
import com.ava2lon.tapchat.ui.screens.SettingsScreen
import com.ava2lon.tapchat.ui.screens.UpdatesScreen
import com.ava2lon.tapchat.ui.theme.TapChatPalette.Brand
import com.ava2lon.tapchat.ui.viewmodel.ChatsViewModel
import com.ava2lon.tapchat.ui.viewmodel.ConversationViewModel

@Composable
fun TapChatNavigator(
    accountId: String,
    onSignOut: () -> Unit,
    initialConversationId: String? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val client = remember { SupabaseClientProvider.get() }
    val dao = remember(context) { TapChatDatabaseProvider.get(context).chatDao() }
    val directoryRepository = remember(client, dao) { DirectoryRepository(client, dao) }
    val syncRepository = remember(client, dao) { MessageSyncRepository(client, dao) }
    val realtimeListener = remember(client) { MessageRealtimeListener(client) }
    val chatsViewModel = remember(client, dao, directoryRepository, accountId) {
        ChatsViewModel(dao, directoryRepository, accountId)
    }
    val stateHolder = rememberSaveableStateHolder()
    var selectedTab by rememberSaveable { mutableStateOf(Tab.Chats) }
    var selectedConversationId by rememberSaveable { mutableStateOf(initialConversationId) }
    var startNewConversation by rememberSaveable { mutableStateOf(false) }
    var newConversationResult by remember { mutableStateOf<String?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(initialConversationId) {
        if (!initialConversationId.isNullOrBlank()) {
            selectedTab = Tab.Chats
            selectedConversationId = initialConversationId
        }
    }
    LaunchedEffect(newConversationResult) {
        newConversationResult?.let { id ->
            selectedConversationId = id
            startNewConversation = false
            newConversationResult = null
        }
    }

    val detailOpen = selectedConversationId != null || startNewConversation
    BackHandler(enabled = detailOpen) {
        if (startNewConversation) startNewConversation = false
        else selectedConversationId = null
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        bottomBar = {
            if (!detailOpen) {
                TapChatBottomNavigation(
                    selectedTab = selectedTab,
                    onTabSelected = { selectedTab = it }
                )
            }
        },
        floatingActionButton = {
            if (selectedTab == Tab.Chats && !detailOpen) {
                FloatingActionButton(
                    onClick = { startNewConversation = true },
                    containerColor = Brand,
                    contentColor = Color.White
                ) {
                    Icon(Icons.Default.Create, contentDescription = "New conversation")
                }
            }
        },
        floatingActionButtonPosition = FabPosition.End,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) }
    ) { paddingValues ->
        when {
            startNewConversation -> NewConversationScreen(
                accountId = accountId,
                viewModel = chatsViewModel,
                onConversationCreated = { newConversationResult = it },
                onBack = { startNewConversation = false },
                modifier = Modifier.padding(paddingValues)
            )
            selectedConversationId != null -> {
                val conversationId = requireNotNull(selectedConversationId)
                stateHolder.SaveableStateProvider("conversation:$conversationId") {
                    val viewModel = remember(conversationId, accountId, dao, directoryRepository, syncRepository, realtimeListener) {
                        ConversationViewModel(
                            dao = dao,
                            accountId = accountId,
                            conversationId = conversationId,
                            directoryRepository = directoryRepository,
                            syncRepository = syncRepository,
                            realtimeListener = realtimeListener,
                            context = context
                        )
                    }
                    ConversationScreen(
                        accountId = accountId,
                        conversationId = conversationId,
                        onBack = { selectedConversationId = null },
                        onSignOut = onSignOut,
                        viewModel = viewModel,
                        modifier = Modifier.padding(paddingValues)
                    )
                }
            }
            else -> stateHolder.SaveableStateProvider(selectedTab.id) {
                when (selectedTab) {
                    Tab.Chats -> ChatsScreen(
                        accountId = accountId,
                        onConversationClicked = { selectedConversationId = it },
                        onNewConversation = { startNewConversation = true },
                        viewModel = chatsViewModel,
                        modifier = Modifier.padding(paddingValues)
                    )
                    Tab.Updates -> UpdatesScreen(accountId = accountId, modifier = Modifier.padding(paddingValues))
                    Tab.Communities -> CommunitiesScreen(modifier = Modifier.padding(paddingValues))
                    Tab.Calls -> CallsScreen(modifier = Modifier.padding(paddingValues))
                    Tab.Settings -> SettingsScreen(onSignOut = onSignOut, modifier = Modifier.padding(paddingValues))
                }
            }
        }
    }
}
