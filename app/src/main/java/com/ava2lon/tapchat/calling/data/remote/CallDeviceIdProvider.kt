package com.ava2lon.tapchat.calling.data.remote

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class CallDeviceIdProvider @Inject constructor(
    @ApplicationContext context: Context
) {
    private val preferences = context.getSharedPreferences("tapchat_call_device", Context.MODE_PRIVATE)

    @Synchronized
    fun getOrCreate(): UUID {
        val existing = preferences.getString(KEY_DEVICE_ID, null)
            ?.let { runCatching { UUID.fromString(it) }.getOrNull() }
        if (existing != null) return existing

        val created = UUID.randomUUID()
        check(preferences.edit().putString(KEY_DEVICE_ID, created.toString()).commit()) {
            "Unable to persist the local call device identifier."
        }
        return created
    }

    private companion object {
        const val KEY_DEVICE_ID = "device_id"
    }
}
