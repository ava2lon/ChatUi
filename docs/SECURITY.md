# TapChat Security Model — Phase 2

## Trust boundaries

- Supabase Auth is the identity authority. Android never stores passwords outside the Auth SDK request lifecycle.
- `auth.uid()` is the source of caller identity for RLS and self-service RPCs.
- Postgres RLS and column grants are the authorization boundary; Compose visibility is not security.
- The Android APK contains only the project URL and publishable key.
- Service-role credentials are server-only and must never enter Android, GitHub source, BuildConfig, APKs, ordinary CI secrets, or logs.

## Existing production assets

The deployed `tapchat-push` Edge Function remains untouched. It has gateway JWT verification disabled but performs its own shared webhook-secret validation and uses server-side credentials. Do not weaken or replace this flow as part of profile/auth work.

Existing private buckets `chat-attachments` and `status-media` and existing Realtime publication members are preserved.

## Account and profile authorization

- Profiles are created by the Auth trigger.
- Authenticated clients cannot insert profiles or change profile IDs.
- Column-level grants permit only approved public fields and self-service display fields.
- Presence fields are not directly selectable; access is through a controlled RPC.
- Private phone numbers live in `private.profile_contacts`, with RLS enabled and direct client privileges revoked.
- Phone discovery is opt-in, exact E.164 only, rate-limited, block-aware, and performed through a JWT-verified Edge Function. Username/display-name search is bounded, wildcard-safe, paginated and limited to 60 requests per user per hour.
- Username uniqueness is enforced by a case-insensitive database index, not a client-side availability check.
- Blocks are enforced in username search, phone discovery, presence and profile image visibility.

## RLS policy summary

- `user_settings`: self SELECT/UPDATE; no client INSERT/DELETE.
- `user_devices`: self SELECT; writes through authenticated registration RPCs.
- `user_blocks`: self SELECT/INSERT/DELETE.
- `user_reports`: self SELECT/INSERT; status/moderation fields are not client-writable.
- `private.profile_contacts` and `private.phone_discovery_limits`: no direct client access.
- `profiles`: existing RLS retained, with column-level grants to prevent private-field exposure.

## Storage

The deployed `profile-images` bucket is private, limited to 5 MiB and JPEG/PNG/WebP. Object names are UUID-scoped. Upload/update/delete are owner-only; reads respect profile-photo visibility and blocks. Existing media buckets are not changed.

## Android session storage

Supabase Auth session and PKCE verifier persistence use Android Keystore-backed AES-GCM encryption. Backup is disabled for the application. Session tokens are not logged. Deep links are limited to the TapChat auth callback.

## Edge Function secrets

`tapchat-phone-discovery` is configured with gateway JWT verification. It verifies the caller with Auth, derives the requester UUID from the verified user, and uses `SUPABASE_SERVICE_ROLE_KEY` only inside the protected Edge Function runtime. Error logs contain only an error code, not phone numbers or tokens. The function is deployed and active in production with gateway JWT verification enabled.

## Current security advisories

Supabase Security Advisor reported leaked-password protection disabled. Verify and enable this Auth setting in the Supabase dashboard before enabling production registration. Existing unrelated permissive-policy and unindexed-FK advisories were observed and are not silently modified by this phase.

## Deployment gate

The Phase 2 migration is deployed to production as version `20261229131919` after a transaction-scoped rehearsal against the live production schema. Three historical migration names still lack verified matching source files in the inspected repository history; reconcile these for reproducible fresh-environment builds.
