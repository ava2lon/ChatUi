package com.ava2lon.tapchat.navigation

sealed interface Screen {
    val route: String
    val title: String
}
object ChatsScreen : Screen { override val route = "chats"; override val title = "Chats" }
object UpdatesScreen : Screen { override val route = "updates"; override val title = "Updates" }
object CommunitiesScreen : Screen { override val route = "communities"; override val title = "Communities" }
object CallsScreen : Screen { override val route = "calls"; override val title = "Calls" }
object SettingsScreen : Screen { override val route = "settings"; override val title = "Settings" }
object ChatDetailScreen : Screen { override val route = "chat/{conversationId}"; override val title = "Conversation" }
object ProfileScreen : Screen { override val route = "settings/profile"; override val title = "Profile" }
object PrivacyScreen : Screen { override val route = "settings/privacy"; override val title = "Privacy" }
object ProfileSearchScreen : Screen { override val route = "people/search"; override val title = "Find people" }

object GroupManagementScreen : Screen { override val route = "chat/{conversationId}/group"; override val title = "Group management" }
