package com.ava2lon.tapchat

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.core.net.toUri

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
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
import androidx.compose.runtime.setValue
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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
            var attachmentPickedValue by remember { mutableStateOf<Uri?>(null) }
            var locationPicked by remember { mutableStateOf<Uri?>(null) }
            val imageOutputFile = remember { createTempFile("img", ".jpg") }
            val videoOutputFile = remember { createTempFile("vid", ".mp4") }

            val galleryLauncher: ActivityResultLauncher<Array<String>> =
                rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                    uri?.let { attachmentPickedValue = it }
                }

            val cameraLauncher: ActivityResultLauncher<Uri> =
                rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
                    if (success) {
                        attachmentPickedValue = imageOutputFile.toUri()
                    }
                }

            val documentLauncher: ActivityResultLauncher<Array<String>> =
                rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                    uri?.let { attachmentPickedValue = it }
                }

            val audioLauncher: ActivityResultLauncher<Array<String>> =
                rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                    uri?.let { attachmentPickedValue = it }
                }

            // Contact picker
            val contactLauncher: ActivityResultLauncher<Intent> =
                rememberLauncherForActivityResult(ActivityResultContracts.PickContact()) { uri ->
                    uri?.let { attachmentPickedValue = it }
                }

            // Location picker via Google Maps / geo intent
            val attachmentPickerApi = AttachmentPickerApi(
                pickImage = {
                    galleryLauncher.launch(arrayOf("image/*", "video/*"))
                },
                pickCamera = {
                    if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                        cameraLauncher.launch(imageOutputFile.toURI().toString().toUri())
                    } else {
                        requestPermissions(arrayOf(Manifest.permission.CAMERA), 1004)
                    }
                },
                pickDocument = {
                    documentLauncher.launch(arrayOf("*/*"))
                },
                pickAudio = {
                    audioLauncher.launch(arrayOf("audio/*"))
                },
                pickLocation = {
                    // Open Google Maps / geo intent to pick a location
                    val mapIntent = Intent(Intent.ACTION_VIEW).apply {
                        data = Uri.parse("geo:0,0?q=TapChat location")
                        setPackage("com.google.android.apps.maps")
                    }
                    if (mapIntent.resolveActivity(packageManager) != null) {
                        // We can't get a result back from maps directly; instead open a location chooser
                        val locationIntent = Intent(Intent.ACTION_PICK).apply {
                            type = "vnd.android.cursor.item/location_event"
                        }
                        // Fallback: use a simple geo URI that the user can share
                        val geoUri = Uri.parse("geo:0,0")
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, geoUri.toString())
                        }
                        try {
                            startActivity(Intent.createChooser(shareIntent, "Share location"))
                        } catch (e: Exception) {
                            // No app to handle location sharing
                        }
                        attachmentPickedValue = geoUri
                    } else {
                        attachmentPickedValue = Uri.parse("geo:0,0")
                    }
                },
                pickContact = {
                    if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED) {
                        contactLauncher.launch(Intent(Intent.ACTION_PICK, android.provider.ContactsContract.Contacts.CONTENT_URI))
                    } else {
                        requestPermissions(arrayOf(Manifest.permission.READ_CONTACTS), 1005)
                    }
                },
                onAttachmentPicked = { uri ->
                    attachmentPickedValue = uri
                }
            )

            LaunchedEffect(attachmentPickedValue) {
                attachmentPickedValue?.let { pickedUri ->
                    attachmentPickedValue = null
                    attachmentPickerApi.onAttachmentPicked(pickedUri)
                }
            }

            LaunchedEffect(locationPicked) {
                locationPicked?.let { pickedUri ->
                    locationPicked = null
                    attachmentPickerApi.onAttachmentPicked(pickedUri)
                }
            }



            // ---- Voice recording ----
            var isRecording by remember { mutableStateOf(false) }
            var recordingStartTime by remember { mutableStateOf(0L) }
            var recordedFile by remember { mutableStateOf<File?>(null) }
            val scope = rememberCoroutineScope()

            val voiceRecordingApi = VoiceRecordingApi(
                startRecording = startRecording@ {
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
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.READ_CONTACTS)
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
