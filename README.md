# TapChat

TapChat is a native Android messaging application built with Kotlin and Jetpack Compose. Phase 1 provides the application foundation. Phase 2 adds the Supabase authentication, account/profile, discovery, privacy, storage and Realtime foundation. It does not yet implement messaging or calls.

## Technology stack

| Component | Version |
|---|---:|
| Android Gradle Plugin | 9.0.0 |
| Gradle Wrapper | 9.1.0 |
| Kotlin / Compose compiler plugin | 2.4.0 |
| Hilt | 2.57.1 |
| Supabase Kotlin SDK | 3.8.0 |
| Ktor | 3.5.1 |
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

Run instrumented tests on an API 34 emulator (the CI workflow currently uses API 34):

```bash
./gradlew connectedDebugAndroidTest
```

## Supabase configuration

Set local Gradle properties (do not commit real values):

```properties
SUPABASE_URL=https://YOUR_PROJECT_REF.supabase.co
SUPABASE_PUBLISHABLE_KEY=YOUR_PUBLISHABLE_KEY
```

The Android app must never receive a service-role key, database password or other privileged secret. The phone-discovery Edge Function uses Supabase-managed runtime secrets; it is deployed with JWT verification enabled.

## Phase 2 production deployment

The existing production Supabase project has received the additive Phase 2 migration `20261229131919_tapchat_phase2_account_security`. The production migration ledger currently contains 31 records. The `tapchat-phone-discovery` Edge Function is active at version 1 with JWT verification enabled. The existing `tapchat-push` function remains active at version 3 and was not replaced.

The migration adds account settings, device registration, blocks/reports, private phone-discovery data, profile privacy/presence support, a private profile-image bucket and Realtime publication membership. Existing Auth users, profiles, conversations, messages, status data, push-token records and existing Storage buckets were preserved during deployment.

The historical production migration ledger is not fully represented by source migration files in this repository. Treat the production database as the authoritative baseline; do not replay reconstructed historical migrations against production. The Phase 2 migration is tested in CI against a disposable Phase 1 schema fixture, not against a production clone.

See [docs/PHASE_2_SUPABASE_BACKEND.md](docs/PHASE_2_SUPABASE_BACKEND.md) for implementation and operational notes.

## CI

- `.github/workflows/android-ci.yml`: compile, unit tests, instrumented UI tests, lint, APK assembly and artifact upload.
- `.github/workflows/supabase-ci.yml`: disposable local Supabase stack, schema fixture, SQL migration tests and Deno type-checking.

Phase 2 is not build-verified until all Android CI stages pass on the final feature-branch head. Production deployment does not imply that Android end-to-end acceptance is complete.

## Current scope exclusions

- No complete conversations or messaging implementation.
- No voice/video calls.
- No service-role credential in Android.
- No fake users, messages, profiles or network success.
- No Phase 3 work without explicit approval.
