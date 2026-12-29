package com.ava2lon.tapchat.feature.chats
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ava2lon.tapchat.domain.repository.MessageRepository
import com.ava2lon.tapchat.domain.repository.ConversationRepository
import com.ava2lon.tapchat.data.remote.SupabaseConversationRealtimeDataSource
import java.util.UUID
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
@HiltViewModel
class ChatViewModel @Inject constructor(
 savedStateHandle:SavedStateHandle,
 private val repository:MessageRepository,
 private val conversationRepository:ConversationRepository,
 private val realtime:SupabaseConversationRealtimeDataSource
):ViewModel(){
 private val conversationId=savedStateHandle.get<String>("conversationId").orEmpty()
 private val draft=MutableStateFlow("")
 private val sending=MutableStateFlow(false)
 private val error=MutableStateFlow<String?>(null)
 private val messages=repository.getMessages(conversationId)
 init { viewModelScope.launch {
  runCatching { repository.syncLatestMessages(conversationId); conversationRepository.markAsRead(conversationId) }
  runCatching { realtime.observe(UUID.fromString(conversationId)).collect { runCatching { repository.syncLatestMessages(conversationId); conversationRepository.markAsRead(conversationId) } } }
 } }
 val uiState=combine(messages,draft,sending,error){items,text,isSending,messageError->
  ChatScreenUiState(conversationId,items,text,isSending,messageError)
 }.stateIn(viewModelScope,SharingStarted.WhileSubscribed(5_000),ChatScreenUiState(conversationId))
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
