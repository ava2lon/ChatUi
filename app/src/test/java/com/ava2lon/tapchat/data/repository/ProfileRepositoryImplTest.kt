package com.ava2lon.tapchat.data.repository

import com.ava2lon.tapchat.data.remote.ProfileDto
import com.ava2lon.tapchat.data.remote.ProfileRemoteDataSource
import com.ava2lon.tapchat.data.remote.ProfileSearchDto
import com.ava2lon.tapchat.database.UserProfile
import com.ava2lon.tapchat.database.UserProfileDao
import com.ava2lon.tapchat.domain.model.PrivacySettingsModel
import com.google.common.truth.Truth.assertThat
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Test

class ProfileRepositoryImplTest {
    @Test
    fun refreshCachesRemoteProfileWithoutRetainingPrivatePhoneNumber() = runTest {
        val id = UUID.randomUUID()
        val dao = FakeProfileDao()
        dao.insert(UserProfile(user_id=id, display_name="Old", phone_number="+15555550123"))
        val remote = FakeProfileRemote().apply {
            profile = ProfileDto(id=id.toString(), username="ava_user", displayName="Updated", about="Hello")
        }
        val repository = ProfileRepositoryImpl(remote, dao)

        repository.refreshMyProfile(id)

        val cached = dao.getById(id)
        assertThat(cached?.display_name).isEqualTo("Updated")
        assertThat(cached?.username).isEqualTo("ava_user")
        assertThat(cached?.phone_number).isEmpty()
    }

    @Test
    fun discoveredProfilesAreCachedWithoutPhoneNumbers() = runTest {
        val id = UUID.randomUUID()
        val dao = FakeProfileDao()
        dao.insert(UserProfile(user_id=id, display_name="Old", phone_number="+15555550123"))
        val remote = FakeProfileRemote().apply {
            searchResults = listOf(ProfileSearchDto(id.toString(),"ava_user","Ava",null,"About"))
        }
        val repository = ProfileRepositoryImpl(remote, dao)

        val results = repository.searchProfiles("ava",20,0)

        assertThat(results).hasSize(1)
        assertThat(dao.getById(id)?.phone_number).isEmpty()
        assertThat(dao.getById(id)?.username).isEqualTo("ava_user")
    }

    @Test
    fun invalidUsernameIsRejectedBeforeRemoteMutation() = runTest {
        val remote = FakeProfileRemote()
        val repository = ProfileRepositoryImpl(remote, FakeProfileDao())

        val failure = runCatching { repository.setUsername(UUID.randomUUID(), "bad username") }.exceptionOrNull()

        assertThat(failure).isInstanceOf(IllegalArgumentException::class.java)
        assertThat(remote.lastUsername).isNull()
    }

    @Test
    fun profileUpdateIsReflectedInRoomAfterRemotePersistence() = runTest {
        val id = UUID.randomUUID()
        val dao = FakeProfileDao()
        val remote = FakeProfileRemote().apply {
            profile = ProfileDto(id=id.toString(), displayName="Old")
        }
        val repository = ProfileRepositoryImpl(remote, dao)

        repository.updateMyProfile(id, "New display", "Updated about")

        assertThat(dao.getById(id)?.display_name).isEqualTo("New display")
        assertThat(dao.getById(id)?.about).isEqualTo("Updated about")
    }

    @Test
    fun usernameIsNormalizedAndDatabaseRemainsFinalAuthority() = runTest {
        val id = UUID.randomUUID()
        val dao = FakeProfileDao()
        val remote = FakeProfileRemote().apply {
            profile = ProfileDto(id=id.toString(), displayName="Ava")
        }
        val repository = ProfileRepositoryImpl(remote, dao)

        repository.setUsername(id, "  Ava_User  ")

        assertThat(remote.lastUsername).isEqualTo("ava_user")
        assertThat(dao.getById(id)?.username).isEqualTo("ava_user")
    }

    @Test
    fun failedRemoteRefreshDoesNotEraseOfflineCache() = runTest {
        val id = UUID.randomUUID()
        val dao = FakeProfileDao()
        dao.insert(UserProfile(user_id=id, display_name="Cached offline", username="offline_user"))
        val remote = FakeProfileRemote().apply { failProfileRead = true }
        val repository = ProfileRepositoryImpl(remote, dao)

        runCatching { repository.refreshMyProfile(id) }

        assertThat(dao.getById(id)?.display_name).isEqualTo("Cached offline")
        assertThat(dao.currentFlow(id).value?.username).isEqualTo("offline_user")
    }

    @Test
    fun committedAvatarIsPreservedWhenFollowUpCacheRefreshFails() = runTest {
        val id = UUID.randomUUID()
        val dao = FakeProfileDao()
        dao.insert(UserProfile(user_id=id, display_name="Ava", avatar_path="$id/old.jpg"))
        val remote = FakeProfileRemote().apply {
            profile = ProfileDto(id=id.toString(), displayName="Ava", avatarPath="$id/old.jpg")
            newAvatarPath = "$id/new.jpg"
            failProfileReadAfterAvatarUpdate = true
        }
        val repository = ProfileRepositoryImpl(remote, dao)
        val jpeg = byteArrayOf(0xFF.toByte(),0xD8.toByte(),0xFF.toByte(),0x00)

        repository.uploadProfileImage(id, jpeg)

        assertThat(remote.updatedAvatarPath).isEqualTo("$id/new.jpg")
        assertThat(dao.getById(id)?.avatar_path).isEqualTo("$id/new.jpg")
        assertThat(remote.deletedPaths).contains("$id/old.jpg")
        assertThat(remote.deletedPaths).doesNotContain("$id/new.jpg")
    }

    @Test
    fun avatarUploadValidatesImageUpdatesPathAndCleansOldObject() = runTest {
        val id = UUID.randomUUID()
        val dao = FakeProfileDao()
        dao.insert(UserProfile(user_id=id, display_name="Ava", avatar_path="$id/old.jpg"))
        val remote = FakeProfileRemote().apply {
            profile = ProfileDto(id=id.toString(), displayName="Ava", avatarPath="$id/old.jpg")
            newAvatarPath = "$id/new.jpg"
        }
        val repository = ProfileRepositoryImpl(remote, dao)
        val jpeg = byteArrayOf(0xFF.toByte(),0xD8.toByte(),0xFF.toByte(),0x00)

        repository.uploadProfileImage(id, jpeg)

        assertThat(remote.updatedAvatarPath).isEqualTo("$id/new.jpg")
        assertThat(remote.deletedPaths).contains("$id/old.jpg")
        assertThat(dao.getById(id)?.avatar_path).isEqualTo("$id/new.jpg")
    }

    private class FakeProfileDao : UserProfileDao {
        private val data = mutableMapOf<UUID,UserProfile>()
        private val flows = mutableMapOf<UUID,MutableStateFlow<UserProfile?>>()
        override suspend fun getById(id: UUID): UserProfile? = data[id]
        override fun observeById(id: UUID): Flow<UserProfile?> = flows.getOrPut(id) { MutableStateFlow(data[id]) }
        override suspend fun insert(profile: UserProfile) {
            data[profile.user_id] = profile
            flows.getOrPut(profile.user_id) { MutableStateFlow(null) }.value = profile
        }
        override suspend fun deleteById(id: UUID) {
            data.remove(id)
            flows[id]?.value = null
        }
        fun currentFlow(id: UUID): MutableStateFlow<UserProfile?> = flows.getOrPut(id) { MutableStateFlow(data[id]) }
    }

    private class FakeProfileRemote : ProfileRemoteDataSource {
        var profile: ProfileDto? = null
        var failProfileRead = false
        var failProfileReadAfterAvatarUpdate = false
        var searchResults: List<ProfileSearchDto> = emptyList()
        var lastUsername: String? = null
        var newAvatarPath: String = ""
        var updatedAvatarPath: String? = null
        val deletedPaths = mutableListOf<String>()
        override suspend fun getProfile(userId: String): ProfileDto? {
            if (failProfileRead) throw IOException("network unavailable")
            return profile
        }
        override suspend fun updateProfile(userId: String, displayName: String, about: String?) {
            profile = profile?.copy(displayName=displayName,about=about)
        }
        override suspend fun setUsername(username: String) {
            lastUsername=username
            profile=profile?.copy(username=username)
        }
        override suspend fun searchProfiles(query: String, limit: Int, offset: Int) = searchResults
        override suspend fun searchByPhone(phoneNumberE164: String) = searchResults
        override suspend fun getPhoneDiscoverable() = false
        override suspend fun setPhoneDiscoverable(enabled: Boolean) = Unit
        override suspend fun getPrivacySettings(userId: String) = PrivacySettingsModel()
        override suspend fun updatePrivacySettings(userId: String, settings: PrivacySettingsModel) = Unit
        override suspend fun uploadAvatar(userId: String, bytes: ByteArray, mimeType: String, extension: String) = newAvatarPath
        override suspend fun updateAvatarPath(userId: String, path: String) { updatedAvatarPath=path; profile=profile?.copy(avatarPath=path); if (failProfileReadAfterAvatarUpdate) failProfileRead=true }
        override suspend fun deleteAvatar(path: String) { deletedPaths += path }
        override suspend fun createAvatarUrl(path: String) = "https://signed.invalid/$path"
    }
}
