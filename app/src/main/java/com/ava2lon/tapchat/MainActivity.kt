package com.ava2lon.tapchat

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.ava2lon.tapchat.data.remote.AuthRepository
import com.ava2lon.tapchat.data.remote.SupabaseClientProvider
import com.ava2lon.tapchat.notifications.TapChatFirebaseMessagingService
import com.ava2lon.tapchat.ui.navigation.TapChatNavigator
import com.ava2lon.tapchat.ui.screens.AuthScreen
import com.ava2lon.tapchat.ui.theme.TapChatTheme
import com.ava2lon.tapchat.ui.viewmodel.AuthViewModel
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private var notificationConversationId by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        notificationConversationId = intent.getStringExtra(TapChatFirebaseMessagingService.EXTRA_CONVERSATION_ID)
        ensureNotificationPermission()

        setContent {
            val client = remember { SupabaseClientProvider.get() }
            val authRepository = remember(client) { AuthRepository(client) }
            val authViewModel = remember(client) { AuthViewModel(authRepository) }
            TapChatTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    TapChatRoot(
                        authRepository = authRepository,
                        authViewModel = authViewModel,
                        notificationConversationId = notificationConversationId
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        notificationConversationId = intent.getStringExtra(TapChatFirebaseMessagingService.EXTRA_CONVERSATION_ID)
    }

    private fun ensureNotificationPermission() {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1001)
        }
    }
}

@Composable
fun TapChatRoot(
    authRepository: AuthRepository,
    authViewModel: AuthViewModel,
    notificationConversationId: String?
) {
    val scope = rememberCoroutineScope()
    val authState = authViewModel.uiState.collectAsState(initial = AuthViewModel.AuthUiState.Loading).value
    when (authState) {
        is AuthViewModel.AuthUiState.Loading -> LoadingScreen()
        is AuthViewModel.AuthUiState.SignedOut,
        is AuthViewModel.AuthUiState.Error,
        is AuthViewModel.AuthUiState.Message -> AuthScreen(viewModel = authViewModel) { }
        is AuthViewModel.AuthUiState.SignedIn -> TapChatNavigator(
            accountId = authState.accountId,
            onSignOut = { scope.launch { authRepository.signOut() } },
            initialConversationId = notificationConversationId
        )
    }
}

@Composable
private fun LoadingScreen() {
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center
    ) {
        CircularProgressIndicator()
        Spacer(Modifier.height(12.dp))
        Text("Connecting to TapChat…")
    }
}
