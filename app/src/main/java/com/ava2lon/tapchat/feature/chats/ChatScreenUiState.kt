package com.ava2lon.tapchat.feature.chats

import com.ava2lon.tapchat.domain.model.MessageModel
import com.ava2lon.tapchat.domain.model.MessageReactionSummary
import com.ava2lon.tapchat.media.domain.model.MediaSelection
import com.ava2lon.tapchat.media.domain.model.MediaAttachment
import com.ava2lon.tapchat.media.domain.model.MediaTransferProgress
import com.ava2lon.tapchat.media.domain.repository.PlaybackState
import com.ava2lon.tapchat.media.domain.repository.VoiceRecordingState
import java.util.UUID

data class ChatScreenUiState(
    val conversationId: String = "",
    val messages: List<MessageModel> = emptyList(),
    val draft: String = "",
    val isSending: Boolean = false,
    val error: String? = null,
    val isLoadingOlder: Boolean = false,
    val isOtherUserTyping: Boolean = false,
    val isOtherUserOnline: Boolean = false,
    val isGroup: Boolean = false,
    val reactions: Map<UUID, MessageReactionSummary> = emptyMap(),
    val selectedMedia: List<MediaSelection> = emptyList(),
    val attachments: Map<UUID, List<MediaAttachment>> = emptyMap(),
    val downloadProgress: Map<UUID, MediaTransferProgress> = emptyMap(),
    val playback: PlaybackState = PlaybackState(),
    val voiceRecording: VoiceRecordingState = VoiceRecordingState(),
    val activeCallId: String? = null,
    val callError: String? = null
)
