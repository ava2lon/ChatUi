package com.ava2lon.tapchat.feature.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ava2lon.tapchat.domain.model.PrivacySettingsModel
import com.ava2lon.tapchat.domain.model.PublicProfileModel
import com.ava2lon.tapchat.domain.model.UserProfileModel
import com.ava2lon.tapchat.domain.repository.AuthRepository
import com.ava2lon.tapchat.domain.repository.AuthSessionState
import com.ava2lon.tapchat.domain.repository.ProfileRepository
import com.ava2lon.tapchat.domain.repository.ConversationRepository
import com.ava2lon.tapchat.data.remote.RealtimeSubscriptionManager
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class ProfileSearchMode { USERNAME, PHONE }

data class ProfileUiState(
    val userId: UUID? = null,
    val profile: UserProfileModel? = null,
    val privacySettings: PrivacySettingsModel? = null,
    val isLoading: Boolean = true,
    val isSaving: Boolean = false,
    val error: String? = null,
    val message: String? = null,
    val phoneDiscoverable: Boolean? = null,
    val searchQuery: String = "",
    val searchMode: ProfileSearchMode = ProfileSearchMode.USERNAME,
    val searchResults: List<PublicProfileModel> = emptyList(),
    val isSearching: Boolean = false,
    val searchError: String? = null,
    val searchHasMore: Boolean = false,
    val searchOffset: Int = 0,
    val openedConversationId: String? = null,
    val isStartingConversation: Boolean = false,
    val conversationError: String? = null
)

@HiltViewModel
class ProfileViewModel @Inject constructor(
    authRepository: AuthRepository,
    private val profileRepository: ProfileRepository,
    private val conversationRepository: ConversationRepository,
    private val realtimeManager: RealtimeSubscriptionManager
) : ViewModel() {
    private val mutableState = MutableStateFlow(ProfileUiState())
    val uiState = mutableState.asStateFlow()
    private var searchJob: Job? = null

    init {
        viewModelScope.launch {
            realtimeManager.invalidations.collect { event ->
                if (event.table == "user_settings") {
                    val currentUserId = mutableState.value.userId ?: return@collect
                    runCatching { profileRepository.getPrivacySettings(currentUserId) }
                        .onSuccess { settings ->
                            mutableState.update { state ->
                                if (state.userId == currentUserId) state.copy(privacySettings = settings) else state
                            }
                        }
                }
            }
        }
    }

    init {
        viewModelScope.launch {
            authRepository.observeSession().collectLatest { session ->
                val signedIn = session as? AuthSessionState.SignedIn
                val userId = signedIn?.userId?.let { runCatching { UUID.fromString(it) }.getOrNull() }
                if (userId == null) {
                    mutableState.update { it.copy(userId = null, profile = null, isLoading = false) }
                } else {
                    mutableState.update { it.copy(userId = userId, isLoading = true, error = null) }
                    coroutineScope {
                        launch {
                            profileRepository.observeMyProfile(userId).collect { profile ->
                                mutableState.update { it.copy(profile = profile, isLoading = profile == null && it.error == null) }
                            }
                        }
                        launch {
                            try {
                                profileRepository.refreshMyProfile(userId)
                                val settings = profileRepository.getPrivacySettings(userId)
                                val discoverable = profileRepository.getPhoneDiscoverable()
                                mutableState.update {
                                    it.copy(isLoading = false, privacySettings = settings, phoneDiscoverable = discoverable)
                                }
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (error: Exception) {
                                mutableState.update { it.copy(isLoading = false, error = error.toUserMessage()) }
                            }
                        }
                    }
                }
            }
        }
    }

    fun refreshProfile() {
        val id = mutableState.value.userId ?: return
        viewModelScope.launch {
            mutableState.update { it.copy(isLoading = true, error = null) }
            try {
                profileRepository.refreshMyProfile(id)
                mutableState.update {
                    it.copy(
                        privacySettings = profileRepository.getPrivacySettings(id),
                        phoneDiscoverable = profileRepository.getPhoneDiscoverable(),
                        isLoading = false
                    )
                }
            } catch (error: Exception) {
                mutableState.update { it.copy(isLoading = false, error = error.toUserMessage()) }
            }
        }
    }

    fun showError(message: String) { mutableState.update { it.copy(error = message, message = null) } }

    fun setUsername(value: String) = save {
        profileRepository.setUsername(requireUserId(), value)
        mutableState.update { it.copy(message = "Username saved.") }
    }

    fun updateProfile(displayName: String, about: String?) = save {
        profileRepository.updateMyProfile(requireUserId(), displayName, about)
        mutableState.update { it.copy(message = "Profile updated.") }
    }

    fun uploadAvatar(bytes: ByteArray) = save {
        profileRepository.uploadProfileImage(requireUserId(), bytes)
        mutableState.update { it.copy(message = "Profile photo updated.") }
    }

    fun setPhoneDiscoverable(enabled: Boolean) = save {
        profileRepository.setPhoneDiscoverable(enabled)
        mutableState.update { it.copy(phoneDiscoverable = enabled, message = "Phone discovery preference updated.") }
    }

    fun updatePrivacySettings(settings: PrivacySettingsModel) = save {
        profileRepository.updatePrivacySettings(requireUserId(), settings)
        mutableState.update { it.copy(privacySettings = settings, message = "Privacy settings saved.") }
    }

    fun search(query: String, mode: ProfileSearchMode) {
        searchJob?.cancel()
        mutableState.update { it.copy(searchQuery = query, searchMode = mode, searchError = null) }
        searchJob = viewModelScope.launch {
            val value = query.trim()
            if (value.isEmpty() || (mode == ProfileSearchMode.USERNAME && value.length < 2)) {
                mutableState.update { it.copy(searchResults = emptyList(), isSearching = false, searchHasMore = false, searchOffset = 0) }
                return@launch
            }
            mutableState.update { it.copy(isSearching = true, searchError = null, searchResults = emptyList(), searchOffset = 0) }
            try {
                val results = if (mode == ProfileSearchMode.USERNAME) {
                    profileRepository.searchProfiles(value, 20, 0)
                } else {
                    profileRepository.searchByPhone(value)
                }
                mutableState.update {
                    it.copy(searchResults = results, searchOffset = results.size,
                        searchHasMore = mode == ProfileSearchMode.USERNAME && results.size == 20, isSearching = false)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                mutableState.update { it.copy(isSearching = false, searchError = error.toUserMessage()) }
            }
        }
    }

    fun startConversation(otherUserId: UUID) {
        viewModelScope.launch {
            mutableState.update { it.copy(isStartingConversation = true, conversationError = null, openedConversationId = null) }
            try {
                val id = conversationRepository.startDirectConversation(otherUserId.toString())
                mutableState.update { it.copy(openedConversationId = id, isStartingConversation = false) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                mutableState.update { it.copy(isStartingConversation = false, conversationError = error.toUserMessage()) }
            }
        }
    }

    fun loadMoreSearchResults() {
        val state = mutableState.value
        if (!state.searchHasMore || state.isSearching || state.searchMode != ProfileSearchMode.USERNAME) return
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            mutableState.update { it.copy(isSearching = true, searchError = null) }
            try {
                val next = profileRepository.searchProfiles(state.searchQuery, 20, state.searchOffset)
                mutableState.update {
                    it.copy(searchResults = it.searchResults + next, searchOffset = it.searchOffset + next.size,
                        searchHasMore = next.size == 20, isSearching = false)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                mutableState.update { it.copy(isSearching = false, searchError = error.toUserMessage()) }
            }
        }
    }

    private fun save(block: suspend () -> Unit) {
        viewModelScope.launch {
            mutableState.update { it.copy(isSaving = true, error = null, message = null) }
            try { block() }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) { mutableState.update { it.copy(error = error.toUserMessage()) } }
            finally { mutableState.update { it.copy(isSaving = false) } }
        }
    }

    private fun requireUserId(): UUID = mutableState.value.userId
        ?: throw IllegalStateException("No authenticated user session.")

    private fun Exception.toUserMessage(): String = when {
        message?.contains("duplicate key", true) == true || message?.contains("unique", true) == true ->
            "That username is already taken."
        message?.contains("network", true) == true -> "Network request failed. Check your connection and retry."
        else -> message?.takeIf { it.length in 1..180 } ?: "The profile request failed. Please retry."
    }
}
