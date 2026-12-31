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


## Follow-up evidence review — MLS-KMP (2026-12-31)

The upstream documentation and Maven Central metadata were rechecked on 2026-12-31. The candidate is more technically substantive than the initial brief evaluation established:

- Upstream README describes an RFC 9420 engine implementing TLS presentation-language encoding, HPKE, ratchet tree, key schedule, secret tree, message framing, proposals, commits and Welcome, with ciphersuite `0x0001`.
- The upstream project documents replay of official MLS working-group test vectors and cross-implementation interoperability with OpenMLS, mls-rs and ts-mls, including passive-client vectors and live MLS test-runner interoperability. This is meaningful protocol-conformance evidence, not an independent security audit.
- The validation guide documents negative tests for malformed messages, signatures, epochs, membership/confirmation tags, LeafNode validation and hostile inputs. It also explicitly leaves credential authenticity, identity continuity, authorization of commits/proposals and external joins to the integrating application.
- The security guide documents important operational constraints: old serialized group states retain old secrets; the implementation retains five prior epochs and 64 resumption secrets; skipped-message keys are retained for out-of-order delivery; KeyPackage bundles must be deleted after Welcome processing; and an `MlsGroup` is mutable and not thread-safe, requiring strict per-group serialization/locking. It also notes the delivery service can drop, delay, reorder, or fork commits and that all clients must enforce the same group policy.
- Maven Central metadata surfaced `com.vitorpamplona.mls:mls:1.6.0`, MIT, with a recent 2026 inception. The project is therefore new despite its documented interoperability suite.

Sources reviewed: https://github.com/vitorpamplona/mls-kmp ; https://github.com/vitorpamplona/mls-kmp/blob/main/docs/guide/validation.md ; https://github.com/vitorpamplona/mls-kmp/blob/main/docs/guide/security.md ; https://github.com/vitorpamplona/mls-kmp/blob/main/docs/guide/application-rules.md ; https://central.sonatype.com/artifact/com.vitorpamplona.mls/mls

### Updated assessment

MLS-KMP is now a stronger *spike candidate* because it documents official-vector coverage and multi-implementation interoperability. It is still **not approved for production**. The review found no independently published third-party cryptographic audit report or assurance statement. Protocol test-vector coverage does not establish implementation resistance to side channels, memory disclosure, dependency compromise, serialization/state rollback, Android Keystore integration flaws or application authorization mistakes.

Before any dependency is added to TapChat, the spike must pin an exact immutable release and dependency graph; build and test on the app's actual Android toolchain and supported ABIs/minSdk; reproduce upstream tests; exercise Android process-death restore with Keystore-wrapped state; test rollback and stale-state rejection; enforce one serialized execution lane per group; implement non-permissive TapChat-specific credential/commit policy; and prove group/device removal and removed-member exclusion. The spike must also quantify the security implications of retaining old epochs, resumption secrets and skipped-message keys and decide whether upstream configuration/API permits an acceptable retention policy.

No dependency has been added and no protocol selection has been made. The prior decision to defer selection remains in force.


## Android toolchain compatibility review (2026-12-31)

TapChat's Phase 5 baseline build currently uses compileSdk 36, minSdk 26, targetSdk 35, AGP 9.0.0, Kotlin 2.4.0, KSP 2.3.16, Gradle 9.1.0 and JVM toolchain 17. MLS-KMP 1.6.0 publishes a dedicated `com.vitorpamplona.mls:mls-android:1.6.0` AAR; Maven Central metadata lists `com.vitorpamplona.crypto:crypto-android:2.1.2` and Kotlin stdlib 2.4.21 as compile dependencies. The generic `mls` artifact is a multiplatform metadata module and should not be assumed to be the correct Android variant when a dedicated `mls-android` artifact is published.

Sources: https://central.sonatype.com/artifact/com.vitorpamplona.mls/mls-android ; https://central.sonatype.com/artifact/com.vitorpamplona.mls/mls ; https://github.com/vitorpamplona/mls-kmp

### Compatibility assessment

- The Android AAR avoids a TapChat-owned JNI/NDK bridge, which is a meaningful integration advantage.
- The published dependency metadata is newer than TapChat's pinned Kotlin plugin (2.4.21 stdlib versus Kotlin plugin 2.4.0). It may resolve successfully, but binary/compiler metadata compatibility, dependency conflict resolution and D8/R8 behavior have not been verified. Do not silently upgrade Kotlin/AGP or override transitive versions without a clean build and regression suite.
- The upstream README documents Android as a target but does not provide a TapChat-specific guarantee for minSdk 26, device Keystore semantics, app process-death persistence, or supported OEM behavior. These require an Android integration test matrix.
- The library's cryptographic primitives are delegated to crypto-kmp. Therefore, the spike must include both the MLS engine and the exact crypto-kmp Android artifact in SBOM, license, advisory and source-provenance review; auditing only the top-level MLS artifact is incomplete.
- Maven Central metadata reports project inception in 2026 and current artifact age of roughly 20 days at review time. This reinforces the maturity/maintenance risk; a recent publication and a clean dependency scan do not constitute a security audit.

**Decision remains unchanged:** MLS-KMP 1.6.0 is the preferred *isolated spike candidate*, not an approved production dependency. Do not change TapChat's Gradle catalog until the isolated spike has resolved and locked the exact transitive graph, compiled with the repository toolchain, passed protocol vectors/interoperability, Android lifecycle/persistence tests and dependency/license/security review. No dependency was added.


## Revalidation against upstream release and current source (2026-12-31)

The upstream repository and published artifacts were checked again after the earlier compatibility note. This changes several details and supersedes any implication that the latest upstream source is identical to the latest Maven Central release.

### Published release versus upstream main

- The upstream repository's current main source sets VERSION_NAME=1.7.0, Kotlin 2.5.0, AGP 9.5.3, compileSdk 37, minSdk 26, and crypto-kmp 2.2.0.
- The current upstream mls/build.gradle.kts uses the Android Kotlin Multiplatform library plugin and exposes crypto-kmp as an API dependency. The current source therefore has a newer build toolchain than TapChat and is not a drop-in source-build target for TapChat's Kotlin 2.4.0 / AGP 9.0.0 / compileSdk 36 baseline.
- Maven Central metadata checked during this review still surfaced the published MLS Android artifact at com.vitorpamplona.mls:mls-android:1.6.0. Its published metadata lists com.vitorpamplona.crypto:crypto-android:2.1.2 and Kotlin stdlib 2.4.21 as compile dependencies. The published mls metadata module likewise references crypto 2.1.2 and Kotlin stdlib 2.4.21.
- The crypto-kmp repository's current version catalog sets crypto-kmp 2.2.0; its README says 2.1.2 was the first release whose files were published identically to Maven Central and Nostr + Blossom. The earlier concern that crypto-kmp was necessarily unavailable from Maven Central is therefore too broad: the exact 2.1.2 transitive artifact is listed in Maven Central metadata. The release source and current upstream main must still be distinguished.
- TapChat remains on Kotlin plugin 2.4.0, AGP 9.0.0, Gradle 9.1.0, compileSdk 36, minSdk 26, JVM 17. The published artifact's Kotlin stdlib 2.4.21 is newer than TapChat's Kotlin plugin. Compatibility is unverified; no forced stdlib downgrade or silent Kotlin/AGP upgrade is acceptable.

### Protocol and state-management constraints confirmed in upstream guides

- The engine's own getting-started guide states MLS group state must be saved after every state-changing operation, including proposals, send and receive, and that serialized state contains private keys and current/retained epoch secrets. State must be encrypted at rest and older state copies overwritten; restoring an old state can rewind the sending ratchet and reuse keys.
- The guide documents five retained prior epochs for late-message decryption and 64 resumption secrets. Skipped-message keys are retained for out-of-order delivery (default tolerance 1000 in the application-policy guide). These retention windows must be explicitly evaluated and tested against TapChat's forward-secrecy requirements.
- The upstream security guide states MlsGroup is mutable and not thread-safe. Every call, including decrypt, must be serialized per group; concurrent encrypt calls risk key/nonce reuse. TapChat would need a durable per-conversation execution lane and crash-safe state/message transaction ordering.
- The upstream application-rules guide says default policy is permissive. Credential validation, identity continuity, commit authorization, proposal authorization, external join authorization, and join validation are application responsibilities. TapChat must implement a restrictive, consistent policy on every device; the engine default cannot be used as TapChat's authorization model.
- MLS authenticated data is readable to the delivery service. It must contain only explicitly approved routing metadata, never secrets or plaintext identity material. The server can drop, delay, reorder or fork messages/commits; client fork detection and deterministic commit delivery are required.
- KeyPackage bundles contain private keys, must be protected at rest and deleted after their Welcome is processed. Group state and KeyPackage bundles must be wrapped by a Keystore-protected key, with rollback/stale-state defenses; a normal backup of historical MLS state can undo forward secrecy.

### Updated spike disposition

**No dependency or application source changes are approved yet.** The exact published Android candidate to test is com.vitorpamplona.mls:mls-android:1.6.0 with its published crypto-kmp 2.1.2 Android dependency, not an unpinned main checkout or the generic multiplatform metadata artifact. The next gate is a reproducible clean build using TapChat's actual wrapper/toolchain, plus API compile and runtime tests on minSdk 26 devices/emulators. The Kotlin 2.4.0 versus stdlib 2.4.21 metadata relationship must be resolved by evidence, not assumption.

A dependency-resolution-only check is insufficient. The spike must also test the library's real Android API, official vector/interoperability behavior, serialization round trips, process death, state rollback rejection, Keystore wrapping/unwrapping, one-at-a-time per-group execution, concurrent send/receive stress, retained-epoch policy, restrictive credential/commit policy, and removed-member exclusion. The exact Android artifact, crypto artifact, source commits, checksums, licenses, and vulnerability/advisory results must be recorded in an SBOM/provenance report.

Sources reviewed:
- https://github.com/vitorpamplona/mls-kmp/blob/main/gradle/libs.versions.toml
- https://github.com/vitorpamplona/mls-kmp/blob/main/mls/build.gradle.kts
- https://github.com/vitorpamplona/mls-kmp/blob/main/docs/guide/persistence.md
- https://github.com/vitorpamplona/mls-kmp/blob/main/docs/guide/security.md
- https://github.com/vitorpamplona/mls-kmp/blob/main/docs/guide/application-rules.md
- https://central.sonatype.com/artifact/com.vitorpamplona.mls/mls-android
- https://central.sonatype.com/artifact/com.vitorpamplona.crypto/crypto-android
- https://github.com/vitorpamplona/crypto-kmp


## Isolated Android spike scaffold status (2026-12-31)

- Added `:tools:mls-spike`, a separate Android library module pinned to `com.vitorpamplona.mls:mls-android:1.6.0`, with `minSdk 26` and `compileSdk 36`. Its compile probe calls the upstream `MlsGroup.create` and `encrypt` API.
- The dependency is not declared in `:app`; no production source set, runtime dependency graph, messaging repository, DI graph, database, or backend has been changed by the spike.
- Added an Android CI step to compile `:tools:mls-spike:verifyMlsSpike` after the existing app Kotlin compilation step.
- **Execution status: NOT RUN.** The available execution environment could not resolve `github.com` for a clone/build. The repository Android CI is configured for pushes to `main` and pull requests targeting `main`; no Phase 6 PR has been opened because implementation and acceptance gates are incomplete. Therefore dependency resolution, Kotlin metadata compatibility, and Android compilation remain unverified.
- The module is a compile-only probe. Even if it passes CI, it does not establish Android runtime safety, Keystore wrapping, process-death recovery, rollback resistance, protocol interoperability, independent audit status, or production suitability.

No production protocol selection is made by creating this spike. Keep the dependency isolated until all remaining gates are evidenced.


## MLS-KMP 1.6.0 runtime security blocker (2026-12-31)

The Android emulator run on TapChat commit `180a4b447af5f91d5c4e7b1a406f0325b1a9fef0` exposed a reproducible failure in the published MLS-KMP 1.6.0 implementation.

### Reproduction and evidence

TapChat's isolated Android test creates a two-member group, has Alice encrypt one application message, flips the final byte of the inner `PrivateMessage.ciphertext` (the AEAD tag), submits the tampered copy to Bob, then submits the original ciphertext. The tampered message is rejected, but the genuine message subsequently fails with:

`StaleGenerationException: Generation 0 already consumed (current: 1)`

The exact published upstream tag `v1.6.0` was inspected. In `SecretTree.applicationKeyNonceForGeneration`, it marks the sender generation consumed and advances the application ratchet before `PrivateMessageCodec.openContent` authenticates the AEAD ciphertext. The corresponding `MlsGroup.openPrivateMessage` calls that eager key-derivation method before opening the content. Therefore a hostile ciphertext can consume the genuine message's generation even when AEAD authentication fails. This contradicts the RFC 9420 §9.2 successful-decryption consumption rule and the project's own processing guide statement that a failed PrivateMessage decryption uses no key.

The current upstream `main` source has a materially different implementation: it reserves the key/nonce, attempts AEAD open, calls `discard()` on failure, and only calls `consume()` after successful authentication. That change is not evidence that the published 1.6.0 artifact contains the fix. Do not use unreleased main source as a production dependency without a pinned commit, provenance review, full test suite and release process.

Evidence:
- Published tag source: https://github.com/vitorpamplona/mls-kmp/blob/v1.6.0/mls/src/commonMain/kotlin/com/vitorpamplona/mls/schedule/SecretTree.kt
- Published tag group processing: https://github.com/vitorpamplona/mls-kmp/blob/v1.6.0/mls/src/commonMain/kotlin/com/vitorpamplona/mls/group/MlsGroup.kt
- Current upstream transactional reservation implementation: https://github.com/vitorpamplona/mls-kmp/blob/main/mls/src/commonMain/kotlin/com/vitorpamplona/mls/schedule/SecretTree.kt and https://github.com/vitorpamplona/mls-kmp/blob/main/mls/src/commonMain/kotlin/com/vitorpamplona/mls/group/MlsGroup.kt
- Upstream processing guide: https://github.com/vitorpamplona/mls-kmp/blob/main/docs/guide/processing.md
- RFC 9420: https://www.rfc-editor.org/rfc/rfc9420.html

### Decision

**MLS-KMP 1.6.0 is rejected for production use at this gate.** The isolated spike remains diagnostic only. Keep the regression test intact; do not weaken it, catch-and-ignore the stale-generation failure, or patch around the behavior in TapChat. Reconsider only after an upstream released artifact includes the transactional reservation fix and the same test passes on Android, followed by full official vectors/interoperability, persistence, rollback, identity-policy, Keystore, ABI and security review.

This is a release-specific implementation blocker, not proof that the MLS protocol itself is defective. No production app dependency, message path, database, Edge Function or deployment was changed.


## Reassessment after upstream v1.7.0 tag (2026-12-31)

A follow-up review found that the upstream repository now has a `v1.7.0` tag. The tag's `SecretTree.kt` contains the transactional reservation API and the tag's `MlsGroup.kt` opens the AEAD content before consuming the reservation. The original regression fix is commit `cd2c4a773d90c9715d07b74923feb49fde2a2ce0` (2026-12-09). The tagged source therefore appears to include the specific correction missing from 1.6.0.

Evidence:
- Fix commit and rationale: https://github.com/vitorpamplona/mls-kmp/commit/cd2c4a773d90c9715d07b74923feb49fde2a2ce0
- v1.7.0 SecretTree source: https://github.com/vitorpamplona/mls-kmp/blob/v1.7.0/mls/src/commonMain/kotlin/com/vitorpamplona/mls/schedule/SecretTree.kt
- v1.7.0 group receive path: https://github.com/vitorpamplona/mls-kmp/blob/v1.7.0/mls/src/commonMain/kotlin/com/vitorpamplona/mls/group/MlsGroup.kt
- v1.7.0 version declaration: https://github.com/vitorpamplona/mls-kmp/blob/v1.7.0/gradle.properties

### Artifact and toolchain gate remains open

The published Maven Central metadata retrieved during this review still lists `mls-android` and `mls-jvm` version `1.6.0`; I could not independently verify a Central publication of `1.7.0`. A Git tag/version bump is not proof that the Android artifact is available from the configured repository or that its bytes correspond to that tag. Do not change the TapChat spike dependency until the exact `1.7.0` artifact can be resolved and its POM/Gradle module metadata, checksums, transitive crypto version and source provenance are verified.

The v1.7.0 source tree has also moved to Kotlin 2.5.0, AGP 9.5.3 and compileSdk 37 (the repository's prior baseline was Kotlin 2.4.0, AGP 9.0.0 and compileSdk 36). This is a compatibility change, not a reason to upgrade TapChat blindly. First verify whether the published artifact requires Kotlin 2.5 metadata and Android API 37. Keep the spike isolated; do not upgrade the production app toolchain solely to consume a candidate crypto library.

### Updated disposition

- `mls-android:1.6.0` / `mls-jvm:1.6.0`: **rejected** by TapChat's hostile-ciphertext regression.
- Upstream `v1.7.0` source: **promising candidate**, source-level fix present.
- Published, immutable Android/JVM artifact corresponding to v1.7.0: **not yet verified**.
- Android regression test against that artifact: **not run**.
- Production protocol/library selection: **still deferred**.

Next work is limited to verifying artifact publication/provenance and then updating the isolated spike only if the exact release is resolvable. The regression must remain intact. No dependency was added to `:app`, and no production code or backend was changed.


## Maven Central recheck and v1.7.0 source toolchain (2026-12-31, 20:20 UTC+1)

A further Sonatype Central search for the exact group/artifact and version was performed. The currently indexed artifact pages still expose only version 1.6.0 for:

- https://central.sonatype.com/artifact/com.vitorpamplona.mls/mls-android
- https://central.sonatype.com/artifact/com.vitorpamplona.mls/mls-jvm
- https://central.sonatype.com/artifact/com.vitorpamplona.mls/mls

This is an index/search observation, not proof that no 1.7.0 publication exists in any repository. No immutable 1.7.0 artifact URL, POM, Gradle module metadata, checksum, or resolved dependency graph was independently verified. Consequently, the isolated TapChat spike remains pinned to 1.6.0 solely to preserve the known failing regression reproduction; it must not be treated as an acceptable candidate or upgraded by guessing coordinates.

The exact upstream v1.7.0 source metadata was inspected directly:

- gradle.properties declares VERSION_NAME=1.7.0.
- gradle/libs.versions.toml declares Kotlin 2.4.21, AGP 9.5.3, compileSdk 37, minSdk 26, and crypto-kmp 2.2.0.
- This corrects the earlier broad note that described the tagged source as Kotlin 2.5.0. The checked v1.7.0 version catalog specifically says Kotlin 2.4.21. AGP 9.5.3 and compileSdk 37 remain newer than TapChat's AGP 9.0.0 / compileSdk 36 baseline. The published 1.6.0 artifact metadata instead lists crypto-android 2.1.2 and Kotlin stdlib 2.4.21.

The release workflow file could not be identified from the attempted workflow paths, so no claim is made that the v1.7.0 tag completed a successful Maven Central publish workflow. A source tag and version declaration alone do not establish publication or artifact/source equivalence.

### Gate outcome

**No dependency change is justified.** Keep the 1.6.0 hostile-ciphertext regression as a red security gate. Do not point Gradle at a mutable Git branch, use a guessed 1.7.0 coordinate, or upgrade the TapChat toolchain to API 37/AGP 9.5.3 without verified artifact metadata and a compatibility plan. Re-open the spike only after a verifiable immutable 1.7.0 artifact and its exact provenance are available. Then run the unchanged Android tamper-then-original test before any wider protocol evaluation.


## Upstream v1.7.0 release workflow and publication result (2026-12-31)

The upstream tag's actual release workflow was subsequently located at `.github/workflows/create-release.yml` in ref `v1.7.0`. This corrects the earlier note that the workflow path could not be identified.

The release workflow run for tag commit `7f65f0d2ca60d3cb9dab3259d30fd3d6b65ff1ef` is GitHub Actions run `50435351252`:

- The `nostr` job completed successfully, including linter, full checks, Nostr publication and GitHub Release creation.
- The `central` job passed linter and full checks, built/signed the Maven publications and uploaded a Central Portal deployment bundle (`eaf11f38-b6df-454b-96ad-335b4f7ae939`), but Central validation rejected the deployment because the publisher organization had reached its monthly file-count limit. The log states the quota resets 2027-01-01. The job therefore ended in failure; this run does **not** establish successful Maven Central publication.
- The separate Test/Build workflow run `50435262629` completed successfully. It includes Ubuntu Android host tests, JVM/Linux tests, build, and cross-implementation interoperability checks against ts-mls, OpenMLS and mls-rs; downstream marmot-kmp and cordn-kmp tests also passed. These upstream CI results are valuable but do not replace TapChat's Android emulator hostile-ciphertext regression against the released binary.

Evidence:
- Release workflow source: https://github.com/vitorpamplona/mls-kmp/blob/v1.7.0/.github/workflows/create-release.yml
- Release workflow run: https://github.com/vitorpamplona/mls-kmp/actions/runs/50435351252
- Test/Build workflow run: https://github.com/vitorpamplona/mls-kmp/actions/runs/50435262629
- Release tag commit: https://github.com/vitorpamplona/mls-kmp/commit/7f65f0d2ca60d3cb9dab3259d30fd3d6b65ff1ef

### Revised disposition

- v1.7.0 source tag includes the receive-ratchet reservation fix.
- Upstream tagged source passed its Test/Build and interoperability workflow.
- Nostr/Blossom publication and GitHub Release succeeded.
- Maven Central publication was attempted but **blocked by the publisher's monthly file-count quota**; the Central workflow did not complete successfully.
- The exact Android artifact and immutable published bytes are still not verified through Maven Central; Central index pages still show 1.6.0.
- TapChat's tamper-then-original Android regression has **not** yet been run against a 1.7.0 release artifact.

**Decision remains: do not change TapChat's dependency yet.** Recheck Central after the stated quota reset, verify the exact Android artifact and metadata/checksums, then test the exact resolved artifact in the isolated spike. Do not infer publication merely from the successful Nostr release or upstream source CI. No TapChat app dependency or production code has been changed.



## Maven Central recheck after quota reset (2027-01-01, 00:42 UTC+1)

A fresh query of Sonatype Central's indexed pages was run after the date on which the upstream release workflow said its monthly quota would reset. The indexed pages for `mls-android`, `mls-jvm`, and the multiplatform `mls` artifact continue to display version `1.6.0` as the current version:

- https://central.sonatype.com/artifact/com.vitorpamplona.mls/mls-android
- https://central.sonatype.com/artifact/com.vitorpamplona.mls/mls-jvm
- https://central.sonatype.com/artifact/com.vitorpamplona.mls/mls

This is an index observation only. It does not prove that no artifact has been published to another repository or that Central's index has fully refreshed. However, the exact immutable `1.7.0` Android/JVM artifacts, POMs, Gradle module metadata, checksums, signatures and resolved transitive dependency graph remain unverified. No release coordinate will be guessed.

### Gate outcome

- The 1.6.0 hostile-ciphertext test remains a required failing regression.
- The 1.7.0 source fix remains promising, but no exact published artifact has passed TapChat's Android runtime test.
- No dependency or toolchain change is justified.
- Next action: verify direct artifact availability and metadata from an authoritative repository endpoint; if verifiable, pin the immutable artifact in the isolated spike and run the unchanged tamper-then-original, two-member round-trip and removed-member tests. Otherwise keep the dependency gate closed.

No production E2EE code, app dependency, database migration, backend deployment or protocol selection was changed by this recheck.
