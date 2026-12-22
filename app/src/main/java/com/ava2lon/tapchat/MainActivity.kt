package com.ava2lon.tapchat

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.ActivityResultLauncher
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.ava2lon.tapchat.data.remote.AuthRepository
import com.ava2lon.tapchat.data.remote.SupabaseClientProvider
import com.ava2lon.tapchat.notifications.AudioRecorder
import com.ava2lon.tapchat.notifications.TapChatFirebaseMessagingService
import com.ava2lon.tapchat.ui.navigation.AttachmentPickerApi
import com.ava2lon.tapchat.ui.navigation.TapChatNavigator
import com.ava2lon.tapchat.ui.navigation.VoiceRecordingApi
import com.ava2lon.tapchat.ui.screens.AuthScreen
import com.ava2lon.tapchat.ui.theme.TapChatTheme
import com.ava2lon.tapchat.ui.viewmodel.AuthViewModel
import com.google.firebase.messaging.FirebaseMessaging
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.launch
import java.io.File



class MainActivity : ComponentActivity() {
    private var notificationConversationId: String? = null
    private val audioRecorder by lazy {
        val recordingDir = File(
            externalCacheDir ?: cacheDir,
            "tapchat/recordings"
        )
        AudioRecorder(File(recordingDir, "voice-${System.currentTimeMillis()}.m4a"))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        notificationConversationId = intent.getStringExtra(TapChatFirebaseMessagingService.EXTRA_CONVERSATION_ID)

        ensureNotificationPermission()
        requestRuntimePermissions()

        setContent {
            val context = LocalContext.current
            val client = remember { SupabaseClientProvider.get() }
            val authRepository = remember(client) { AuthRepository(client) }
            val authViewModel = remember { AuthViewModel(authRepository) }

            // ---- Attachment pickers ----
            val imageOutputFile = remember { createTempFile("img", ".jpg") }
            val videoOutputFile = remember { createTempFile("vid", ".mp4") }

            val galleryLauncher: ActivityResultLauncher<String> =
                rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                    uri?.let { onAttachmentPicked(it) }
                }

            val cameraLauncher: ActivityResultLauncher<Uri> =
                rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
                    if (success) {
                        onAttachmentPicked(imageOutputFile.toURI().toString().toUri())
                    }
                }

            val documentLauncher: ActivityResultLauncher<String> =
                rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                    uri?.let { onAttachmentPicked(it) }
                }

            val audioLauncher: ActivityResultLauncher<String> =
                rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                    uri?.let { onAttachmentPicked(it) }
                }

            fun onAttachmentPicked(uri: Uri) {
                attachmentPickedValue = uri
            }

            var attachmentPickedValue by remember { mutableStateOf<Uri?>(null) }

            LaunchedEffect(attachmentPickedValue) {
                attachmentPickedValue?.let { pickedUri ->
                    attachmentPickedValue = null
                    attachmentPickerApi.onAttachmentPicked(pickedUri)
                }
            }

            val attachmentPickerApi = AttachmentPickerApi(
                pickImage = {
                    galleryLauncher.launch(arrayOf(
                        "image/*", "video/*"
                    ).toTypedArray())
                },
                pickCamera = {
                    cameraLauncher.launch(imageOutputFile.toURI().toString().toUri())
                },
                pickDocument = {
                    documentLauncher.launch(arrayOf("*/*").toTypedArray())
                },
                pickAudio = {
                    audioLauncher.launch(arrayOf("audio/*").toTypedArray())
                },
                pickLocation = {
                    // Placeholder: location picker intent would go here
                },
                pickContact = {
                    // Placeholder: contact picker intent would go here
                },
                onAttachmentPicked = { uri ->
                    attachmentPickedValue = uri
                }
            )

            // ---- Voice recording ----
            var isRecording by remember { mutableStateOf(false) }
            var recordingStartTime by remember { mutableStateOf(0L) }
            var recordedFile by remember { mutableStateOf<File?>(null) }
            val scope = rememberCoroutineScope()

            val voiceRecordingApi = VoiceRecordingApi(
                startRecording = {
                    if (ContextCompat.checkSelfPermission(
                            this,
                            Manifest.permission.RECORD_AUDIO
                        ) != PackageManager.PERMISSION_GRANTED
                    ) {
                        requestPermissions(
                            arrayOf(Manifest.permission.RECORD_AUDIO),
                            1002
                        )
                        return@startRecording false
                    }
                    val success = audioRecorder.startRecording()
                    if (success) {
                        isRecording = true
                        recordingStartTime = System.currentTimeMillis()
                        recordedFile = null
                    }
                    success
                },
                stopRecording = {
                    val success = audioRecorder.stopRecording()
                    if (success) {
                        isRecording = false
                        recordedFile = audioRecorder.recordedFile
                    }
                    if (success) audioRecorder.recordedFile else null
                },
                cancelRecording = {
                    audioRecorder.cancelRecording()
                    isRecording = false
                    recordedFile = null
                },
                isRecording = isRecording,
                recordedFile = recordedFile,
                durationSeconds = if (isRecording && recordingStartTime > 0) {
                    (System.currentTimeMillis() - recordingStartTime) / 1000
                } else 0
            )

            TapChatTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    TapChatRoot(
                        authRepository = authRepository,
                        authViewModel = authViewModel,
                        notificationConversationId = notificationConversationId,
                        onNotificationHandled = { notificationConversationId = null },
                        attachmentPickerApi = attachmentPickerApi,
                        voiceRecordingApi = voiceRecordingApi,
                        onRequestRecordAudioPermission = {
                            requestPermissions(
                                arrayOf(Manifest.permission.RECORD_AUDIO),
                                1002
                            )
                        }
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

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        // Permissions are handled inline by callers; results are logged for debugging.
    }

    private fun ensureNotificationPermission() {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1001)
            }
        }
    }

    private fun requestRuntimePermissions() {
        val needed = mutableListOf<String>()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.CAMERA)
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.RECORD_AUDIO)
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_IMAGES) != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.READ_MEDIA_IMAGES)
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_VIDEO) != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.READ_MEDIA_VIDEO)
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.READ_MEDIA_AUDIO)
        }
        if (needed.isNotEmpty()) {
            ActivityCompat.requestPermissions(this, needed.toTypedArray(), 1003)
        }
    }

    private fun createTempFile(prefix: String, extension: String): File {
        val dir = File(
            externalCacheDir ?: cacheDir,
            "tapchat/attachments"
        )
        dir.mkdirs()
        return File(dir, "$prefix-${System.currentTimeMillis()}$extension")
    }
}

/**
 * Root of the application. Manages authentication state and routes between the
 * sign-in flow and the main navigation shell.
 */
@Composable
fun TapChatRoot(
    authRepository: AuthRepository,
    authViewModel: AuthViewModel,
    notificationConversationId: String?,
    onNotificationHandled: () -> Unit,
    attachmentPickerApi: com.ava2lon.tapchat.ui.navigation.AttachmentPickerApi,
    voiceRecordingApi: com.ava2lon.tapchat.ui.navigation.VoiceRecordingApi,
    onRequestRecordAudioPermission: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val authState = authViewModel.uiState.collectAsState(initial = AuthViewModel.AuthUiState.Loading).value

    when (authState) {
        is AuthViewModel.AuthUiState.Loading -> {
            LoadingScreen()
        }
        is AuthViewModel.AuthUiState.SignedOut,
        is AuthViewModel.AuthUiState.Error,
        is AuthViewModel.AuthUiState.Message -> {
            AuthScreen(viewModel = authViewModel) { accountId ->
                // After sign-in/sign-up the session is persisted by Supabase.
                // On the next recomposition authState becomes SignedIn.
            }
        }
        is AuthViewModel.AuthUiState.SignedIn -> {
            TapChatNavigator(
                accountId = authState.accountId,
                onNewConversation = { /* opens NewConversationScreen inside navigator */ },
                onSignOut = {
                    scope.launch {
                        authRepository.signOut()
                    }
                },
                modifier = Modifier,
                initialConversationId = notificationConversationId,
                attachmentPickerApi = attachmentPickerApi,
                voiceRecordingApi = voiceRecordingApi,
                onRequestRecordAudioPermission = onRequestRecordAudioPermission
            )
        }
    }
}

/**
 * Simple loading placeholder shown while auth state is being resolved.
 */
@Composable
fun LoadingScreen() {
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center
    ) {
        CircularProgressIndicator(modifier = Modifier.size(32.dp))
        Spacer(Modifier.height(12.dp))
        Text(text = "Loading…", style = androidx.compose.material3.MaterialTheme.typography.bodyMedium)
    }
}
