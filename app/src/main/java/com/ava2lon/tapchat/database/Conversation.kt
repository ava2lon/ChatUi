package com.ava2lon.tapchat.database

import androidx.room.ColumnInfo
import androidx.room.Entity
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
    @ColumnInfo(name = "updated_at") val updatedAt: Long = 0,
    @ColumnInfo(name = "created_at") val createdAt: Long = 0
)
