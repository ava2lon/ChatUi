package com.ava2lon.tapchat.feature.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ava2lon.tapchat.domain.model.PublicProfileModel
import com.ava2lon.tapchat.domain.model.UserProfileModel
import com.ava2lon.tapchat.domain.repository.AuthRepository
import com.ava2lon.tapchat.domain.repository.AuthSessionState
import com.ava2lon.tapchat.domain.repository.ProfileRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class ProfileSearchMode { USERNAME, PHONE }

data class ProfileUiState(
    val userId: UUID? = null,
    val profile: UserProfileModel? = null,
    val isLoading: Boolean = true,
    val isSaving: Boolean = false,
    val error: String? = null,
    val message: String? = null,
    val phoneDiscoverable: Boolean = false,
    val searchQuery: String = "",
    val searchMode: ProfileSearchMode = ProfileSearchMode.USERNAME,
    val searchResults: List<PublicProfileModel> = emptyList(),
    val isSearching: Boolean = false,
    val searchError: String? = null,
    val searchHasMore: Boolean = false,
    val searchOffset: Int = 0
)

@HiltViewModel
class ProfileViewModel @Inject constructor(
    authRepository: AuthRepository,
    private val profileRepository: ProfileRepository
) : ViewModel() {
    private val mutableState = MutableStateFlow(ProfileUiState())
    val uiState = mutableState.asStateFlow()
    private var searchJob: Job? = null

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
                                mutableState.update {
                                    it.copy(profile = profile, isLoading = profile == null && it.error == null)
                                }
                            }
                        }
                        launch {
                            try {
                                profileRepository.refreshMyProfile(userId)
                                mutableState.update { it.copy(isLoading = false) }
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (error: Exception) {
                                mutableState.update {
                                    it.copy(isLoading = false, error = error.toUserMessage())
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    fun refreshProfile() {
        val userId = mutableState.value.userId ?: return
        viewModelScope.launch {
            mutableState.update { it.copy(isLoading = true, error = null) }
            runCatching { profileRepository.refreshMyProfile(userId) }
                .onFailure { mutableState.update { state -> state.copy(error = it.toUserMessage()) } }
            mutableState.update { it.copy(isLoading = false) }
        }
    }

    fun setUsername(value: String) = save {
        val userId = requireUserId()
        profileRepository.setUsername(userId, value)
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

    fun search(query: String, mode: ProfileSearchMode) {
        searchJob?.cancel()
        mutableState.update {
            it.copy(searchQuery = query, searchMode = mode, searchError = null)
        }
        searchJob = viewModelScope.launch {
            val normalized = query.trim()
            if (normalized.isEmpty() || (mode == ProfileSearchMode.USERNAME && normalized.length < 2)) {
                mutableState.update { it.copy(searchResults = emptyList(), isSearching = false, searchHasMore = false, searchOffset = 0) }
                return@launch
            }
            mutableState.update { it.copy(isSearching = true, searchError = null, searchResults = emptyList(), searchOffset = 0) }
            try {
                val results = when (mode) {
                    ProfileSearchMode.USERNAME -> profileRepository.searchProfiles(normalized, limit = 20, offset = 0)
                    ProfileSearchMode.PHONE -> profileRepository.searchByPhone(normalized)
                }
                mutableState.update {
                    it.copy(
                        searchResults = results,
                        searchOffset = results.size,
                        searchHasMore = mode == ProfileSearchMode.USERNAME && results.size == 20,
                        isSearching = false
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                mutableState.update { it.copy(isSearching = false, searchError = error.toUserMessage()) }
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
                val next = profileRepository.searchProfiles(state.searchQuery, limit = 20, offset = state.searchOffset)
                mutableState.update {
                    it.copy(
                        searchResults = it.searchResults + next,
                        searchOffset = it.searchOffset + next.size,
                        searchHasMore = next.size == 20,
                        isSearching = false
                    )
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
            try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                mutableState.update { it.copy(error = error.toUserMessage()) }
            } finally {
                mutableState.update { it.copy(isSaving = false) }
            }
        }
    }

    private fun requireUserId(): UUID =
        mutableState.value.userId ?: throw IllegalStateException("No authenticated user session.")

    private fun Exception.toUserMessage(): String = when {
        message?.contains("duplicate key", true) == true || message?.contains("unique", true) == true ->
            "That username is already taken."
        message?.contains("network", true) == true ->
            "Network request failed. Check your connection and retry."
        else -> message?.takeIf { it.length in 1..180 } ?: "The profile request failed. Please retry."
    }
}
