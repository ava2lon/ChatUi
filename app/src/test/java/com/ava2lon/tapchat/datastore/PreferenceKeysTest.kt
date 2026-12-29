package com.ava2lon.tapchat.datastore

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PreferenceKeysTest {

    @Test
    fun `preference keys should be non-empty and unique`() {
        assertThat(PreferenceKeys.THEME).isNotEmpty()
        assertThat(PreferenceKeys.NOTIFICATIONS_ENABLED).isNotEmpty()
        assertThat(PreferenceKeys.PRIVACY_READ_RECEIPTS).isNotEmpty()
        assertThat(PreferenceKeys.LAST_NAV_DESTINATION).isNotEmpty()
        assertThat(PreferenceKeys.THEME).isNotEqualTo(PreferenceKeys.NOTIFICATIONS_ENABLED)
        assertThat(PreferenceKeys.THEME).isNotEqualTo(PreferenceKeys.PRIVACY_READ_RECEIPTS)
        assertThat(PreferenceKeys.THEME).isNotEqualTo(PreferenceKeys.LAST_NAV_DESTINATION)
        assertThat(PreferenceKeys.NOTIFICATIONS_ENABLED).isNotEqualTo(PreferenceKeys.PRIVACY_READ_RECEIPTS)
    }
}
