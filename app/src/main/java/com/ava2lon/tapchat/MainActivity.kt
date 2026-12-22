package com.ava2lon.tapchat

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.core.content.ContextCompat
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Divider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ava2lon.tapchat.data.local.MessageWorkScheduler
import com.ava2lon.tapchat.data.local.TapChatDatabaseProvider
import com.ava2lon.tapchat.data.remote.AuthRepository
import com.ava2lon.tapchat.data.remote.DirectoryRepository
import com.ava2lon.tapchat.data.remote.ProfileDto
import com.ava2lon.tapchat.data.remote.PushTokenRepository
import com.ava2lon.tapchat.data.remote.SupabaseClientProvider
import com.ava2lon.tapchat.ui.StatusUpdatesScreen
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.handleDeeplinks
import io.github.jan.supabase.auth.status.SessionStatus
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private var notificationConversationId by androidx.compose.runtime.mutableStateOf<String?>(null)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        SupabaseClientProvider.get().handleDeeplinks(intent)
        notificationConversationId = intent.getStringExtra(com.ava2lon.tapchat.notifications.TapChatFirebaseMessagingService.EXTRA_CONVERSATION_ID)
        setContent {
            MaterialTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    TapChatApp(
                        notificationConversationId = notificationConversationId,
                        onNotificationHandled = { notificationConversationId = null }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        notificationConversationId = intent.getStringExtra(com.ava2lon.tapchat.notifications.TapChatFirebaseMessagingService.EXTRA_CONVERSATION_ID)
        SupabaseClientProvider.get().handleDeeplinks(intent)
    }
}

@Composable
private fun TapChatApp(
    notificationConversationId: String?,
    onNotificationHandled: () -> Unit
) {
    val client = remember { SupabaseClientProvider.get() }
    val authRepository = remember(client) { AuthRepository(client) }
    val context = LocalContext.current
    val dao = remember(context) { TapChatDatabaseProvider.get(context).chatDao() }
    val directoryRepository = remember(client, dao) { DirectoryRepository(client, dao) }
    val scope = rememberCoroutineScope()

    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var newPassword by remember { mutableStateOf("") }
    var isChangingPassword by remember { mutableStateOf(false) }
    var isRegistering by remember { mutableStateOf(false) }
    var isSignedIn by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(true) }
    var accountId by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    var searchResults by remember { mutableStateOf<List<ProfileDto>>(emptyList()) }
    var isSearching by remember { mutableStateOf(false) }
    var selectedConversationId by remember { mutableStateOf<String?>(null) }
    var selectedHomeTab by remember { mutableStateOf("chats") }

    LaunchedEffect(notificationConversationId) {
        if (!notificationConversationId.isNullOrBlank()) {
            selectedConversationId = notificationConversationId
            onNotificationHandled()
        }
    }
    var isGroupMode by remember { mutableStateOf(false) }
    var groupTitle by remember { mutableStateOf("") }
    var selectedGroupMemberIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var isCreatingGroup by remember { mutableStateOf(false) }

    val conversations by dao.observeConversations(accountId).collectAsState(initial = emptyList())

    LaunchedEffect(client) {
        client.auth.sessionStatus.collect { status ->
            isSignedIn = status is SessionStatus.Authenticated
            if (!isSignedIn) accountId = ""
            isLoading = false
        }
    }

    LaunchedEffect(isSignedIn) {
        if (isSignedIn) {
            try {
                accountId = directoryRepository.currentAccountId()
                com.ava2lon.tapchat.notifications.TapChatFirebaseMessagingService.ensureMessageChannel(context)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                ) {
                    (context as? ComponentActivity)?.requestPermissions(
                        arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                        7101
                    )
                }
                FirebaseMessaging.getInstance().token
                    .addOnSuccessListener { token ->
                        scope.launch {
                            try {
                                PushTokenRepository(client, context).register(accountId, token)
                            } catch (error: Exception) {
                                message = error.message ?: "Push notification registration failed."
                            }
                        }
                    }
                // Process queued messages and schedule authenticated background inbox catch-up.
                MessageWorkScheduler.enqueueOutbox(context)
                MessageWorkScheduler.enqueueAttachmentOutbox(context)
                MessageWorkScheduler.enqueueInboxSync(context, accountId)
                directoryRepository.refreshConversations(accountId)
            } catch (error: Exception) {
                message = error.message ?: "Unable to load your conversations."
            }
        } else {
            MessageWorkScheduler.cancelInboxSync(context)
        }
    }

    fun runAuth(action: suspend () -> Unit, successMessage: String) {
        scope.launch {
            isLoading = true
            message = null
            try {
                action()
                message = successMessage
            } catch (error: Exception) {
                message = error.message ?: "Authentication failed. Check your connection and try again."
            } finally {
                isLoading = false
            }
        }
    }

    if (isLoading && !isSignedIn && message == null) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            CircularProgressIndicator()
            Spacer(Modifier.height(12.dp))
            Text("Connecting to TapChat…")
        }
        return
    }

    if (isSignedIn) {
        selectedConversationId?.let { conversationId ->
            ConversationScreen(
                accountId = accountId,
                conversationId = conversationId,
                dao = dao,
                onBack = { selectedConversationId = null }
            )
            return
        }

        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 18.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("TapChat", fontSize = 30.sp, fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary)
                TextButton(
                    onClick = {
                        isChangingPassword = !isChangingPassword
                        newPassword = ""
                        message = null
                    },
                    enabled = !isLoading
                ) {
                    Text(if (isChangingPassword) "Cancel" else "Change password")
                }
                TextButton(
                    onClick = {
                        runAuth({
                            PushTokenRepository(client, context).unregister(accountId)
                            authRepository.signOut()
                        }, "Signed out.")
                    },
                    enabled = !isLoading
                ) {
                    Text(if (isLoading) "Please wait…" else "Sign out")
                }
            }

            if (isChangingPassword) {
                OutlinedTextField(
                    value = newPassword,
                    onValueChange = { newPassword = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("New password (at least 8 characters)") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)
                )
                Button(
                    onClick = {
                        runAuth(
                            { authRepository.updatePassword(newPassword) },
                            "Password updated."
                        )
                        isChangingPassword = false
                        newPassword = ""
                    },
                    enabled = !isLoading && newPassword.length >= 8
                ) { Text("Save new password") }
            }

            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Find people", style = MaterialTheme.typography.titleMedium)
                TextButton(
                    onClick = {
                        isGroupMode = !isGroupMode
                        selectedGroupMemberIds = emptySet()
                        groupTitle = ""
                    }
                ) {
                    Text(if (isGroupMode) "Cancel group" else "New group")
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    modifier = Modifier.weight(1f),
                    label = { Text("Search by display name") },
                    singleLine = true
                )
                Spacer(Modifier.padding(4.dp))
                Button(
                    onClick = {
                        scope.launch {
                            isSearching = true
                            message = null
                            try {
                                searchResults = directoryRepository.searchProfiles(searchQuery)
                                if (searchResults.isEmpty()) message = "No matching users found. Enter at least two characters."
                            } catch (error: Exception) {
                                message = error.message ?: "User search failed."
                            } finally {
                                isSearching = false
                            }
                        }
                    },
                    enabled = !isSearching && searchQuery.trim().length >= 2
                ) {
                    Text(if (isSearching) "…" else "Search")
                }
            }

            if (isGroupMode) {
                OutlinedTextField(
                    value = groupTitle,
                    onValueChange = { groupTitle = it.take(80) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Group name") },
                    singleLine = true
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        "${selectedGroupMemberIds.size} selected",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Button(
                        enabled = selectedGroupMemberIds.isNotEmpty() &&
                            groupTitle.trim().isNotEmpty() && !isCreatingGroup,
                        onClick = {
                            scope.launch {
                                isCreatingGroup = true
                                message = null
                                try {
                                    val id = directoryRepository.createGroupConversation(
                                        groupTitle,
                                        selectedGroupMemberIds.toList()
                                    )
                                    selectedConversationId = id
                                    selectedGroupMemberIds = emptySet()
                                    groupTitle = ""
                                    searchResults = emptyList()
                                    searchQuery = ""
                                    isGroupMode = false
                                } catch (error: Exception) {
                                    message = error.message ?: "Could not create the group."
                                } finally {
                                    isCreatingGroup = false
                                }
                            }
                        }
                    ) {
                        Text(if (isCreatingGroup) "Creating…" else "Create group")
                    }
                }
            }

            if (searchResults.isNotEmpty()) {
                LazyColumn(modifier = Modifier.height(180.dp)) {
                    items(searchResults, key = { it.id }) { profile ->
                        if (isGroupMode) {
                            GroupProfileResultRow(
                                profile = profile,
                                checked = profile.id in selectedGroupMemberIds,
                                onCheckedChange = { checked ->
                                    selectedGroupMemberIds = if (checked) {
                                        selectedGroupMemberIds + profile.id
                                    } else {
                                        selectedGroupMemberIds - profile.id
                                    }
                                }
                            )
                        } else {
                            ProfileResultRow(
                                profile = profile,
                                onClick = {
                                    scope.launch {
                                        try {
                                            val id = directoryRepository.createDirectConversation(profile.id)
                                            selectedConversationId = id
                                            searchResults = emptyList()
                                            searchQuery = ""
                                            message = null
                                        } catch (error: Exception) {
                                            message = error.message ?: "Could not start this conversation."
                                        }
                                    }
                                }
                            )
                        }
                    }
                }
            }

            message?.let {
                Text(it, color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(vertical = 6.dp))
            }

            Spacer(Modifier.height(12.dp))
            Divider()
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TextButton(onClick = { selectedHomeTab = "chats" }) {
                    Text(if (selectedHomeTab == "chats") "● Chats" else "Chats")
                }
                TextButton(onClick = { selectedHomeTab = "status" }) {
                    Text(if (selectedHomeTab == "status") "● Status" else "Status")
                }
            }
            Spacer(Modifier.height(8.dp))

            if (selectedHomeTab == "status") {
                StatusUpdatesScreen(
                    client = client,
                    accountId = accountId,
                    modifier = Modifier.weight(1f),
                    onMessage = { message = it }
                )
            } else if (accountId.isBlank()) {
                CircularProgressIndicator()
            } else if (conversations.isEmpty()) {
                Text("No conversations yet. Search for someone above to start a chat.")
            } else {
                LazyColumn(modifier = Modifier.weight(1f)) {
                    items(conversations, key = { it.id }) { conversation ->
                        TextButton(
                            onClick = { selectedConversationId = conversation.id },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        conversation.title ?: if (conversation.kind == "direct") "Direct chat" else "Group chat",
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    if (conversation.unreadCount > 0) {
                                        Text(
                                            conversation.unreadCount.toString(),
                                            color = MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier
                                                .padding(horizontal = 8.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                Text(
                                    conversation.lastMessagePreview ?: conversation.kind,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
            }
        }
        return
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 28.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("TapChat", fontSize = 34.sp, fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(8.dp))
        Text(if (isRegistering) "Create your account" else "Sign in to continue",
            style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(24.dp))

        OutlinedTextField(
            value = email,
            onValueChange = { email = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Email address") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email)
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Password") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)
        )
        Spacer(Modifier.height(20.dp))

        Button(
            onClick = {
                if (!SupabaseClientProvider.isConfigured) {
                    message = "TapChat is missing its Supabase configuration."
                } else if (isRegistering) {
                    runAuth(
                        { authRepository.signUp(email, password) },
                        "Registration submitted. Check your email if confirmation is required."
                    )
                } else {
                    runAuth({ authRepository.signIn(email, password) }, "Signed in.")
                }
            },
            modifier = Modifier.fillMaxWidth(),
            enabled = !isLoading
        ) {
            Text(
                when {
                    isLoading -> "Please wait…"
                    isRegistering -> "Create account"
                    else -> "Sign in"
                }
            )
        }
        if (!isRegistering) {
            TextButton(
                onClick = {
                    if (!SupabaseClientProvider.isConfigured) {
                        message = "TapChat is missing its Supabase configuration."
                    } else {
                        runAuth(
                            { authRepository.sendPasswordReset(email) },
                            "If an account exists for this email, a password reset link will be sent."
                        )
                    }
                },
                enabled = !isLoading
            ) { Text("Forgot password?") }
        }
        TextButton(
            onClick = {
                isRegistering = !isRegistering
                message = null
            },
            enabled = !isLoading
        ) {
            Text(if (isRegistering) "Already have an account? Sign in"
                else "New to TapChat? Create account")
        }
        message?.let {
            Text(it, color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun ProfileResultRow(profile: ProfileDto, onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth()) {
            Text(profile.displayName, fontWeight = FontWeight.SemiBold)
            profile.username?.let {
                Text("@$it", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun GroupProfileResultRow(
    profile: ProfileDto,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked = checked, onCheckedChange = onCheckedChange)
        Column(Modifier.weight(1f)) {
            Text(profile.displayName, fontWeight = FontWeight.SemiBold)
            profile.username?.let {
                Text("@$it", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
