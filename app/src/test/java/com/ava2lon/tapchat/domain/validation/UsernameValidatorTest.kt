package com.ava2lon.tapchat.domain.validation
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class UsernameValidatorTest {
    @Test fun normalizesWhitespaceAndCase() {
        assertThat(UsernameValidator.validate("  TapChat_01 ")).isEqualTo("tapchat_01")
    }
    @Test fun rejectsInvalidUsernames() {
        listOf("ab", "a".repeat(25), "two words", "name-tag", "ümlaut").forEach {
            assertThat(runCatching { UsernameValidator.validate(it) }.isFailure).isTrue()
        }
    }
}
