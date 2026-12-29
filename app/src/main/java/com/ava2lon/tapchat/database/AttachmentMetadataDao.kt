package com.ava2lon.tapchat.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface AttachmentMetadataDao {
    @Query("SELECT * FROM attachment_metadata WHERE message_id = :messageId LIMIT 100")
    suspend fun getForMessage(messageId: java.util.UUID): List<AttachmentMetadata>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(attachment: AttachmentMetadata)
}
