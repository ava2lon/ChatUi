package com.ava2lon.tapchat.ui.navigation

import java.io.File

/**
 * API surface for voice recording. MainActivity owns the MediaRecorder via
 * AudioRecorder; ConversationScreen triggers start/stop and receives the
 * recorded file to queue as an audio attachment.
 */
data class VoiceRecordingApi(
    val startRecording: () -> Boolean,
    val stopRecording: () -> File?,
    val cancelRecording: () -> Unit,
    val isRecording: Boolean,
    val recordedFile: File?,
    val durationSeconds: Long
)
