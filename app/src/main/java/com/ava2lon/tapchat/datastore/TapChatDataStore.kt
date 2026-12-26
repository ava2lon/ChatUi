package com.ava2lon.tapchat.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class TapChatDataStore(
    private val dataStore: DataStore<Preferences>
) {
    private val themeKey = stringPreferencesKey(PreferenceKeys.THEME)
    private val notificationsKey = booleanPreferencesKey(PreferenceKeys.NOTIFICATIONS_ENABLED)
    private val readReceiptsKey = booleanPreferencesKey(PreferenceKeys.PRIVACY_READ_RECEIPTS)
    private val lastDestinationKey = stringPreferencesKey(PreferenceKeys.LAST_NAV_DESTINATION)

    val theme: Flow<String> = dataStore.data.map { it[themeKey] ?: "system" }
    val notificationsEnabled: Flow<Boolean> = dataStore.data.map { it[notificationsKey] ?: true }
    val readReceiptsEnabled: Flow<Boolean> = dataStore.data.map { it[readReceiptsKey] ?: true }
    val lastNavDestination: Flow<String> = dataStore.data.map { it[lastDestinationKey] ?: "chats" }

    suspend fun setTheme(value: String) {
        require(value in setOf("light", "dark", "system")) { "Unsupported theme: $value" }
        dataStore.edit { it[themeKey] = value }
    }

    suspend fun setNotificationsEnabled(value: Boolean) {
        dataStore.edit { it[notificationsKey] = value }
    }

    suspend fun setReadReceiptsEnabled(value: Boolean) {
        dataStore.edit { it[readReceiptsKey] = value }
    }

    suspend fun setLastNavDestination(value: String) {
        require(value in setOf("chats", "updates", "communities", "calls", "settings")) {
            "Unsupported navigation destination: $value"
        }
        dataStore.edit { it[lastDestinationKey] = value }
    }
}
