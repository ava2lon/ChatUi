# E2EE Security Testing

**Status: test plan; no E2EE implementation tests exist yet.**

## Required unit/integration tests
- Official selected-protocol vectors and interoperability.
- Key serialization, session persistence, process death and version upgrade.
- Authenticated encryption/decryption and tamper/tag rejection.
- Replay, duplicate envelope and out-of-order handling.
- Expired/consumed/reused prekey rejection.
- Device identity change warning, device revocation and stale device denial.
- Multi-device fan-out including sender's linked devices.
- Group commit concurrency, epoch changes, add/remove and removed-member exclusion.
- Ciphertext-only database/Storage inspection; assert sentinel plaintext absent server-side.
- Attachment ciphertext upload, encrypted thumbnail, chunk boundary resume, corruption/tag failure and no plaintext temp leakage.
- Encrypted Room field persistence, WAL/cache/backup behavior and migration safety.
- Backup restore, wrong recovery secret and anti-rollback.
- RLS/Edge Function authorization, rate limits and replay tests.
- Explicit test proving encryption failure never calls legacy plaintext RPC.

## Required test environments
- JVM unit tests for pure orchestration.
- Android instrumentation on minSdk-compatible API and current API levels for Keystore, ABI and Room.
- Two accounts and at least two devices per account for multi-device.
- Three or more users/devices for group membership tests.
- Disposable Supabase local stack for migrations/RLS/Edge Function tests.
- Production-like push and Storage tests without real user plaintext.
- Physical devices and final QA for lifecycle, backup/restore and calling interaction.

Passing compilation is not cryptographic verification. No E2EE security test is currently claimed as passed.


## Additional privacy and egress test cases (2026-12-31)

- Assert chat push payloads contain no message body, reaction, attachment name, decrypted preview or key material; current registered FCM handler should continue to accept call event types only unless a separately reviewed encrypted notification design is approved.
- Assert incoming-call lock-screen privacy preference hides caller identity when enabled.
- Assert message body, edit payload, media caption and reaction never appear in Supabase RPC arguments or responses as plaintext after E2EE rollout.
- Assert main attachment, thumbnail and every media variant are ciphertext at rest in Storage; tampering with any chunk or manifest fails AEAD and no plaintext final/cache file is published.
- Assert media retry reuses the persisted ciphertext artifact and never reuses a nonce with different plaintext.
- Assert share/open creates a temporary plaintext export only after explicit user action, deletes it on failure/cancel and expires it within the configured short retention window; document that external apps can retain copies.
- Assert account A logout/account B login locks crypto state and invalidates decrypted Room projections immediately; deferred cache leases must not permit new reads after logout.
- Assert logs, exception messages, crash diagnostics and analytics contain no plaintext, decrypted payload, secret, private key, serialized MLS state or untrusted envelope content.
- Assert Room legacy plaintext migration is explicit and account scoped; default Android backup remains disabled until reviewed encrypted recovery is implemented.


## MLS-KMP 1.6.0 hostile-ciphertext regression (2026-12-31)

The Android emulator regression test `tamperedCiphertextIsRejectedWithoutConsumingTheValidMessage` fails against the exact published 1.6.0 dependency graph. The test flips a byte in the inner `PrivateMessage.ciphertext`, verifies the tampered envelope is rejected, then submits the genuine original envelope. The genuine envelope throws `StaleGenerationException: Generation 0 already consumed (current: 1)`.

Inspection of upstream tag `v1.6.0` confirms the receive-side application ratchet is consumed in `SecretTree.applicationKeyNonceForGeneration` before `PrivateMessageCodec.openContent` authenticates the ciphertext. The current upstream `main` has changed this to a reserve/open/consume-or-discard flow, but the fix is not present in the published 1.6.0 source tag. The regression test must remain mandatory and must not be weakened.

- Published tag: https://github.com/vitorpamplona/mls-kmp/blob/v1.6.0/mls/src/commonMain/kotlin/com/vitorpamplona/mls/schedule/SecretTree.kt
- Published group processing: https://github.com/vitorpamplona/mls-kmp/blob/v1.6.0/mls/src/commonMain/kotlin/com/vitorpamplona/mls/group/MlsGroup.kt
- Current upstream implementation: https://github.com/vitorpamplona/mls-kmp/blob/main/mls/src/commonMain/kotlin/com/vitorpamplona/mls/schedule/SecretTree.kt

**Result:** MLS-KMP 1.6.0 fails this security gate and is not approved for production. Wait for a released, pinned upstream artifact containing the transactional reservation fix, then rerun this test on Android and the full protocol suite. This is an implementation/release-specific blocker, not a finding against MLS RFC 9420 itself.


### Deterministic worker and sign-out race tests (2026-12-31)

- Verify message sync work is account/device/session-generation scoped; a global queued worker must not load another account's outbox.
- Pause a message worker after it obtains an operation identifier, switch A to B, then release it. Assert the worker cannot read/decrypt A's body, submit under B, change A's status, reconcile A's row or globally fail pending rows.
- Exhaust retries for account B and assert account A's pending rows remain byte-for-byte and state-for-state unchanged.
- Cancel a running worker during a network request and prove a post-response session-generation check prevents stale UI/Room reconciliation.
- Restart WorkManager after process death and verify owner/device/session checks are repeated; cancellation and unique-work naming alone are not accepted as authorization.
- Exercise media periodic recovery under account B while account A has stale transfers; assert only B-owned metadata is enumerated and no A-owned ciphertext/key operation is attempted.
- Assert auth transition closes the crypto gate synchronously before push unregistration, Supabase sign-out, asynchronous cache cleanup, realtime restart and navigation/ViewModel teardown.
