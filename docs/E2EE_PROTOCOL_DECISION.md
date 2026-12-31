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
- No version is approved. A random Maven mirror or republished fork is not an acceptable substitute for an authenticated upstream release. Legal review of AGPL obligations and reproducible artifact provenance are mandatory.
- Source: https://github.com/signalapp/libsignal/blob/main/README.md

### MLS / OpenMLS
- Standard: IETF RFC 9420, Messaging Layer Security: https://www.rfc-editor.org/rfc/rfc9420.html
- Implementation: https://github.com/openmls/openmls
- License: MIT.
- OpenMLS is a Rust implementation of RFC 9420 and lists supported MLS cipher suites. Its current documented CI targets include Linux, Windows and macOS; Android is not listed as a supported/tested target.
- Android integration would require an independently reproducible Rust/NDK/JNI build, ABI validation, persistence testing, security review and a supported release process. No Android production artifact/version is approved.
- OpenMLS is a candidate for group messaging, not a turnkey TapChat protocol stack. Authentication/service-provider integration, key package delivery, identity binding, multi-device account semantics, storage, recovery and application framing remain application responsibilities.

## Outcome
**Selection deferred.** Neither candidate currently meets all project-specific supportability and Android evidence requirements without further validation. Do not add either dependency or write a JNI crypto bridge in this phase until a reproducible spike and license review are accepted.

The protocol spike must demonstrate:
1. Build and run on minSdk 26-compatible arm64-v8a and armeabi-v7a devices/emulators as applicable.
2. Round-trip interoperability using upstream official test vectors and at least two independent app processes.
3. Durable session/group-state serialization across process death and app upgrade.
4. Device-specific identity and multi-device fan-out.
5. Group add/remove/epoch update and removed-member exclusion.
6. Key material protection with Android Keystore wrapping.
7. SBOM, license, dependency provenance and vulnerability review.

## Architecture constraint
No custom cipher, KDF, ratchet, key exchange, signature scheme, or group key schedule is permitted. Until a protocol is selected, implementation is limited to non-cryptographic audit/documentation and interfaces that do not imply security or send data.

## Sources
- Signal libsignal README: https://github.com/signalapp/libsignal/blob/main/README.md
- OpenMLS repository: https://github.com/openmls/openmls
- MLS RFC 9420: https://www.rfc-editor.org/rfc/rfc9420.html
