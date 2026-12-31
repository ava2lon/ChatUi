# E2EE Local Storage

**Status: design only; Room message bodies remain plaintext at rest.**

## Current boundary
Room database schema version 7 stores `Message.body` as an ordinary string. Existing encrypted authentication storage does not protect message rows. Media cache, staging, playback and share copies may contain plaintext files. No whole-database encryption claim is made.

## Target boundary
- Encrypt message bodies and sensitive metadata before Room persistence using a maintained, reviewed storage primitive approved by protocol/security review.
- Store protocol session state only in the selected library's supported serialized form, protected by a Keystore-backed wrapping key where compatible.
- Use Android Keystore for device-bound wrapping/authentication keys; do not assume it can execute protocol primitives or export private keys.
- Encrypt cached attachment keys and backup blobs.
- Add a Room migration that changes body representation/version without logging or exporting plaintext. Avoid destructive schema migration.
- Prevent plaintext from entering WorkManager input/output Data, logs, analytics, crash breadcrumbs, clipboard by default, notification extras or saved-state bundles.
- Exclude crypto state, message DB and plaintext caches from Android Auto Backup/device transfer unless a reviewed encrypted transfer mechanism is implemented.
- Define logout/account switch, app reinstall, key invalidation, biometric/device credential change, restore and lost-key behavior.

## Explicit limitation
Field-level encryption protects only the fields actually encrypted. It does not encrypt table structure, IDs, timestamps, relationship metadata, WAL/journal files unless handled by the chosen database/storage design, or plaintext media files outside the protected cache. Do not call the whole Room database encrypted unless whole-database encryption is actually deployed and verified.


## Source-audit constraints (2026-12-31)

Room is version 7 and `Message.body` is a plaintext `String`; attachment metadata also persists filename, MIME type, dimensions, duration, waveform, checksum and local paths. The database builder uses default Room/SQLite and the manifest sets `allowBackup=false`; neither setting encrypts the database or supplies recovery. The media account coordinator intentionally retains shared Room messages when switching accounts while clearing account-scoped media cache. Crypto state, decrypted message projections and account-specific keys therefore need explicit account binding, locking and invalidation on logout/account replacement. A test must switch from account A to account B and prove A's decrypted content and keys cannot be read or rendered.

The existing media cache manager uses playback/view leases and may defer physical file deletion while a consumer holds a lease. Decrypted cache needs the same lifetime discipline plus an immediate logical lock: logout/revocation must block reads and opens immediately even if physical deletion is deferred. MLS serialized group state and KeyPackage private material must be Keystore-wrapped, protected against rollback, excluded from Android backup, and overwritten when superseded.


## UI plaintext lifetime and operating-system egress review (2026-12-31)

Additional source review identified UI and OS surfaces that must be included in the local-storage threat boundary:

- ChatScreen renders decrypted message text and seeds the edit dialog's Compose state from the existing message body. E2EE integration must gate rendering on an unlocked/authorized crypto state and clear message/edit/composer state on logout, account switch, conversation switch, lock timeout, key revocation and identity-change handling. Do not persist decrypted text into SavedStateHandle, saved-instance state, Room, DataStore or WorkManager inputs.
- The default Compose text fields currently have no explicit privacy-oriented IME flag in the inspected screen. A future E2EE UI should request no personalized learning where Android supports it, while clearly documenting that third-party keyboards remain outside TapChat's trust boundary.
- No explicit FLAG_SECURE use was found in the inspected source search. Decide whether chat windows should block screenshots/task snapshots/screen recording, and test Recents previews and OEM behavior. FLAG_SECURE is a defense-in-depth control, not a guarantee against a compromised device or external camera.
- Standard Android backup is disabled in the manifest. That does not encrypt local SQLite/files, protect runtime memory, or provide account/device recovery.
- Opening an attachment creates a share copy and grants a FileProvider URI to another app. Treat this as deliberate plaintext export; use short retention, cleanup/revocation where possible, and warn that the receiving app may retain its own copy.
- Java/Kotlin immutable Strings and Compose state cannot be reliably zeroized. The design must minimize plaintext lifetime and references, not claim deterministic memory erasure.

Required tests: seed recognizable canary plaintext and inspect Room, files, WorkManager input data, task snapshots, notifications, logs/crash events, clipboard/IME surfaces and external share lifecycle. Verify account lock immediately blocks further decrypt/read access even if leased media cleanup must wait for a player/viewer to release its lease.


## Account isolation and background-worker storage review (2026-12-31)

The existing local outbox is not yet safe to reuse as an E2EE queue without redesign:

- Room `Message` has `sender_id` but no immutable owner-account/session-generation field. Pending text DAO queries are global. `MessageSyncWorker` carries no account identity in WorkManager input, and `retryPendingMessages` replays all pending rows whenever any authenticated session exists. The send path then obtains the current authenticated user. On a shared device/account switch, an old account's pending row can be attempted under the new account context. This is a confirmed design-level cross-account isolation risk in the current source.
- Retry exhaustion also globally marks all pending text rows failed. Every retry, failure, reconciliation, and cleanup query must be owner-scoped.
- Media upload/download workers already carry account UUIDs and tags; those are identifiers, not message content/keys. E2EE must bind their operations to immutable account/device/session generation and revalidate owner before every decrypt, encrypt, upload and state mutation. Periodic recovery/cleanup workers must enforce per-row owner checks.
- Conversation list data currently sets lastMessagePreview to null, so no persisted plaintext message snippet is presently emitted there. Keep it generic/null by default after E2EE; only derive opt-in previews in memory after authenticated decryption.
- DataStore currently contains preferences only (theme, notifications, read receipts, last destination). Media download preferences are also configuration values. Keep all message content, crypto secrets and decrypted previews out of these stores.
- Sign-out triggers media cleanup but shared Room messages are deliberately retained. A future CryptoSessionCoordinator must lock synchronously on auth-state change, invalidate decrypted StateFlows and cancel in-flight crypto operations before asynchronous cache cleanup. Old ViewModels and workers must be fenced by an auth-session generation.

Required multi-account test: create a pending outbox item as account A, sign out and sign in as account B, execute queued/recovered workers and assert no read/decrypt/send/state mutation for A's record; then sign back in as A and verify only the authorized device resumes it. WorkManager cancellation alone is insufficient because a running worker can race cancellation.


### Exact WorkManager and sign-out sequencing review (2026-12-31)

The worker source confirms an important distinction between media and message operations:

- Message sync uses one global unique work name and no account identity in WorkManager input. The worker resolves the repository using the current application graph; retry logic reads global pending rows and submits them under the currently authenticated Supabase user. The attempt-limit path globally marks pending messages failed. Do not retrofit E2EE onto this queue until each row and work request is owner/device/session-generation bound and every DAO mutation is scoped.
- Media upload/download requests carry opaque account and object/message identifiers plus an account tag. Processors validate the expected account against the live session. Recovery paths filter by current account and ownership before processing. These checks are useful but do not replace an E2EE lock barrier or device/session-generation check; queued and already-running jobs must fail closed after lock/revocation.
- Periodic upload cleanup and download recovery are globally scheduled. Their processor queries currently restrict operations to the current account, but future crypto cleanup/recovery must never scan/decrypt all accounts under the current session. Keep the periodic dispatcher metadata-only and pass each owner-scoped operation through the same authorization gate as foreground work.
- The auth observer and media cleanup run asynchronously in application scope. Sign-out currently unregisters the push token and then signs out; it does not synchronously lock crypto state before the auth transition. Implement a synchronous repository-level lock/epoch invalidation before asynchronous cancellation, media deletion or Room cleanup. UI hiding alone is not sufficient.

Required test: hold a message retry worker at a controllable barrier, sign out A and sign in B, release the worker, and prove it cannot read/decrypt/send/fail/reconcile A's row. Repeat with process death, WorkManager restart, retries exhausted, and cancellation racing a network request.


### Outbox ownership model refinement (2026-12-31)

The exact Room model confirms that `messages.sender_id` is the original message author, not the local account that owns a pending operation. A message table also contains both incoming and outgoing shared conversation history, so adding a single `account_id` column to every message and treating it as a universal row owner would be semantically incorrect and could break shared multi-account conversation caching.

The safer migration design is a dedicated local outbox/operation table with immutable ownership fields (at minimum account UUID, local device UUID, auth-session generation, operation UUID, conversation UUID, client message UUID, operation state and creation/update timestamps). The outbox must contain only the minimum payload needed for retry; once E2EE is enabled, that payload is an authenticated ciphertext envelope, not plaintext. A unique key must prevent cross-account operation collisions. DAO methods for claim, retry, fail, cancel, reconcile and cleanup must require the owner tuple rather than operating on global pending-message rows.

The shared `messages` table remains a conversation cache and must not be used as the authoritative retry queue. Legacy pending plaintext rows need an explicit migration policy: do not silently reassign them to whichever account happens to be signed in after upgrade. Preserve them as quarantined legacy operations until their owner can be established from trustworthy local provenance, or require user-visible recovery/retry. Unknown ownership must fail closed.

This design avoids conflating message authorship with local-account ownership and provides a clean boundary for device-bound E2EE retries. No schema or runtime change has been made yet; this is a migration requirement for the implementation phase.


### Android CI confirmation (2026-12-31)

Android CI run #919 on branch commit `1039ca7c872e76035748194516253e1e0286a075` completed Kotlin compilation, isolated MLS compatibility compilation, unit tests, and all five TapChat application instrumentation tests successfully. The overall Android job failed in the separate MLS spike: its hostile-ciphertext test rejected the tampered message, then the original valid message failed with `StaleGenerationException: Generation 0 already consumed (current: 1)`. Android lint and debug APK assembly were skipped because the job stopped at that failing test. This is not evidence that TapChat E2EE is implemented; it confirms the 1.6.0 candidate remains blocked and the account-owned outbox redesign remains pending.
