package com.ava2lon.tapchat.datastore

import android.content.Context
import androidx.datastore.preferences.core.editString
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.booleanPreferenceKey
import androidx.datastore.preferences.core.stringPreferenceKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

class TapChatDataStore(
    private val context: Context,
    private val scope: CoroutineScope
) {
    private val dataStore by lazy { context.createDataStore(name = "tapchat_preferences") }

    val theme: Flow<String> = dataStore.data.map {
        it[stringPreferenceKey(PreferenceKeys.THEME)] ?: "system"
    }

    val notificationsEnabled: Flow<Boolean> = dataStore.data.map {
        it[booleanPreferenceKey(PreferenceKeys.NOTIFICATIONS_ENABLED)] ?: true
    }

    val readReceiptsEnabled: Flow<Boolean> = dataStore.data.map {
        it[booleanPreferenceKey(PreferenceKeys.PRIVACY_READ_RECEIPTS)] ?: true
    }

    val lastNavDestination: Flow<String> = dataStore.data.map {
        it[stringPreferenceKey(PreferenceKeys.LAST_NAV_DESTINATION)] ?: "chats"
    }

    suspend fun setTheme(value: String) = update { it[stringPreferenceKey(PreferenceKeys.THEME)] = value }
    suspend fun setNotificationsEnabled(value: Boolean) = update { it[booleanPreferenceKey(PreferenceKeys.NOTIFICATIONS_ENABLED)] = value }
    suspend fun setReadReceiptsEnabled(value: Boolean) = update { it[booleanPreferenceKey(PreferenceKeys.PRIVACY_READ_RECEIPTS)] = value }
    suspend fun setLastNavDestination(value: String) = update { it[stringPreferenceKey(PreferenceKeys.LAST_NAV_DESTINATION)] = value }

    private suspend fun update(block: MutablePreferences.() -> Unit) {
        dataStore.updateData { prefs ->
            block(prefs)
            prefs
        }
    }

    fun initializeLastNavDestination() {
        scope.launch {
            dataStore.data.first().let { prefs ->
                if (prefs[stringPreferenceKey(PreferenceKeys.LAST_NAV_DESTINATION)] == null) {
                    setLastNavDestination("chats")
                }
            }
        }
    }
}
