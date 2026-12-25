package com.ava2lon.tapchat.database

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.UUID

@Entity(
    tableName = "conversations",
    indices = [Index(value = ["updated_at"])]
)
data class Conversation(
    @PrimaryKey val id: UUID,
    val title: String? = null,
    val isGroup: Boolean = false,
    val avatarUrl: String? = null,
    val updatedAt: Long = 0,
    val createdAt: Long = 0
)
