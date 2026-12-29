package com.ava2lon.tapchat.feature.chats
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ava2lon.tapchat.domain.repository.MessageRepository
import com.ava2lon.tapchat.domain.repository.ConversationRepository
import com.ava2lon.tapchat.data.remote.SupabaseConversationRealtimeDataSource
import com.ava2lon.tapchat.data.sync.MessageSyncScheduler
import java.util.UUID
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.retryWhen
import kotlin.random.Random
@HiltViewModel
class ChatViewModel @Inject constructor(
 savedStateHandle:SavedStateHandle,
 private val repository:MessageRepository,
 private val conversationRepository:ConversationRepository,
 private val realtime:SupabaseConversationRealtimeDataSource,
 private val syncScheduler:MessageSyncScheduler
):ViewModel(){
 private val conversationId=savedStateHandle.get<String>("conversationId").orEmpty()
 private val draft=MutableStateFlow("")
 private val sending=MutableStateFlow(false)
 private val loadingOlder=MutableStateFlow(false)
 private val error=MutableStateFlow<String?>(null)
 private val messages=repository.getMessages(conversationId)
 init { syncScheduler.enqueue(); viewModelScope.launch {
  runCatching { repository.syncLatestMessages(conversationId); conversationRepository.markAsRead(conversationId) }
  runCatching {
   realtime.observe(UUID.fromString(conversationId))
    .retryWhen { _, attempt ->
     val exponent=attempt.coerceAtMost(5).toInt()
     val baseDelay=1_000L*(1L shl exponent)
     delay(baseDelay+Random.nextLong(0L,(baseDelay/4).coerceAtLeast(1L)))
     true
    }
    .collect {
     runCatching { repository.syncLatestMessages(conversationId); conversationRepository.markAsRead(conversationId) }
    }
  }
 } }
 val uiState=combine(messages,draft,sending,error,loadingOlder){items,text,isSending,messageError,isLoadingOlder->
  ChatScreenUiState(conversationId,items,text,isSending,messageError,isLoadingOlder)
 }.stateIn(viewModelScope,SharingStarted.WhileSubscribed(5_000),ChatScreenUiState(conversationId))
 fun loadOlderMessages(){
  val oldest=uiState.value.messages.firstOrNull()?:return
  if(loadingOlder.value)return
  viewModelScope.launch{
   loadingOlder.value=true
   try{repository.loadOlderMessages(conversationId,oldest.createdAt,oldest.messageId,50)}
   catch(e:Exception){error.value=e.message?: "Older messages could not be loaded."}
   finally{loadingOlder.value=false}
  }
 }
 fun onDraftChanged(value:String){draft.value=value;error.value=null}
 fun send(){
  val body=draft.value.trim()
  if(body.isEmpty()||sending.value)return
  viewModelScope.launch{
   sending.value=true;error.value=null
   try{repository.sendMessage(conversationId,body);draft.value=""}
   catch(e:Exception){error.value=e.message?: "Message could not be sent."}
   finally{sending.value=false}
  }
 }
}
