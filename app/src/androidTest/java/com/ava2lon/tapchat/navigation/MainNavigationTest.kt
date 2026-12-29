package com.ava2lon.tapchat.navigation

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.ava2lon.tapchat.MainActivity
import org.junit.Rule
import org.junit.Test

class MainNavigationTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun unauthenticatedUserIsRequiredToSignIn() {
        composeRule.waitUntil(timeoutMillis = 15_000) {
            composeRule.onAllNodesWithText("Sign in to continue")
                .fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.onNodeWithText("TapChat").assertIsDisplayed()
        composeRule.onNodeWithText("Sign in to continue").assertIsDisplayed()
        composeRule.onNodeWithText("Email address").assertIsDisplayed()
        composeRule.onNodeWithText("Password").assertIsDisplayed()
        composeRule.onNodeWithText("Create a new account").assertIsDisplayed()
    }

    @Test
    fun registrationAndPasswordRecoveryAreAccessible() {
        composeRule.waitUntil(timeoutMillis = 15_000) {
            composeRule.onAllNodesWithText("Create a new account")
                .fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.onNodeWithText("Create a new account").performClick()
        composeRule.onNodeWithText("Create your TapChat account").assertIsDisplayed()
        composeRule.onNodeWithText("Display name").assertIsDisplayed()
        composeRule.onNodeWithText("Back to sign in").performClick()

        composeRule.onNodeWithText("Forgot password?").performClick()
        composeRule.onNodeWithText("Reset your password").assertIsDisplayed()
        composeRule.onNodeWithText("Send reset email").assertIsDisplayed()
    }
}
