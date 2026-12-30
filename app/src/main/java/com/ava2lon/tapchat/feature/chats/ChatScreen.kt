package com.ava2lon.tapchat.feature.chats
import androidx.compose.foundation.layout.Arrangement
import android.content.Intent
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.core.content.ContextCompat
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.FileProvider
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.ava2lon.tapchat.media.domain.model.AttachmentType
import com.ava2lon.tapchat.media.domain.model.MediaAttachment
import com.ava2lon.tapchat.media.domain.model.MediaTransferProgress
import com.ava2lon.tapchat.media.domain.model.MediaTransferState
import com.ava2lon.tapchat.media.domain.repository.PlaybackState
import java.io.File
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.ava2lon.tapchat.calling.domain.model.CallType
import com.ava2lon.tapchat.feature.calls.ActiveCallScreen
import com.ava2lon.tapchat.domain.model.MessageDirection
import com.ava2lon.tapchat.domain.model.MessageModel
import com.ava2lon.tapchat.domain.model.MessageStatus
import com.ava2lon.tapchat.media.presentation.MediaPickerActions
import java.text.DateFormat
import java.util.Date
@Composable
fun ChatScreenContent(modifier:Modifier=Modifier,onGroupManagementClick:()->Unit={},viewModel:ChatViewModel= hiltViewModel()){
 val state by viewModel.uiState.collectAsState()
 val listState=rememberLazyListState()
 var editingMessage by remember { mutableStateOf<MessageModel?>(null) }
 var editText by remember { mutableStateOf("") }
 var confirmDelete by remember { mutableStateOf<MessageModel?>(null) }
 var viewingImage by remember { mutableStateOf<MediaAttachment?>(null) }
 var viewingVideo by remember { mutableStateOf<MediaAttachment?>(null) }
 val context = LocalContext.current
 var requestedCallType by remember { mutableStateOf<CallType?>(null) }
 val callPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
  val requested = requestedCallType
  if (requested != null &&
      ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED &&
      (requested == CallType.VOICE || ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)) {
   viewModel.startCall(requested)
  }
  requestedCallType = null
 }
 fun requestCall(type: CallType) {
  val required = buildList {
   add(Manifest.permission.RECORD_AUDIO)
   if (type == CallType.VIDEO) add(Manifest.permission.CAMERA)
   if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
  }
  val missing = required.filter { ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED }
  if (missing.isEmpty()) viewModel.startCall(type)
  else {
   requestedCallType = type
   callPermissionLauncher.launch(missing.toTypedArray())
  }
 }
 androidx.compose.runtime.DisposableEffect(Unit) { onDispose { viewModel.pausePlayback() } }
 androidx.compose.runtime.DisposableEffect(viewingImage?.id) {
  val attachmentId = viewingImage?.id
  if (attachmentId != null) viewModel.acquireMediaLease(attachmentId)
  onDispose { if (attachmentId != null) viewModel.releaseMediaLease(attachmentId) }
 }
 LaunchedEffect(state.messages.lastOrNull()?.messageId){if(state.messages.isNotEmpty())listState.animateScrollToItem(state.messages.lastIndex)}
 Column(modifier.fillMaxSize()){
  if(state.isGroup) Row(Modifier.fillMaxWidth().padding(horizontal=12.dp),horizontalArrangement=Arrangement.End) {
   TextButton(onClick=onGroupManagementClick) { Text("Group info and members") }
  }
  if(!state.isGroup) Row(Modifier.fillMaxWidth().padding(horizontal=12.dp),horizontalArrangement=Arrangement.End,verticalAlignment=Alignment.CenterVertically) {
   IconButton(onClick={requestCall(CallType.VOICE)}) { Icon(Icons.Default.Phone,contentDescription="Start voice call") }
   IconButton(onClick={requestCall(CallType.VIDEO)}) { Icon(Icons.Default.Videocam,contentDescription="Start video call") }
  }
  state.callError?.let { Text(it,color=MaterialTheme.colorScheme.error,modifier=Modifier.padding(horizontal=16.dp,vertical=4.dp)) }
  if(state.isOtherUserOnline)Text(
   "Online in this chat",
   color=MaterialTheme.colorScheme.primary,
   style=MaterialTheme.typography.labelMedium,
   modifier=Modifier.padding(horizontal=16.dp,vertical=6.dp)
  )
  if(state.messages.isEmpty()){
   Column(Modifier.weight(1f).fillMaxWidth(),verticalArrangement=Arrangement.Center,horizontalAlignment=Alignment.CenterHorizontally){
    Text("No messages yet",style=MaterialTheme.typography.titleMedium)
    Text("Messages you send will appear here.",color=MaterialTheme.colorScheme.onSurfaceVariant)
   }
  }else{
   if(state.messages.size>=50) androidx.compose.material3.TextButton(onClick=viewModel::loadOlderMessages,enabled=!state.isLoadingOlder,modifier=Modifier.align(Alignment.CenterHorizontally)){
    if(state.isLoadingOlder)CircularProgressIndicator() else Text("Load older messages")
   }
   LazyColumn(state=listState,modifier=Modifier.weight(1f).fillMaxWidth().padding(horizontal=12.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
    items(state.messages,key={it.messageId.toString()}){message->
     Column(Modifier.fillMaxWidth()) {
      MessageBubble(
       message = message,
       attachments = state.attachments[message.messageId].orEmpty(),
       downloadProgress = state.downloadProgress,
       playback = state.playback,
       onDownload = viewModel::downloadAttachment,
       onPlay = viewModel::playAttachment,
       onPause = viewModel::pausePlayback,
       onSeek = viewModel::seekPlayback,
       onSpeed = viewModel::setPlaybackSpeed,
       onImageClick = { viewingImage = it },
       onVideoClick = { viewingVideo = it; viewModel.playAttachment(it) },
       onAcquireMediaLease = viewModel::acquireMediaLease,
       onReleaseMediaLease = viewModel::releaseMediaLease,
       onOpen = { attachment ->
        viewModel.createAttachmentShareCopy(attachment) { shareFile ->
         runCatching {
          val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", shareFile)
          val intent = Intent(Intent.ACTION_VIEW).setDataAndType(uri, attachment.mimeType)
           .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
          context.startActivity(Intent.createChooser(intent, "Open attachment"))
         }.onFailure {
          shareFile.delete()
          viewModel.onMediaPickerError(it.message ?: "No compatible app can open this file.")
         }
        }
       }
      )
      state.reactions[message.messageId]?.counts?.takeIf { it.isNotEmpty() }?.let { counts ->
       Row(Modifier.fillMaxWidth(),horizontalArrangement=if(message.direction==MessageDirection.Sent)Arrangement.End else Arrangement.Start) {
        counts.toSortedMap().forEach { (reaction,count) ->
         val selected = reaction in state.reactions[message.messageId]?.mine.orEmpty()
         TextButton(onClick={viewModel.reactToMessage(message.messageId,reaction)}) {
          Text("$reaction $count", color=if(selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
         }
        }
       }
      }
      Row(Modifier.fillMaxWidth(),horizontalArrangement=if(message.direction==MessageDirection.Sent)Arrangement.End else Arrangement.Start) {
       TextButton(onClick={viewModel.reactToMessage(message.messageId,"👍")}) { Text("👍") }
       TextButton(onClick={viewModel.reactToMessage(message.messageId,"❤️")}) { Text("❤️") }
       TextButton(onClick={viewModel.reactToMessage(message.messageId,"😂")}) { Text("😂") }
       TextButton(onClick={confirmDelete=message}) { Text("Delete") }
       if(message.direction==MessageDirection.Sent && message.deletedAt==null) {
        TextButton(onClick={editingMessage=message;editText=message.body}) { Text("Edit") }
       }
      }
     }
    }
   }
  }
  if(state.isOtherUserTyping)Text("Someone is typing…",color=MaterialTheme.colorScheme.onSurfaceVariant,style=MaterialTheme.typography.labelMedium,modifier=Modifier.padding(horizontal=16.dp,vertical=4.dp))
  state.error?.let{Text(it,color=MaterialTheme.colorScheme.error,modifier=Modifier.padding(horizontal=16.dp,vertical=4.dp))}
  if(state.selectedMedia.isNotEmpty()) {
   Column(Modifier.fillMaxWidth().padding(horizontal=12.dp, vertical=4.dp)) {
    Text("Attachments selected", style=MaterialTheme.typography.labelMedium)
    state.selectedMedia.forEach { item ->
     Row(Modifier.fillMaxWidth(), verticalAlignment=Alignment.CenterVertically) {
      Text(item.displayName + if(item.sizeBytes > 0) " · ${item.sizeBytes / 1024} KB" else "", modifier=Modifier.weight(1f), maxLines=1)
      TextButton(onClick={viewModel.removeSelectedMedia(item.sourceUri)}) { Text("Remove") }
     }
    }
   }
  }
  if(state.voiceRecording.isRecording) {
   Column(Modifier.fillMaxWidth().padding(horizontal=12.dp, vertical=4.dp)) {
    Text("Recording " + formatDuration(state.voiceRecording.elapsedMs), color=MaterialTheme.colorScheme.error)
    VoiceWaveform(state.voiceRecording.waveform)
    TextButton(onClick=viewModel::cancelVoiceRecording) { Text("Cancel recording") }
   }
  }
  Row(Modifier.fillMaxWidth().padding(8.dp),verticalAlignment=Alignment.CenterVertically){
   VoiceRecordButton(
    recording = state.voiceRecording.isRecording,
    onStart = viewModel::startVoiceRecording,
    onFinish = viewModel::finishVoiceRecording,
    onCancel = viewModel::cancelVoiceRecording,
    onPermissionDenied = { viewModel.onMediaPickerError("Microphone permission is required to record a voice message.") }
   )
   MediaPickerActions(enabled=!state.isSending && !state.voiceRecording.isRecording,onPicked=viewModel::onMediaSelected,onError=viewModel::onMediaPickerError)
   OutlinedTextField(value=state.draft,onValueChange=viewModel::onDraftChanged,modifier=Modifier.weight(1f),
    placeholder={Text("Message")},maxLines=4,enabled=!state.voiceRecording.isRecording,keyboardOptions=KeyboardOptions(imeAction=ImeAction.Send),
    keyboardActions=KeyboardActions(onSend={if(state.selectedMedia.isNotEmpty())viewModel.sendMedia() else viewModel.send()}))
   Spacer(Modifier.width(4.dp))
   IconButton(onClick={if(state.selectedMedia.isNotEmpty())viewModel.sendMedia() else viewModel.send()},
    enabled=(state.draft.isNotBlank()||state.selectedMedia.isNotEmpty())&&!state.isSending&&!state.voiceRecording.isRecording){
    if(state.isSending)CircularProgressIndicator()
    else Icon(Icons.AutoMirrored.Filled.Send,contentDescription="Send message")
   }
  }
 }

 if (editingMessage != null) {
  AlertDialog(
   onDismissRequest={editingMessage=null},
   title={Text("Edit message")},
   text={OutlinedTextField(value=editText,onValueChange={editText=it},modifier=Modifier.fillMaxWidth(),maxLines=5)},
   confirmButton={Button(onClick={
    val target=editingMessage
    if(target!=null && editText.isNotBlank()) viewModel.editMessage(target.messageId,editText.trim())
    editingMessage=null
   },enabled=editText.isNotBlank() && editText.length<=10000){Text("Save")}},
   dismissButton={TextButton(onClick={editingMessage=null}){Text("Cancel")}}
  )
 }
 confirmDelete?.let { target ->
  AlertDialog(
   onDismissRequest={confirmDelete=null},
   title={Text("Delete message?")},
   text={Text(if(target.direction==MessageDirection.Sent) "Delete this message for everyone? This action cannot be undone." else "Remove this message from your chat?")},
   confirmButton={TextButton(onClick={
    if(target.direction==MessageDirection.Sent) viewModel.deleteMessageForEveryone(target.messageId)
    else viewModel.deleteMessageForMe(target.messageId)
    confirmDelete=null
   }){Text("Delete")}},
   dismissButton={TextButton(onClick={confirmDelete=null}){Text("Cancel")}}
  )
 }

 viewingImage?.let { attachment ->
  val path = attachment.localPath
  if (path != null) Dialog(onDismissRequest={viewingImage=null}) {
   Box(Modifier.fillMaxSize().background(Color.Black)) {
    AsyncImage(model=File(path),contentDescription=attachment.originalFilename,modifier=Modifier.fillMaxSize(),contentScale=ContentScale.Fit)
   }
  }
 }
 if(state.activeCallId != null) {
  Dialog(
   onDismissRequest = viewModel::clearActiveCall,
   properties = DialogProperties(usePlatformDefaultWidth = false)
  ) {
   ActiveCallScreen(callId = state.activeCallId!!, onDismiss = viewModel::clearActiveCall)
  }
 }
 viewingVideo?.let { attachment ->
  Dialog(onDismissRequest={viewModel.pausePlayback();viewingVideo=null}) {
   Column(Modifier.fillMaxWidth().background(Color.Black).padding(8.dp)) {
    AndroidView(
     factory={PlayerView(it).apply { player=viewModel.mediaPlayer; useController=true }},
     update={it.player=viewModel.mediaPlayer},
     modifier=Modifier.fillMaxWidth().aspectRatio(16f/9f)
    )
    TextButton(onClick={viewModel.pausePlayback();viewingVideo=null},modifier=Modifier.align(Alignment.End)){Text("Close")}
   }
  }
 }

}
@Composable
private fun MessageBubble(
    message: MessageModel,
    attachments: List<MediaAttachment>,
    downloadProgress: Map<java.util.UUID, MediaTransferProgress>,
    playback: PlaybackState,
    onDownload: (java.util.UUID) -> Unit,
    onPlay: (MediaAttachment) -> Unit,
    onPause: () -> Unit,
    onSeek: (Long) -> Unit,
    onSpeed: (Float) -> Unit,
    onImageClick: (MediaAttachment) -> Unit,
    onVideoClick: (MediaAttachment) -> Unit,
    onAcquireMediaLease: (java.util.UUID) -> Unit,
    onReleaseMediaLease: (java.util.UUID) -> Unit,
    onOpen: (MediaAttachment) -> Unit
) {
    val outgoing = message.direction == MessageDirection.Sent
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (outgoing) Arrangement.End else Arrangement.Start) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = if (outgoing) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.fillMaxWidth(0.84f)
        ) {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                if (message.deletedAt != null) {
                    Text("This message was deleted", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    if (message.body.isNotBlank()) {
                        Text(
                            message.body,
                            style = MaterialTheme.typography.bodyLarge,
                            color = if (outgoing) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    attachments.forEach { attachment ->
                        MediaAttachmentCard(
                            attachment = attachment,
                            progress = downloadProgress[attachment.id],
                            playback = playback,
                            onDownload = { onDownload(attachment.id) },
                            onPlay = { onPlay(attachment) },
                            onPause = onPause,
                            onSeek = onSeek,
                            onSpeed = onSpeed,
                            onImageClick = { onImageClick(attachment) },
                            onVideoClick = { onVideoClick(attachment) },
                            onAcquireMediaLease = onAcquireMediaLease,
                            onReleaseMediaLease = onReleaseMediaLease,
                            onOpen = { onOpen(attachment) }
                        )
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                    if (message.editedAt != null) Text("Edited · ", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(message.createdAt)),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (outgoing) Text(
                        " · " + when (message.status) {
                            MessageStatus.Pending -> "Pending"
                            MessageStatus.Sending -> "Sending"
                            MessageStatus.Sent -> "Sent"
                            MessageStatus.Delivered -> "Delivered"
                            MessageStatus.Read -> "Read"
                            MessageStatus.Failed -> "Failed"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun MediaAttachmentCard(
    attachment: MediaAttachment,
    progress: MediaTransferProgress?,
    playback: PlaybackState,
    onDownload: () -> Unit,
    onPlay: () -> Unit,
    onPause: () -> Unit,
    onSeek: (Long) -> Unit,
    onSpeed: (Float) -> Unit,
    onImageClick: () -> Unit,
    onVideoClick: () -> Unit,
    onAcquireMediaLease: (java.util.UUID) -> Unit,
    onReleaseMediaLease: (java.util.UUID) -> Unit,
    onOpen: () -> Unit
) {
    val localPath = attachment.localPath
    val thumbnailPath = attachment.thumbnailLocalPath
    androidx.compose.runtime.DisposableEffect(attachment.id, localPath) {
        if (localPath != null) onAcquireMediaLease(attachment.id)
        onDispose { if (localPath != null) onReleaseMediaLease(attachment.id) }
    }
    val transferState = progress?.state ?: attachment.transferState
    val progressFraction = if (progress != null && progress.totalBytes > 0L) {
        (progress.transferredBytes.toFloat() / progress.totalBytes).coerceIn(0f, 1f)
    } else 0f
    Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        when (attachment.type) {
            AttachmentType.IMAGE -> {
                if (localPath != null) {
                    AsyncImage(
                        model = File(localPath),
                        contentDescription = attachment.originalFilename,
                        modifier = Modifier.fillMaxWidth().heightIn(max = 260.dp).clickable(onClick = onImageClick),
                        contentScale = ContentScale.Crop
                    )
                } else {
                    DownloadAttachmentAction(transferState, progressFraction, onDownload)
                }
                Text(formatBytes(attachment.fileSizeBytes), style = MaterialTheme.typography.labelSmall)
            }
            AttachmentType.VIDEO -> {
                if (thumbnailPath != null && File(thumbnailPath).isFile) {
                    AsyncImage(
                        model = File(thumbnailPath),
                        contentDescription = "Video thumbnail",
                        modifier = Modifier.fillMaxWidth().heightIn(max = 180.dp),
                        contentScale = ContentScale.Crop
                    )
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Movie, contentDescription = null, modifier = Modifier.size(32.dp))
                    Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                        Text("Video", style = MaterialTheme.typography.bodyMedium)
                        Text(formatDuration(attachment.durationMs ?: 0L) + " · " + formatBytes(attachment.fileSizeBytes), style = MaterialTheme.typography.labelSmall)
                    }
                    if (localPath != null) Button(onClick = onVideoClick) { Text("Play") }
                    else TextButton(onClick = onDownload) { Text(if (transferState == MediaTransferState.FAILED) "Retry" else "Download") }
                }
                if (localPath == null && transferState == MediaTransferState.DOWNLOADING) {
                    LinearProgressIndicator(progress = progressFraction, modifier = Modifier.fillMaxWidth())
                }
            }
            AttachmentType.AUDIO, AttachmentType.VOICE -> {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    val current = playback.attachmentId == attachment.id
                    val isPlaying = current && playback.isPlaying
                    IconButton(onClick = if (isPlaying) onPause else onPlay, enabled = localPath != null) {
                        Icon(if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, contentDescription = if (isPlaying) "Pause audio" else "Play audio")
                    }
                    Column(Modifier.weight(1f)) {
                        Text(if (attachment.type == AttachmentType.VOICE) "Voice message" else "Audio", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            formatDuration(if (current) playback.durationMs else attachment.durationMs ?: 0L),
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                    if (localPath == null) {
                        TextButton(onClick = onDownload) { Text(if (transferState == MediaTransferState.FAILED) "Retry" else "Download") }
                    } else {
                        TextButton(onClick = {
                            val speed = if (current) playback.speed else 1f
                            onSpeed(when (speed) { 1f -> 1.5f; 1.5f -> 2f; else -> 1f })
                        }) { Text(if (current) playback.speed.toString() + "x" else "1x") }
                    }
                }
                if (attachment.type == AttachmentType.VOICE && attachment.waveform.isNotEmpty()) {
                    VoiceWaveform(attachment.waveform)
                }
                if (localPath != null && playback.attachmentId == attachment.id && playback.durationMs > 0L) {
                    Slider(
                        value = (playback.positionMs.toFloat() / playback.durationMs).coerceIn(0f, 1f),
                        onValueChange = { onSeek((it * playback.durationMs).toLong()) }
                    )
                }
                if (localPath == null && transferState == MediaTransferState.DOWNLOADING) {
                    LinearProgressIndicator(progress = progressFraction, modifier = Modifier.fillMaxWidth())
                }
            }
            AttachmentType.DOCUMENT -> {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Description, contentDescription = null, modifier = Modifier.size(32.dp))
                    Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                        Text(attachment.originalFilename, style = MaterialTheme.typography.bodyMedium, maxLines = 2)
                        Text(formatBytes(attachment.fileSizeBytes), style = MaterialTheme.typography.labelSmall)
                    }
                    TextButton(onClick = if (localPath != null) onOpen else onDownload) {
                        Text(if (localPath != null) "Open" else if (transferState == MediaTransferState.FAILED) "Retry" else "Download")
                    }
                }
                if (localPath == null && transferState == MediaTransferState.DOWNLOADING) {
                    LinearProgressIndicator(progress = progressFraction, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}

@Composable
private fun DownloadAttachmentAction(
    state: MediaTransferState,
    progress: Float,
    onDownload: () -> Unit
) {
    if (state == MediaTransferState.DOWNLOADING) {
        LinearProgressIndicator(progress = progress, modifier = Modifier.fillMaxWidth())
        Text((progress * 100).toInt().toString() + "%", style = MaterialTheme.typography.labelSmall)
    } else {
        TextButton(onClick = onDownload) {
            Icon(Icons.Default.Download, contentDescription = null)
            Text(if (state == MediaTransferState.FAILED) "Retry download" else "Download")
        }
    }
}

private fun formatDuration(milliseconds: Long): String {
    val totalSeconds = (milliseconds.coerceAtLeast(0L) / 1000L)
    return "%d:%02d".format(totalSeconds / 60L, totalSeconds % 60L)
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1024L * 1024L -> "%.1f MB".format(bytes / (1024.0 * 1024.0))
    bytes >= 1024L -> "%.0f KB".format(bytes / 1024.0)
    else -> bytes.toString() + " B"
}


@Composable
private fun VoiceRecordButton(
    recording: Boolean,
    onStart: () -> Unit,
    onFinish: () -> Unit,
    onCancel: () -> Unit,
    onPermissionDenied: () -> Unit
) {
    val context = LocalContext.current
    var hasPermission by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasPermission = granted
        if (!granted) onPermissionDenied()
    }
    Box(
        Modifier.size(48.dp).pointerInput(hasPermission) {
            detectTapGestures(onPress = {
                if (!hasPermission) {
                    permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    return@detectTapGestures
                }
                onStart()
                if (tryAwaitRelease()) onFinish() else onCancel()
            })
        }
    ) {
        Icon(
            if (recording) Icons.Default.Stop else Icons.Default.Mic,
            contentDescription = if (recording) "Recording voice message" else "Press and hold to record voice message",
            tint = if (recording) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.align(Alignment.Center)
        )
    }
}

@Composable
private fun VoiceWaveform(samples: List<Float>) {
    val waveformColor = MaterialTheme.colorScheme.primary
    Canvas(Modifier.fillMaxWidth().height(32.dp)) {
        if (samples.isEmpty()) return@Canvas
        val center = size.height / 2f
        val step = size.width / samples.size
        samples.forEachIndexed { index, sample ->
            val x = step * index + step / 2f
            val halfHeight = (sample.coerceIn(0.04f, 1f) * center * 0.9f).coerceAtLeast(2f)
            drawLine(
                color = waveformColor,
                start = Offset(x, center - halfHeight),
                end = Offset(x, center + halfHeight),
                strokeWidth = 3f,
                cap = StrokeCap.Round
            )
        }
    }
}
