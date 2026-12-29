package com.ava2lon.tapchat.feature.profile

import androidx.activity.compose.rememberLauncherForActivityResult
import java.io.ByteArrayOutputStream
import java.io.IOException
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import kotlinx.coroutines.delay

@Composable
fun ProfileScreenContent(onBack: () -> Unit, viewModel: ProfileViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsState()
    val profile = state.profile
    val phoneDiscoverable = state.phoneDiscoverable
    val context = LocalContext.current
    var displayName by rememberSaveable { mutableStateOf("") }
    var username by rememberSaveable { mutableStateOf("") }
    var about by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(profile?.updatedAt, profile?.userId) {
        profile?.let { displayName=it.displayName; username=it.username.orEmpty(); about=it.about.orEmpty() }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            val bytes = runCatching { readImageBytes(context, uri) }
                .onFailure { viewModel.showError(it.message ?: "Unable to read the selected image.") }
                .getOrNull()
            if (bytes != null) viewModel.uploadAvatar(bytes)
        }
    }
    val privacy = state.privacySettings
    Column(Modifier.fillMaxSize().padding(20.dp), verticalArrangement=Arrangement.spacedBy(10.dp)) {
        TextButton(onClick=onBack) { Text("Back") }
        Text("Your profile", style=MaterialTheme.typography.headlineSmall)
        if (state.isLoading && profile == null) CircularProgressIndicator()
        else if (profile == null) {
            Text(state.error ?: "Profile is not available yet.", color=MaterialTheme.colorScheme.error)
            Button(onClick=viewModel::refreshProfile) { Text("Retry") }
        } else {
            Text("Profile photo: ${profile.avatarPath ?: "Not set"}", style=MaterialTheme.typography.bodySmall)
            Button(onClick={picker.launch("image/*")}, enabled=!state.isSaving) { Text("Choose profile photo") }
            OutlinedTextField(displayName,{displayName=it},label={Text("Display name")},singleLine=true,modifier=Modifier.fillMaxWidth(),enabled=!state.isSaving)
            OutlinedTextField(username,{username=it},label={Text("Username")},prefix={Text("@")},singleLine=true,modifier=Modifier.fillMaxWidth(),enabled=!state.isSaving)
            Button(onClick={viewModel.setUsername(username)},enabled=!state.isSaving && username.isNotBlank()) { Text("Save username") }
            OutlinedTextField(about,{about=it},label={Text("About")},minLines=2,maxLines=4,modifier=Modifier.fillMaxWidth(),enabled=!state.isSaving)
            Button(onClick={viewModel.updateProfile(displayName,about.ifBlank { null })},enabled=!state.isSaving && displayName.isNotBlank(),modifier=Modifier.fillMaxWidth()) {
                if(state.isSaving) CircularProgressIndicator() else Text("Save profile")
            }
            Text("Privacy",style=MaterialTheme.typography.titleMedium)
            if (privacy == null) {
                Text("Privacy settings have not loaded. They are not assumed or overwritten.")
                TextButton(onClick=viewModel::refreshProfile,enabled=!state.isLoading) { Text("Retry settings") }
            } else {
                PrivacySwitch("Read receipts",privacy.readReceiptsEnabled,{viewModel.updatePrivacySettings(privacy.copy(readReceiptsEnabled=it))},!state.isSaving)
                PrivacySwitch("Show last seen",privacy.lastSeenVisible,{viewModel.updatePrivacySettings(privacy.copy(lastSeenVisible=it))},!state.isSaving)
                PrivacySwitch("Show profile photo",privacy.profilePhotoVisible,{viewModel.updatePrivacySettings(privacy.copy(profilePhotoVisible=it))},!state.isSaving)
                PrivacySwitch("Show online status",privacy.onlineVisible,{viewModel.updatePrivacySettings(privacy.copy(onlineVisible=it))},!state.isSaving)
                PrivacySwitch("Notifications enabled",privacy.notificationsEnabled,{viewModel.updatePrivacySettings(privacy.copy(notificationsEnabled=it))},!state.isSaving)
            }
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                Column(Modifier.weight(1f)) {
                    Text("Phone-number discovery")
                    Text("Allow exact E.164 phone-number matches. Your number is never returned.",style=MaterialTheme.typography.bodySmall)
                }
                if (phoneDiscoverable == null) {
                    Text("Not loaded")
                } else {
                    Switch(checked=phoneDiscoverable,onCheckedChange=viewModel::setPhoneDiscoverable,enabled=!state.isSaving)
                }
            }
            state.error?.let { Text(it,color=MaterialTheme.colorScheme.error) }
            state.message?.let { Text(it,color=MaterialTheme.colorScheme.primary) }
        }
    }
}

@Composable
private fun PrivacySwitch(label: String, checked: Boolean, onCheckedChange: (Boolean)->Unit, enabled: Boolean) {
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
        Text(label,modifier=Modifier.weight(1f))
        Switch(checked=checked,onCheckedChange=onCheckedChange,enabled=enabled)
    }
}

@Composable
fun ProfileSearchScreenContent(onBack: () -> Unit, onConversationStarted: (String) -> Unit = {}, viewModel: ProfileViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsState()
    val searchError = state.searchError
    LaunchedEffect(state.openedConversationId) { state.openedConversationId?.let(onConversationStarted) }
    var query by rememberSaveable { mutableStateOf("") }
    var mode by rememberSaveable { mutableStateOf(ProfileSearchMode.USERNAME) }
    LaunchedEffect(query,mode) { delay(350); viewModel.search(query,mode) }
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        TextButton(onClick=onBack) { Text("Back") }
        Text("Find people",style=MaterialTheme.typography.headlineSmall)
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            TextButton(onClick={mode=ProfileSearchMode.USERNAME}) { Text(if(mode==ProfileSearchMode.USERNAME) "✓ Username" else "Username") }
            TextButton(onClick={mode=ProfileSearchMode.PHONE}) { Text(if(mode==ProfileSearchMode.PHONE) "✓ Phone" else "Phone") }
        }
        OutlinedTextField(
            value=query,onValueChange={query=it},
            label={Text(if(mode==ProfileSearchMode.USERNAME) "Username or display name" else "Exact phone number (+country code)")},
            singleLine=true,modifier=Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))
        when {
            state.isSearching -> CircularProgressIndicator()
            searchError != null -> Text(searchError,color=MaterialTheme.colorScheme.error)
            query.isNotBlank() && state.searchResults.isEmpty() -> Text("No matching users found.")
        }
        LazyColumn(Modifier.weight(1f)) {
            items(state.searchResults,key={it.userId.toString()}) { profile ->
                ListItem(
                    modifier=Modifier.clickable(enabled=!state.isStartingConversation){viewModel.startConversation(profile.userId)},
                    headlineContent={Text(profile.displayName)},
                    supportingContent={Text(buildString {
                        append(profile.username?.let { "@$it" } ?: "No username")
                        profile.about?.takeIf { it.isNotBlank() }?.let { append(" · $it") }
                    })},
                    trailingContent={TextButton(onClick={viewModel.startConversation(profile.userId)},enabled=!state.isStartingConversation){Text("Message")}}
                )
            }
        }
        state.conversationError?.let { Text(it,color=MaterialTheme.colorScheme.error) }
        if(state.searchHasMore) Button(onClick=viewModel::loadMoreSearchResults,enabled=!state.isSearching) { Text("Load more") }
    }
}

private const val MAX_PROFILE_IMAGE_BYTES = 5 * 1024 * 1024

private fun readImageBytes(context: android.content.Context, uri: android.net.Uri): ByteArray {
    val input = context.contentResolver.openInputStream(uri) ?: throw IOException("Unable to open selected image.")
    input.use { stream ->
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var total = 0
        while (true) {
            val count = stream.read(buffer)
            if (count < 0) break
            total += count
            if (total > MAX_PROFILE_IMAGE_BYTES) throw IllegalArgumentException("Profile photos must be 5 MiB or smaller.")
            output.write(buffer, 0, count)
        }
        return output.toByteArray()
    }
}
