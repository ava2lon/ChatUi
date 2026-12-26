package com.ava2lon.tapchat.domain.model

import java.util.UUID

data class UserProfileModel(
    val userId: UUID,
    val displayName: String = "",
    val phoneNumber: String = "",
    val avatarUrl: String? = null,
    val statusMessage: String? = null,
    val createdAt: Long = 0
)
