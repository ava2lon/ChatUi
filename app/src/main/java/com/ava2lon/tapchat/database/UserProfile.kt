package com.ava2lon.tapchat.database
import androidx.room.Entity
import androidx.room.PrimaryKey
import java.util.UUID

@Entity(tableName = "user_profiles")
data class UserProfile(
    @PrimaryKey val user_id: UUID,
    val display_name: String = "",
    // Only the signed-in user's own verified number may be cached here.
    val phone_number: String = "",
    val avatar_url: String? = null,
    val status_message: String? = null,
    val created_at: Long = 0,
    val username: String? = null,
    val avatar_path: String? = null,
    val about: String? = null,
    val last_seen_at: Long? = null,
    val is_online: Boolean = false,
    val updated_at: Long = 0
)
