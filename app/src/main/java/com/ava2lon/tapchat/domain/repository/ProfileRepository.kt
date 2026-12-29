package com.ava2lon.tapchat.domain.repository
import com.ava2lon.tapchat.domain.model.PrivacySettingsModel
import com.ava2lon.tapchat.domain.model.PublicProfileModel
import com.ava2lon.tapchat.domain.model.UserProfileModel
import java.util.UUID
import kotlinx.coroutines.flow.Flow

interface ProfileRepository {
    fun observeMyProfile(userId: UUID): Flow<UserProfileModel?>
    suspend fun refreshMyProfile(userId: UUID)
    suspend fun updateMyProfile(userId: UUID, displayName: String, about: String?)
    suspend fun setUsername(userId: UUID, username: String)
    suspend fun searchProfiles(query: String, limit: Int = 20, offset: Int = 0): List<PublicProfileModel>
    suspend fun searchByPhone(phoneNumberE164: String): List<PublicProfileModel>
    suspend fun uploadProfileImage(userId: UUID, bytes: ByteArray): String
    suspend fun createAvatarUrl(path: String): String
    suspend fun getPhoneDiscoverable(): Boolean
    suspend fun setPhoneDiscoverable(enabled: Boolean)
    suspend fun getPrivacySettings(userId: UUID): PrivacySettingsModel
    suspend fun updatePrivacySettings(userId: UUID, settings: PrivacySettingsModel)
}
