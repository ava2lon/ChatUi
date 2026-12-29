# TapChat

TapChat is a native Android messaging application built with Kotlin and Jetpack Compose. Phase 1 provides the application foundation. Phase 2 adds the Supabase authentication, account/profile, discovery, privacy, storage and Realtime foundation. It does not yet implement messaging or calls.

## Technology stack

| Component | Version |
|---|---:|
| Android Gradle Plugin | 8.13.0 |
| Gradle Wrapper | 8.14.1 |
| Kotlin / Compose compiler plugin | 2.3.21 |
| Hilt | 2.57.1 |
| Supabase Kotlin SDK | 3.6.0 |
| Ktor | 3.4.3 |
| Room | 2.8.5 |
| DataStore | 1.1.1 |
| Compile SDK | 36 |
| Target SDK | 35 |
| Minimum SDK | 26 |
| Java toolchain | 17 |

## Architecture

MVVM, Clean Architecture and unidirectional state flow:

- Compose UI emits explicit user actions and renders immutable ViewModel state.
- Hilt provides application-scoped dependencies.
- Domain repositories define contracts.
- Supabase adapters handle Auth, Postgrest, Storage, Edge Functions and Realtime.
- Room is the durable local profile cache.
- DataStore contains local preferences.
- Android Keystore-backed AES-GCM protects persisted Auth session and PKCE verifier material.
- Realtime events are invalidation hints; durable data is re-read from Postgres.

See [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md), [docs/AUTHENTICATION.md](docs/AUTHENTICATION.md), [docs/DATABASE_SCHEMA.md](docs/DATABASE_SCHEMA.md), [docs/SECURITY.md](docs/SECURITY.md), and [docs/SYNC_ARCHITECTURE.md](docs/SYNC_ARCHITECTURE.md).

## Build

Requirements: JDK 17, Android SDK Platform 36, Android Build Tools 36.0.0.

```bash
git clone https://github.com/ava2lon/ChatUi.git
cd ChatUi
git checkout feat/tapchat-backend
./gradlew :app:compileDebugKotlin
./gradlew testDebugUnitTest
./gradlew lintDebug
./gradlew assembleDebug
```

Run instrumented tests on an API 36 emulator:

```bash
./gradlew connectedDebugAndroidTest
```

## Supabase configuration

Set local Gradle properties (do not commit real values):

```properties
SUPABASE_URL=https://YOUR_PROJECT_REF.supabase.co
SUPABASE_PUBLISHABLE_KEY=YOUR_PUBLISHABLE_KEY
```

The Android app must never receive a service-role key, database password or other privileged secret. The phone-discovery Edge Function uses Supabase-managed runtime secrets only; it is not deployed yet.

## Phase 2 deployment status

Android code, SQL migration and the phone-discovery Edge Function are under implementation on `feat/tapchat-backend`. The migration is marked prepared-only and has not been deployed. The production TapChat project was inspected read-only; existing conversations, messages, push tokens, Storage buckets and Realtime publication members remain untouched.

The production project has 29 migration records whose source files are not present in this repository. Resolve this baseline mismatch and test against an isolated clone before deploying. See [docs/PHASE_2_SUPABASE_BACKEND.md](docs/PHASE_2_SUPABASE_BACKEND.md).

## CI

- `.github/workflows/android-ci.yml`: compile, unit tests, instrumented UI tests, lint, APK assembly and artifact upload.
- `.github/workflows/supabase-ci.yml`: disposable local Supabase stack, schema fixture, SQL migration tests and Deno type-checking.

CI must pass on the final feature-branch head before Phase 2 can be considered build-verified.

## Current scope exclusions

- No complete conversations or messaging implementation.
- No production database migration or Edge Function deployment.
- No service-role credential in Android.
- No fake users, messages, profiles or network success.
- No Phase 3 work without explicit approval.
