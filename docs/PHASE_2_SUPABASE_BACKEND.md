# TapChat — Phase 2 Supabase Backend Foundation

**Status:** Implementation in progress; code and migration files are on `feat/tapchat-backend`. Nothing has been deployed to the production Supabase project.  
**Android:** Kotlin, Jetpack Compose, MVVM, Clean Architecture, UDF, Hilt, Room, DataStore.  
**Supabase project:** TapChat, ref `agwilnbnaswwxnrtjjxv`, region `eu-west-1`, PostgreSQL 17.  
**PR target:** `main`; do not merge without explicit approval.

## 1. Existing project inspection

The connected project is active and healthy. Inspection was read-only.

Existing resources that must be preserved:

- 30 applied migration records; latest recorded version `20261222133018`.
- Existing tables for profiles, conversations, members, messages, device push tokens, statuses, status views/audience/mutes/replies/reactions.
- Existing Auth trigger `on_auth_user_created` calling `public.handle_new_user()`.
- Existing profile search RPC `public.search_profiles(text, integer)`.
- Existing private Storage buckets `chat-attachments` and `status-media`.
- Existing Realtime publication members: `conversation_members`, `messages`, `statuses`.
- Existing deployed Edge Function `tapchat-push` (version 3). It uses a server-side shared webhook secret and service-role credential. It was not modified.

The existing `profiles` table has `id`, `username`, `display_name`, `avatar_path`, `created_at`, and `updated_at`. It does not contain phone numbers. A read-only data check found 2 existing profile rows and **both have `username IS NULL`**. The migration preserves these records and leaves username selection to the account owners; it does not invent usernames. One existing device push-token record was found. No existing data was changed.

The repository did not contain the 29 historical migration source files. This is a hard deployment gate: the new migration is explicitly marked prepared-only until remote migration history and the repository baseline are reconciled. Do not run `supabase db push` against production yet.

## 2. Implemented in the feature branch

### Database migration

Prepared file: `supabase/migrations/20261229120000_phase2_account_security.sql`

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

Prepared Edge Function: `supabase/functions/tapchat-phone-discovery/index.ts`.

- Gateway JWT verification is enabled.
- The function independently validates the bearer token with Supabase Auth.
- It derives the requester UUID from the verified Auth user, not the request body.
- It uses the service-role key only inside the Edge Function runtime.
- The database lookup is rate-limited and returns only permitted profile fields.
- Phone values and bearer tokens are not logged.

It is not deployed. No service-role credential is included in Android or GitHub Actions.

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
- Supabase SQL CI: disposable local Supabase stack, disposable Phase 1 schema fixture, prepared migration application, pgTAP policy/ownership tests, Deno type check.
- Room tests cover profile cache fields and persistence after database reopen.
- Validation tests cover username and profile image input.
- Realtime coordinator has a session lifecycle test.

CI results are tracked on the branch and must pass on the final head before the implementation can be considered build-verified. Local fixture tests do not replace testing against a clone of the actual production schema.

## 5. Deployment and production verification status

| Area | Status |
|---|---|
| Existing Supabase project inspection | Complete, read-only |
| Migration SQL | Prepared; not deployed |
| RLS and policy SQL | Prepared; passed pgTAP tests against the disposable Phase 1 fixture; production-schema verification pending |
| Phone discovery Edge Function | Prepared; not deployed |
| Supabase Auth Android integration | Implemented in code; live email flow not yet verified |
| Profile read/update | Implemented in code; not remotely verified |
| Username uniqueness/search | SQL and Android code prepared; remote behavior not verified |
| Profile image bucket/upload | SQL and Android code prepared; not deployed or verified |
| Room profile cache | Implemented; Android unit-test job in progress on current head |
| Realtime settings subscription | Implemented; live reconnect not yet verified |
| Existing production data/resources | Untouched; 2 profile rows currently have no username |
| Production migration history parity | Blocked: 29 remote records have no local source files |
| Isolated Supabase development branch | Not created; estimated branch compute cost is USD 0.01344/hour; awaiting approval |

The Supabase Security Advisor also reports leaked-password protection is disabled. Existing unrelated policy/index advisories were observed; they are not silently changed by this phase. Verify and address the Auth setting in the dashboard before enabling production registration.

## 6. Hard stop conditions

Do not deploy or modify production until:

1. The 29 historical migration records are reconciled with a reproducible local schema baseline.
2. The additive migration is tested against an isolated clone of the actual TapChat schema.
3. Auth email provider, SMTP, verification and redirect settings are verified.
4. Android CI and database CI pass on the final branch head.
5. The user explicitly approves any production migration or Edge Function deployment.

Phase 3 is out of scope. PRs remain open and unmerged unless the user explicitly approves a merge.
