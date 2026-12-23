package com.ava2lon.tapchat.ui.navigation

import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.*
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.*

import androidx.compose.material.icons.Icons
import androidx.compose.ui.graphics.vector.ImageVector

enum class Tab(
    val id: String,
    val label: String,
    val icon: ImageVector,
    val activeIcon: ImageVector? = null
) {
    Chats("chats", "Chats", Icons.Default.Chat, Icons.Default.Chat),
    Status("status", "Status", Icons.Default.CameraAlt, Icons.Default.CameraAlt),
    Communities("communities", "Communities", Icons.Default.People, Icons.Default.PeopleAlt1),
    Calls("calls", "Calls", Icons.Default.Call, Icons.Default.Call),
    Settings("settings", "Settings", Icons.Default.Settings, Icons.Default.Settings);

    companion object {
        fun all(): List<Tab> = values().toList()
    }
}
