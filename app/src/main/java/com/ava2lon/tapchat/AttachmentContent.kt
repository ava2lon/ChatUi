package com.ava2lon.tapchat

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.ava2lon.tapchat.data.local.MessageEntity
import com.ava2lon.tapchat.data.remote.AttachmentRepository
import io.github.jan.supabase.SupabaseClient
import java.io.File

@Composable
internal fun AttachmentContent(
    message: MessageEntity,
    client: SupabaseClient,
    onError: (String) -> Unit
) {
    val context = LocalContext.current
    val localFile = remember(message.localAttachmentPath) {
        message.localAttachmentPath?.let(::File)?.takeIf { it.isFile }
    }
    var signedUrl by remember(message.storagePath) { mutableStateOf<String?>(null) }
    var loading by remember(message.storagePath) { mutableStateOf(false) }
    var urlAttempt by remember(message.storagePath) { mutableStateOf(0) }
    val playbackUri = localFile?.let { Uri.fromFile(it).toString() } ?: signedUrl
    val imageRequest = remember(playbackUri, message.storagePath) {
        playbackUri?.let { uri ->
            ImageRequest.Builder(context)
                .data(uri)
                .memoryCacheKey(message.storagePath ?: uri)
                .diskCacheKey(message.storagePath ?: uri)
                .crossfade(true)
                .build()
        }
    }

    LaunchedEffect(message.storagePath, message.attachmentState, localFile, urlAttempt) {
        if (message.attachmentState == "SENT" && localFile == null && !message.storagePath.isNullOrBlank()) {
            loading = true
            try {
                signedUrl = AttachmentRepository(client).createDownloadUrl(message.storagePath!!)
            } catch (error: Exception) {
                onError(error.message ?: "Unable to load this attachment.")
            } finally {
                loading = false
            }
        }
    }

    when (message.messageType) {
        "image" -> {
            if (playbackUri != null) {
                AsyncImage(
                    model = imageRequest,
                    contentDescription = message.fileName ?: "Shared image",
                    modifier = Modifier.fillMaxWidth().heightIn(max = 300.dp),
                    contentScale = ContentScale.Fit
                )
            } else if (loading) {
                CircularProgressIndicator()
            }
        }
        "video", "audio" -> {
            if (playbackUri != null) {
                val player = remember(playbackUri) {
                    ExoPlayer.Builder(context).build().apply {
                        setMediaItem(MediaItem.fromUri(playbackUri))
                        prepare()
                    }
                }
                DisposableEffect(player) {
                    onDispose { player.release() }
                }
                AndroidView(
                    factory = { viewContext ->
                        PlayerView(viewContext).apply {
                            useController = true
                            setPlayer(player)
                        }
                    },
                    update = { it.player = player },
                    modifier = Modifier.fillMaxWidth()
                        .height(if (message.messageType == "video") 220.dp else 76.dp)
                )
            } else if (loading) {
                CircularProgressIndicator()
            } else {
                Text("Media preview unavailable.", style = MaterialTheme.typography.bodySmall)
            }
        }
        "document" -> {
            Text(
                message.fileName ?: "Document",
                style = MaterialTheme.typography.bodyMedium
            )
            if (loading) {
                CircularProgressIndicator()
            } else if (signedUrl != null) {
                TextButton(onClick = {
                    try {
                        val safeName = (message.fileName ?: "attachment")
                            .replace(Regex("[^A-Za-z0-9._-]"), "_")
                            .take(120)
                            .ifBlank { "attachment" }
                        val request = DownloadManager.Request(Uri.parse(signedUrl))
                            .setTitle(message.fileName ?: "TapChat attachment")
                            .setDescription("Downloading from TapChat")
                            .setMimeType(message.mimeType)
                            .setNotificationVisibility(
                                DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED
                            )
                            .setAllowedOverMetered(true)
                            .setAllowedOverRoaming(false)
                            .setDestinationInExternalPublicDir(
                                Environment.DIRECTORY_DOWNLOADS,
                                "TapChat_${message.id.take(8)}_$safeName"
                            )
                        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
                        manager.enqueue(request)
                    } catch (error: Exception) {
                        onError(error.message ?: "Unable to download this file.")
                    }
                }) {
                    Text("Download file")
                }
            } else if (message.attachmentState == "SENT") {
                TextButton(onClick = { urlAttempt++ }) { Text("Retry download link") }
            }
        }
    }

    if (message.messageType != "document" && signedUrl != null) {
        TextButton(onClick = {
            try {
                val safeName = (message.fileName ?: "attachment")
                    .replace(Regex("[^A-Za-z0-9._-]"), "_")
                    .take(120)
                    .ifBlank { "attachment" }
                val request = DownloadManager.Request(Uri.parse(signedUrl))
                    .setTitle(message.fileName ?: "TapChat attachment")
                    .setDescription("Downloading from TapChat")
                    .setMimeType(message.mimeType)
                    .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                    .setAllowedOverMetered(true)
                    .setAllowedOverRoaming(false)
                    .setDestinationInExternalPublicDir(
                        Environment.DIRECTORY_DOWNLOADS,
                        "TapChat_${message.id.take(8)}_$safeName"
                    )
                val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
                manager.enqueue(request)
            } catch (error: Exception) {
                onError(error.message ?: "Unable to download this attachment.")
            }
        }) { Text("Download") }
    }
}
