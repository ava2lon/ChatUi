package com.ava2lon.tapchat.navigation

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.hilt.navigation.compose.LocalViewModelStoreOwner
import com.ava2lon.tapchat.R
import com.ava2lon.tapchat.core.theme.TapChatTheme
import com.ava2lon.tapchat.feature.chats.ChatsScreenContent
import org.junit.Rule
import org.junit.Test

class MainNavigationTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<com.ava2lon.tapchat.MainActivity>()

    @Test
    fun `chats screen should render empty state`() {
        composeRule.setContent {
            TapChatTheme {
                ChatsScreenContent(
                    modifier = androidx.compose.ui.Modifier.fillMaxSize(),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)
                )
            }
        }
        composeRule.onNodeWithText("No chats yet").assertExists()
    }
}
