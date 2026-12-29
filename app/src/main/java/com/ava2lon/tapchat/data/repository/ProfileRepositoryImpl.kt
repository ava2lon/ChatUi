package com.ava2lon.tapchat.data.repository

import com.ava2lon.tapchat.data.remote.ProfileDto
import com.ava2lon.tapchat.data.remote.ProfileSearchDto
import com.ava2lon.tapchat.data.remote.SupabaseProfileRemoteDataSource
import com.ava2lon.tapchat.database.UserProfile
import com.ava2lon.tapchat.database.UserProfileDao
import com.ava2lon.tapchat.domain.model.PublicProfileModel
import com.ava2lon.tapchat.domain.model.UserProfileModel
import com.ava2lon.tapchat.domain.repository.ProfileRepository
import com.ava2lon.tapchat.domain.validation.ProfileImageValidator
import com.ava2lon.tapchat.domain.validation.UsernameValidator
import java.time.Instant
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

@Singleton
class ProfileRepositoryImpl @Inject constructor(
    private val remote: SupabaseProfileRemoteDataSource,
    private val userProfileDao: UserProfileDao
) : ProfileRepository {

    override fun observeMyProfile(userId: UUID): Flow<UserProfileModel?> =
        userProfileDao.observeById(userId).map { it?.toDomain() }

    override suspend fun refreshMyProfile(userId: UUID) {
        val dto = remote.getProfile(userId.toString()) ?: return
        userProfileDao.insert(dto.toEntity(userProfileDao.getById(userId), preservePhoneNumber = true))
    }

    override suspend fun updateMyProfile(userId: UUID, displayName: String, about: String?) {
        require(displayName.isNotBlank()) { "Display name is required." }
        require(displayName.length <= 80) { "Display name must be 80 characters or fewer." }
        require(about == null || about.length <= 160) { "About must be 160 characters or fewer." }
        remote.updateProfile(userId.toString(), displayName.trim(), about?.trim()?.ifEmpty { null })
        refreshMyProfile(userId)
    }

    override suspend fun setUsername(userId: UUID, username: String) {
        remote.setUsername(UsernameValidator.validate(username))
        refreshMyProfile(userId)
    }

    override suspend fun searchProfiles(query: String, limit: Int, offset: Int): List<PublicProfileModel> {
        val normalized = query.trim()
        require(normalized.length in 2..32) { "Enter at least 2 characters to search." }
        val results = remote.searchProfiles(normalized, limit.coerceIn(1, 50), offset.coerceAtLeast(0))
        cachePublicProfiles(results)
        return results.map { it.toDomain() }
    }

    override suspend fun searchByPhone(phoneNumberE164: String): List<PublicProfileModel> {
        require(Regex("^\\+[1-9][0-9]{7,14}$").matches(phoneNumberE164)) {
            "Enter a phone number in international E.164 format."
        }
        val results = remote.searchByPhone(phoneNumberE164)
        cachePublicProfiles(results)
        return results.map { it.toDomain() }
    }

    override suspend fun uploadProfileImage(userId: UUID, bytes: ByteArray): String {
        val image = ProfileImageValidator.validate(bytes)
        val oldPath = userProfileDao.getById(userId)?.avatar_path
        val newPath = remote.uploadAvatar(userId.toString(), bytes, image.mimeType, image.extension)
        try {
            remote.updateAvatarPath(userId.toString(), newPath)
            refreshMyProfile(userId)
        } catch (error: Exception) {
            runCatching { remote.deleteAvatar(newPath) }
            throw error
        }
        if (oldPath != null && oldPath != newPath) runCatching { remote.deleteAvatar(oldPath) }
        return newPath
    }

    override suspend fun createAvatarUrl(path: String): String = remote.createAvatarUrl(path)

    override suspend fun setPhoneDiscoverable(enabled: Boolean) {
        remote.setPhoneDiscoverable(enabled)
    }

    private suspend fun cachePublicProfiles(results: List<ProfileSearchDto>) {
        results.forEach { result ->
            val id = runCatching { UUID.fromString(result.profileId) }.getOrNull() ?: return@forEach
            val existing = userProfileDao.getById(id)
            userProfileDao.insert(
                ProfileDto(
                    id = result.profileId,
                    username = result.username,
                    displayName = result.displayName,
                    avatarPath = result.avatarPath,
                    about = result.about
                ).toEntity(existing, preservePhoneNumber = false)
            )
        }
    }

    private fun ProfileDto.toEntity(existing: UserProfile?, preservePhoneNumber: Boolean): UserProfile =
        UserProfile(
            user_id = UUID.fromString(id),
            display_name = displayName,
            phone_number = if (preservePhoneNumber) existing?.phone_number.orEmpty() else "",
            avatar_url = existing?.avatar_url,
            status_message = existing?.status_message,
            created_at = createdAt.toEpochMillis() ?: existing?.created_at ?: 0L,
            username = username,
            avatar_path = avatarPath,
            about = about,
            last_seen_at = existing?.last_seen_at,
            is_online = existing?.is_online ?: false,
            updated_at = updatedAt.toEpochMillis() ?: existing?.updated_at ?: 0L
        )

    private fun ProfileSearchDto.toDomain() = PublicProfileModel(
        userId = UUID.fromString(profileId),
        username = username,
        displayName = displayName,
        avatarPath = avatarPath,
        about = about
    )

    private fun UserProfile.toDomain() = UserProfileModel(
        userId = user_id,
        displayName = display_name,
        phoneNumber = phone_number,
        avatarUrl = avatar_url,
        statusMessage = status_message,
        createdAt = created_at,
        username = username,
        avatarPath = avatar_path,
        about = about,
        lastSeenAt = last_seen_at,
        isOnline = is_online,
        updatedAt = updated_at
    )

    private fun String?.toEpochMillis(): Long? =
        this?.let { value -> runCatching { Instant.parse(value).toEpochMilli() }.getOrNull() }
}
