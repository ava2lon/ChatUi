package com.ava2lon.tapchat.domain.model
import java.util.UUID

data class PublicProfileModel(
    val userId: UUID,
    val username: String?,
    val displayName: String,
    val avatarPath: String?,
    val about: String?
)
