package com.ava2lon.tapchat.feature.profile

import com.ava2lon.tapchat.MainDispatcherRule
import com.ava2lon.tapchat.data.remote.RealtimeConnectionState
import com.ava2lon.tapchat.data.remote.RealtimeInvalidation
import com.ava2lon.tapchat.data.remote.RealtimeSubscriptionManager
import com.ava2lon.tapchat.domain.model.PrivacySettingsModel
import com.ava2lon.tapchat.domain.model.PublicProfileModel
import com.ava2lon.tapchat.domain.model.UserProfileModel
import com.ava2lon.tapchat.domain.repository.AuthRepository
import com.ava2lon.tapchat.domain.repository.AuthSessionState
import com.ava2lon.tapchat.domain.repository.ProfileRepository
import com.google.common.truth.Truth.assertThat
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

class ProfileViewModelTest {
    @get:Rule val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun cachedProfileRemainsAvailableWhenRemoteRefreshFails() = runTest {
        val userId = UUID.randomUUID()
        val cached = UserProfileModel(userId=userId,displayName="Offline cached",username="offline_user")
        val repository = FakeProfileRepository(cachedProfile=cached,failRefresh=true)
        val viewModel = ProfileViewModel(
            FakeAuthRepository(MutableStateFlow(AuthSessionState.SignedIn(userId.toString()))),
            repository,
            FakeRealtimeManager()
        )

        advanceUntilIdle()

        assertThat(viewModel.uiState.value.profile?.displayName).isEqualTo("Offline cached")
        assertThat(viewModel.uiState.value.error).isNotNull()
        assertThat(viewModel.uiState.value.isLoading).isFalse()
    }

    @Test
    fun usernameSearchUsesRemoteResultsAndExposesNoSyntheticProfiles() = runTest {
        val userId = UUID.randomUUID()
        val result = PublicProfileModel(userId,"ava_user","Ava",null,"Builder")
        val repository = FakeProfileRepository(searchResults=listOf(result))
        val viewModel = ProfileViewModel(
            FakeAuthRepository(MutableStateFlow(AuthSessionState.SignedIn(userId.toString()))),
            repository,
            FakeRealtimeManager()
        )

        advanceUntilIdle()
        viewModel.search("ava",ProfileSearchMode.USERNAME)
        advanceUntilIdle()

        assertThat(repository.lastSearchQuery).isEqualTo("ava")
        assertThat(viewModel.uiState.value.searchResults).containsExactly(result)
    }

    private class FakeAuthRepository(private val sessions: MutableStateFlow<AuthSessionState>) : AuthRepository {
        override fun observeSession(): Flow<AuthSessionState> = sessions
        override suspend fun register(email: String,password: String,displayName: String) = true
        override suspend fun signIn(email: String,password: String) = Unit
        override suspend fun requestPasswordReset(email: String) = Unit
        override suspend fun updatePassword(newPassword: String) = Unit
        override suspend fun resendSignupConfirmation(email: String) = Unit
        override suspend fun signOut() { sessions.value=AuthSessionState.SignedOut }
    }

    private class FakeRealtimeManager : RealtimeSubscriptionManager {
        private val state=MutableStateFlow(RealtimeConnectionState.DISCONNECTED)
        override val connectionState: StateFlow<RealtimeConnectionState> = state
        override val invalidations=MutableSharedFlow<RealtimeInvalidation>().asSharedFlow()
        override suspend fun start(userId: UUID) = Unit
        override suspend fun stop() = Unit
    }

    private class FakeProfileRepository(
        private val cachedProfile: UserProfileModel? = null,
        private val failRefresh: Boolean = false,
        private val searchResults: List<PublicProfileModel> = emptyList()
    ) : ProfileRepository {
        var lastSearchQuery: String? = null
        override fun observeMyProfile(userId: UUID): Flow<UserProfileModel?> = flowOf(cachedProfile)
        override suspend fun refreshMyProfile(userId: UUID) {
            if (failRefresh) throw IOException("network unavailable")
        }
        override suspend fun updateMyProfile(userId: UUID,displayName: String,about: String?) = Unit
        override suspend fun setUsername(userId: UUID,username: String) = Unit
        override suspend fun searchProfiles(query: String,limit: Int,offset: Int): List<PublicProfileModel> {
            lastSearchQuery=query
            return searchResults
        }
        override suspend fun searchByPhone(phoneNumberE164: String) = emptyList<PublicProfileModel>()
        override suspend fun uploadProfileImage(userId: UUID,bytes: ByteArray) = "avatar/path"
        override suspend fun createAvatarUrl(path: String) = "https://signed.invalid/$path"
        override suspend fun getPhoneDiscoverable() = false
        override suspend fun setPhoneDiscoverable(enabled: Boolean) = Unit
        override suspend fun getPrivacySettings(userId: UUID) = PrivacySettingsModel()
        override suspend fun updatePrivacySettings(userId: UUID,settings: PrivacySettingsModel) = Unit
    }
}
