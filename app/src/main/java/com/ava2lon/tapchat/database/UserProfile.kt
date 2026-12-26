package com.ava2lon.tapchat.database

import androidx.room.Entity
import androidx.room.PrimaryKey
import java.util.UUID

@Entity(tableName = "user_profiles")
data class UserProfile(
    @PrimaryKey val user_id: UUID,
    val display_name: String = "",
    val phone_number: String = "",
    val avatar_url: String? = null,
    val status_message: String? = null,
    val created_at: Long = 0
)
