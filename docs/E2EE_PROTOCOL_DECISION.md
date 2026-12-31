# E2EE Protocol Decision

**Status: no production protocol/library selected.** This is an explicit engineering gate, not permission to write custom cryptography.

## Decision criteria
A candidate must provide a maintained, independently reviewed implementation; Android ABI artifacts and reproducible Gradle integration for minSdk 26; documented multi-device sessions; protocol-defined group messaging; forward secrecy and post-compromise security; stable persistence/serialization contracts; known licensing; security advisories and release provenance; official test vectors; and a viable upgrade/interoperability path.

## Candidates evaluated

### Signal libsignal
- Official source: https://github.com/signalapp/libsignal
- Signal's repository describes a Rust implementation exposed through Java, Swift and TypeScript APIs. Its protocol component includes Double Ratchet; the repository also contains cryptographic primitives and device-transfer/group-related components.
- Official README explicitly says use outside Signal is unsupported and APIs/implementations, including JNI bridge layers, may change without notice.
- License: AGPL-3.0.
- Android publication: `org.signal:libsignal-android` plus `org.signal:libsignal-client` from Signal's Maven repository. The README lists Android ABIs including armeabi-v7a, arm64-v8a, x86 and x86_64.
- The repository's release notes show active releases (v0.108.0 was visible during this review), but the exact artifact/version must be pinned and its API compatibility proven in a reproducible TapChat integration spike.
- No version is approved. A random Maven mirror or republished fork is not an acceptable substitute for an authenticated upstream release. Legal review of AGPL obligations and reproducible artifact provenance are mandatory.
- Sources: https://github.com/signalapp/libsignal/blob/main/README.md and https://github.com/signalapp/libsignal/blob/main/RELEASE_NOTES.md

### MLS / OpenMLS
- Standard: IETF RFC 9420, Messaging Layer Security: https://www.rfc-editor.org/rfc/rfc9420.html
- Implementation: https://github.com/openmls/openmls
- License: MIT.
- OpenMLS is a Rust implementation of RFC 9420 and lists supported MLS cipher suites. Its CI builds Android targets including aarch64-linux-android and armv7-linux-androideabi, but its README classifies those targets as unsupported and built on CI rather than supported/tested.
- Android integration would require an independently reproducible Rust/NDK/JNI build, ABI validation, persistence testing, security review and a supported release process. No Android production artifact/version is approved.
- OpenMLS is a candidate for group messaging, not a turnkey TapChat protocol stack. Authentication/service-provider integration, key package delivery, identity binding, multi-device account semantics, storage, recovery and application framing remain application responsibilities.
- Source: https://github.com/openmls/openmls

### MLS-KMP (new Kotlin Multiplatform candidate)
- Repository: https://github.com/vitorpamplona/mls-kmp
- The repository describes an RFC 9420 MLS engine implemented in Kotlin Multiplatform, with Android/JVM support and published artifacts. Maven Central surfaced version `1.6.0` during this review; the project metadata identifies an MIT license.
- This is a promising Android integration candidate because it avoids a custom JNI bridge. However, the project metadata indicates a recent 2026 inception and the repository's own README describes it as an engine; independent cryptographic audit evidence, interoperability coverage, maturity under production load, API stability, and complete security review have not been established here.
- It implements MLS group machinery, not a full Signal-style 1:1 Double Ratchet stack. Using MLS groups of two is a possible unified design but changes the protocol architecture and must be explicitly validated for per-device delivery, pairwise privacy, group semantics and recovery.
- No version is approved. Do not infer independent review from RFC conformance claims, Kotlin implementation language, Maven publication or an MIT license.
- Sources: https://github.com/vitorpamplona/mls-kmp and https://central.sonatype.com/artifact/com.vitorpamplona.mls/mls

## Outcome
**Selection deferred.** MLS-KMP is the leading Android integration spike candidate; OpenMLS is the reference Rust implementation candidate; libsignal remains the strongest established Signal ecosystem candidate but has explicit unsupported-outside-Signal and AGPL constraints. None is approved for production until a reproducible spike, protocol interoperability review, independent security evidence and legal review are completed.

## Required spike and approval gate
The spike must demonstrate:
1. Reproducible build and run on minSdk 26-compatible arm64-v8a and armeabi-v7a devices/emulators as applicable.
2. Official MLS/Signal interoperability or official selected-protocol vectors; do not create a custom protocol test harness as a substitute.
3. Durable session/group-state serialization across process death and app upgrade.
4. Device-specific identity and multi-device fan-out.
5. Group add/remove/epoch update and removed-member exclusion.
6. Key material protection with Android Keystore wrapping.
7. SBOM, license, dependency provenance and vulnerability review.
8. Independent review evidence or a documented security review plan approved before production use.

## Architecture constraint
No custom cipher, KDF, ratchet, key exchange, signature scheme, or group key schedule is permitted. Until a protocol is selected, implementation is limited to non-cryptographic audit/documentation and interfaces that do not imply security or send data.

## Sources
- Signal libsignal README: https://github.com/signalapp/libsignal/blob/main/README.md
- OpenMLS repository: https://github.com/openmls/openmls
- MLS RFC 9420: https://www.rfc-editor.org/rfc/rfc9420.html
- MLS-KMP repository: https://github.com/vitorpamplona/mls-kmp
