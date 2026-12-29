package com.ava2lon.tapchat.database

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import java.util.UUID

@Entity(
    tableName = "conversation_participants",
    primaryKeys = ["conversation_id", "user_id"],
    indices = [Index("user_id"), Index(value = ["conversation_id", "is_active"])],
    foreignKeys = [
        ForeignKey(entity = Conversation::class, parentColumns = ["id"], childColumns = ["conversation_id"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = UserProfile::class, parentColumns = ["user_id"], childColumns = ["user_id"], onDelete = ForeignKey.CASCADE)
    ]
)
data class ConversationParticipant(
    val conversation_id: UUID,
    val user_id: UUID,
    val joined_at: Long = 0,
    val role: String = "member",
    @ColumnInfo(name = "last_read_at") val lastReadAt: Long? = null,
    @ColumnInfo(name = "muted_until") val mutedUntil: Long? = null,
    @ColumnInfo(name = "archived_at") val archivedAt: Long? = null,
    @ColumnInfo(name = "pinned_at") val pinnedAt: Long? = null,
    @ColumnInfo(name = "is_active") val isActive: Boolean = true
)
