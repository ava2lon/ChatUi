package com.ava2lon.tapchat.feature.profile

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import com.ava2lon.tapchat.domain.model.PrivacySettingsModel
import kotlinx.coroutines.delay

@Composable
fun ProfileScreenContent(onBack: () -> Unit, viewModel: ProfileViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    var displayName by rememberSaveable { mutableStateOf("") }
    var username by rememberSaveable { mutableStateOf("") }
    var about by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(state.profile?.updatedAt, state.profile?.userId) {
        state.profile?.let { displayName=it.displayName; username=it.username.orEmpty(); about=it.about.orEmpty() }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            val bytes = runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
            if (bytes != null) viewModel.uploadAvatar(bytes)
        }
    }
    val privacy = state.privacySettings ?: PrivacySettingsModel()
    Column(Modifier.fillMaxSize().padding(20.dp), verticalArrangement=Arrangement.spacedBy(10.dp)) {
        TextButton(onClick=onBack) { Text("Back") }
        Text("Your profile", style=MaterialTheme.typography.headlineSmall)
        if (state.isLoading && state.profile == null) CircularProgressIndicator()
        else if (state.profile == null) {
            Text(state.error ?: "Profile is not available yet.", color=MaterialTheme.colorScheme.error)
            Button(onClick=viewModel::refreshProfile) { Text("Retry") }
        } else {
            Text("Profile photo: ${state.profile.avatarPath ?: "Not set"}", style=MaterialTheme.typography.bodySmall)
            Button(onClick={picker.launch("image/*")}, enabled=!state.isSaving) { Text("Choose profile photo") }
            OutlinedTextField(displayName,{displayName=it},label={Text("Display name")},singleLine=true,modifier=Modifier.fillMaxWidth(),enabled=!state.isSaving)
            OutlinedTextField(username,{username=it},label={Text("Username")},prefix={Text("@")},singleLine=true,modifier=Modifier.fillMaxWidth(),enabled=!state.isSaving)
            Button(onClick={viewModel.setUsername(username)},enabled=!state.isSaving && username.isNotBlank()) { Text("Save username") }
            OutlinedTextField(about,{about=it},label={Text("About")},minLines=2,maxLines=4,modifier=Modifier.fillMaxWidth(),enabled=!state.isSaving)
            Button(onClick={viewModel.updateProfile(displayName,about.ifBlank { null })},enabled=!state.isSaving && displayName.isNotBlank(),modifier=Modifier.fillMaxWidth()) {
                if(state.isSaving) CircularProgressIndicator() else Text("Save profile")
            }
            Text("Privacy",style=MaterialTheme.typography.titleMedium)
            PrivacySwitch("Read receipts",privacy.readReceiptsEnabled,{viewModel.updatePrivacySettings(privacy.copy(readReceiptsEnabled=it))},!state.isSaving)
            PrivacySwitch("Show last seen",privacy.lastSeenVisible,{viewModel.updatePrivacySettings(privacy.copy(lastSeenVisible=it))},!state.isSaving)
            PrivacySwitch("Show profile photo",privacy.profilePhotoVisible,{viewModel.updatePrivacySettings(privacy.copy(profilePhotoVisible=it))},!state.isSaving)
            PrivacySwitch("Show online status",privacy.onlineVisible,{viewModel.updatePrivacySettings(privacy.copy(onlineVisible=it))},!state.isSaving)
            PrivacySwitch("Notifications enabled",privacy.notificationsEnabled,{viewModel.updatePrivacySettings(privacy.copy(notificationsEnabled=it))},!state.isSaving)
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                Column(Modifier.weight(1f)) {
                    Text("Phone-number discovery")
                    Text("Allow exact E.164 phone-number matches. Your number is never returned.",style=MaterialTheme.typography.bodySmall)
                }
                Switch(checked=state.phoneDiscoverable,onCheckedChange=viewModel::setPhoneDiscoverable,enabled=!state.isSaving)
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
fun ProfileSearchScreenContent(onBack: () -> Unit, viewModel: ProfileViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsState()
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
            state.searchError != null -> Text(state.searchError,color=MaterialTheme.colorScheme.error)
            query.isNotBlank() && state.searchResults.isEmpty() -> Text("No matching users found.")
        }
        LazyColumn(Modifier.weight(1f)) {
            items(state.searchResults,key={it.userId.toString()}) { profile ->
                ListItem(
                    headlineContent={Text(profile.displayName)},
                    supportingContent={Text(buildString {
                        append(profile.username?.let { "@$it" } ?: "No username")
                        profile.about?.takeIf { it.isNotBlank() }?.let { append(" · $it") }
                    })}
                )
            }
        }
        if(state.searchHasMore) Button(onClick=viewModel::loadMoreSearchResults,enabled=!state.isSearching) { Text("Load more") }
    }
}
