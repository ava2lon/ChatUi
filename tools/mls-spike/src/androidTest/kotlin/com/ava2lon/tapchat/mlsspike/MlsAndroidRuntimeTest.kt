package com.ava2lon.tapchat.mlsspike

import com.vitorpamplona.mls.codec.TlsReader
import com.vitorpamplona.mls.framing.MlsMessage
import com.vitorpamplona.mls.framing.PrivateMessage
import com.vitorpamplona.mls.group.MlsGroup
import com.vitorpamplona.mls.group.ProcessedMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MlsAndroidRuntimeTest {

    @Test
    fun twoMemberGroupEncryptsAndDecryptsApplicationData() {
        val alice = MlsGroup.create("tapchat-alice-device".encodeToByteArray())
        val bobBundle = MlsGroup.createKeyPackage("tapchat-bob-device".encodeToByteArray())
        val welcome = alice.addMember(bobBundle.keyPackage.toTlsBytes()).welcomeBytes!!
        val bob = MlsGroup.processWelcome(welcome, bobBundle)

        assertTrue(alice.epochAuthenticator.contentEquals(bob.epochAuthenticator))

        val plaintext = "tapchat-mls-runtime-smoke".encodeToByteArray()
        val ciphertext = alice.encrypt(plaintext)
        assertTrue("MLS ciphertext must not equal plaintext", !ciphertext.contentEquals(plaintext))

        val received = bob.processMessage(ciphertext)
        assertTrue("Expected authenticated MLS application data", received is ProcessedMessage.Application)
        assertEquals(
            "tapchat-mls-runtime-smoke",
            (received as ProcessedMessage.Application).message.content.decodeToString(),
        )
    }

    @Test
    fun tamperedCiphertextIsRejectedWithoutConsumingTheValidMessage() {
        val (alice, bob) = createPair()
        val plaintext = "authenticated-payload".encodeToByteArray()
        val ciphertext = alice.encrypt(plaintext)
        val tampered = withFlippedAeadTag(ciphertext)

        val rejection = runCatching { bob.processMessage(tampered) }
        assertTrue("Tampered MLS ciphertext must be rejected", rejection.isFailure)
        assertTrue(
            "Tampered MLS ciphertext must fail authentication, not message ordering",
            rejection.exceptionOrNull() is IllegalArgumentException,
        )

        val received = bob.processMessage(ciphertext)
        assertTrue("The genuine message must remain processable after a tampered copy", received is ProcessedMessage.Application)
        assertEquals(
            plaintext.decodeToString(),
            (received as ProcessedMessage.Application).message.content.decodeToString(),
        )
    }

    @Test
    fun removedMemberCannotDecryptApplicationDataFromTheNewEpoch() {
        val (alice, bob) = createPair()
        val removalCommit = alice.removeMember(targetLeafIndex = bob.leafIndex)
        val removalResult = bob.processMessage(removalCommit.framedCommitBytes)
        assertTrue(removalResult is ProcessedMessage.AppliedCommit)
        assertTrue((removalResult as ProcessedMessage.AppliedCommit).removedSelf)

        val postRemovalCiphertext = alice.encrypt("new-epoch-secret".encodeToByteArray())
        val rejected = runCatching { bob.processMessage(postRemovalCiphertext) }.isFailure
        assertTrue("Removed member must not decrypt new-epoch application data", rejected)
    }

    private fun withFlippedAeadTag(message: ByteArray): ByteArray {
        val decoded = MlsMessage.decodeTls(TlsReader(message))
        val privateMessage = PrivateMessage.decodeTls(TlsReader(decoded.payload))
        val corruptedCiphertext = privateMessage.ciphertext.copyOf().also {
            it[it.lastIndex] = (it.last().toInt() xor 0x01).toByte()
        }
        return MlsMessage.fromPrivateMessage(privateMessage.copy(ciphertext = corruptedCiphertext)).toTlsBytes()
    }

    private fun createPair(): Pair<MlsGroup, MlsGroup> {
        val alice = MlsGroup.create("tapchat-alice-device".encodeToByteArray())
        val bobBundle = MlsGroup.createKeyPackage("tapchat-bob-device".encodeToByteArray())
        val welcome = alice.addMember(bobBundle.keyPackage.toTlsBytes()).welcomeBytes!!
        return alice to MlsGroup.processWelcome(welcome, bobBundle)
    }
}
