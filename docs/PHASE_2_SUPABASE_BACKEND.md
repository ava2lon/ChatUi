# Phase 2 — Supabase Backend Architecture

**Status:** Architecture proposal only; not implemented.  
**Target:** Existing Supabase project; native Android client (Kotlin, Jetpack Compose).  
**Prerequisite:** Phase 1 CI gate passed on branch head b910f45a9e066834b1c0ac81d9ad5268031a19b9.  
**Scope boundary:** No database migrations, Supabase configuration changes, Edge Function deployment, secret creation, or Android backend integration are authorized by this document.

## 1. Architecture principles and trust boundaries

- Supabase Auth is the sole authority for user authentication and session identity.
- Postgres is the durable cross-device source of truth for authorized account, conversation, message-envelope, and receipt state.
- Room is the Android client's durable local persistence layer and offline read model/outbox.
- Realtime is an ephemeral low-latency notification channel, not the durable message store or a guaranteed event log.
- Storage contains encrypted attachment objects only.
- RLS and narrowly scoped trusted server-side operations enforce authorization. UI visibility is never an authorization boundary.
- Android may contain only the Supabase project URL and publishable key. Service-role/secret keys, database passwords, and privileged credentials must never enter the APK, Gradle BuildConfig, source control, client logs, or untrusted CI jobs.
- No fabricated users, contacts, conversations, messages, receipts, delivery states, or call activity.
- E2EE is a release requirement for real message content. Do not design a proprietary cryptographic protocol.

## 2. Supabase Auth and account lifecycle

- Use Supabase Auth phone OTP as the identity provider, subject to provider availability, regional delivery, anti-abuse controls, and verified project configuration.
- The client requests OTP and completes verification through the supported Auth SDK/API. Never implement OTP verification against application tables.
- Persist sessions using supported secure SDK handling; keep refresh tokens out of logs and ordinary preferences.
- Handle token refresh, expired/revoked sessions, sign-out, account deletion, and multi-device sessions explicitly.
- Treat the Auth user UUID (auth.uid()) as the stable principal; never use phone numbers as primary keys.
- Enforce OTP request/verification rate limits and abuse controls at Auth/provider and trusted server boundaries.
- Account deletion must define retention, storage cleanup, conversation ownership, and deletion propagation before implementation.

## 3. Profiles and device lifecycle

Proposed logical records:
- profiles: one row per Auth user, with public display name and deliberately limited profile fields.
- user_devices: per-installation device identifier, platform, public protocol identity metadata, push-token metadata, creation/last-seen/revocation timestamps.
- Keep private identity keys and session secrets on-device, protected by Android Keystore-backed key encryption where supported. Never upload private keys.
- Profile creation/update must be tied to the authenticated user. Clients may update only explicitly permitted columns on their own profile.
- Device registration, revocation, and key publication require ownership checks and replay-safe operations.
- Push tokens are sensitive routing data: restrict reads, rotate on refresh, and delete on sign-out/device revocation.

## 4. Phone and username discovery

- Phone discovery is opt-in and requires explicit, revocable contact permission.
- Do not upload a raw address book or expose a bulk user directory.
- Prefer a trusted server-side matching flow using keyed, rate-limited, privacy-reviewed matching. Plain client-side hashes of phone numbers are not sufficient privacy protection.
- Normalize phone numbers to E.164 before matching; avoid returning phone numbers or account existence to unauthorized callers.
- Username lookup, if supported, must use normalized unique handles, anti-enumeration controls, rate limits, and privacy settings.
- Return only minimum profile fields needed to initiate a contact request/conversation.
- Document consent, retention, deletion, abuse reporting, and applicable privacy obligations before enabling discovery.

## 5. Conversations and participants

Proposed logical records:
- conversations: opaque UUID, type, creator, created/updated timestamps, and non-sensitive settings.
- conversation_participants: conversation UUID, user UUID, role, join/leave state, and timestamps.
- Membership changes must be authorized and auditable. Group administration rules must be enforced server-side.
- A user may read conversation metadata only while an active participant, subject to explicitly defined history/leave policy.
- Clients cannot add arbitrary users or promote administrators through unrestricted row writes.
- Use database constraints for valid roles, membership uniqueness, and referential integrity.
- Define group invite, removal, leave, and ownership-transfer behavior before implementing UI flows.

## 6. Durable message persistence and synchronization

Proposed logical message-envelope fields:
- Server message UUID; conversation UUID; sender Auth UUID; sender device UUID.
- Stable client-generated message UUID/idempotency key.
- Encrypted payload/envelope and protocol metadata; server timestamps; optional reply/reference metadata that does not reveal plaintext.
- No plaintext body, attachment encryption key, or private cryptographic material in Postgres.
- Enforce a unique constraint on authenticated sender/device scope plus client message UUID so retries cannot create duplicate durable messages.
- A trusted submission path validates current membership, sender/device binding, envelope size/type limits, and idempotency before insert.
- Server timestamps determine durable ordering; clients tolerate delayed acknowledgements and clock skew.
- History APIs use cursor/keyset pagination (stable timestamp + UUID cursor), bounded page sizes, and membership checks. Avoid unbounded timeline queries.
- Realtime events announce inserts/updates; after reconnect or a detected gap, fetch durable rows from the last confirmed cursor.

## 7. Realtime subscriptions

- Subscribe only to the minimum event set for conversations the authenticated user is currently authorized to observe.
- RLS governs any Postgres Changes exposure; subscription filters are optimization, not security boundaries.
- Treat events as hints that durable state changed. Deduplicate by server message UUID and reconcile against Postgres.
- Handle reconnect, token refresh, channel errors, app backgrounding, missed events, duplicate events, and out-of-order delivery.
- Do not store essential state only in a Realtime event or rely on exactly-once delivery.
- Keep presence and typing indicators ephemeral, rate-limited, and separate from durable message history.

## 8. Delivery and read receipts

- Define receipt semantics precisely: accepted/sent by server, delivered to a device, and read by a user/device are distinct states.
- Store durable receipt records only where product semantics require cross-device history; define whether receipts are per-user or per-device.
- Receipt writes must be authenticated, membership-checked, bounded, and idempotent.
- Respect user privacy settings (including read-receipt disablement) on the server, not just in UI.
- Never synthesize delivered/read states without a server/device acknowledgement.
- Reconcile receipt updates into Room transactions; handle late and duplicate receipt events.

## 9. Offline-first Room synchronization

- Room remains the local source for rendering the timeline and persisting the outgoing queue.
- Persist an outgoing message locally before network submission. Assign a stable client UUID before enqueueing.
- Use explicit states: queued, sending, sent, delivered, read, and failed; define retryable vs terminal errors.
- WorkManager performs durable constrained background retries using bounded exponential backoff with jitter and connectivity/battery constraints.
- Network success is reconciled transactionally into Room. Process death between send and acknowledgement must be safe because server submission is idempotent.
- Reconnect performs cursor-based catch-up and reconciliation; never assume Realtime delivered every missed event.
- Define conflict rules for edits, deletes, membership changes, and multi-device sends before enabling those features.
- Keep local schema migrations tested and preserve pending outbox items across app upgrades.

## 10. Encrypted attachment storage

- Encrypt attachments on-device before upload using keys managed by the selected E2EE protocol/design.
- Upload ciphertext only to private Supabase Storage buckets; object paths must be opaque and scoped without exposing plaintext metadata.
- Storage policies verify authenticated membership/ownership for upload and download. Signed URLs, if used, are short-lived and issued only after authorization.
- Enforce file size, content-type allowlists, quotas, upload expiry/cleanup, and abuse controls.
- Store only encrypted attachment metadata and ciphertext object references in message envelopes.
- Define resumable upload, checksum/integrity verification, cancellation, retry, deletion, and orphan-object cleanup.
- A public bucket or obscured object path is never an authorization mechanism.

## 11. Edge Functions and trusted operations

Candidate operations requiring a trusted boundary:
- Privacy-preserving contact matching.
- OTP/discovery abuse throttling or policy orchestration where Auth/provider controls are insufficient.
- Device registration/revocation validation and push dispatch.
- Group invitation or membership workflows requiring atomic multi-row validation.
- Push notification fan-out after durable message acceptance.

Requirements:
- Validate the Supabase JWT and derive caller identity from verified claims; never trust a client-supplied user ID.
- Use least-privilege credentials and narrow service-role use only inside protected server-side runtime secrets where unavoidable.
- Validate payload schemas, size limits, rate limits, and idempotency keys.
- Never return privileged credentials or plaintext E2EE content.
- Log operation IDs and outcomes without tokens, phone numbers, message plaintext, or private keys.
- No Edge Function is to be deployed as part of this architecture-only phase.

## 12. Row Level Security and database authorization

- Enable RLS on every exposed table and private Storage bucket policy surface before client access.
- Default-deny. Add explicit policies for each operation (SELECT/INSERT/UPDATE/DELETE).
- Derive caller identity from auth.uid(); do not accept identity claims from request bodies.
- Conversation access is membership-scoped. Message reads, inserts, and receipt writes verify active membership and sender/device ownership.
- Profile policies expose only approved fields and allow self-service writes only to the authenticated profile.
- Prevent clients from changing privileged role, owner, sender, moderation, or billing fields.
- Use constraints, indexes, and narrowly scoped database functions for invariants that cannot be expressed safely in policies.
- Test RLS as anonymous, authenticated non-member, member, sender, recipient, and revoked/removed participant roles.
- Service-role credentials bypass RLS; never use them in Android or expose them to general CI. Review every server-side use as a privileged security boundary.

## 13. Push notifications

- Use FCM for delivery; push is a wake-up/notification hint, not the durable message transport.
- Keep payloads generic and free of plaintext message bodies, phone numbers, access tokens, and encryption keys.
- Resolve device tokens server-side and validate that the target device belongs to an eligible active account/device.
- Apply user notification preferences, block state, conversation mute state, and device revocation.
- Handle token rotation, invalid-token cleanup, retries, duplicate sends, and provider failures.
- The client fetches authorized durable state after notification receipt and decrypts locally where permitted.
- Incoming-call wake-up requires a separate reviewed call lifecycle and platform-compliant high-priority notification behavior.

## 14. Retry, idempotency, pagination, and conflict handling

- Every mutating client operation that can be retried carries a stable idempotency identifier.
- Enforce idempotency in the database/trusted operation, not only in client memory.
- Use bounded exponential backoff with jitter, retry budgets, and explicit terminal error states.
- Do not retry permanent authorization, validation, or policy failures indefinitely.
- Use keyset pagination with deterministic tie-breakers; persist the last confirmed server cursor locally.
- Deduplicate inbound records by server IDs and client idempotency IDs.
- Define conflict policy per entity: immutable message envelopes, explicit edit/delete tombstones if supported, server-authoritative membership/roles, and deterministic profile update semantics.
- Record enough operation metadata to recover after process death without logging sensitive payloads.

## 15. E2EE, security, abuse prevention, and privacy

- Select a maintained, audited E2EE protocol/library with a supported Android implementation and multi-device semantics before real user messaging.
- Do not implement custom cryptography. Review protocol maintenance, independent audits, license, interoperability, security advisories, and migration strategy.
- Document identity keys, signed/one-time prekeys, session establishment, ratcheting/forward secrecy, device linking/revocation, key rotation, safety-number verification, encrypted attachment keys, backup/recovery, and protocol test vectors.
- Server stores ciphertext only. TLS and Supabase at-rest encryption do not constitute E2EE.
- Protect local secrets with Android Keystore-backed mechanisms; define device compromise and backup behavior.
- Add OTP, username/phone discovery, message submission, group creation, invite, upload, and report rate limits.
- Define block/report flows, spam controls, abuse review, account deletion, data retention, privacy disclosures, and incident response.
- Minimize metadata collection and retention. Redact logs and telemetry; never log message plaintext, tokens, private keys, or raw contact lists.
- Conduct threat modeling and independent security review before production release.

## 16. Integration, automated, and end-to-end testing

Required test layers before release:
- Auth: OTP request/verify, invalid/expired OTP, refresh, sign-out, revoked session, multi-device session, deletion.
- RLS: anonymous, non-member, member, sender, recipient, removed participant, and cross-account access denial for every exposed table and Storage object.
- Data integrity: unique idempotency, duplicate retries, transaction rollback, ordering, pagination boundaries, and concurrent sends.
- Realtime: reconnect, event loss, duplicates, out-of-order events, token refresh, channel authorization, and catch-up reconciliation.
- Offline: enqueue without network, process death, retry/backoff, reconnect, duplicate acknowledgement, and Room migration with pending messages.
- Receipts: privacy settings, per-device semantics, duplicate/late events, and unauthorized writes.
- Storage: ciphertext-only upload, authorization, expired URLs, size limits, interrupted uploads, integrity checks, and orphan cleanup.
- E2EE: protocol test vectors, interoperability, device linking/revocation, key rotation, attachment encryption, and negative tests proving the server cannot decrypt.
- Push: token rotation/revocation, generic payload inspection, duplicate delivery, and provider failure handling.
- Android UI/instrumentation: real loading/empty/error/offline states and critical sign-in, discovery, send, receive, and recovery flows.
- Use isolated Supabase test environments and non-production credentials. Never run destructive migration tests against the existing production project.
- CI fails closed on test, lint, dependency, or secret-scanning failures. No production credentials are available to pull-request builds from untrusted forks.

## 17. Proposed implementation sequence (requires separate approval)

1. Confirm Auth provider configuration and regional OTP feasibility without changing production settings.
2. Select and approve the audited E2EE protocol and multi-device model.
3. Produce a reviewed logical schema and threat model.
4. Implement migrations and RLS in an isolated development/test Supabase project; add policy tests.
5. Implement Auth/session and device lifecycle vertical slice.
6. Implement Room outbox, durable idempotent message submission, and history pagination.
7. Add Realtime reconciliation, receipts, encrypted attachment storage, and push in independently tested slices.
8. Complete security review and end-to-end tests before production rollout.

## 18. Explicit exclusions and approval gates

This document authorizes architecture planning only. It does not authorize:
- Supabase Auth integration or changes to the existing Supabase project.
- Database schema creation/modification, migrations, or production data changes.
- RLS policy deployment or Storage bucket changes.
- Edge Function creation/deployment or service-role secret creation.
- Android dependency/configuration changes or backend implementation.
- Enabling real user messaging before E2EE is selected, implemented, and independently reviewed.

Each implementation slice requires explicit approval and a separate reviewable pull request. Keep PR #9 open and unmerged until the user explicitly authorizes merge.
