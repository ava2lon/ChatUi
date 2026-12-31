# Isolated MLS Android compatibility spike

This module is deliberately excluded from the production application dependency graph. It pins the published Android artifact `com.vitorpamplona.mls:mls-android:1.6.0` and compiles a minimal API call using the repository's current Gradle wrapper, AGP, Kotlin toolchain, compileSdk and minSdk.

Run from the repository root:

```bash
./gradlew :tools:mls-spike:verifyMlsSpike
```

A successful compile proves only artifact resolution and compile-time API compatibility. It does not prove cryptographic security, Android runtime compatibility, persistence safety, Keystore integration, protocol interoperability, or production readiness.

Do not add this dependency to `:app` until the remaining Phase 6 protocol, security, lifecycle, and legal gates pass.
