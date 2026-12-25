package com.ava2lon.tapchat.navigation

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.icons.filled.Chat
import androidx.compose.material3.icons.filled.News
import androidx.compose.material3.icons.filled.People
import androidx.compose.material3.icons.filled.Call
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.navArgument
import androidx.navigation.compose.rememberNavController
import com.ava2lon.tapchat.R
import com.ava2lon.tapchat.core.theme.TapChatTheme
import com.ava2lon.tapchat.feature.chats.ChatsScreenContent
import com.ava2lon.tapchat.feature.updates.UpdatesScreenContent
import com.ava2lon.tapchat.feature.communities.CommunitiesScreenContent
import com.ava2lon.tapchat.feature.calls.CallsScreenContent
import com.ava2lon.tapchat.feature.settings.SettingsScreenContent
import com.ava2lon.tapchat.feature.placeholder.PlaceholderScreenContent
import androidx.compose.material3.IconButton
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.TopAppBar

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TapChatNavGraph(
    snackbarHostState: SnackbarHostState,
    contentPadding: androidx.compose.foundation.layout.PaddingValues
) {
    val navController = rememberNavController()
    TapChatTheme {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            Scaffold(
                modifier = Modifier.fillMaxSize(),
                bottomNavigation = {
                    TapChatBottomNav(
                        navController = navController,
                        currentRoute = currentRoute(navController),
                        onNavigate = { screen ->
                            navController.navigate(screen.route) {
                                popUpTo(ChatsScreen.route) { inclusive = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        }
                    )
                },
                containerColor = MaterialTheme.colorScheme.background,
                contentPadding = contentPadding
            ) { innerPadding ->
                NavHost(
                    navController = navController,
                    startDestination = ChatsScreen.route,
                    Modifier.padding(innerPadding)
                ) {
                    composable(ChatsScreen.route) { ChatsScreenContent() }
                    composable(UpdatesScreen.route) { UpdatesScreenContent() }
                    composable(CommunitiesScreen.route) { CommunitiesScreenContent() }
                    composable(CallsScreen.route) { CallsScreenContent() }
                    composable(SettingsScreen.route) { SettingsScreenContent() }
                    composable(
                        route = ChatDetailScreen.route,
                        arguments = listOf(navArgument("conversationId") { type = androidx.navigation.NavType.StringType })
                    ) { backStackEntry ->
                        val conversationId = backStackEntry.arguments?.getString("conversationId")
                        PlaceholderScreenContent(
                            title = "Conversation",
                            subtitle = "Conversation detail ($conversationId) - Phase 2"
                        )
                    }
                    composable(ProfileScreen.route) {
                        PlaceholderScreenContent(title = ProfileScreen.title, subtitle = "Profile (Phase 2)")
                    }
                    composable(PrivacyScreen.route) {
                        PlaceholderScreenContent(title = PrivacyScreen.title, subtitle = "Privacy (Phase 2)")
                    }
                }
            }
        }
    }
}

private fun currentRoute(controller: NavHostController): String =
    controller.currentBackStackEntryAsState().value.destination?.route ?: ChatsScreen.route

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TapChatBottomNav(
    navController: NavHostController,
    currentRoute: String,
    onNavigate: (Screen) -> Unit
) {
    NavigationBar {
        items().forEach { screen ->
            val selected = currentRoute == screen.route
            NavigationBarItem(
                icon = { Icon(imageVector = iconFor(screen), contentDescription = null) },
                label = { Text(text = screen.title) },
                selected = selected,
                onClick = { onNavigate(screen) },
                alwaysShowLabel = true
            )
        }
    }
}

private fun items(): List<Screen> =
    listOf(ChatsScreen, UpdatesScreen, CommunitiesScreen, CallsScreen)

private fun iconFor(screen: Screen): androidx.compose.ui.vectordrawable.ImageVector =
    when (screen.route) {
        ChatsScreen.route -> Chat
        UpdatesScreen.route -> News
        CommunitiesScreen.route -> People
        CallsScreen.route -> Call
        else -> Chat
    }
