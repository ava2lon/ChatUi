package com.ava2lon.tapchat.database

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.UUID

@Entity(
    tableName = "message_reactions",
    indices = [Index(value = ["message_id", "user_id"], unique = true)],
    foreignKeys = [ForeignKey(entity = Message::class, parentColumns = ["id"], childColumns = ["message_id"], onDelete = ForeignKey.CASCADE)]
)
data class MessageReactionEntity(
    @PrimaryKey val id: UUID,
    val message_id: UUID,
    val user_id: UUID,
    val reaction: String,
    val created_at: Long
)
