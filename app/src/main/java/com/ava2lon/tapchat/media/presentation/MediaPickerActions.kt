package com.ava2lon.tapchat.media.presentation

import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenMultipleDocuments
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.PickMultipleVisualMedia
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.ava2lon.tapchat.media.domain.model.MediaSelection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun MediaPickerActions(
    enabled: Boolean = true,
    onPicked: (List<MediaSelection>) -> Unit,
    onError: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var expanded by remember { mutableStateOf(false) }

    fun dispatch(uris: List<Uri>) {
        if (uris.isEmpty()) return
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    uris.take(10).map { uri ->
                        runCatching {
                            context.contentResolver.takePersistableUriPermission(
                                uri,
                                Intent.FLAG_GRANT_READ_URI_PERMISSION
                            )
                        }
                        readSelection(context.contentResolver, uri)
                    }
                }
                onPicked(result)
            } catch (error: Exception) {
                onError(error.message ?: "Unable to read the selected file.")
            }
        }
    }

    val imagePicker = rememberLauncherForActivityResult(PickMultipleVisualMedia(10)) { uris ->
        dispatch(uris)
    }
    val videoPicker = rememberLauncherForActivityResult(PickVisualMedia()) { uri ->
        if (uri != null) dispatch(listOf(uri))
    }
    val documentPicker = rememberLauncherForActivityResult(OpenMultipleDocuments()) { uris ->
        dispatch(uris)
    }
    val audioPicker = rememberLauncherForActivityResult(OpenDocument()) { uri ->
        if (uri != null) dispatch(listOf(uri))
    }

    Box {
        IconButton(onClick = { expanded = true }, enabled = enabled) {
            Icon(Icons.Default.AttachFile, contentDescription = "Attach media or file")
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text("Photos") },
                leadingIcon = { Icon(Icons.Default.Image, contentDescription = null) },
                onClick = {
                    expanded = false
                    imagePicker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
                }
            )
            DropdownMenuItem(
                text = { Text("Video") },
                leadingIcon = { Icon(Icons.Default.Movie, contentDescription = null) },
                onClick = {
                    expanded = false
                    videoPicker.launch(PickVisualMediaRequest(PickVisualMedia.VideoOnly))
                }
            )
            DropdownMenuItem(
                text = { Text("Documents") },
                leadingIcon = { Icon(Icons.Default.Description, contentDescription = null) },
                onClick = {
                    expanded = false
                    documentPicker.launch(
                        arrayOf(
                            "application/pdf",
                            "text/plain",
                            "application/msword",
                            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                            "application/vnd.ms-excel",
                            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                            "application/vnd.ms-powerpoint",
                            "application/vnd.openxmlformats-officedocument.presentationml.presentation",
                            "application/zip"
                        )
                    )
                }
            )
            DropdownMenuItem(
                text = { Text("Audio file") },
                leadingIcon = { Icon(Icons.Default.AudioFile, contentDescription = null) },
                onClick = {
                    expanded = false
                    audioPicker.launch(arrayOf("audio/*"))
                }
            )
        }
    }
}

private fun readSelection(
    resolver: android.content.ContentResolver,
    uri: Uri
): MediaSelection {
    var name: String? = null
    var size = -1L
    resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
        ?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (nameIndex >= 0) name = cursor.getString(nameIndex)
                if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) size = cursor.getLong(sizeIndex)
            }
        }
    if (size <= 0L) {
        size = runCatching { resolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L }
            .getOrDefault(-1L)
    }
    val safeName = (name ?: uri.lastPathSegment ?: "attachment")
        .substringAfterLast('/')
        .substringAfterLast('\\')
        .take(255)
        .ifBlank { "attachment" }
    return MediaSelection(
        sourceUri = uri.toString(),
        displayName = safeName,
        declaredMimeType = resolver.getType(uri),
        sizeBytes = size
    )
}
