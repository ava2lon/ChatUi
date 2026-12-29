package com.ava2lon.tapchat.data.remote

import com.ava2lon.tapchat.domain.model.PrivacySettingsModel

interface ProfileRemoteDataSource {
    suspend fun getProfile(userId: String): ProfileDto?
    suspend fun updateProfile(userId: String, displayName: String, about: String?)
    suspend fun setUsername(username: String)
    suspend fun searchProfiles(query: String, limit: Int, offset: Int): List<ProfileSearchDto>
    suspend fun searchByPhone(phoneNumberE164: String): List<ProfileSearchDto>
    suspend fun getPhoneDiscoverable(): Boolean
    suspend fun setPhoneDiscoverable(enabled: Boolean)
    suspend fun getPrivacySettings(userId: String): PrivacySettingsModel
    suspend fun updatePrivacySettings(userId: String, settings: PrivacySettingsModel)
    suspend fun uploadAvatar(userId: String, bytes: ByteArray, mimeType: String, extension: String): String
    suspend fun updateAvatarPath(userId: String, path: String)
    suspend fun deleteAvatar(path: String)
    suspend fun createAvatarUrl(path: String): String
}
