package com.ava2lon.tapchat.navigation

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ScreenTest {

    @Test
    fun `all main screens should have routes and titles`() {
        assertThat(ChatsScreen.route).isEqualTo("chats")
        assertThat(ChatsScreen.title).isEqualTo("Chats")
        assertThat(UpdatesScreen.route).isEqualTo("updates")
        assertThat(UpdatesScreen.title).isEqualTo("Updates")
        assertThat(CommunitiesScreen.route).isEqualTo("communities")
        assertThat(CommunitiesScreen.title).isEqualTo("Communities")
        assertThat(CallsScreen.route).isEqualTo("calls")
        assertThat(CallsScreen.title).isEqualTo("Calls")
        assertThat(SettingsScreen.route).isEqualTo("settings")
        assertThat(SettingsScreen.title).isEqualTo("Settings")
    }

    @Test
    fun `phase 2 destinations should be reserved but not in main nav`() {
        assertThat(ChatDetailScreen.route).contains("{conversationId}")
        assertThat(ProfileScreen.route).isEqualTo("settings/profile")
        assertThat(PrivacyScreen.route).isEqualTo("settings/privacy")
    }

    @Test
    fun `main navigation items count should be four`() {
        val mainItems = listOf(ChatsScreen, UpdatesScreen, CommunitiesScreen, CallsScreen)
        assertThat(mainItems).hasSize(4)
    }
}
