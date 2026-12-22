package com.ava2lon.tapchat.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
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
    fun rejectsUnsupportedMimeTypes() {
        assertThrows(IllegalArgumentException::class.java) {
            attachmentExtensionForMime("application/x-executable")
        }
        assertEquals(false, isSupportedAttachmentMimeType("application/x-executable"))
    }
}
