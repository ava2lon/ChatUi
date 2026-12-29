# TapChat Phase 2 Implementation and Deployment Plan

**Repository:** `ava2lon/ChatUi`  
**Feature branch:** `feat/tapchat-backend`  
**PR target:** `main`  
**Architecture base:** Phase 1 foundation branch `feat/tapchat-foundation` (PR #9 remains open and unmerged).  
**Supabase project:** TapChat, `agwilnbnaswwxnrtjjxv`, eu-west-1, PostgreSQL 17.

## Existing project inspection

The production project is active and healthy. Before Phase 2 it had 30 migration records (latest `20261222133018`); the Phase 2 account-security migration is now applied as `20261229131919`, bringing the ledger to 31 records. Existing profiles, conversations, messages, status tables, `tapchat-push`, private `chat-attachments` and `status-media` buckets, and Realtime publication members for `conversation_members`, `messages`, and `statuses` were preserved.

Read-only data checks found **2 existing profile rows and both currently have `username IS NULL`**. The migration preserves those rows and leaves username selection to the account owners; it does not fabricate usernames. One existing device push-token row was found. Existing Auth users, profile rows and the legacy push-token row were preserved; Phase 2 added account settings/private contacts and backfilled the new device registry.

**Production deployment:** the additive Phase 2 migration was rehearsed inside a transaction against the actual production schema, validated, and rolled back before the approved deployment. The production migration ledger now contains 31 records. The `tapchat-phone-discovery` Edge Function is active at version 1 with gateway JWT verification enabled. The existing `tapchat-push` function remains active at version 3 and was not replaced.

Three historical production migration names still lack verified matching SQL source files in the inspected repository history. This is a reproducibility issue for fresh-environment setup; do not replay reconstructed historical migrations against production. The production schema remains the authoritative baseline. No paid Supabase development branch was created, per the user's decision.

## Implementation branch contents

- Supabase Kotlin client boundary with Auth, Postgrest, Storage, Functions and Realtime.
- Auth repository/ViewModel and Compose email registration/login/password-reset flows.
- Keystore-backed encrypted session/PKCE storage and auth deep-link handling.
- Room database version 2 profile-cache migration.
- Profile repository, remote DTOs, username validation, profile editing, private avatar upload and signed URL support.
- Username/display-name discovery with debounce/pagination and trusted exact-phone lookup client.
- Privacy settings and phone-discovery consent UI.
- Authenticated Realtime user-settings subscription with reconnect lifecycle and deduplication.
- Additive SQL migration, pgTAP tests, phone-discovery Edge Function and Supabase SQL CI.

## Toolchain

| Component | Version |
|---|---:|
| Android Gradle Plugin | 9.0.0 |
| Gradle | 9.1.0 |
| Kotlin / Compose compiler plugin | 2.4.0 |
| Hilt | 2.61 |
| Supabase Kotlin SDK | 3.8.0 |
| Ktor | 3.5.1 |
| Compile SDK | 36 |
| Java | 17 |

These versions match the current feature-branch version catalog and Gradle wrapper. AGP 9 built-in Kotlin and KSP are used; KAPT is not applied.

## CI strategy and current gate

Android CI runs compilation, unit tests, instrumented UI tests, lint, APK assembly and artifact upload. Supabase SQL CI uses a disposable local stack, a disposable Phase 1 schema fixture, the Phase 2 migration, pgTAP tests and Deno type-checking. The SQL workflow passed on commit `904ef7e`; it is rerunning after CI workflow and documentation corrections.

Kotlin compilation and unit tests passed on commit `904ef7e`. The instrumented UI job did not complete: the GitHub runner had a `/dev/kvm` device but the runner user lacked permission, forcing slow TCG software emulation. The workflow now grants access to `/dev/kvm` and uses hardware acceleration; this fix must pass before Android can be called build-verified.

## Remaining acceptance gates

1. Obtain a full passing Android CI run on the latest feature-branch head, including instrumented UI tests, lint and debug APK artifact upload.
2. Verify Supabase email provider, SMTP, confirmation and redirect settings, then test registration/login/password reset with a dedicated test account.
3. Verify profile CRUD, username search, profile-image upload and Realtime reconnect using an authenticated test account.
4. Enable leaked-password protection before opening production registration. Auth settings were not changed during Phase 2 deployment.
5. Reconcile the three historical migration names that lack verified matching SQL sources for reproducible fresh-environment setup.

Phase 2 production database migration and the phone-discovery Edge Function are deployed. Phase 3 is out of scope. PR #10 remains open and unmerged unless the user explicitly approves a merge.
