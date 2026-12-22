package com.ava2lon.tapchat.ui.navigation

import androidx.compose.material.icons.filled.*

/**
 * Main destination tabs. Order matches the bottom navigation bar.
 */
enum class Tab(val id: String, val label: String, val icon: androidx.compose.ui.graphics.vector.ImageVector) {
    Chats("chats", "Chats", androidx.compose.material.icons.Icons.Default.Chat),
    Updates("updates", "Updates", androidx.compose.material.icons.Icons.Default.CameraAlt),
    Communities("communities", "Communities", androidx.compose.material.icons.Icons.Default.People),
    Calls("calls", "Calls", androidx.compose.material.icons.Icons.Default.Call),
    Settings("settings", "Settings", androidx.compose.material.icons.Icons.Default.Settings);

    companion object {
        fun all(): List<Tab> = values().toList()
    }
}
