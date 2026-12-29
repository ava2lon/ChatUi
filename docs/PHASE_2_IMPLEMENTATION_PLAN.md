# TapChat Phase 2 Implementation and Deployment Plan

**Repository:** `ava2lon/ChatUi`  
**Feature branch:** `feat/tapchat-backend`  
**PR target:** `main`  
**Architecture base:** Phase 1 foundation branch `feat/tapchat-foundation` (PR #9 remains open and unmerged).  
**Supabase project:** TapChat, `agwilnbnaswwxnrtjjxv`, eu-west-1, PostgreSQL 17.

## Existing project inspection

Read-only inspection confirmed an active, healthy TapChat project with 30 applied migration records (latest `20261222133018`), existing profiles/conversations/messages/status tables, a deployed `tapchat-push` function, private `chat-attachments` and `status-media` buckets, and Realtime publication membership for `conversation_members`, `messages`, and `statuses`.

Read-only data checks found **2 existing profile rows and both currently have `username IS NULL`**. The migration therefore preserves those rows and leaves username selection to the account owners; it does not fabricate usernames. The case-insensitive unique index applies to non-null usernames. One existing device push-token row exists. No production data or resources were modified.

**Deployment blocker:** the 30 remote migration records have no matching SQL source files in this repository. A reproducible baseline must be reconstructed/reconciled before any production `db push`. The new migration is explicitly prepared-only.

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

The versions above reflect the current feature-branch version catalog and Gradle wrapper. AGP 9 built-in Kotlin and KSP are used; KAPT is not applied. The build uses AGP 9 built-in Kotlin with KSP for Hilt and Room; the latest branch CI has passed Kotlin compilation. Full Android CI is still in progress on the latest branch SHA, so the complete toolchain remains pending final verification.

## CI strategy

Android CI runs compilation, unit tests, instrumented UI tests, lint, APK assembly and artifact upload. Supabase SQL CI uses a disposable local stack, a disposable Phase 1 schema fixture, the prepared migration, pgTAP tests and Deno type-checking. Local CI is not a substitute for a clone of the actual production schema.

## Remaining blockers and approval gates

1. Reconcile all 30 remote migration records with a reproducible schema baseline.
2. Test the additive migration against an isolated clone of the actual TapChat schema.
3. Verify Supabase email provider, SMTP, confirmation and redirect settings in the dashboard.
4. Address the Security Advisor finding that leaked-password protection is disabled before production registration.
5. Confirm final Android and database CI success on the latest branch SHA.
6. Only after isolated verification, request explicit approval for production migration and Edge Function deployment.

No Supabase development branch has been created. The branch-cost estimate requires confirmation of the organization before it can be requested. No production migration, bucket, policy, Auth setting, secret or Edge Function has been changed. Phase 3 is out of scope.
