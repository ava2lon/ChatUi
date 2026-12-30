package com.ava2lon.tapchat.database

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.time.Instant
import java.util.UUID

@Entity(
    tableName = "call_events",
    foreignKeys = [
        ForeignKey(
            entity = CallEntity::class,
            parentColumns = ["id"],
            childColumns = ["call_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["call_id", "created_at"])]
)
data class CallEventEntity(
    @PrimaryKey val id: UUID,
    @ColumnInfo(name = "call_id") val callId: UUID,
    @ColumnInfo(name = "actor_id") val actorId: UUID?,
    @ColumnInfo(name = "event_type") val eventType: String,
    @ColumnInfo(name = "metadata_json", defaultValue = "'{}'") val metadataJson: String = "{}",
    @ColumnInfo(name = "created_at") val createdAt: Instant
)
