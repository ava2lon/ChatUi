package com.ava2lon.tapchat.datastore

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferenceKey
import androidx.datastore.preferences.preferencesDataStore
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import androidx.test.core.app.ApplicationProvider

@RunWith(RobolectricTestRunner::class)
class TapChatDataStoreTest {

    @Test
    fun `preference keys should be accessible`() = runBlocking {
        val context: Context = ApplicationProvider.getApplicationContext()
        val store = context.createDataStore(name = "test_preferences")
        val key = stringPreferenceKey(PreferenceKeys.THEME)
        store.edit { it[key] = "dark" }
        val theme = store.data.first().let { it[key] }
        assertThat(theme).isEqualTo("dark")
    }
}
