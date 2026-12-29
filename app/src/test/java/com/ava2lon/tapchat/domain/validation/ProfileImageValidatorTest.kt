package com.ava2lon.tapchat.domain.validation
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ProfileImageValidatorTest {
    @Test fun acceptsJpegPngAndWebpHeaders() {
        val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0)
        val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        val webp = "RIFF0000WEBP".encodeToByteArray()
        assertThat(ProfileImageValidator.validate(jpeg).mimeType).isEqualTo("image/jpeg")
        assertThat(ProfileImageValidator.validate(png).mimeType).isEqualTo("image/png")
        assertThat(ProfileImageValidator.validate(webp).mimeType).isEqualTo("image/webp")
    }
    @Test fun rejectsUnsupportedAndOversizedImages() {
        assertThat(runCatching { ProfileImageValidator.validate(byteArrayOf(1, 2, 3)) }.isFailure).isTrue()
        assertThat(runCatching { ProfileImageValidator.validate(ByteArray(ProfileImageValidator.MAX_BYTES + 1)) }.isFailure).isTrue()
    }
}
