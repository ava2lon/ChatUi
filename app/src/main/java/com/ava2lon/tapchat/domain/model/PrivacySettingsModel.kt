package com.ava2lon.tapchat.domain.model

data class PrivacySettingsModel(
    val readReceiptsEnabled: Boolean = true,
    val lastSeenVisible: Boolean = true,
    val profilePhotoVisible: Boolean = true,
    val onlineVisible: Boolean = true,
    val notificationsEnabled: Boolean = true,
    val notificationPreferences: Map<String, Boolean> = mapOf(
        "messages" to true, "groups" to true, "calls" to true, "status" to true
    )
)
