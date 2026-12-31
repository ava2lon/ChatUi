package com.ava2lon.tapchat.database

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.time.Instant
import java.util.UUID

@Entity(
    tableName = "call_participants",
    foreignKeys = [
        ForeignKey(
            entity = CallEntity::class,
            parentColumns = ["id"],
            childColumns = ["call_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["call_id", "participant_status"]),
        Index(value = ["user_id", "participant_status", "created_at"]),
        Index(value = ["call_id", "user_id"], unique = true)
    ]
)
data class CallParticipantEntity(
    @PrimaryKey val id: UUID,
    @ColumnInfo(name = "call_id") val callId: UUID,
    @ColumnInfo(name = "user_id") val userId: UUID,
    @ColumnInfo(name = "participant_status") val participantStatus: String,
    @ColumnInfo(name = "joined_at") val joinedAt: Instant? = null,
    @ColumnInfo(name = "left_at") val leftAt: Instant? = null,
    @ColumnInfo(name = "audio_enabled") val audioEnabled: Boolean = true,
    @ColumnInfo(name = "video_enabled") val videoEnabled: Boolean = false,
    @ColumnInfo(name = "connection_state") val connectionState: String = "new",
    @ColumnInfo(name = "created_at") val createdAt: Instant
)
