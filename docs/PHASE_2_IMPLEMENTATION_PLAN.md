# TapChat Phase 2 Implementation Plan

**Repository:** `ava2lon/ChatUi`  
**Implementation branch:** `feat/tapchat-backend`  
**PR target:** `main`  
**Branch point:** `feat/tapchat-foundation` (Phase 1 PR #9 is still open)  
**Supabase project:** `TapChat` (`agwilnbnaswwxnrtjjxv`, eu-west-1, PostgreSQL 17)

## 1. Gate and repository baseline

- Phase 1 CI run #52469792141 passed on `905dbce73f9b1fe7f52819f81a7d3e358edb0475`: Kotlin compile, unit tests, instrumented UI tests, lint, APK assembly and artifact upload.
- Phase 1 PR #9 remains open and unmerged. Phase 2 is stacked on its head so it retains the working Android foundation; the Phase 2 PR will target `main` as requested.
- Android is Kotlin + Compose + Hilt + Room + DataStore + coroutines/Flow. Supabase is currently only a BuildConfig boundary; there is no SDK dependency, auth flow, profile repository or realtime client.
- The current Room database is version 1. Its local `UserProfile` entity stores a `phone_number` field; Phase 2 must avoid syncing other users' private phone numbers into Room and add a tested Room migration before changing that entity.

## 2. Existing Supabase resources — preserve

The connected TapChat project is active and healthy. Inspection found:

- 29 applied migration records, with the latest recorded version `20261222133018`.
- Existing public tables: `profiles`, `conversations`, `conversation_members`, `messages`, `device_push_tokens`, `statuses`, `status_views`, `status_audience_users`, `status_mutes`, `status_replies`, and `status_reactions`.
- Existing auth trigger `on_auth_user_created` invokes `public.handle_new_user()`; that function creates a profile and uses an empty search path.
- Existing profile search RPC `public.search_profiles(text, integer)`; it currently searches display names only.
- Existing private Storage buckets: `chat-attachments` and `status-media`.
- Existing Edge Function `tapchat-push` is active (version 3). Gateway JWT verification is disabled, but the function enforces a separate shared webhook secret before processing webhook payloads. It uses its service-role credential only server-side. Preserve this push pipeline unless a separately tested compatibility change is necessary.
- Realtime publication currently includes `conversation_members`, `messages`, and `statuses`.
- No Supabase development branches exist.
- The repository currently contains no `supabase/` directory or checked-in SQL migration history. The remote migration ledger therefore cannot safely be treated as reproducible from this repository yet.

### Important existing security and data findings

- `public.profiles` currently has columns `id`, `username`, `display_name`, `avatar_path`, `created_at`, and `updated_at`. It has no phone-number column.
- Its SELECT policy allows authenticated users to read all profile rows. Existing grants are column-level for the current six columns. Do **not** add phone numbers to this table or expose new private fields through its existing SELECT policy.
- The two existing profile rows currently have no username. Do not invent or backfill usernames; require username setup after those users next authenticate.
- Existing `device_push_tokens` is used by `tapchat-push`. Keep it compatible while adding richer device metadata; any dual-write must be transactional and idempotent.
- Supabase Security Advisor reports leaked-password protection is disabled. Enable it in the Auth dashboard before production registration is enabled. The current connected management tools do not expose the full Auth provider/SMTP/redirect configuration, so those settings require dashboard verification.

## 3. Migration and data model strategy

All SQL changes are additive. No production migration will be applied until the migration history is reconciled and the migration has passed isolated database tests.

1. Import/reconcile the existing remote schema and 29-version migration ledger into version control. Do not create fake no-op historical migrations. Until the complete baseline is available, mark the new migration as **prepared, not deployable**.
2. Extend `profiles` with non-sensitive public profile fields only: `about`, `last_seen_at`, and `is_online`. Enforce normalized usernames with a case-insensitive unique index and a database check. Keep existing users' usernames nullable until they choose one.
3. Keep phone numbers in a non-exposed private schema/table, never in the publicly selectable `profiles` table. Only an authenticated, rate-limited server-side exact-match discovery operation may use phone data. Do not expose phone enumeration.
4. Add `user_settings` with owner-only RLS for privacy, read receipts, last-seen/profile-photo/online visibility, and notification preferences.
5. Add `user_devices` for device metadata. Preserve `device_push_tokens` for the existing notification function; provide one transactional registration operation to keep the two registries consistent if push tokens are written in both.
6. Add `user_blocks` with self-only insert/delete and `user_reports` with reporter-only insert/read. Report status changes remain trusted-server/admin only.
7. Update the existing auth trigger function, retaining its fixed empty search path and idempotent profile creation, to initialize settings without overwriting existing rows.
8. Update profile search to support exact/prefix username and display-name search, bounded pagination, self-exclusion and blocked-user filtering. Return only explicitly permitted profile fields.
9. Add a private `profile-images` Storage bucket with image MIME allow-list, 5 MiB limit, owner-scoped object paths and authenticated read policies that respect profile-photo visibility. Do not alter the existing media buckets or their policies.
10. Add only the necessary user-scoped profile/settings tables to the existing Realtime publication after RLS and grants are verified. Do not replace existing publication members.

## 4. Android integration plan

### SDK and build compatibility

- The app currently uses Kotlin 1.9.23 / AGP 8.7.0 / Gradle 8.9. The current stable Supabase Kotlin SDK line selected for this Android baseline is 3.8.0; the new official 4.0.0 line is still public alpha. The current stable SDK toolchain is newer than Phase 1.
- Use the stable 3.9.0 SDK line rather than adopting the 4.0.0 alpha in a production foundation.
- Upgrade Kotlin/Compose compiler/AGP/Gradle as one tested toolchain change. Target Kotlin 2.3.21 with the Kotlin Compose compiler plugin, AGP 8.13.0 and Gradle 8.14.1; use Hilt 2.57.1 and compile against stable API 36 for the SDK transitive AndroidX requirements (subject to dependency-resolution and CI verification). Use a Ktor Android engine with WebSocket support for Realtime and pin all SDK/Ktor versions.
- Keep the Supabase URL and publishable key in BuildConfig. No service-role or secret key may enter Android, source control or build artifacts.

### Feature sequence

1. Hilt singleton Supabase client, authenticated session store, typed DTOs and error mapping.
2. Auth repository/use cases/ViewModel and Compose registration, login, verification-pending, password-reset and logout screens. Use Supabase Auth only for passwords and sessions.
3. Deep-link handling for email confirmation and password recovery; verify Dashboard redirect URLs and SMTP/provider configuration before claiming live email flows work.
4. Profile repository and Room cache; profile creation uses the existing database trigger, and username setup uses the database unique constraint as the final authority.
5. Privacy-aware profile lookup by username; exact phone lookup goes through a JWT-verified Edge Function with rate limiting and no client access to the phone table.
6. Private profile image upload and signed URL retrieval.
7. Realtime client abstraction with authenticated lifecycle, connection-state Flow, reconnect, cleanup and deduplication. No Phase 3 messaging implementation.
8. Room migrations, offline profile cache and tests for repository/session behavior.

## 5. Test and CI strategy

- Android: unit tests for auth/profile/discovery repositories and ViewModels; session restoration; DTO mapping; username validation; Room migration/cache; offline/error behavior; realtime lifecycle.
- Database: pgTAP tests for ownership, cross-user denial, phone isolation, username uniqueness, report immutability, device ownership, Storage policies and function execution grants.
- Integration: use a disposable local Supabase stack or a dedicated Supabase development branch with isolated test users. Never run destructive tests against the production project.
- CI: Android compile, unit tests, lint, debug APK; SQL formatting/lint and pgTAP against isolated infrastructure; secret scanning; upload APK only on successful checks.
- No CI secret should be printed. The repository's previously confirmed Actions variables include URL and publishable key only; do not add a service-role key for Android tests.

## 6. Deployment and approval boundaries

- No production schema migration, Storage bucket creation, RLS change, Auth setting change, Edge Function deployment or secret rotation is part of the initial code preparation.
- A Supabase development branch was quoted at **$0.01344/hour**. It has not been created. Explicit cost approval is required before creating it.
- The live project has 29 remote migration records but no corresponding checked-in migration files. A complete schema baseline/reconciliation is a hard deployment gate; do not run `db push` until resolved.
- Supabase Auth email provider, SMTP and redirect URLs need dashboard inspection/configuration before live email verification and password reset can be end-to-end verified.
- PR #9 and the Phase 2 PR remain unmerged. Phase 3 is out of scope.

## 7. Acceptance status at start of Phase 2

| Gate | Status |
|---|---|
| Phase 1 CI | PASS |
| Phase 1 PR | Open, unmerged |
| TapChat Supabase project access | PASS |
| Existing schema/resource inspection | PASS |
| Existing remote migration source parity | BLOCKED — 29 remote records, no local source |
| Supabase isolated test environment | BLOCKED — development branch requires cost approval |
| Auth provider/SMTP/redirect settings | NOT VERIFIED — dashboard settings unavailable through current connector |
| Phase 2 implementation | Not started at plan commit |
