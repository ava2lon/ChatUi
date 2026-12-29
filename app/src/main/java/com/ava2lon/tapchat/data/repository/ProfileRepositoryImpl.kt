package com.ava2lon.tapchat.data.repository

import com.ava2lon.tapchat.data.remote.ProfileDto
import com.ava2lon.tapchat.data.remote.ProfileSearchDto
import com.ava2lon.tapchat.data.remote.ProfileRemoteDataSource
import com.ava2lon.tapchat.database.UserProfile
import com.ava2lon.tapchat.database.UserProfileDao
import com.ava2lon.tapchat.domain.model.PrivacySettingsModel
import com.ava2lon.tapchat.domain.model.PublicProfileModel
import com.ava2lon.tapchat.domain.model.UserProfileModel
import com.ava2lon.tapchat.domain.repository.ProfileRepository
import com.ava2lon.tapchat.domain.validation.ProfileImageValidator
import com.ava2lon.tapchat.domain.validation.UsernameValidator
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.CancellationException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

@Singleton
class ProfileRepositoryImpl @Inject constructor(
    private val remote: ProfileRemoteDataSource,
    private val userProfileDao: UserProfileDao
) : ProfileRepository {
    override fun observeMyProfile(userId: UUID): Flow<UserProfileModel?> =
        userProfileDao.observeById(userId).map { it?.toDomain() }

    override suspend fun refreshMyProfile(userId: UUID) {
        val dto = remote.getProfile(userId.toString()) ?: return
        userProfileDao.insert(dto.toEntity(userProfileDao.getById(userId)))
    }

    override suspend fun updateMyProfile(userId: UUID, displayName: String, about: String?) {
        require(displayName.isNotBlank() && displayName.length <= 80) { "Display name must be 1-80 characters." }
        require(about == null || about.length <= 160) { "About must be 160 characters or fewer." }
        remote.updateProfile(userId.toString(), displayName.trim(), about?.trim()?.ifEmpty { null })
        refreshMyProfile(userId)
    }

    override suspend fun setUsername(userId: UUID, username: String) {
        remote.setUsername(UsernameValidator.validate(username))
        refreshMyProfile(userId)
    }

    override suspend fun searchProfiles(query: String, limit: Int, offset: Int): List<PublicProfileModel> {
        val value = query.trim()
        require(value.length in 2..32) { "Enter at least 2 characters to search." }
        val results = remote.searchProfiles(value, limit.coerceIn(1, 50), offset.coerceAtLeast(0))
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
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            // A transport error can arrive after Postgres committed the new path. Only
            // delete the upload when a follow-up read positively confirms it is unused.
            val persistedPath = try {
                remote.getProfile(userId.toString())?.avatarPath
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
            if (persistedPath != null && persistedPath != newPath) {
                try {
                    remote.deleteAvatar(newPath)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    // Best-effort cleanup; the original persistence error is authoritative.
                }
            }
            throw error
        }

        // The remote data source verifies the persisted path. Update Room immediately;
        // a subsequent cache refresh failure must not delete an object now referenced by
        // the server-side profile row.
        userProfileDao.getById(userId)?.let { cached ->
            userProfileDao.insert(cached.copy(avatar_path = newPath, updated_at = System.currentTimeMillis()))
        }
        try {
            refreshMyProfile(userId)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // The remote update was already verified; retain the updated local cache.
        }
        if (oldPath != null && oldPath != newPath) {
            try {
                remote.deleteAvatar(oldPath)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Old-object cleanup is best-effort after the new path is committed.
            }
        }
        return newPath
    }

    override suspend fun createAvatarUrl(path: String): String = remote.createAvatarUrl(path)
    override suspend fun getPhoneDiscoverable(): Boolean = remote.getPhoneDiscoverable()
    override suspend fun setPhoneDiscoverable(enabled: Boolean) = remote.setPhoneDiscoverable(enabled)
    override suspend fun getPrivacySettings(userId: UUID): PrivacySettingsModel =
        remote.getPrivacySettings(userId.toString())
    override suspend fun updatePrivacySettings(userId: UUID, settings: PrivacySettingsModel) =
        remote.updatePrivacySettings(userId.toString(), settings)

    private suspend fun cachePublicProfiles(results: List<ProfileSearchDto>) {
        results.forEach { item ->
            val id = runCatching { UUID.fromString(item.profileId) }.getOrNull() ?: return@forEach
            val existing = userProfileDao.getById(id)
            userProfileDao.insert(
                ProfileDto(id=item.profileId, username=item.username, displayName=item.displayName,
                    avatarPath=item.avatarPath, about=item.about).toEntity(existing)
            )
        }
    }

    private fun ProfileDto.toEntity(existing: UserProfile?) = UserProfile(
        user_id = UUID.fromString(id),
        display_name = displayName,
        phone_number = "",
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
        userId=UUID.fromString(profileId), username=username, displayName=displayName, avatarPath=avatarPath, about=about
    )

    private fun UserProfile.toDomain() = UserProfileModel(
        userId=user_id, displayName=display_name, phoneNumber=phone_number, avatarUrl=avatar_url,
        statusMessage=status_message, createdAt=created_at, username=username, avatarPath=avatar_path,
        about=about, lastSeenAt=last_seen_at, isOnline=is_online, updatedAt=updated_at
    )

    private fun String?.toEpochMillis(): Long? =
        this?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() }
}
