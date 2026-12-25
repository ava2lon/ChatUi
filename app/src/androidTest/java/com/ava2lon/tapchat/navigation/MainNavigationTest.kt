package com.ava2lon.tapchat.navigation

import androidx.compose.ui.test.assertExists
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import com.ava2lon.tapchat.MainActivity
import org.junit.Rule
import org.junit.Test

class MainNavigationTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun mainTabsAreVisibleAndSettingsCanBeOpened() {
        composeRule.onNodeWithText("TapChat").assertExists()
        composeRule.onNodeWithText("Chats").assertExists()
        composeRule.onNodeWithText("Updates").assertExists()
        composeRule.onNodeWithText("Communities").assertExists()
        composeRule.onNodeWithText("Calls").assertExists()

        composeRule.onNodeWithContentDescription("Settings").performClick()
        composeRule.onNodeWithText("Appearance").assertExists()
    }
}
