packagecom.ava2lon.tapchat.mlsspi ke

import com.vitorpamplona.mls.group.MlsGroup

/**
 * Compile-only integration probe.
 *
 * This class is intentionally outside the production :app module. It proves
 * only that the published MLS Android API can be consumed by this toolchain;
 * it is not wired to messaging, persistence, or production DI.
 */
internal class MlsApiCompileProbe {
    fun createGroupAndEncryptProbe(): ByteArray {
        val group = MlsGroup.create(identity = "tapchat-mls-compatibility-probe".encodeToByteArray())
        return group.encrypt("compile-probe".encodeToByteArray())
    }
}
