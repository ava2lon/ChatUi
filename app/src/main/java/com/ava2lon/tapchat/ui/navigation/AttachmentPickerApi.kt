package com.ava2lon.tapchat.ui.navigation

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.unit.*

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
