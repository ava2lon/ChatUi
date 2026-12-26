package com.ava2lon.tapchat.navigation

import androidx.compose.ui.test.assertIsDisplayed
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
        composeRule.onNodeWithText("TapChat").assertIsDisplayed()
        composeRule.onNodeWithText("Chats").assertIsDisplayed()
        composeRule.onNodeWithText("Updates").assertIsDisplayed()
        composeRule.onNodeWithText("Communities").assertIsDisplayed()
        composeRule.onNodeWithText("Calls").assertIsDisplayed()
        composeRule.onNodeWithText("No chats yet").assertIsDisplayed()

        composeRule.onNodeWithText("Updates").performClick()
        composeRule.onNodeWithText("No recent updates").assertIsDisplayed()
        composeRule.onNodeWithText("Communities").performClick()
        composeRule.onNodeWithText("No communities yet").assertIsDisplayed()
        composeRule.onNodeWithText("Calls").performClick()
        composeRule.onNodeWithText("No call history").assertIsDisplayed()
    }

    @Test
    fun settingsIsReachableFromOverflowMenu() {
        composeRule.onNodeWithContentDescription("More options").performClick()
        composeRule.onNodeWithText("Settings").performClick()
        composeRule.onNodeWithText("Appearance").assertIsDisplayed()
    }
}
