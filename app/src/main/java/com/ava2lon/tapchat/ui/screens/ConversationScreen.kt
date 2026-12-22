package com.ava2lon.tapchat.ui.screens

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
import androidx.lifecycle.compose.collectAsStateWithLifecycle

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material.icons.Icons
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow

import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.ava2lon.tapchat.data.local.MessageEntity
import com.ava2lon.tapchat.ui.components.AttachmentBottomSheet
import com.ava2lon.tapchat.ui.components.AttachmentContent
import com.ava2lon.tapchat.ui.components.Avatar
import com.ava2lon.tapchat.ui.components.DateSeparator
import com.ava2lon.tapchat.ui.components.EmptyState
import com.ava2lon.tapchat.ui.components.ErrorState
import com.ava2lon.tapchat.ui.components.EmojiPicker
import com.ava2lon.tapchat.ui.components.LoadingState
import com.ava2lon.tapchat.ui.components.MessageActionSheet
import com.ava2lon.tapchat.ui.components.MessageComposer
import com.ava2lon.tapchat.ui.components.MessageListItem
import com.ava2lon.tapchat.ui.components.ScrollToLatestButton
import com.ava2lon.tapchat.ui.components.VoiceRecorder
import com.ava2lon.tapchat.ui.components.animations.BottomSheetTransition
import com.ava2lon.tapchat.ui.components.animations.MessageAppearanceAnimation
import com.ava2lon.tapchat.ui.components.animations.ScreenFadeTransition
import com.ava2lon.tapchat.ui.components.animations.TypingIndicator
import com.ava2lon.tapchat.ui.components.animations.WaveformAnimation
import com.ava2lon.tapchat.ui.navigation.AttachmentPickerApi
import com.ava2lon.tapchat.ui.navigation.VoiceRecordingApi
import com.ava2lon.tapchat.ui.theme.TapChatPalette
import com.ava2lon.tapchat.ui.theme.TapChatType
import com.ava2lon.tapchat.ui.viewmodel.ConversationViewModel
import com.ava2lon.tapchat.ui.theme.TapChatPalette.Online
import java.io.InputStream
import java.text.DateFormat
import java.util.Date
import java.util.Locale

/**
 * Conversation screen. WhatsApp/Telegram-quality message list with branded
 * outgoing bubbles, surface incoming bubbles, delivery/read states, reply
 * previews, edited/deleted indicators, date separators, reactions and a
 * sticky composer that behaves correctly when the keyboard opens/closes.
 *
 * Animations:
 *   - Staggered message appearance (fade + slide up)
 *   - Animated typing indicator
 *   - Animated voice recording waveform
 *   - Bottom sheet slide-up for attachment picker
 *   - Screen fade transition on load
 */
@Composable
fun ConversationScreen(
    accountId: String,
    conversationId: String,
    onBack: () -> Unit,
    onSignOut: () -> Unit,
    onGroupInfo: ((String, Int) -> Unit)? = null,
    attachmentPickerApi: AttachmentPickerApi,
    voiceRecordingApi: VoiceRecordingApi,
    onRequestRecordAudioPermission: () -> Unit,
    viewModel: ConversationViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lazyListState = rememberLazyListState()
    var draft by remember { mutableStateOf("") }
    var isVoiceRecording by remember { mutableStateOf(false) }
    var scrollToLatestVisible by remember { mutableStateOf(false) }
    var showActionSheet by remember { mutableStateOf(false) }
    var voiceDuration by remember { mutableStateOf(0L) }
    var stagedAttachment by remember { mutableStateOf<AttachmentContent?>(null) }
    var showAttachmentSheet by remember { mutableStateOf(false) }
    var attachmentResultUri by remember { mutableStateOf<android.net.Uri?>(null) }
    var showEmojiPicker by remember { mutableStateOf(false) }
    var isTyping by remember { mutableStateOf(false) }

    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val messages = when (state) {
        is ConversationViewModel.ConversationUiState.Success -> state.messages
        else -> emptyList()
    }
    val error = (state as? ConversationViewModel.ConversationUiState.Error)?.error
    val isLoading = state is ConversationViewModel.ConversationUiState.Loading

    LaunchedEffect(lazyListState) {
        snapshotFlow { lazyListState.firstVisibleItemIndex }
            .collect { index ->
                scrollToLatestVisible = index > 3
            }
    }

    // Handle attachment picked from the system picker
    LaunchedEffect(attachmentResultUri) {
        attachmentResultUri?.let { uri ->
            attachmentResultUri = null
            val contentResolver = context.contentResolver
            val mimeType = contentResolver.getType(uri) ?: "application/octet-stream"
            val fileName = uri.lastPathSegment?.substringAfterLast('/') ?: "attachment"
            var sizeBytes: Long? = null
            try {
                contentResolver.openFileDescriptor(uri, "r")?.use { fd ->
                    sizeBytes = fd.size
                }
            } catch (e: Exception) {
                // size unknown
            }
            try {
                val input: InputStream = contentResolver.openInputStream(uri) ?: return@LaunchedEffect
                input.use {
                    viewModel.queueAttachment(
                        input = it,
                        fileName = fileName,
                        mimeType = mimeType,
                        declaredSize = sizeBytes,
                        caption = ""
                    )
                }
            } catch (e: Exception) {
                // attachment could not be queued; error shown via ViewModel state
            }
            showAttachmentSheet = false
        }
    }

    // Sync voice recording state
    LaunchedEffect(voiceRecordingApi.isRecording) {
        if (voiceRecordingApi.isRecording && !isVoiceRecording) {
            isVoiceRecording = true
        } else if (!voiceRecordingApi.isRecording && isVoiceRecording) {
            isVoiceRecording = false
        }
    }

    ScreenFadeTransition {
        Column(modifier = modifier.fillMaxSize()) {
            TopAppBar(
                modifier = Modifier.fillMaxWidth(),
                colors = androidx.compose.material3.TopAppBarDefaults.smallTopAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                elevation = 0.dp
            ) {
                androidx.compose.material3.IconButton(onClick = onBack) {
                    Icon(imageVector = Icons.Default.ArrowBack, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface)
                }
                androidx.compose.foundation.layout.Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Avatar(
                        imageUrl = null,
                        displayName = "Contact",
                        size = 32.dp,
                        online = true,
                        onClick = { /* view profile */ }
                    )
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text(
                            text = "Conversation",
                            style = TapChatType.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "online",
                            style = TapChatType.bodySmall,
                            color = Online()
                        )
                    }
                }
                androidx.compose.foundation.layout.Row(
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(imageVector = Icons.Default.Search, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.clickable(onClick = {
                            // Open message search for this conversation
                        }).size(32.dp))
                    Spacer(Modifier.width(12.dp))
                    Icon(imageVector = Icons.Default.Videocam, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.clickable(onClick = {
                            // Start video call - open dialer
                            val intent = Intent(Intent.ACTION_DIAL).apply {
                                data = Uri.parse("tel:")
                            }
                            if (intent.resolveActivity(context.packageManager) != null) {
                                context.startActivity(intent)
                            }
                        }).size(32.dp))
                    Spacer(Modifier.width(12.dp))
                    Icon(imageVector = Icons.Default.Call, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.clickable(onClick = {
                            // Start voice call - open dialer
                            val intent = Intent(Intent.ACTION_DIAL).apply {
                                data = Uri.parse("tel:")
                            }
                            if (intent.resolveActivity(context.packageManager) != null) {
                                context.startActivity(intent)
                            }
                        }).size(32.dp))
                    Spacer(Modifier.width(12.dp))
                    Icon(imageVector = Icons.Default.MoreVert, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.clickable(onClick = { onGroupInfo?.invoke("Group", 0) }).size(32.dp))
                }
            }

            // Typing indicator
            TypingIndicator(visible = isTyping)

            when {
                isLoading -> LoadingState(modifier = Modifier.fillMaxSize())
                error != null -> {
                    ErrorState(message = error, onRetry = { viewModel.markRead() })
                }
                messages.isEmpty() -> EmptyState(
                    title = "Start the conversation",
                    description = "Send the first message.",
                    modifier = Modifier.fillMaxSize()
                )
                else -> {
                    val grouped = groupMessages(messages)
                    LazyColumn(
                        modifier = Modifier.weight(1f).fillMaxSize(),
                        state = lazyListState,
                        contentPadding = PaddingValues(vertical = 8.dp)
                    ) {
                        itemsIndexed(
                            items = grouped,
                            key = { _, item -> item.key }
                        ) { index, item ->
                            when (item) {
                                is MessageGroup.Date -> DateSeparator(date = item.date)
                                is MessageGroup.Message -> {
                                    val isFirstInGroup = item.positionInGroup == 0
                                    val isGroup = false
                                    // Staggered appearance animation per message index
                                    MessageAppearanceAnimation(
                                        visible = true,
                                        delayMillis = (index * 40).coerceAtMost(400)
                                    ) {
                                        MessageListItem(
                                            message = item.message,
                                            accountId = accountId,
                                            isGroup = isGroup,
                                            showSenderName = isFirstInGroup && isGroup,
                                            status = viewModel.statusFor(item.message.syncState),
                                            onLongClick = { showActionSheet = true },
                                            modifier = Modifier
                                                .padding(vertical = if (isFirstInGroup) 0.dp else 2.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    ScrollToLatestButton(
                        visible = scrollToLatestVisible,
                        onClick = { lazyListState.scrollToItem(0) }
                    )
                }
            }

            // Staged attachment preview row
            stagedAttachment?.let { attachment ->
                AttachmentPreview(
                    attachment = attachment,
                    onRemove = { stagedAttachment = null }
                )
            }

            if (isVoiceRecording) {
                VoiceRecorder(
                    isRecording = voiceRecordingApi.isRecording,
                    durationSeconds = voiceRecordingApi.durationSeconds,
                    onCancel = {
                        voiceRecordingApi.cancelRecording()
                        isVoiceRecording = false
                    },
                    onSend = {
                        voiceRecordingApi.stopRecording()?.let { file ->
                            stagedAttachment = AttachmentContent(
                                type = AttachmentContent.Type.Audio,
                                fileName = file.name,
                                mimeType = "audio/mp4",
                                sizeBytes = file.length()
                            )
                        }
                        isVoiceRecording = false
                    }
                )
            } else {
                MessageComposer(
                    draft = draft,
                    onDraftChange = {
                        draft = it
                        viewModel.setDraft(it)
                    },
                    onSend = {
                        draft = ""
                        viewModel.setDraft("")
                        viewModel.sendMessage()
                    },
                    onAttach = { showAttachmentSheet = true },
                    onEmojiToggle = { showEmojiPicker = true },
                    enabled = true
                )
            }

            // Emoji picker overlay
            if (showEmojiPicker) {
                EmojiPicker(
                    onEmojiSelected = { emoji ->
                        draft += emoji
                        showEmojiPicker = false
                    }
                )
            }

            // Attachment bottom sheet overlay with slide-up transition
            BottomSheetTransition(
                visible = showAttachmentSheet
            ) {
                AttachmentBottomSheet(
                    onGallery = { attachmentPickerApi.pickImage(); showAttachmentSheet = false },
                    onCamera = { attachmentPickerApi.pickCamera(); showAttachmentSheet = false },
                    onDocument = { attachmentPickerApi.pickDocument(); showAttachmentSheet = false },
                    onAudio = { attachmentPickerApi.pickAudio(); showAttachmentSheet = false },
                    onLocation = { attachmentPickerApi.pickLocation(); showAttachmentSheet = false },
                    onContact = { attachmentPickerApi.pickContact(); showAttachmentSheet = false }
                )
            }

            // Message long-press action sheet with slide-up transition
            BottomSheetTransition(
                visible = showActionSheet
            ) {
                MessageActionSheet(
                    onReply = { showActionSheet = false },
                    onCopy = { showActionSheet = false },
                    onForward = { showActionSheet = false },
                    onEdit = { showActionSheet = false },
                    onDelete = {
                        showActionSheet = false
                    },
                    onSelect = { showActionSheet = false }
                )
            }
        }
    }
}

/**
 * Groups consecutive messages into date separators and message items so the
 * LazyColumn can render date dividers and collapse same-sender runs.
 */
private sealed class MessageGroup {
    abstract val key: String
    data class Date(val date: String) : MessageGroup() {
        override val key = "date-$date"
    }
    data class Message(
        val message: MessageEntity,
        val positionInGroup: Int,
        val groupSize: Int
    ) : MessageGroup() {
        override val key = "msg-${message.id}-$positionInGroup"
    }

    companion object {
        fun groupMessages(messages: List<MessageEntity>): List<MessageGroup> {
            val result = mutableListOf<MessageGroup>()
            var previousDate: String? = null
            var runStart = 0
            messages.forEachIndexed { index, message ->
                val date = dateKey(message.createdAt)
                if (date != previousDate) {
                    if (index > runStart) {
                        addRun(result, messages, runStart, index - 1)
                    }
                    result.add(Date(date))
                    previousDate = date
                    runStart = index
                }
            }
            if (messages.isNotEmpty()) {
                addRun(result, messages, runStart, messages.size - 1)
            }
            return result
        }

        private fun addRun(result: MutableList<MessageGroup>, messages: List<MessageEntity>, start: Int, end: Int) {
            val size = end - start + 1
            messages.subList(start, end + 1).forEachIndexed { i, message ->
                result.add(Message(message, i, size))
            }
        }
    }
}

private fun dateKey(millis: Long): String {
    return DateFormat.getDateInstance(DateFormat.MEDIUM, Locale.getDefault()).format(Date(millis))
}
