package com.ava2lon.tapchat.feature.chats
import androidx.compose.foundation.layout.Arrangement
import android.content.Intent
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
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Dialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.ui.graphics.Color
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
 androidx.compose.runtime.DisposableEffect(Unit) { onDispose { viewModel.pausePlayback() } }
 LaunchedEffect(state.messages.lastOrNull()?.messageId){if(state.messages.isNotEmpty())listState.animateScrollToItem(state.messages.lastIndex)}
 Column(modifier.fillMaxSize()){
  if(state.isGroup) Row(Modifier.fillMaxWidth().padding(horizontal=12.dp),horizontalArrangement=Arrangement.End) {
   TextButton(onClick=onGroupManagementClick) { Text("Group info and members") }
  }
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
       onOpen = { attachment ->
        runCatching {
         val file = File(attachment.localPath ?: error("File is not downloaded."))
         val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
         val intent = Intent(Intent.ACTION_VIEW).setDataAndType(uri, attachment.mimeType)
          .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
         context.startActivity(Intent.createChooser(intent, "Open attachment"))
        }.onFailure { viewModel.onMediaPickerError(it.message ?: "No compatible app can open this file.") }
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
  Row(Modifier.fillMaxWidth().padding(8.dp),verticalAlignment=Alignment.CenterVertically){
   MediaPickerActions(enabled=!state.isSending,onPicked=viewModel::onMediaSelected,onError=viewModel::onMediaPickerError)
   OutlinedTextField(value=state.draft,onValueChange=viewModel::onDraftChanged,modifier=Modifier.weight(1f),
    placeholder={Text("Message")},maxLines=4,keyboardOptions=KeyboardOptions(imeAction=ImeAction.Send),
    keyboardActions=KeyboardActions(onSend={if(state.selectedMedia.isNotEmpty())viewModel.sendMedia() else viewModel.send()}))
   Spacer(Modifier.width(4.dp))
   IconButton(onClick={if(state.selectedMedia.isNotEmpty())viewModel.sendMedia() else viewModel.send()},
    enabled=(state.draft.isNotBlank()||state.selectedMedia.isNotEmpty())&&!state.isSending){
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
private fun MessageBubble(message:MessageModel){
 val outgoing=message.direction==MessageDirection.Sent
 Row(Modifier.fillMaxWidth(),horizontalArrangement=if(outgoing)Arrangement.End else Arrangement.Start){
  Surface(shape=RoundedCornerShape(18.dp),color=if(outgoing)MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
   modifier=Modifier.fillMaxWidth(0.84f)){
   Column(Modifier.padding(horizontal=12.dp,vertical=8.dp)){
    if(message.deletedAt!=null)Text("This message was deleted",style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
    else Text(message.body,style=MaterialTheme.typography.bodyLarge,color=if(outgoing)MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant)
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.End,verticalAlignment=Alignment.CenterVertically){
     if(message.editedAt!=null)Text("Edited · ",style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
     Text(DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(message.createdAt)),style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
     if(outgoing)Text(" · "+when(message.status){MessageStatus.Pending->"Pending";MessageStatus.Sending->"Sending";MessageStatus.Sent->"Sent";MessageStatus.Delivered->"Delivered";MessageStatus.Read->"Read";MessageStatus.Failed->"Failed"},style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
    }
   }
  }
 }
}
