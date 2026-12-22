package com.ava2lon.tapchat.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import java.util.UUID
import org.junit.Test

class AttachmentValidationTest {
    @Test
    fun mapsEverySupportedMimeTypeToStableExtension() {
        val expected = mapOf(
            "image/jpeg" to "jpg",
            "image/png" to "png",
            "image/webp" to "webp",
            "image/gif" to "gif",
            "video/mp4" to "mp4",
            "video/quicktime" to "mov",
            "video/webm" to "webm",
            "audio/mpeg" to "mp3",
            "audio/mp4" to "m4a",
            "audio/aac" to "aac",
            "audio/ogg" to "ogg",
            "audio/wav" to "wav",
            "audio/webm" to "webm",
            "application/pdf" to "pdf",
            "text/plain" to "txt",
            "application/msword" to "doc",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document" to "docx",
            "application/vnd.ms-excel" to "xls",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" to "xlsx",
            "application/vnd.ms-powerpoint" to "ppt",
            "application/vnd.openxmlformats-officedocument.presentationml.presentation" to "pptx",
            "application/zip" to "zip"
        )

        assertEquals(expected, attachmentExtensionsByMime)
        expected.forEach { (mimeType, extension) ->
            assertEquals("Incorrect extension for $mimeType", extension, attachmentExtensionForMime(mimeType))
            assertEquals(true, isSupportedAttachmentMimeType(mimeType))
        }
    }

    @Test
    fun validatesAccountConversationMessageScopedStoragePaths() {
        val conversationId = "11111111-1111-4111-8111-111111111111"
        val accountId = "22222222-2222-4222-8222-222222222222"
        val messageId = "33333333-3333-4333-8333-333333333333"
        val validPath = "$conversationId/$accountId/$messageId.jpg"

        assertEquals(true, isValidAttachmentStoragePath(
            conversationId, accountId, messageId, "image/jpeg", validPath
        ))
        assertEquals(false, isValidAttachmentStoragePath(
            conversationId, accountId, messageId, "image/png", validPath
        ))
        assertEquals(false, isValidAttachmentStoragePath(
            conversationId, "44444444-4444-4444-8444-444444444444",
            messageId, "image/jpeg", validPath
        ))
        assertEquals(false, isValidAttachmentStoragePath(
            conversationId, accountId, messageId, "application/x-executable", validPath
        ))
        assertEquals(false, isValidAttachmentStoragePath(
            conversationId, accountId, messageId, "image/jpeg",
            "$conversationId/$accountId/../$messageId.jpg"
        ))
        assertEquals(false, isValidAttachmentStoragePath(
            conversationId.uppercase(), accountId, messageId, "image/jpeg", validPath
        ))
    }

    @Test
    fun rejectsUnsupportedMimeTypes() {
        assertThrows(IllegalArgumentException::class.java) {
            attachmentExtensionForMime("application/x-executable")
        }
        assertEquals(false, isSupportedAttachmentMimeType("application/x-executable"))
    }
}
