package com.ava2lon.tapchat.ui.navigation

import android.net.Uri

/**
 * API surface for the attachment picker. MainActivity owns the Android
 * ActivityResultLaunchers; ConversationScreen triggers them and receives the
 * picked Uri back to queue as an attachment.
 */
data class AttachmentPickerApi(
    val pickImage: () -> Unit,
    val pickCamera: () -> Unit,
    val pickDocument: () -> Unit,
    val pickAudio: () -> Unit,
    val pickLocation: () -> Unit,
    val pickContact: () -> Unit,
    val onAttachmentPicked: (uri: Uri) -> Unit
)
