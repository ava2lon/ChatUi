# ADR-0001: Supabase-backed messaging boundary

- **Status:** Accepted for architecture planning
- **Date:** 2026-12-23
- **Scope:** TapChat Android client in `ava2lon/ChatUi`

## Context

The project decision is to make TapChat a standalone messenger using the existing TapChat Supabase project. Telegram's servers and MTProto are not the target backend. The current repository is already a Kotlin/Compose TapChat application with Room and Supabase dependencies; therefore, the migration should evolve this application rather than grafting Telegram's Android client into the same app.

## Decisions

1. **Backend replacement:** Supabase is the application backend. No Telegram account, MTProto connection, Telegram server, or Telegram API credential is required at runtime.
2. **Preserve the current Android foundation:** Keep the current application ID, Compose UI, Room local database, WorkManager, and Firebase integration unless later evidence justifies a targeted change.
3. **Repository boundary:** UI and ViewModels depend on app-owned domain/repository interfaces. Supabase SDK types stay inside data/remote adapters; Room types stay inside local data adapters.
4. **Durable data:** PostgreSQL is the durable cross-device source of truth. Room is the local cache and offline working store.
5. **Realtime:** Use authenticated private channels. Use Realtime for low-latency event delivery and presence; persist messages before emitting delivery events. Reconcile from durable server state after reconnect. Do not treat an ephemeral event as the only copy of a message.
6. **Security:** Enforce authorization in PostgreSQL RLS and Storage policies. Never ship a Supabase service-role key in the Android app. The publishable key is not a substitute for user authorization.
7. **End-to-end encryption:** Message plaintext and private identity/session keys must remain on clients. Select a maintained, independently reviewed protocol implementation before writing cryptographic code. Do not invent a protocol. Attachment encryption and key lifecycle are part of the E2EE design, not optional follow-up details.
8. **Push notifications:** FCM carries opaque identifiers or generic notification text only; it must not disclose E2EE message plaintext.
9. **Compatibility:** Introduce database and API changes through additive, backward-compatible migrations. Do not destructively rewrite existing TapChat tables during Phase 0.

## Consequences

- Existing UI features can be retained while their data sources are migrated behind repository interfaces.
- Offline send requires durable local outbox records, stable client-generated message IDs, idempotent server writes, retry/backoff, and reconciliation.
- Realtime authorization and database RLS must be tested with multiple users; channel names are not authorization.
- E2EE introduces device identity, signed prekeys, one-time prekeys, session state, key rotation/recovery, multi-device synchronization, and group-key management. These require a separate protocol design and threat model.
- Group voice/video calling is not supplied by Supabase Realtime alone; media transport and TURN/SFU infrastructure require a separate architecture decision.
- Telegram source reuse, if pursued, requires a source/license and NOTICE audit before copying or modifying files.

## Explicit non-goals for Phase 0

- No production schema migration.
- No message encryption implementation.
- No production key registration or prekey APIs.
- No cutover of live message traffic.
- No deletion of existing app features or local data.
