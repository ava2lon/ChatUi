# TapChat Architecture Baseline

## Product objective

TapChat is a native Android messaging application targeting WhatsApp-level functional parity. It will use original TapChat branding and independently implemented code. This document is the initial architecture baseline; individual features must be delivered in tested vertical slices.

## Platform and client

- Android application written in Kotlin.
- Jetpack Compose and Material 3 for the UI.
- Single-activity architecture with Navigation Compose.
- MVVM with unidirectional data flow; repositories isolate data sources.
- Kotlin coroutines and Flow for asynchronous work.
- Room is the durable local source for the on-device conversation timeline and outgoing queue.
- DataStore stores non-sensitive preferences. Android Keystore protects locally held key-encryption material.
- WorkManager handles durable background retries and upload/download work.
- Hilt provides dependency injection.
- Gradle Kotlin DSL, version catalog, Java 17 toolchain; Android SDK and dependency versions are pinned and verified in CI.

## Backend

The intended backend is the user's existing Supabase project:

- Supabase Auth for phone-based identity and OTP/session lifecycle, subject to provider configuration and regional delivery constraints.
- Postgres for account, conversation, membership, message-envelope, receipt and device metadata.
- Supabase Realtime for low-latency event delivery, not as the durable message store.
- Supabase Storage for encrypted attachment blobs.
- Edge Functions only for narrowly scoped server-side operations that cannot safely run in an untrusted client.
- Row Level Security on every exposed user-data table; policies must enforce conversation membership and participant ownership.
- Android clients may contain only the Supabase publishable key. Never embed service-role or secret keys in the APK.

The local Room database provides offline-first reads and a durable outgoing queue. Postgres is the cross-device synchronization source of truth. Realtime events trigger reconciliation; clients must fetch missed records after reconnect and must not assume every event is delivered exactly once.

## Messaging consistency

- Generate a stable client message UUID before enqueueing.
- Persist outgoing messages locally before network submission.
- Use a server-enforced uniqueness constraint for sender/device + client message ID to make retries idempotent.
- Model explicit states: queued, sending, sent, delivered, read, failed.
- Reconcile server acknowledgements and receipt events into Room transactions.
- Paginate history and avoid loading unbounded conversations.
- Enforce authorization in Postgres RLS and trusted server operations, never only in the UI.

## End-to-end encryption

E2EE is a release requirement, not a UI label. Do not invent a cryptographic protocol or claim E2EE while messages are merely protected by TLS or database encryption.

Before production messaging, select and document a maintained, independently reviewed protocol/library compatible with Android and the required multi-device model. The design must cover identity keys, signed prekeys, one-time prekeys, session establishment, ratcheting/forward secrecy, device linking/revocation, key rotation, safety-number verification, encrypted attachment keys, backup/recovery semantics, and protocol test vectors. Server-side message content must remain ciphertext. Do not store plaintext message bodies, attachment keys, or private identity keys on Supabase.

If a supported audited protocol cannot be integrated and verified in an early milestone, ship only a clearly marked development build with messaging disabled for real user data; do not silently downgrade security.

## Calls

Audio/video calling requires a dedicated real-time media stack (for example, WebRTC) and a signaling design. Supabase Realtime may carry call signaling but is not the media transport. Calls require permission handling, foreground service lifecycle, ICE/TURN configuration, call state recovery, and push-based incoming-call wake-up. No fake call controls.

## Notifications

Use FCM for push delivery. Push payloads must not contain plaintext message content. Notifications should use generic text unless a locally decrypted preview is available and the user's privacy setting permits it.

## Security and privacy

- RLS enabled on all exposed tables, with least-privilege grants and membership-scoped policies.
- No service-role key, private key, access token, or secrets in source control or build artifacts.
- Validate all input at client and server boundaries.
- Rate-limit OTP, discovery, group creation, and other abuse-prone operations.
- Minimize contact discovery data; do not upload the address book wholesale.
- Define account deletion, data retention, block/report, and abuse-response flows before public launch.
- Keep logs free of message plaintext, tokens, and sensitive identifiers.

## Quality gates

Every milestone must include:
- Kotlin compilation and Android lint/static checks.
- Unit tests for ViewModels, repositories, state transitions and message idempotency.
- Database migration/policy tests for backend changes.
- UI tests for critical navigation and send/receive flows.
- Dependency and secret scanning.
- Debug APK build; signed release builds only from protected CI secrets.
- CI results inspected before merging.

## Explicit non-goals for the first vertical slice

- No claim of complete WhatsApp parity from static mock screens.
- No fake encryption, simulated calls, hard-coded contacts, or in-memory-only message persistence.
- No direct writes to main; work lands through reviewable pull requests.
