package com.ava2lon.tapchat.database
import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.UUID
@Entity(tableName = "conversations", indices = [Index(value = ["updated_at"])])
data class Conversation(
 @PrimaryKey val id: UUID,
 val title: String? = null,
 val isGroup: Boolean = false,
 val avatarUrl: String? = null,
 @ColumnInfo(name = "updated_at") val updatedAt: Long = 0,
 @ColumnInfo(name = "created_at") val createdAt: Long = 0,
 val description: String? = null,
 @ColumnInfo(name = "last_message_id") val lastMessageId: UUID? = null,
 @ColumnInfo(name = "last_message_at") val lastMessageAt: Long? = null,
 @ColumnInfo(name = "unread_count", defaultValue = "0") val unreadCount: Int = 0,
 @ColumnInfo(name = "is_muted", defaultValue = "0") val isMuted: Boolean = false,
 @ColumnInfo(name = "is_pinned", defaultValue = "0") val isPinned: Boolean = false,
 @ColumnInfo(name = "is_archived", defaultValue = "0") val isArchived: Boolean = false
)
