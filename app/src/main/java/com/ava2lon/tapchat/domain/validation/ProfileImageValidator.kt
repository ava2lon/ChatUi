package com.ava2lon.tapchat.domain.validation

data class ValidatedProfileImage(val mimeType: String, val extension: String)

object ProfileImageValidator {
    const val MAX_BYTES = 5 * 1024 * 1024
    fun validate(bytes: ByteArray): ValidatedProfileImage {
        require(bytes.isNotEmpty()) { "Select a non-empty image." }
        require(bytes.size <= MAX_BYTES) { "Profile images must be 5 MiB or smaller." }
        val jpeg = bytes.size >= 3 && u(bytes[0]) == 255 && u(bytes[1]) == 216 && u(bytes[2]) == 255
        val png = bytes.size >= 8 && u(bytes[0]) == 137 && u(bytes[1]) == 80 && u(bytes[2]) == 78 &&
            u(bytes[3]) == 71 && u(bytes[4]) == 13 && u(bytes[5]) == 10 && u(bytes[6]) == 26 && u(bytes[7]) == 10
        val webp = bytes.size >= 12 && bytes.copyOfRange(0, 4).decodeToString() == "RIFF" &&
            bytes.copyOfRange(8, 12).decodeToString() == "WEBP"
        return when {
            jpeg -> ValidatedProfileImage("image/jpeg", "jpg")
            png -> ValidatedProfileImage("image/png", "png")
            webp -> ValidatedProfileImage("image/webp", "webp")
            else -> throw IllegalArgumentException("Only JPEG, PNG and WebP images are supported.")
        }
    }
    private fun u(value: Byte) = value.toInt() and 0xFF
}
