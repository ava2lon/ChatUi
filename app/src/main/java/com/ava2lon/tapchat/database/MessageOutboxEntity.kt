package com.ava2lon.tapchat.database

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.UUID

/**
 * Account ownership for locally queued message delivery.
 * Message content remains in the existing message row; this table contains no plaintext.
 */
@Entity(
    tableName = "message_outbox",
    foreignKeys = [
        ForeignKey(
            entity = Message::class,
            parentColumns = ["id"],
            childColumns = ["message_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["account_id", "status", "created_at"]),
        Index(value = ["message_id"], unique = true)
    ]
)
data class MessageOutboxEntity(
    @PrimaryKey val outboxId: UUID,
    val message_id: UUID,
    val account_id: UUID,
    val status: String = "Pending",
    val attempt_count: Int = 0,
    val created_at: Long,
    val updated_at: Long
)

@Entity(tableName = "legacy_message_outbox_quarantine")
data class LegacyMessageOutboxQuarantineEntity(
    @PrimaryKey val message_id: UUID,
    val quarantined_at: Long,
    val reason: String
)
