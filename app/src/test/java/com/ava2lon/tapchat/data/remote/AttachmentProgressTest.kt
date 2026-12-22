package com.ava2lon.tapchat.data.remote

import org.junit.Assert.assertEquals
import org.junit.Test

class AttachmentProgressTest {
    @Test
    fun progressIsConvertedToWholePercent() {
        assertEquals(0, normalizeUploadProgress(0f))
        assertEquals(37, normalizeUploadProgress(0.379f))
        assertEquals(100, normalizeUploadProgress(1f))
    }

    @Test
    fun progressIsClampedToValidRange() {
        assertEquals(0, normalizeUploadProgress(-0.2f))
        assertEquals(100, normalizeUploadProgress(1.5f))
    }
}
