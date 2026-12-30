package com.ava2lon.tapchat.domain.model

data class GroupMember(
    val userId: String,
    val username: String?,
    val displayName: String?,
    val role: String,
    val joinedAt: String
)
