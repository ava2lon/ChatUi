package com.ava2lon.tapchat.domain.validation
import java.util.Locale

object UsernameValidator {
    private val pattern = Regex("^[a-z0-9_]{3,24}$")
    fun normalize(value: String): String = value.trim().lowercase(Locale.ROOT)
    fun validate(value: String): String {
        val normalized = normalize(value)
        require(pattern.matches(normalized)) {
            "Username must be 3-24 characters using lowercase letters, numbers or underscores."
        }
        return normalized
    }
}
