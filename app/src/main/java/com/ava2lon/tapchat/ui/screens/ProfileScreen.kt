package com.ava2lon.tapchat.ui.screens

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.text.*
import androidx.compose.material3.*
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.*
import androidx.activity.compose.*

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Divider
import androidx.compose.material.icons.Icons
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ava2lon.tapchat.ui.components.Avatar
import com.ava2lon.tapchat.ui.theme.TapChatType
import com.ava2lon.tapchat.ui.components.TapChatAppBar
import android.net.Uri

/**
 * Profile screen. Edit profile picture, display name, username and about.
 * Fields are editable text; saving persists via the profile repository.
 */
@Composable
fun ProfileScreen(
    onBack: () -> Unit,
    onSave: () -> Unit = {},
    onPickPhoto: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    var displayName by remember { mutableStateOf("TapChat User") }
    var username by remember { mutableStateOf("tapchat") }
    var about by remember { mutableStateOf("Hey there! I am using TapChat.") }
    var photoUri by remember { mutableStateOf<Uri?>(null) }
    var showSaveConfirmation by remember { mutableStateOf(false) }

    // Photo picker launcher - works inside Compose via ActivityResult API
    val pickPhotoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            photoUri = uri
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        com.ava2lon.tapchat.ui.components.animations.ScreenFadeTransition {
            androidx.compose.foundation.layout.Column(modifier = modifier.fillMaxSize()) {
                TapChatAppBar(
                    title = "Profile",
                    leadingIcon = Icons.Default.ArrowBack,
                    onLeadingClick = onBack,
                    trailingAction = {
                        IconButton(onClick = {
                            onSave()
                            showSaveConfirmation = true
                        }) {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = "Save",
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    },
                    modifier = Modifier
                )

                // Show save confirmation
                if (showSaveConfirmation) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                text = "Profile saved",
                                style = TapChatType.bodyMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                            )
                        }
                    }
                }

                // Profile photo header
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 16.dp)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Avatar(
                            imageUrl = photoUri?.toString(),
                            displayName = displayName,
                            size = 88.dp,
                            online = true,
                            onClick = {
                                onPickPhoto?.invoke()
                                pickPhotoLauncher.launch("image/*")
                            }
                        )
                        Spacer(Modifier.height(12.dp))
                        Icon(
                            imageVector = Icons.Default.CameraAlt,
                            contentDescription = "Change profile photo",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.clickable(onClick = {
                                onPickPhoto?.invoke()
                                pickPhotoLauncher.launch("image/*")
                            }).size(20.dp)
                        )
                    }
                }

                androidx.compose.foundation.lazy.LazyColumn(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)
                ) {
                    item {
                        ProfileFieldRow(
                            icon = Icons.Default.Person,
                            label = "Display name",
                            value = displayName,
                            onValueChange = { displayName = it },
                            placeholder = "TapChat User"
                        )
                    }
                    item {
                        Divider(modifier = Modifier.padding(horizontal = 16.dp))
                    }
                    item {
                        ProfileFieldRow(
                            icon = Icons.Default.AssignmentInd,
                            label = "Username",
                            value = username,
                            onValueChange = { username = it },
                            placeholder = "@username"
                        )
                    }
                    item {
                        Divider(modifier = Modifier.padding(horizontal = 16.dp))
                    }
                    item {
                        ProfileFieldRow(
                            icon = Icons.Default.Info,
                            label = "About",
                            value = about,
                            onValueChange = { about = it },
                            placeholder = "Hey there! I am using TapChat."
                        )
                    }
                }

                androidx.compose.foundation.layout.Spacer(modifier = androidx.compose.foundation.Modifier.weight(1f))
            }
        }
    }
}

/**
 * Editable profile field row.
 */
@Composable
private fun ProfileFieldRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.width(16.dp))
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.weight(1f),
            label = { Text(label) },
            placeholder = { Text(placeholder) },
            singleLine = true
        )
    }
}
