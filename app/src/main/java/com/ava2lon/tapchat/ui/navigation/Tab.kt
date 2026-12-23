package com.ava2lon.tapchat.ui.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.ui.graphics.vector.ImageVector

enum class Tab(
    val id: String,
    val label: String,
    val icon: ImageVector,
    val activeIcon: ImageVector? = null
) {
    Chats("chats", "Chats", Icons.Default.Chat, Icons.Default.Chat),
    Status("status", "Status", Icons.Default.CameraAlt, Icons.Default.CameraAlt),
    Communities("communities", "Communities", Icons.Default.People, Icons.Default.People),
    Calls("calls", "Calls", Icons.Default.Call, Icons.Default.Call),
    Settings("settings", "Settings", Icons.Default.Settings, Icons.Default.Settings);

    companion object {
        fun all(): List<Tab> = values().toList()
    }
}
