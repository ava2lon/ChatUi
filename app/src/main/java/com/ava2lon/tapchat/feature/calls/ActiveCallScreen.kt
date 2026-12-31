package com.ava2lon.tapchat.feature.calls

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Speaker
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import com.ava2lon.tapchat.calling.domain.model.CallState
import com.ava2lon.tapchat.calling.domain.model.CallScope
import com.ava2lon.tapchat.calling.domain.model.CallType
import java.time.Duration
import java.time.Instant
import java.util.UUID
import livekit.org.webrtc.SurfaceViewRenderer

@Composable
fun ActiveCallScreen(
    callId: String,
    onDismiss: () -> Unit,
    viewModel: ActiveCallViewModel = hiltViewModel()
) {
    val id = remember(callId) { UUID.fromString(callId) }
    val state by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    var routeMenuExpanded by remember { mutableStateOf(false) }

    LaunchedEffect(id) { viewModel.bind(id) }
    LaunchedEffect(state.call?.state) {
        if (state.call?.state?.let { it in setOf(CallState.ENDED, CallState.REJECTED, CallState.MISSED, CallState.FAILED, CallState.CANCELLED) } == true) {
            onDismiss()
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        val hasMic = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (hasMic) viewModel.acceptIncoming()
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.surface
    ) {
        if (state.isLoading || state.call == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(if (state.isLoading) "Loading call…" else "Call is no longer available.")
            }
            return@Surface
        }
        val call = state.call!!
        val isIncoming = call.state == CallState.RINGING && !state.isCurrentUserCaller
        val isOutgoing = call.state == CallState.RINGING && state.isCurrentUserCaller
        val isVideo = call.type == CallType.VIDEO

        Column(
            modifier = Modifier.fillMaxSize().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    when {
                        isIncoming -> if (isVideo) "Incoming video call" else "Incoming voice call"
                        isOutgoing -> "Calling…"
                        call.state == CallState.CONNECTED -> "Connected"
                        call.state == CallState.RECONNECTING -> "Reconnecting…"
                        call.state == CallState.CONNECTING -> "Connecting…"
                        else -> call.state.name.lowercase().replace('_', ' ')
                    },
                    style = MaterialTheme.typography.titleLarge
                )
                Spacer(Modifier.size(10.dp))
                Text("TapChat contact", style = MaterialTheme.typography.headlineSmall)
                if (call.state == CallState.CONNECTED && call.startedAt != null) {
                    Text(formatCallDuration(call.startedAt, Instant.now()), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }

            if (isVideo && !isIncoming && call.scope == CallScope.GROUP) {
                val remoteTrackIds = state.remoteVideoTrackIds.take(6)
                val remoteRenderers = remember(context, id, remoteTrackIds) {
                    remoteTrackIds.associateWith { SurfaceViewRenderer(context) }
                }
                val localRenderer = remember(context, id) { SurfaceViewRenderer(context) }
                DisposableEffect(id, localRenderer) {
                    viewModel.attachLocalVideoRenderer(localRenderer)
                    onDispose { viewModel.detachVideoRenderer(localRenderer) }
                }
                DisposableEffect(id, remoteTrackIds) {
                    remoteRenderers.forEach { (trackId, renderer) ->
                        viewModel.attachRemoteVideoRenderer(trackId, renderer)
                    }
                    onDispose { remoteRenderers.values.forEach(viewModel::detachVideoRenderer) }
                }
                Box(
                    Modifier.weight(1f).fillMaxWidth().padding(vertical = 20.dp)
                        .background(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.shapes.large),
                    contentAlignment = Alignment.Center
                ) {
                    Column(Modifier.fillMaxSize().padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (remoteRenderers.isEmpty()) {
                            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                                Text("Waiting for other participants' video…")
                            }
                        } else {
                            remoteRenderers.values.toList().chunked(2).forEach { rowRenderers ->
                                Row(
                                    Modifier.weight(1f).fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    rowRenderers.forEach { renderer ->
                                        AndroidView(
                                            factory = { renderer },
                                            modifier = Modifier.weight(1f).fillMaxSize()
                                        )
                                    }
                                }
                            }
                        }
                    }
                    AndroidView(
                        factory = { localRenderer },
                        modifier = Modifier.align(Alignment.TopEnd).padding(12.dp).size(112.dp, 160.dp)
                    )
                }
            } else if (isVideo && !isIncoming) {
                val remoteRenderer = remember(context, id) { SurfaceViewRenderer(context) }
                val localRenderer = remember(context, id) { SurfaceViewRenderer(context) }
                DisposableEffect(id, remoteRenderer, localRenderer) {
                    viewModel.attachRemoteVideoRenderer(remoteRenderer)
                    viewModel.attachLocalVideoRenderer(localRenderer)
                    onDispose {
                        viewModel.detachVideoRenderer(remoteRenderer)
                        viewModel.detachVideoRenderer(localRenderer)
                    }
                }
                Box(
                    Modifier.weight(1f).fillMaxWidth().padding(vertical = 20.dp)
                        .background(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.shapes.large),
                    contentAlignment = Alignment.Center
                ) {
                    AndroidView(
                        factory = { remoteRenderer },
                        modifier = Modifier.fillMaxSize()
                    )
                    AndroidView(
                        factory = { localRenderer },
                        modifier = Modifier.align(Alignment.TopEnd).padding(12.dp).size(112.dp, 160.dp)
                    )
                }
            } else {
                Spacer(Modifier.weight(1f))
            }

            if (isIncoming) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    Button(onClick = {
                        val permissions = mutableListOf(Manifest.permission.RECORD_AUDIO)
                        if (isVideo && ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
                            permissions += Manifest.permission.CAMERA
                        }
                        if (Build.VERSION.SDK_INT >= 33) permissions += Manifest.permission.POST_NOTIFICATIONS
                        val missing = permissions.filter {
                            ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
                        }
                        if (missing.isEmpty()) viewModel.acceptIncoming()
                        else permissionLauncher.launch(missing.toTypedArray())
                    }) {
                        Icon(Icons.Default.Phone, contentDescription = null)
                        Text("  Accept")
                    }
                    Button(onClick = viewModel::rejectIncoming) {
                        Icon(Icons.Default.CallEnd, contentDescription = null)
                        Text("  Decline")
                    }
                }
            } else if (isOutgoing) {
                Button(onClick = viewModel::cancelOrEnd) {
                    Icon(Icons.Default.CallEnd, contentDescription = null)
                    Text("  Cancel call")
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = viewModel::toggleMicrophone, modifier = Modifier.size(56.dp).background(MaterialTheme.colorScheme.secondaryContainer, CircleShape)) {
                        Icon(if (state.microphoneEnabled) Icons.Default.Mic else Icons.Default.MicOff, contentDescription = "Toggle microphone")
                    }
                    if (isVideo && !isIncoming) {
                        IconButton(onClick = viewModel::toggleCamera, modifier = Modifier.size(56.dp).background(MaterialTheme.colorScheme.secondaryContainer, CircleShape)) {
                            Icon(if (state.cameraEnabled) Icons.Default.Videocam else Icons.Default.VideocamOff, contentDescription = "Toggle camera")
                        }
                        IconButton(onClick = viewModel::switchCamera, modifier = Modifier.size(56.dp).background(MaterialTheme.colorScheme.secondaryContainer, CircleShape)) {
                            Icon(Icons.Default.Cameraswitch, contentDescription = "Switch camera")
                        }
                    }
                    Box {
                        IconButton(onClick = { routeMenuExpanded = true }, modifier = Modifier.size(56.dp).background(MaterialTheme.colorScheme.secondaryContainer, CircleShape)) {
                            Icon(Icons.Default.Speaker, contentDescription = "Audio route")
                        }
                        DropdownMenu(expanded = routeMenuExpanded, onDismissRequest = { routeMenuExpanded = false }) {
                            state.routes.forEach { route ->
                                DropdownMenuItem(
                                    text = { Text(route.displayName + if (route.isSelected) " ✓" else "") },
                                    onClick = { routeMenuExpanded = false; viewModel.selectRoute(route.id) }
                                )
                            }
                        }
                    }
                    IconButton(onClick = viewModel::cancelOrEnd, modifier = Modifier.size(64.dp).background(MaterialTheme.colorScheme.error, CircleShape)) {
                        Icon(Icons.Default.CallEnd, contentDescription = "End call", tint = MaterialTheme.colorScheme.onError)
                    }
                }
            }
        }
    }
}

private fun formatCallDuration(startedAt: Instant, now: Instant): String {
    val seconds = Duration.between(startedAt, now).seconds.coerceAtLeast(0)
    return "%02d:%02d".format(seconds / 60, seconds % 60)
}
