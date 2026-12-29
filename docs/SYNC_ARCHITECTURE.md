# TapChat Offline and Realtime Architecture — Phase 2

## Local profile cache

Room remains the durable local cache. Database version 2 extends `user_profiles` with username, about, avatar object path, last-seen/online metadata and updated timestamp. Migration 1→2 is additive. The profile repository maps remote DTOs into Room and exposes the current user's profile as a Flow.

- Successful remote profile reads update Room.
- Profile edits and username changes require successful remote operations before the cache is refreshed.
- Network failures are surfaced; they are not converted into fake success.
- Public/discovered profiles are cached without phone numbers.
- Private phone numbers are not synchronized into the public profile cache.
- Image bytes are not stored in the profile entity; only the private Storage object path is cached.

## Auth/session coordination

Auth SDK restores the encrypted session. The profile ViewModel observes the signed-in user and refreshes the Room profile. The app requires a real profile and selected username before opening the main navigation.

## Realtime invalidation

A singleton session coordinator observes Auth state and starts/stops the user-scoped Supabase Realtime channel.

- Current Phase 2 subscription: `public.user_settings` filtered by the authenticated user's UUID.
- Realtime is an invalidation signal, not the source of truth.
- The app consumes invalidations and re-reads the durable settings row.
- Supabase Kotlin Realtime manages reconnect/rejoin and access-token refresh.
- Channel status is exposed as StateFlow.
- Event deduplication uses commit timestamp, row identity and action type.
- Event payloads are not exposed to UI; channel jobs and subscriptions are removed on sign-out or user change.

## Offline behavior

A previously cached profile remains available when a refresh fails. The UI surfaces the sync error and does not claim remote changes were saved. First-time sign-in without a network and without a cached profile cannot complete profile setup.

DataStore continues to store local preferences. Server privacy settings are stored in `user_settings`; messaging outbox, conversation sync and attachment retry queues are Phase 3/future work.

## Explicit exclusions

- No messaging implementation or conversation Realtime subscription in Phase 2.
- No guarantee of exactly-once Realtime delivery.
- No local fake message/profile success.
- No E2EE implementation in this phase; real message content must wait for a reviewed protocol decision.
