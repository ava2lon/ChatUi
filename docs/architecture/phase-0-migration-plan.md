# TapChat — Phase 0 and Migration Plan

## Phase 0: baseline and architecture

**Objective:** establish a verified build baseline and map the current app before changing runtime behavior.

### Deliverables

- [x] Confirm repository, Android module, application ID, SDK levels, major dependencies, and CI workflow.
- [x] Capture the latest known CI failure and identify its first failing task.
- [x] Record the backend replacement decision and security boundaries.
- [ ] Complete source inventory for all screens, ViewModels, repositories, Room schema, and migrations.
- [ ] Inspect the live Supabase schema, RLS, RPCs, Realtime configuration, and Storage policies.
- [ ] Document data-flow diagrams for sign-in, message send/receive, attachments, push, and offline recovery.
- [ ] Complete third-party license/NOTICE review before any Telegram-derived source reuse.
- [ ] Obtain a green CI run for compile, unit tests, APK, and AAB.

### Exit criteria

Phase 0 is complete only when the app compiles and tests on GitHub Actions, the current app/data flow is documented, Supabase authorization has been inspected, and the E2EE protocol/library decision is supported by a threat model and compatibility review.

## Phase 1: identity and account lifecycle

- Keep Supabase Auth as the identity provider.
- Map authenticated user IDs to profiles and device records.
- Define device registration, session revocation, and account deletion behavior.
- Keep credentials in platform-protected storage; never store service-role credentials in the client.
- Add integration tests for sign-in, token refresh, sign-out, and revoked sessions.

## Phase 2: E2EE foundation

- Select an established, maintained protocol implementation after reviewing security history, licensing, Android support, and multi-device support.
- Define device identity keys, signed prekeys, one-time prekeys, session establishment, ratchet persistence, rotation, and recovery.
- Encrypt message payloads before they leave the device.
- Encrypt attachment bytes with per-attachment keys and authenticate metadata.
- Store only public key material and ciphertext server-side.
- Add known-answer, tamper, replay, multi-device, and persistence tests.

No custom cryptographic primitives are to be implemented.

## Phase 3: messaging and synchronization

- Define app-owned message/conversation domain models and repository interfaces.
- Implement a durable local outbox with client-generated IDs and idempotent writes.
- Persist server messages before publishing Realtime delivery events.
- Use private authenticated channels and server-side authorization.
- Reconcile message history after reconnect and handle duplicate/out-of-order events.
- Add delivery/read state with explicit consistency semantics.
- Test offline send, retry, duplicate delivery, reconnect, pagination, and concurrent devices.

## Phase 4: media and attachments

- Encrypt media on-device before upload.
- Use private Storage buckets, short-lived authorized access, and strict object ownership policies.
- Support upload resumption, cancellation, integrity checks, and orphan cleanup.
- Ensure thumbnails/previews do not leak plaintext when E2EE is enabled.

## Phase 5: groups and social features

- Define group membership authorization, invitations, roles, membership changes, and audit events.
- Select and implement an appropriate group E2EE key-management strategy.
- Reconcile group membership changes with key rotation.
- Verify profile discovery, presence, status, reactions, and moderation policies against RLS.

## Phase 6: calls and advanced messaging

- Treat call signaling and media transport as separate concerns.
- Evaluate WebRTC, TURN, and SFU requirements for 1:1 and group calls.
- Add call state recovery, permissions, network transitions, and push wake-up behavior.
- Add scheduled messages, channels, and other advanced capabilities only after core messaging invariants are stable.

## Phase 7: hardening and release

- Add security tests for RLS, Storage, private Realtime channels, device revocation, and key lifecycle.
- Add load tests for message fan-out and reconnect storms.
- Add observability without logging message plaintext, tokens, or key material.
- Verify backup/restore, retention, deletion, abuse controls, rate limits, and operational runbooks.
- Gate releases on CI, dependency/license review, and security test suites.

## Global implementation constraints

- Preserve existing user data and app behavior unless a migration explicitly replaces it.
- Use additive, reversible database migrations wherever possible.
- Keep migrations idempotent and test both fresh install and upgrade paths.
- Never place Supabase service-role keys, signing keys, or private cryptographic material in source control or APK resources.
- Every new network operation must define timeout, retry policy, idempotency, error mapping, and offline behavior.
