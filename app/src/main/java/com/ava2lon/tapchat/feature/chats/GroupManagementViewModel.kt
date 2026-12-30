package com.ava2lon.tapchat.feature.chats

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ava2lon.tapchat.domain.model.GroupMember
import com.ava2lon.tapchat.domain.model.PublicProfileModel
import com.ava2lon.tapchat.domain.repository.ProfileRepository
import com.ava2lon.tapchat.domain.repository.ConversationRepository
import com.ava2lon.tapchat.data.remote.SupabaseClientProvider
import io.github.jan.supabase.auth.auth
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

data class GroupManagementUiState(
    val members: List<GroupMember> = emptyList(),
    val myRole: String? = null,
    val title: String = "",
    val description: String = "",
    val memberSearchQuery: String = "",
    val searchResults: List<PublicProfileModel> = emptyList(),
    val isSearching: Boolean = false,
    val isLoading: Boolean = true,
    val isBusy: Boolean = false,
    val error: String? = null,
    val notice: String? = null
)

@HiltViewModel
class GroupManagementViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repository: ConversationRepository,
    private val profileRepository: ProfileRepository,
    private val provider: SupabaseClientProvider
) : ViewModel() {
    private val conversationId = savedStateHandle.get<String>("conversationId").orEmpty()
    private val myUserId = provider.client?.auth?.currentSessionOrNull()?.user?.id
    private val _uiState = MutableStateFlow(GroupManagementUiState())
    val uiState = _uiState.asStateFlow()

    private var searchJob: Job? = null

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
            try {
                val members = repository.getGroupMembers(conversationId)
                val role = members.firstOrNull { member -> member.userId == myUserId }?.role
                _uiState.value = _uiState.value.copy(members = members, myRole = role, isLoading = false)
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                _uiState.value = _uiState.value.copy(isLoading = false, error = exception.message ?: "Could not load group members.")
            }
        }
    }

    fun onTitleChanged(value: String) { _uiState.value = _uiState.value.copy(title = value) }
    fun onDescriptionChanged(value: String) { _uiState.value = _uiState.value.copy(description = value) }
    fun searchMembers(value: String) {
        searchJob?.cancel()
        _uiState.value = _uiState.value.copy(memberSearchQuery = value, searchResults = emptyList(), isSearching = false, error = null)
        if (value.trim().length < 2) return
        searchJob = viewModelScope.launch {
            delay(300)
            _uiState.value = _uiState.value.copy(isSearching = true)
            try {
                val results = profileRepository.searchProfiles(value.trim(), 20, 0)
                _uiState.value = _uiState.value.copy(
                    searchResults = results.filterNot { candidate ->
                        candidate.userId.toString() == myUserId ||
                            _uiState.value.members.any { it.userId == candidate.userId.toString() }
                    },
                    isSearching = false
                )
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                _uiState.value = _uiState.value.copy(isSearching = false, error = exception.message ?: "Member search failed.")
            }
        }
    }

    private fun action(success: String, block: suspend () -> Unit) {
        if (_uiState.value.isBusy) return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isBusy = true, error = null, notice = null)
            try {
                block()
                _uiState.value = _uiState.value.copy(isBusy = false, notice = success)
                refresh()
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                _uiState.value = _uiState.value.copy(isBusy = false, error = exception.message ?: "Group action failed.")
            }
        }
    }

    fun addMember(userId: String) {
        action("Member added.") {
            repository.addGroupMember(conversationId, userId)
            _uiState.value = _uiState.value.copy(searchResults = emptyList(), memberSearchQuery = "")
        }
    }
    fun removeMember(userId: String) = action("Member removed.") { repository.removeGroupMember(conversationId, userId) }
    fun setAdmin(userId: String, isAdmin: Boolean) = action(if (isAdmin) "Administrator promoted." else "Administrator role removed.") {
        repository.setGroupMemberAdmin(conversationId, userId, isAdmin)
    }
    fun transferOwnership(userId: String) =
        action("Group ownership transferred.") { repository.transferGroupOwnership(conversationId, userId) }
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
