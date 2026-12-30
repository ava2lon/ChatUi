package com.ava2lon.tapchat

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.ava2lon.tapchat.core.theme.TapChatTheme
import com.ava2lon.tapchat.data.remote.SupabaseClientProvider
import com.ava2lon.tapchat.calling.notifications.PushTokenRegistrationCoordinator
import com.ava2lon.tapchat.feature.auth.TapChatRoot
import dagger.hilt.android.AndroidEntryPoint
import io.github.jan.supabase.auth.handleDeeplinks
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var supabaseClientProvider: SupabaseClientProvider

    @Inject
    lateinit var pushTokenRegistrationCoordinator: PushTokenRegistrationCoordinator

    private var passwordRecoveryPending by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleAuthIntent(intent)
        setContent {
            TapChatTheme {
                TapChatRoot(
                    passwordRecoveryPending = passwordRecoveryPending,
                    onPasswordRecoveryComplete = { passwordRecoveryPending = false }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        pushTokenRegistrationCoordinator.refresh()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleAuthIntent(intent)
    }

    private fun handleAuthIntent(intent: Intent?) {
        if (intent == null) return
        passwordRecoveryPending = intent.data?.getQueryParameter("type") == "recovery"
        supabaseClientProvider.client?.handleDeeplinks(
            intent = intent,
            onError = {
                // Do not log authentication URLs, authorization codes, or tokens.
            }
        )
    }
}
