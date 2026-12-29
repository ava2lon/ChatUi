# TapChat Database Schema — Phase 2

**Migration:** `supabase/migrations/20261229120000_phase2_account_security.sql`  
**State:** Prepared only; not deployed. The existing production migration ledger has 30 records whose source files are not in this repository. Do not run production `db push` until baseline parity is resolved.

## Existing tables preserved

The production project already contains `profiles`, `conversations`, `conversation_members`, `messages`, `device_push_tokens`, and status-related tables. Existing Storage buckets `chat-attachments` and `status-media`, the `tapchat-push` Edge Function, and existing Realtime publication members are preserved.

## Account tables

### `public.profiles`

Existing columns: `id`, `username`, `display_name`, `avatar_path`, `created_at`, `updated_at`.

Additive columns:

| Column | Type | Exposure |
|---|---|---|
| `about` | text, max 160 | Approved public profile field |
| `last_seen_at` | timestamptz | Not directly selectable by authenticated clients |
| `is_online` | boolean | Not directly selectable by authenticated clients |

Username is nullable until selected by the user. A check constraint enforces lowercase `[a-z0-9_]{3,24}`; a unique index on `lower(username)` prevents case-insensitive duplicates. Authenticated clients receive column-level SELECT/UPDATE grants only; profile creation and privileged fields are server-controlled.

### `public.user_settings`

- Primary key/FK: `user_id → auth.users.id`, cascade on account deletion.
- `read_receipts_enabled`
- `last_seen_visibility`, `profile_photo_visibility`, `online_visibility` (`everyone` or `nobody`)
- `notifications_enabled`
- `notification_preferences` JSON object
- `created_at`, `updated_at`

RLS permits each user to read/update only their own row. The Auth trigger creates settings; clients cannot insert rows or change `user_id`.

### `public.user_devices`

- `id` UUID primary key.
- `user_id` FK to Auth, cascade on account deletion.
- `device_id` UUID; unique with `user_id`.
- `device_name`, `platform` (currently Android), `push_token`.
- `last_active_at`, `created_at`, `updated_at`.

Clients can read only their own rows. Registration/unregistration uses authenticated RPCs. Existing `device_push_tokens` remains the source consumed by the deployed push function; the registration RPC transactionally keeps both tables aligned.

### `public.user_blocks`

Composite primary key `(blocker_id, blocked_id)`; both reference Auth users; self-blocking is prohibited. The authenticated caller can insert/delete only their own block rows. Search, presence and profile-image authorization filter either-direction blocks.

### `public.user_reports`

UUID primary key; reporter and reported Auth users; constrained reason/status; bounded description; timestamps. Reporters can insert/read only their own reports. Moderation status is not client-updatable.

## Private phone data

### `private.profile_contacts`

- `user_id` primary key/FK to Auth.
- Nullable E.164 `phone_number`.
- `phone_discoverable` consent flag.
- `updated_at`.

RLS is enabled and all direct access is revoked from public, anon and authenticated roles. Verified phone changes are synchronized from `auth.users`. The public `profiles` table never receives phone numbers.

### `private.phone_discovery_limits`

Per-user hourly request window and counter. Only the trusted lookup function can use it.

## RPCs

- `set_my_username`: authenticated self-service, normalized username; database unique index is final authority.
- `search_profiles_page`: authenticated, bounded/paginated username and display-name search; filters blocks and profile-photo visibility; rate-limited to 60 requests per user per hour.
- `search_profiles`: existing RPC signature retained as a wrapper to the privacy-aware search.
- `get_profile_presence` / `update_my_presence`: presence is returned through a controlled RPC, not direct column grants; blocks are respected.
- `get_my_phone_discoverable` / `set_my_phone_discoverable`: self-only preference; enabling requires a verified phone.
- `register_user_device` / `unregister_user_device`: authenticated device ownership and legacy push-token synchronization.
- `lookup_phone_discovery`: service-role only; exact E.164 match, target consent, block filtering, bounded output and hourly rate limit.
- `can_view_profile_image`: Storage policy helper respecting owner, visibility and blocks.

Security-definer functions use a fixed search path and have explicit execution grants.

## Storage

New private bucket: `profile-images`.

- Maximum size: 5 MiB.
- MIME allow-list: JPEG, PNG, WebP.
- Object path: `{auth-user-uuid}/{random-uuid}.{jpg|png|webp}`.
- Owner-scoped upload/update/delete; read policy checks profile-photo visibility and block state.
- Signed download URLs are short-lived.

The existing `chat-attachments` and `status-media` buckets are unchanged.

## Realtime

The migration adds `user_settings` and `user_devices` to the existing `supabase_realtime` publication without removing `conversation_members`, `messages`, or `statuses`. The Android Phase 2 manager subscribes only to the authenticated user's `user_settings` row.

## Indexes

- `profiles_username_ci_unique_idx` on `lower(username)` where username is non-null.
- `user_devices_user_last_active_idx` on `(user_id,last_active_at DESC)`.
- `user_blocks_blocked_idx` on `(blocked_id,blocker_id)`.
- `user_reports_reporter_created_idx` and `user_reports_reported_created_idx`.
- `profile_contacts_discoverable_phone_idx` partial index for opted-in E.164 records.

All migration statements are additive or replace existing function bodies while preserving their signatures. Existing records are not deleted.
