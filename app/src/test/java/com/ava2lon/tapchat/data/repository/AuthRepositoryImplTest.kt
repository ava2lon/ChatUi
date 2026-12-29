package com.ava2lon.tapchat.data.repository

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.ava2lon.tapchat.data.remote.BackendUnavailableException
import com.ava2lon.tapchat.data.remote.SupabaseClientProvider
import com.ava2lon.tapchat.domain.repository.AuthSessionState
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AuthRepositoryImplTest {
    @Test
    fun unconfiguredBackendNeverReturnsFakeSessionOrSuccess() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repository = AuthRepositoryImpl(SupabaseClientProvider(context))

        assertThat(repository.observeSession().toList())
            .containsExactly(AuthSessionState.BackendUnavailable)
        assertThrows(BackendUnavailableException::class.java) {
            kotlinx.coroutines.runBlocking {
                repository.signIn("person@example.invalid", "not-a-real-password")
            }
        }
    }
}
