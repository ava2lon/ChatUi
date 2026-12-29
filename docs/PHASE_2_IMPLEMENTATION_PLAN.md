# TapChat Phase 2 Implementation and Deployment Plan

**Repository:** `ava2lon/ChatUi`  
**Feature branch:** `feat/tapchat-backend`  
**PR target:** `main`  
**Architecture base:** Phase 1 foundation branch `feat/tapchat-foundation` (PR #9 remains open and unmerged).  
**Supabase project:** TapChat, `agwilnbnaswwxnrtjjxv`, eu-west-1, PostgreSQL 17.

## Existing project inspection

Initial inspection confirmed an active, healthy TapChat project with 30 pre-existing migration records (latest `20261222133018`); the Phase 2 migration has since been applied as record `20261229131919`, existing profiles/conversations/messages/status tables, a deployed `tapchat-push` function, private `chat-attachments` and `status-media` buckets, and Realtime publication membership for `conversation_members`, `messages`, and `statuses`.

Read-only data checks found **2 existing profile rows and both currently have `username IS NULL`**. The migration therefore preserves those rows and leaves username selection to the account owners; it does not fabricate usernames. The case-insensitive unique index applies to non-null usernames. One existing device push-token row exists. Existing Auth users, profile rows and the legacy push-token row were preserved; Phase 2 added account settings/private contacts and backfilled the new device registry.

**Production deployment:** the Phase 2 account-security migration is deployed as remote version `20261229131919`. The complete migration was first rehearsed inside a transaction against the actual production schema, checked, and rolled back; the approved deployment then succeeded. All 30 prior migration records were preserved. Three historical migration names still lack verified matching SQL source files in the inspected repository history, which must be resolved for reproducible fresh-environment builds.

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

## Toolchain selected for compatibility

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

The versions above reflect the current feature-branch version catalog and Gradle wrapper. AGP 9 built-in Kotlin and KSP are used; KAPT is not applied. The build uses AGP 9 built-in Kotlin with KSP for Hilt and Room; the latest branch CI has passed Kotlin compilation. Android Kotlin compilation and unit tests passed, but instrumented UI tests failed on run `52526418286`; lint and APK packaging were skipped. The complete toolchain remains pending final verification.

## CI strategy

Android CI runs compilation, unit tests, instrumented UI tests, lint, APK assembly and artifact upload. Supabase SQL CI uses a disposable local stack, a disposable Phase 1 schema fixture, the prepared migration, pgTAP tests and Deno type-checking. Local CI uses a disposable fixture. In addition, the Phase 2 migration passed a transaction-scoped rehearsal against the actual production schema before deployment.

## Remaining blockers and approval gates

1. Reconcile all 30 remote migration records with a reproducible schema baseline.
2. Test the additive migration against an isolated clone of the actual TapChat schema.
3. Verify Supabase email provider, SMTP, confirmation and redirect settings in the dashboard.
4. Address the Security Advisor finding that leaked-password protection is disabled before production registration.
5. Confirm final Android and database CI success on the latest branch SHA.
6. Only after isolated verification, request explicit approval for production migration and Edge Function deployment.

No Supabase development branch has been created, per the user's decision. Production Phase 2 migration `20261229131919` and Edge Function `tapchat-phone-discovery` v1 are deployed. Existing `tapchat-push`, chat/status data and media buckets were preserved. Auth settings were not changed. Phase 3 is out of scope.
