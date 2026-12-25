package com.ava2lon.tapchat.datastore

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TapChatDataStoreTest {
    @Test
    fun `typed preferences persist through the repository`() = runBlocking {
        val context: Context = ApplicationProvider.getApplicationContext()
        val file = context.preferencesDataStoreFile("tapchat_test_preferences")
        file.delete()
        val dataStore = PreferenceDataStoreFactory.create(
            produceFile = { file }
        )
        val preferences = TapChatDataStore(dataStore)

        preferences.setTheme("dark")
        preferences.setNotificationsEnabled(false)
        preferences.setReadReceiptsEnabled(false)
        preferences.setLastNavDestination("calls")

        assertThat(preferences.theme.first()).isEqualTo("dark")
        assertThat(preferences.notificationsEnabled.first()).isFalse()
        assertThat(preferences.readReceiptsEnabled.first()).isFalse()
        assertThat(preferences.lastNavDestination.first()).isEqualTo("calls")
    }
}
