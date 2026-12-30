package com.ava2lon.tapchat.media.domain

import com.ava2lon.tapchat.media.domain.model.AttachmentType
import com.ava2lon.tapchat.media.domain.model.MediaSelection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaValidationPolicyTest {
    private fun selection(
        name: String = "photo.jpg",
        mime: String? = "image/jpeg",
        bytes: Long = 1024L
    ) = MediaSelection("content://provider/item/1", name, mime, bytes)

    @Test fun acceptsSupportedImageWithinLimit() {
        val result = MediaValidationPolicy.validate(selection(), "image/jpeg")
        assertTrue(result.accepted)
        assertEquals(AttachmentType.IMAGE, result.attachmentType)
    }

    @Test fun rejectsEmptyFiles() {
        val result = MediaValidationPolicy.validate(selection(bytes = 0), "image/jpeg")
        assertFalse(result.accepted)
    }

    @Test fun rejectsUnsupportedMimeEvenWithPlausibleFilename() {
        val result = MediaValidationPolicy.validate(selection("invoice.pdf", "application/octet-stream"), "application/x-msdownload")
        assertFalse(result.accepted)
    }

    @Test fun rejectsOversizedImage() {
        val result = MediaValidationPolicy.validate(
            selection(bytes = MediaValidationPolicy.MAX_IMAGE_BYTES + 1),
            "image/jpeg"
        )
        assertFalse(result.accepted)
    }

    @Test fun trustsDetectedMimeOverClientDeclaredMime() {
        val result = MediaValidationPolicy.validate(selection(mime = "image/jpeg"), "application/pdf")
        assertEquals(AttachmentType.DOCUMENT, result.attachmentType)
    }

    @Test fun rejectsPathSeparatorsInFilename() {
        val result = MediaValidationPolicy.validate(selection("../secret.jpg"), "image/jpeg")
        assertFalse(result.accepted)
    }


    @Test fun allowsLargeSourceImageOnlyBeforeCompression() {
        val source = selection(bytes = MediaValidationPolicy.MAX_IMAGE_BYTES + 1)
        assertTrue(MediaValidationPolicy.validateSource(source, "image/jpeg").accepted)
        assertFalse(MediaValidationPolicy.validate(source, "image/jpeg").accepted)
    }

    @Test fun appliesVoiceSpecificSizeLimit() {
        val valid = MediaValidationPolicy.validateVoice(selection("voice.m4a", "audio/mp4"), "audio/mp4")
        val tooLarge = MediaValidationPolicy.validateVoice(
            selection("voice.m4a", "audio/mp4", MediaValidationPolicy.MAX_VOICE_BYTES + 1),
            "audio/mp4"
        )
        assertTrue(valid.accepted)
        assertEquals(AttachmentType.VOICE, valid.attachmentType)
        assertFalse(tooLarge.accepted)
    }
}
