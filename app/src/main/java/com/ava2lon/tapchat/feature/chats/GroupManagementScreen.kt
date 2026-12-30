package com.ava2lon.tapchat.feature.chats

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Divider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel

@Composable
fun GroupManagementScreenContent(
    modifier: Modifier = Modifier,
    onBack: () -> Unit,
    viewModel: GroupManagementViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsState()
    var confirmLeave by remember { mutableStateOf(false) }
    var transferTarget by remember { mutableStateOf<String?>(null) }
    var transferTargetLabel by remember { mutableStateOf("") }
    Column(modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = onBack) { Text("Back") }
            Text("Group management")
            TextButton(onClick = { confirmLeave = true }, enabled = !state.isBusy) { Text("Leave group") }
        }
        if (state.myRole == "owner" || state.myRole == "admin") {
            OutlinedTextField(value = state.title, onValueChange = viewModel::onTitleChanged, modifier = Modifier.fillMaxWidth(), label = { Text("Group name") }, singleLine = true)
            OutlinedTextField(value = state.description, onValueChange = viewModel::onDescriptionChanged, modifier = Modifier.fillMaxWidth(), label = { Text("Description") }, minLines = 2, maxLines = 3)
            Button(onClick = viewModel::saveMetadata, enabled = !state.isBusy && state.title.isNotBlank()) { Text("Save group information") }
            Divider()
            Text("Add a member")
            OutlinedTextField(value = state.memberSearchQuery, onValueChange = viewModel::searchMembers, modifier = Modifier.fillMaxWidth(), label = { Text("Search by username or name") }, singleLine = true)
            if (state.isSearching) CircularProgressIndicator()
            state.searchResults.forEach { candidate ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(Modifier.weight(1f)) {
                        Text(candidate.displayName)
                        Text("@${candidate.username ?: "no username"}")
                    }
                    TextButton(onClick = { viewModel.addMember(candidate.userId.toString()) }, enabled = !state.isBusy) { Text("Add") }
                }
            }
        }
        state.error?.let { Text(it) }
        state.notice?.let { Text(it) }
        if (state.isLoading) {
            CircularProgressIndicator()
        } else {
            Text("Members (" + state.members.size + ")")
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(state.members, key = { it.userId }) { member ->
                    Column(Modifier.fillMaxWidth()) {
                        Text(member.displayName?.takeIf(String::isNotBlank) ?: member.username ?: member.userId)
                        Text("@" + (member.username ?: "no username") + " · " + member.role)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (state.myRole == "owner" && member.role != "owner") {
                                TextButton(onClick = { viewModel.setAdmin(member.userId, member.role != "admin") }, enabled = !state.isBusy) {
                                    Text(if (member.role == "admin") "Remove admin" else "Make admin")
                                }
                                TextButton(onClick = { transferTarget = member.userId; transferTargetLabel = member.displayName ?: member.username ?: member.userId }, enabled = !state.isBusy) { Text("Transfer ownership") }
                            }
                            if ((state.myRole == "owner" && member.role != "owner") ||
                                (state.myRole == "admin" && member.role == "member")) {
                                TextButton(onClick = { viewModel.removeMember(member.userId) }, enabled = !state.isBusy) { Text("Remove") }
                            }
                        }
                        Divider()
                    }
                }
            }
        }
        if (state.isBusy) CircularProgressIndicator()
    }
    transferTarget?.let { targetId ->
        AlertDialog(
            onDismissRequest = { transferTarget = null },
            title = { Text("Transfer group ownership?") },
            text = { Text("$transferTargetLabel will become the group owner. You will become an administrator.") },
            confirmButton = {
                TextButton(onClick = {
                    transferTarget = null
                    viewModel.transferOwnership(targetId)
                }) { Text("Transfer ownership") }
            },
            dismissButton = { TextButton(onClick = { transferTarget = null }) { Text("Cancel") } }
        )
    }
    if (confirmLeave) {
        AlertDialog(
            onDismissRequest = { confirmLeave = false },
            title = { Text("Leave this group?") },
            text = { Text("You will no longer receive messages from this group. The owner must transfer ownership before leaving.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmLeave = false
                    viewModel.leaveGroup(onBack)
                }) { Text("Leave group") }
            },
            dismissButton = { TextButton(onClick = { confirmLeave = false }) { Text("Cancel") } }
        )
    }
}
