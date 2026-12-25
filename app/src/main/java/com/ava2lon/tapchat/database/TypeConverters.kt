package com.ava2lon.tapchat.database

import androidx.room.TypeConverter
import java.util.UUID

class TypeConverters {
    @TypeConverter
    fun uuidToString(uuid: UUID?): String? = uuid?.toString()

    @TypeConverter
    fun stringToUuid(value: String?): UUID? = value?.let { UUID.fromString(it) }

    @TypeConverter
    fun millisToInstant(millis: Long?): java.time.Instant? = millis?.let { java.time.Instant.ofEpochMilli(it) }

    @TypeConverter
    fun instantToMillis(instant: java.time.Instant?): Long? = instant?.toEpochMilli()
}
