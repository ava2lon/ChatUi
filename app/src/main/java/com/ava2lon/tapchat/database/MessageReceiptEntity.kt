package com.ava2lon.tapchat.database

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import java.util.UUID

@Entity(
    tableName = "message_receipts",
    primaryKeys = ["message_id", "user_id"],
    indices = [Index("user_id")],
    foreignKeys = [ForeignKey(entity = Message::class, parentColumns = ["id"], childColumns = ["message_id"], onDelete = ForeignKey.CASCADE)]
)
data class MessageReceiptEntity(
    val message_id: UUID,
    val user_id: UUID,
    val delivered_at: Long? = null,
    val read_at: Long? = null
)
