package com.ava2lon.tapchat.core.theme

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ThemeTest {

    @Test
    fun `tapchat colors should have brand and semantic colors`() {
        assertThat(TapChatColors.Brand).isNotNull()
        assertThat(TapChatColors.Success).isNotNull()
        assertThat(TapChatColors.Warning).isNotNull()
        assertThat(TapChatColors.Error).isNotNull()
    }
}
