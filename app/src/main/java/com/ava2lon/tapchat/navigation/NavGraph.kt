package com.ava2lon.tapchat.navigation

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Update
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.ava2lon.tapchat.feature.auth.AuthViewModel
import com.ava2lon.tapchat.feature.calls.CallsScreenContent
import com.ava2lon.tapchat.feature.chats.ChatsScreenContent
import com.ava2lon.tapchat.feature.communities.CommunitiesScreenContent
import com.ava2lon.tapchat.feature.profile.ProfileScreenContent
import com.ava2lon.tapchat.feature.profile.ProfileSearchScreenContent
import com.ava2lon.tapchat.feature.settings.SettingsScreenContent
import com.ava2lon.tapchat.feature.updates.UpdatesScreenContent

private val mainScreens = listOf(ChatsScreen, UpdatesScreen, CommunitiesScreen, CallsScreen)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TapChatNavGraph(modifier: Modifier = Modifier) {
    val navController = rememberNavController()
    val authViewModel: AuthViewModel = hiltViewModel()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: ChatsScreen.route
    var overflowExpanded by remember { mutableStateOf(false) }

    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("TapChat") },
                actions = {
                    IconButton(onClick = {
                        navController.navigate(ProfileSearchScreen.route) { launchSingleTop = true }
                    }) {
                        Icon(Icons.Filled.Search, contentDescription = "Find people")
                    }
                    IconButton(onClick = {}, enabled = false) {
                        Icon(Icons.Filled.CameraAlt, contentDescription = "Camera unavailable")
                    }
                    IconButton(onClick = { overflowExpanded = true }) {
                        Icon(Icons.Filled.MoreVert, contentDescription = "More options")
                    }
                    DropdownMenu(expanded = overflowExpanded, onDismissRequest = { overflowExpanded = false }) {
                        DropdownMenuItem(
                            text = { Text("Settings") },
                            onClick = {
                                overflowExpanded = false
                                navController.navigate(SettingsScreen.route) { launchSingleTop = true }
                            }
                        )
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar {
                mainScreens.forEach { screen ->
                    NavigationBarItem(
                        selected = currentRoute == screen.route,
                        onClick = {
                            navController.navigate(screen.route) {
                                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = {
                            Icon(
                                imageVector = when (screen) {
                                    ChatsScreen -> Icons.AutoMirrored.Filled.Chat
                                    UpdatesScreen -> Icons.Filled.Update
                                    CommunitiesScreen -> Icons.Filled.Groups
                                    CallsScreen -> Icons.Filled.Call
                                    else -> Icons.AutoMirrored.Filled.Chat
                                },
                                contentDescription = screen.title
                            )
                        },
                        label = { Text(screen.title) }
                    )
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = ChatsScreen.route,
            modifier = Modifier.padding(innerPadding)
        ) {
            composable(ChatsScreen.route) { ChatsScreenContent() }
            composable(UpdatesScreen.route) { UpdatesScreenContent() }
            composable(CommunitiesScreen.route) { CommunitiesScreenContent() }
            composable(CallsScreen.route) { CallsScreenContent() }
            composable(SettingsScreen.route) {
                SettingsScreenContent(
                    onProfileClick = { navController.navigate(ProfileScreen.route) },
                    onSignOut = authViewModel::signOut
                )
            }
            composable(ProfileScreen.route) { ProfileScreenContent(onBack = { navController.popBackStack() }) }
            composable(ProfileSearchScreen.route) { ProfileSearchScreenContent(onBack = { navController.popBackStack() }) }
        }
    }
}
