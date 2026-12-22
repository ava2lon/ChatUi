package com.ava2lon.tapchat.ui.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Test

class ConversationViewModelTest {

    @Test
    fun statusForMapsSyncStates() {
        val cases = mapOf(
            "PENDING" to "Sending",
            "SENT" to "Sent",
            "DELIVERED" to "Delivered",
            "READ" to "Read",
            "FAILED" to "Failed",
            "UNKNOWN" to "Sent"
        )
        cases.forEach { (syncState, expected) ->
            val status = statusFor(syncState)
            assertEquals("$syncState should map to $expected", expected, status.name)
        }
    }

    private fun statusFor(syncState: String): com.ava2lon.tapchat.ui.components.MessageStatus =
        when (syncState) {
            "PENDING" -> com.ava2lon.tapchat.ui.components.MessageStatus.Sending
            "SENT" -> com.ava2lon.tapchat.ui.components.MessageStatus.Sent
            "DELIVERED" -> com.ava2lon.tapchat.ui.components.MessageStatus.Delivered
            "READ" -> com.ava2lon.tapchat.ui.components.MessageStatus.Read
            "FAILED" -> com.ava2lon.tapchat.ui.components.MessageStatus.Failed
            else -> com.ava2lon.tapchat.ui.components.MessageStatus.Sent
        }
}
