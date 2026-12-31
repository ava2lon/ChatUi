package com.ava2lon.tapchat.database

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.time.Instant
import java.util.UUID

@Entity(
    tableName = "calls",
    indices = [
        Index(value = ["conversation_id", "created_at"]),
        Index(value = ["account_id", "created_at"]),
        Index(value = ["initiated_by", "created_at"])
    ]
)
data class CallEntity(
    @PrimaryKey val id: UUID,
    @ColumnInfo(name = "account_id") val accountId: UUID,
    @ColumnInfo(name = "conversation_id") val conversationId: UUID?,
    @ColumnInfo(name = "call_type") val callType: String,
    @ColumnInfo(name = "call_scope") val callScope: String,
    @ColumnInfo(name = "initiated_by") val initiatedBy: UUID,
    val status: String,
    @ColumnInfo(name = "started_at") val startedAt: Instant? = null,
    @ColumnInfo(name = "answered_at") val answeredAt: Instant? = null,
    @ColumnInfo(name = "ended_at") val endedAt: Instant? = null,
    @ColumnInfo(name = "ended_reason") val endedReason: String? = null,
    @ColumnInfo(name = "created_at") val createdAt: Instant,
    @ColumnInfo(name = "updated_at") val updatedAt: Instant
)
