# TapChat — Phase 2 Supabase Backend Foundation

**Status:** Phase 2 database migration and phone-discovery Edge Function are deployed to TapChat production; Android integration and live-flow verification remain in progress.  
**Android:** Kotlin, Jetpack Compose, MVVM, Clean Architecture, UDF, Hilt, Room, DataStore.  
**Supabase project:** TapChat, ref `agwilnbnaswwxnrtjjxv`, region `eu-west-1`, PostgreSQL 17.  
**PR target:** `main`; do not merge without explicit approval.

## 1. Existing project inspection

The connected project is active and healthy. Initial inspection was read-only; production deployment followed explicit user approval and a transaction-scoped rehearsal against the live schema.

Existing resources that must be preserved:

- 31 applied migration records after Phase 2; new version `20261229131919` (`tapchat_phase2_account_security`).
- Existing tables for profiles, conversations, members, messages, device push tokens, statuses, status views/audience/mutes/replies/reactions.
- Existing Auth trigger `on_auth_user_created` calling `public.handle_new_user()`.
- Existing profile search RPC `public.search_profiles(text, integer)`.
- Existing private Storage buckets `chat-attachments` and `status-media`.
- Existing Realtime publication members: `conversation_members`, `messages`, `statuses`.
- Existing deployed Edge Function `tapchat-push` (version 3). It uses a server-side shared webhook secret and service-role credential. It was not modified.

The existing `profiles` table has `id`, `username`, `display_name`, `avatar_path`, `created_at`, and `updated_at`. It does not contain phone numbers. A read-only data check found 2 existing profile rows and **both have `username IS NULL`**. The migration preserves these records and leaves username selection to the account owners; it does not invent usernames. One existing device push-token record was found. Existing Auth users, profile rows and the legacy push-token row were preserved; the migration added settings/private-contact rows and backfilled the new device registry.

Three historical production migration names still have no verified matching SQL source in the inspected repository history. The live schema was inspected directly and the complete Phase 2 migration was rehearsed inside a transaction on production; post-rehearsal checks passed and the transaction was rolled back before the approved deployment. The 30 pre-existing migration records were preserved.

## 2. Implemented in the feature branch

### Database migration

Production-applied migration: `supabase/migrations/20261229131919_phase2_account_security.sql` (remote version `20261229131919`).

The additive migration defines:

- Public profile fields `about`, `last_seen_at`, `is_online`; username format and case-insensitive uniqueness.
- `user_settings` for read receipts, visibility and notification preferences.
- `user_devices` for per-installation metadata and push-token metadata.
- `user_blocks` and `user_reports`.
- Private-schema `profile_contacts` and `phone_discovery_limits`; phone numbers are not added to public `profiles`.
- Owner-scoped RLS and column-level profile grants.
- Auth user creation and verified-phone synchronization triggers.
- Username, profile search, presence, phone-discovery preference, device registration and unregister RPCs.
- A private `profile-images` bucket with owner-path policies, JPEG/PNG/WebP allow-list and 5 MiB limit.
- Additive Realtime publication membership for account settings/devices.

The migration backfills account settings and private phone metadata from Auth, and copies existing `device_push_tokens` into `user_devices` without deleting or replacing the existing token table. The existing `tapchat-push` function remains compatible.

### Trusted phone discovery

Deployed Edge Function: `supabase/functions/tapchat-phone-discovery/index.ts` (production version 1, gateway JWT verification enabled).

- Gateway JWT verification is enabled.
- The function independently validates the bearer token with Supabase Auth.
- It derives the requester UUID from the verified Auth user, not the request body.
- It uses the service-role key only inside the Edge Function runtime.
- The database lookup is rate-limited and returns only permitted profile fields.
- Phone values and bearer tokens are not logged.

It is deployed and active. No service-role credential is included in Android or GitHub Actions.

### Android authentication and profile

Implemented code includes:

- Supabase Kotlin client provider with Auth, Postgrest, Storage, Functions and Realtime plugins.
- Supabase Auth email registration, login, password reset/update, confirmation resend, sign-out and session-state observation.
- Android Keystore-backed AES-GCM session and PKCE verifier persistence.
- Deep-link handling for `tapchat://auth-callback`.
- Auth repository/ViewModel and Compose auth screens.
- Room database version 2 and migration 1→2 for the extended profile cache.
- Profile repository and remote data source; profile reads are cached in Room.
- Username normalization/validation; database uniqueness remains authoritative.
- Profile editing, image upload, phone-discovery consent and privacy preference UI.
- Username/display-name discovery with debounce, bounded pagination and a 60-request/hour server limit; exact phone lookup is delegated to the JWT-verified Edge Function.
- Profile image validation (JPEG/PNG/WebP signatures, maximum 5 MiB) and short-lived signed URL API.

### Realtime foundation

- Application-scoped, authenticated user settings subscription.
- Session coordinator starts/stops the channel when Auth state changes.
- Supabase SDK manages reconnect/rejoin and access-token refresh.
- Channel status is exposed as a StateFlow.
- Events are emitted as invalidations only; row payloads (including device tokens) are not exposed to UI.
- Duplicate events are deduplicated; channel jobs are cancelled and channels removed on sign-out/user change.

This is account/settings infrastructure only. No Phase 3 messaging subscriptions or messaging features have been implemented.

## 3. Configuration

Local Android Gradle properties:

```properties
SUPABASE_URL=https://YOUR_PROJECT_REF.supabase.co
SUPABASE_PUBLISHABLE_KEY=YOUR_PUBLISHABLE_KEY
```

GitHub Actions may use the URL and publishable key for non-privileged checks. The Android client must never receive `SUPABASE_SERVICE_ROLE_KEY`, database passwords, or secret keys.

The phone-discovery Edge Function expects Supabase-managed runtime values `SUPABASE_URL`, `SUPABASE_ANON_KEY`, and `SUPABASE_SERVICE_ROLE_KEY`; these are not Android configuration.

## 4. Testing and CI

- Android CI: Kotlin compilation, unit tests, instrumented UI tests, lint, debug APK assembly and artifact upload.
- Supabase SQL CI: disposable local Supabase stack, disposable Phase 1 schema fixture, production-applied migration, pgTAP policy/ownership tests, Deno type check.
- Room tests cover profile cache fields and persistence after database reopen.
- Validation tests cover username and profile image input.
- Realtime coordinator has a session lifecycle test.

Supabase SQL CI passed disposable local pgTAP and Deno checks on the previous branch head; it is rerunning after the migration filename was aligned to the deployed remote version. The migration passed a transaction-scoped rehearsal against the actual production schema before deployment. Android compilation and unit tests passed, but instrumented UI tests failed on run `52526418286`; lint, APK assembly and artifact upload were skipped. Android is not yet build-verified.

## 5. Deployment and production verification status

| Area | Status |
|---|---|
| Existing Supabase project inspection | Complete; initial inspection read-only |
| Migration SQL | Deployed; remote version `20261229131919` |
| RLS and policy SQL | Deployed; pgTAP passed on disposable fixture; production transaction rehearsal passed |
| Phone discovery Edge Function | Deployed and active, version 1, JWT verification enabled |
| Supabase Auth Android integration | Implemented in code; live email flow not yet verified |
| Profile read/update | Implemented in code; not remotely verified |
| Username uniqueness/search | SQL and Android code prepared; remote behavior not verified |
| Profile image bucket/upload | Private bucket and policies deployed; client upload not yet remotely verified |
| Room profile cache | Implemented; unit tests passed on prior head; latest Android CI pending |
| Realtime settings subscription | Implemented; live reconnect not yet verified |
| Existing production data/resources | Existing Auth/profile/push-token rows preserved; 2 profiles still have no username |
| Production migration history | 30 existing records preserved; 3 legacy migration names still lack verified source-file matches |
| Isolated Supabase development branch | Not created, per user's decision; production transaction rehearsal used instead |

The Supabase Security Advisor also reports leaked-password protection is disabled. Existing unrelated policy/index advisories were observed; they are not silently changed by this phase. Verify and address the Auth setting in the dashboard before enabling production registration.

## 6. Remaining acceptance conditions

1. Resolve the Android instrumented UI test failure and obtain a full passing Android CI run on the latest branch head.
2. Verify Auth email provider, SMTP, confirmation and redirect settings, then test registration/login/password reset with a test account.
3. Verify profile CRUD, username search, profile-image upload and Realtime reconnect using an authenticated test account.
4. Enable leaked-password protection before opening production registration.
5. Reconcile the three unmatched historical migration source names for reproducible fresh-environment setup.

Phase 3 is out of scope. PRs remain open and unmerged unless the user explicitly approves a merge.
