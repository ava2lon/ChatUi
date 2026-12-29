package com.ava2lon.tapchat.feature.chats

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ava2lon.tapchat.domain.model.GroupMember
import com.ava2lon.tapchat.domain.repository.ConversationRepository
import com.ava2lon.tapchat.data.remote.SupabaseClientProvider
import io.github.jan.supabase.auth.auth
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class GroupManagementUiState(
    val members: List<GroupMember> = emptyList(),
    val myRole: String? = null,
    val title: String = "",
    val description: String = "",
    val newMemberId: String = "",
    val isLoading: Boolean = true,
    val isBusy: Boolean = false,
    val error: String? = null,
    val notice: String? = null
)

@HiltViewModel
class GroupManagementViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repository: ConversationRepository,
    private val provider: SupabaseClientProvider
) : ViewModel() {
    private val conversationId = savedStateHandle.get<String>("conversationId").orEmpty()
    private val myUserId = provider.client?.auth?.currentSessionOrNull()?.user?.id
    private val _uiState = MutableStateFlow(GroupManagementUiState())
    val uiState = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            repository.getConversation(conversationId).collect { conversation ->
                if (conversation != null) _uiState.value = _uiState.value.copy(title = conversation.title, description = conversation.description.orEmpty())
            }
        }
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null)
            runCatching { repository.getGroupMembers(conversationId) }
                .onSuccess {
                    val role = it.firstOrNull { member -> member.userId == myUserId }?.role
                    _uiState.value = _uiState.value.copy(members = it, myRole = role, isLoading = false)
                }
                .onFailure { _uiState.value = _uiState.value.copy(isLoading = false, error = it.message ?: "Could not load group members.") }
        }
    }

    fun onTitleChanged(value: String) { _uiState.value = _uiState.value.copy(title = value) }
    fun onDescriptionChanged(value: String) { _uiState.value = _uiState.value.copy(description = value) }
    fun onNewMemberIdChanged(value: String) { _uiState.value = _uiState.value.copy(newMemberId = value) }

    private fun action(success: String, block: suspend () -> Unit) {
        if (_uiState.value.isBusy) return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isBusy = true, error = null, notice = null)
            runCatching { block() }
                .onSuccess {
                    _uiState.value = _uiState.value.copy(isBusy = false, notice = success)
                    refresh()
                }
                .onFailure {
                    _uiState.value = _uiState.value.copy(isBusy = false, error = it.message ?: "Group action failed.")
                }
        }
    }

    fun addMember() {
        val id = _uiState.value.newMemberId.trim()
        if (id.isBlank()) return
        action("Member added.") { repository.addGroupMember(conversationId, id) }
        _uiState.value = _uiState.value.copy(newMemberId = "")
    }
    fun removeMember(userId: String) = action("Member removed.") { repository.removeGroupMember(conversationId, userId) }
    fun setAdmin(userId: String, isAdmin: Boolean) = action(if (isAdmin) "Administrator promoted." else "Administrator role removed.") {
        repository.setGroupMemberAdmin(conversationId, userId, isAdmin)
    }
    fun transferOwnership() {
        val id = _uiState.value.newMemberId.trim()
        if (id.isBlank()) return
        action("Group ownership transferred.") { repository.transferGroupOwnership(conversationId, id) }
    }
    fun saveMetadata() {
        val title = _uiState.value.title.trim()
        if (title.isBlank()) {
            _uiState.value = _uiState.value.copy(error = "Group name is required.")
            return
        }
        action("Group information updated.") {
            repository.updateGroupMetadata(conversationId, title, _uiState.value.description.trim().ifBlank { null }, null)
        }
    }
    fun leaveGroup(onLeft: () -> Unit) {
        action("You left the group.") {
            repository.leaveGroup(conversationId)
            onLeft()
        }
    }
}
