package com.ava2lon.tapchat.navigation

import androidx.compose.ui.test.assertExists
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.ava2lon.tapchat.MainActivity
import org.junit.Rule
import org.junit.Test

class MainNavigationTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun mainTabsAndEmptyStatesRender() {
        composeRule.onNodeWithText("TapChat").assertExists()
        composeRule.onNodeWithText("Chats").assertExists()
        composeRule.onNodeWithText("Updates").assertExists()
        composeRule.onNodeWithText("Communities").assertExists()
        composeRule.onNodeWithText("Calls").assertExists()
        composeRule.onNodeWithText("No chats yet").assertExists()

        composeRule.onNodeWithText("Updates").performClick()
        composeRule.onNodeWithText("No recent updates").assertExists()
        composeRule.onNodeWithText("Communities").performClick()
        composeRule.onNodeWithText("No communities yet").assertExists()
        composeRule.onNodeWithText("Calls").performClick()
        composeRule.onNodeWithText("No call history").assertExists()
    }

    @Test
    fun settingsIsReachableFromOverflowMenu() {
        composeRule.onNodeWithContentDescription("More options").performClick()
        composeRule.onNodeWithText("Settings").performClick()
        composeRule.onNodeWithText("Appearance").assertExists()
    }
}
