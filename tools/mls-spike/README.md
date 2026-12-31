# Isolated MLS Android runtime spike

This module is deliberately excluded from the production application dependency graph. It pins:

- `com.vitorpamplona.mls:mls-jvm:1.6.0`
- `com.vitorpamplona.crypto:crypto-jvm:2.1.2`

The Android crypto variant is explicitly excluded because it currently requires compileSdk 37, which is not available as a stable SDK package in this repository's CI environment. The spike targets compileSdk 36 and minSdk 26.

Run from the repository root:

```bash
./gradlew :tools:mls-spike:verifyMlsSpike
./gradlew :tools:mls-spike:connectedDebugAndroidTest
```

The instrumented tests exercise a two-member MLS group on an Android emulator: KeyPackage creation, Add/Welcome, application-message encryption/decryption, tamper rejection, and removal of a member followed by rejection of new-epoch ciphertext.

Passing these tests demonstrates basic API/runtime interoperability for this exact dependency graph and test environment only. It does not prove independent cryptographic audit, RFC-vector coverage by TapChat, production identity authorization, multi-device fan-out, persistence/rollback safety, Android Keystore wrapping, protocol fork handling, or production readiness.

Do not add this dependency to `:app` until the remaining Phase 6 protocol, security, lifecycle, ABI, legal, and independent-review gates pass.
