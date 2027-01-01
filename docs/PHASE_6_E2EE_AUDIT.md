# Phase 6 E2EE — Repository and Prerequisite Audit

**Audit date:** 2026-12-31  
**Repository:** `ava2lon/ChatUi`  
**Audit base:** `main` at `523f0e62555a8f6f53345f01c2dfb89e6b1ef707`  
**Audit branch:** `feat/tapchat-e2ee`, created directly from the audited `main` SHA above  
**Status:** BLOCKED — prerequisite gate; audit only, no cryptographic implementation or schema changes made.

## 1. Executive result

The existing messaging stack is not end-to-end encrypted. Message bodies are sent as plaintext through the Supabase RPC contract, stored in the server-side `public.messages.body` column, returned as plaintext by message history queries, and persisted in the Room `messages.body` field. The attachment pipeline uploads the staged file bytes directly to the private Supabase Storage bucket. The Phase 4 attachment metadata contains an optional `encryption_metadata` JSON field, but the inspected Android upload/download implementation does not encrypt or decrypt file bytes.

A major release-branch prerequisite is incomplete: Phase 5 is not merged into `main`. The audited `main` tree contains Phase 1–4 application code and migrations, but no Phase 5 calling package, calling migrations, calling tests, or calling documentation. Phase 5 is on open draft PR #15, head `d7c8c601b4355bfa42911ff62f1414ab3617ae3d`, based on the same main SHA. Its automated CI passed, but its owner-reported production configuration and live calling acceptance are not equivalent to a merged, fully verified prerequisite.

Per the Phase 6 instruction to stop before implementing dependent features when an earlier phase prerequisite is incomplete, this branch is intentionally limited to this audit document. No cryptographic dependency, Android implementation, database migration, Edge Function, or production deployment has been introduced.

## 2. Repository, branch and history state

- Repository default branch: `main`.
- Audited `main` SHA: `523f0e62555a8f6f53345f01c2dfb89e6b1ef707`.
- Phase 5 feature branch: `feat/tapchat-calling`.
- Phase 5 PR: [#15](https://github.com/ava2lon/ChatUi/pull/15), open, draft, unmerged.
- Phase 5 head: `d7c8c601b4355bfa42911ff62f1414ab3617ae3d`.
- PR #15 base SHA equals the audited main SHA.
- Phase 4 is represented in main by media application code, six media migrations plus the cleanup authorization migration, tests and documentation.
- Phase 5 calling code and eight core calling migrations plus follow-up maintenance URL fix exist on the Phase 5 PR branch, not in the audited main tree.
- The Phase 5 production database/functions were deployed in the prior rollout, while the repository's main branch still lacks their source. This is source/production drift and must be resolved through the normal review/merge process before Phase 6 integrates with calling.
- The GitHub API was used for remote refs, trees, PR state and file contents. It cannot establish the state of any separate local developer working tree; no claim is made about uncommitted local files.

## 3. Phase 1–5 prerequisite assessment

| Phase | Evidence on audited main | Assessment |
|---|---|---|
| 1 — foundation | Android application, Compose, Hilt, Supabase client, Room and CI workflows | Present in main; baseline CI status was not rerun during this audit |
| 2 — account/security | Account/device tables and security RPC migrations, auth/device code and security docs | Present in main; production state is documented in repository history, not independently revalidated in this audit |
| 3 — messaging | Message/conversation repositories, Realtime, receipts, reactions, edit/delete, SQL migrations and pgTAP tests | Present in main; plaintext message contract is confirmed |
| 4 — media | Media repositories, upload/download workers, private Storage bucket metadata, migrations and tests | Present in main; file bytes are uploaded without E2EE in inspected pipeline |
| 5 — voice/video | Calling implementation, call migrations, tests and docs are only on `feat/tapchat-calling` / PR #15 | **Blocking: not merged into main; live FCM/TURN/SFU and multi-device acceptance remains outstanding** |

Phase 6 messaging E2EE must not branch from the Phase 5 feature branch because the requested base is `main`. The calling-security integration must not target an absent calling implementation. No attempt is made to cherry-pick or duplicate Phase 5 changes.

## 4. Existing messaging and data-flow architecture

### Android application

- Kotlin, Jetpack Compose, MVVM/UDF conventions, Hilt.
- Supabase Kotlin SDK BOM: `3.8.0`.
- Ktor: `3.5.1`.
- Kotlin: `2.4.0`; AGP: `9.0.0`; JDK/JVM target: `17`.
- Room: `2.8.5`, database schema version 6 on main.
- Android minSdk 26, targetSdk 35, compileSdk 36.
- Existing Room database uses ordinary Room storage; no SQLCipher or database-wide encryption dependency was found in the inspected dependency catalog.
- Existing `EncryptedAuthStorage` protects authentication storage; it does not encrypt message rows or attachments.

### Message send

The current `MessageRepositoryImpl.sendMessage`:
1. Receives plaintext `body`.
2. Inserts it directly into Room `Message.body` as a pending row.
3. Passes the same plaintext body to `MessageRemoteDataSource.sendMessage`.
4. Reconciles the server response, including plaintext `ack.body`, into Room.

`SupabaseMessagingRemoteDataSource.sendMessage` calls `send_message_v2` with `p_body` set to the message text. The DTO reads a plaintext `body: String` from the RPC result. The retry worker also replays `message.body` as plaintext.

### Message receive and synchronization

The repository's latest/older history synchronization maps `RemoteMessage.body` directly into Room `Message.body`. The remote DTO and message domain model expose a plaintext string. Realtime is currently used as a message-change invalidation signal; message rows are then fetched through the existing Supabase history path. This must be changed so Realtime, history, retries and local persistence all handle ciphertext envelopes and decryption occurs only after authenticated protocol processing.

### Edits, replies, forwards, reactions and receipts

- Edits currently send plaintext `body` to the `edit_message` RPC.
- Replies and forwards are represented by message UUID references, which are useful metadata but must not leak quoted plaintext through previews or server-generated content.
- Reactions are separate server rows containing reaction text. If reactions are designated private conversation content, their payload must be encrypted or explicitly scoped as metadata in the protocol decision.
- Delivery/read receipts are server-managed status metadata and can remain plaintext metadata only after the privacy model explicitly classifies them.
- Message deletion/tombstones and ordering metadata are server-visible and leak metadata even after body encryption.

## 5. Existing media/attachment pipeline

- Phase 4 uses the private `chat-attachments` Storage bucket and server-created upload reservations.
- Android's `SupabaseMediaRemoteDataSource.upload` streams the staged file to Storage as-is; no encryption step was found in the inspected path.
- Downloads are written to local files and passed to media playback/viewing without a decryption/authentication stage.
- `message_attachments.encryption_metadata` exists as an optional JSON field but is not proof of encryption and is not populated with a functioning E2EE envelope by the inspected pipeline.
- Original filename, MIME type, file size, dimensions, duration, checksum, thumbnail path, waveform and storage path are metadata that can reveal content or activity. The E2EE design must minimize or encrypt sensitive metadata.
- Video thumbnails are separately staged/uploaded. Encrypting only the primary media object would leave thumbnail bytes exposed.
- Voice recordings, generated previews, thumbnails, cache files, share copies, partial files and WorkManager retries are all part of the encryption boundary.
- Existing file limit is 50 MiB. Chunked authenticated encryption and resumable upload interaction need an explicit design before implementation.

## 6. Server-side trust boundary and current plaintext exposure

Confirmed from inspected source and migrations:

1. `public.messages.body` is a plaintext text field.
2. `send_message_v2` / the private send implementation accept and persist `p_body` as plaintext.
3. Message history DTOs and RPC results return plaintext `body`.
4. `edit_message` accepts plaintext `p_body`.
5. Authenticated conversation members can read messages through membership-scoped RLS; this is authorization, not E2EE.
6. Supabase Realtime invalidations currently do not carry the message body in the inspected Android consumer, but server message history still returns plaintext.
7. Storage objects are private and authorization-scoped, but privacy/access control does not encrypt file contents from Supabase.
8. Push notifications and call notifications require separate preview/data-payload audits. No message-body push flow was established from the subset of Phase 1–4 sources inspected here; Phase 5 FCM code is on the unmerged PR branch and must be audited after prerequisite resolution.
9. Logs, crash reporting, analytics, clipboard, Android notification previews, OS backup and exported/share files require a complete source-wide audit before any E2EE claim.

RLS and trusted RPCs currently enforce access and state transitions. They do not prevent Supabase operators, service-role code or database backups from reading plaintext messages or media.

## 7. Protocol candidate assessment — preliminary, not a selection

### Signal libsignal

Official repository: https://github.com/signalapp/libsignal

- Implements the Signal Protocol, including Double Ratchet, with Java APIs backed by Rust.
- Publishes Android native artifacts (`libsignal-android`) and Java/client artifacts from Signal's Maven repository.
- Repository license is AGPL-3.0.
- The official README explicitly says use outside Signal is unsupported and APIs/implementations, including bridge layers, are subject to change without notice.
- This makes it a high-risk dependency for an independently maintained production app unless its licensing, distribution, support and API stability are resolved. No exact version is selected.

### MLS / OpenMLS

- IETF RFC 9420 is an Internet Standards Track specification for asynchronous group key establishment with forward secrecy and post-compromise security: https://www.rfc-editor.org/rfc/rfc9420.html
- OpenMLS is an MIT-licensed Rust implementation: https://github.com/openmls/openmls
- The current crate documentation surfaced version 0.9.2 and identifies Phoenix R&D and Cryspen as maintainers: https://docs.rs/openmls/latest/openmls/
- Official platform documentation lists Android targets as unsupported but built on CI, while Linux/macOS targets are built and tested. The Android JNI/NDK integration therefore needs an independent reproducible build, ABI, device and security validation before it can be selected for production.
- MLS naturally models group membership and multi-device endpoints as group members, but its key-package delivery, identity authentication, persistence, recovery, application framing and service integration still need design. RFC compliance alone is not a complete product protocol.
- OpenMLS is a candidate, not an approved selection. No custom cryptographic bridge or cipher implementation will be written.

### Preliminary conclusion

There is not yet a defensible library choice that simultaneously satisfies the project's required supportability, Android integration, multi-device and group semantics without resolving the above constraints. A protocol decision must remain open until the Phase 5 prerequisite is resolved and a reproducible Android integration spike can be reviewed. Do not add a crypto dependency at this stage.

## 8. Local storage and Android Keystore findings

- Room message bodies are stored as ordinary strings in the main database.
- The database schema version is 6; migrations and exported schemas must be preserved.
- No database-wide encryption library was found in the inspected version catalog.
- Existing encrypted auth storage is a separate concern and cannot be treated as message/session encryption.
- Android Keystore can protect wrapping keys and device-bound key material, but the selected protocol's private key serialization and storage model must be compatible with its supported operations. Keystore must not be assumed to implement every protocol primitive.
- Recovery, reinstall, backup/restore, account switching, app data clearing, key loss and device replacement are not yet designed or implemented for E2EE.

## 9. Identity, device and group model

Phase 2 already has a `public.user_devices` table for account devices and push-token registration. It is not a cryptographic device registry: it has no identity public key, signed prekey, one-time prekey inventory, protocol version, fingerprint, verification state or cryptographic revocation epoch. A separate additive E2EE device model or a carefully reviewed extension will be required. Existing push token/device records must not be treated as trusted cryptographic identities.

Phase 3 group membership is server-authorized through conversation membership and group administration RPCs. The E2EE group state must follow authoritative membership changes, serialize commits/epochs, exclude removed devices from future epochs, and handle offline members without trusting client-supplied membership.

## 10. Calling security boundary

The audited `main` branch has no Phase 5 calling implementation. PR #15 documents WebRTC direct media and Metered Global SFU group media. WebRTC DTLS-SRTP protects transport/media legs but does not by itself prove encryption against an SFU that terminates those legs. Group-call E2EE requires a separate sender-side media encryption design and SFU compatibility proof, key distribution to authorized devices, membership rekeying, replay protection and verified multi-device behavior. This work is blocked until Phase 5 is merged and its runtime architecture is independently inspected. No calling E2EE claim is made.

## 11. Migration and rollout risks

- Existing historical messages are plaintext and cannot be retroactively made E2EE.
- The current RPC contract expects plaintext body strings; changing it requires a versioned ciphertext-envelope contract and explicit legacy handling.
- Existing clients may continue to send plaintext unless the server and client enforce a no-downgrade policy for E2EE-enabled conversations.
- Conversation-level encryption state, protocol version, migration state and legacy-message visibility must be explicit.
- Existing attachment rows and Storage objects are plaintext and must remain visibly marked legacy.
- Server-side previews, search, moderation, message content indexing, link previews, notifications and support tooling may depend on plaintext today.
- Database migration ledger drift was previously documented in project operations; do not run `supabase db push` until production/source migration history is reconciled.
- Additive schema changes, RLS tests, backfill avoidance, dual-version compatibility and staged rollout are required. Never silently rewrite historical records.

## 12. Required audit completion before implementation

The following source-wide audits remain necessary after the Phase 5 prerequisite is resolved:

- Trace every UI, ViewModel, use case, worker, repository, remote data source and RPC that can create, edit, sync, retry, quote, forward, react to, search, export, notify about or delete messages.
- Inspect the full SQL definitions and RLS policies for message history, send/edit/delete, group membership, reactions, receipts and attachment finalization.
- Inspect every media staging, thumbnail, cache, playback, share, download, upload-resume and cleanup path.
- Inspect Phase 5 FCM registration, message/call notification payloads and background execution.
- Inspect all logging, analytics, crash reporting, backup, clipboard and Android export paths.
- Review dependency licenses, release provenance, supported Android ABIs, exact artifact versions, reproducible builds and known advisories.
- Verify production schema and function definitions through the authorized Supabase project before proposing migrations.
- Define a threat model, protocol interoperability/version policy and recovery model before selecting the crypto library.

## 13. Blocking gate and next action

**STOP: no dependent Phase 6 implementation is authorized by this audit.**

To unblock:
1. Complete Phase 5 acceptance and review its open PR.
2. Merge Phase 5 into `main` only after the owner explicitly approves; this audit does not merge it.
3. Verify the merged `main` SHA and re-run the Phase 1–5 regression gates.
4. Rebase/recreate the Phase 6 work branch from that verified `main` while preserving this audit document.
5. Complete the remaining source-wide audit and protocol integration spike; only then approve a protocol decision and additive schema design.

This is a prerequisite stop, not a Phase 6 completion claim. No production E2EE is active.


---

## Post-merge audit addendum — 2026-12-31

The earlier audit text above records the state before Phase 5 was merged. It is superseded wherever it says Phase 5 is absent, unmerged, or blocks Phase 6.

- Phase 5 PR #15 is now merged into `main`.
- Verified main / merge commit: `8a90fa9d18bef7b9ee6db3eeb84fb7534f1ba0a2`.
- Phase 5 source, migrations, tests, Edge Function source and Android calling implementation are now present on main.
- Phase 5 automated Android and Supabase CI passed at head `d7c8c601b4355bfa42911ff62f1414ab3617ae3d`.
- Per the project owner's instruction, physical-device calling, TURN relay-only, Metered SFU media negotiation, actual FCM delivery, background/Doze/terminated behavior, and multi-device calling tests are deferred until the app is ready for final QA. These are pending acceptance tests, not represented as passed.
- Phase 6 branch was rebased by constructing a new commit whose parent is the verified main merge commit, preserving this audit document. The previous stale branch commit was replaced using a force-with-lease update.
- Current Phase 6 branch base is the verified main SHA above. No Phase 6 crypto dependency, application implementation, migration, Edge Function, or production deployment has been made yet.

### Confirmed source paths after Phase 5 merge

- Message send/sync/edit/retry path: `MessageRepositoryImpl.kt`, `MessageRemoteDataSource.kt`, `SupabaseMessagingRemoteDataSource.kt`, `Message.kt`, `MessageLocalDataSource.kt`, and the message sync scheduler.
- Message server schema: Phase 3 migration `20261230083215_phase3_messaging_engine.sql` plus message hardening/deletion/reaction migrations.
- Media upload/download: `MediaUploadProcessor.kt`, `SupabaseMediaRemoteDataSource.kt`, `MediaDownloadProcessor.kt`, media repository and playback/cache/share processors.
- Calling integration: `calling/domain/session/CallSessionCoordinator.kt`, WebRTC repository, Metered SFU repository/session manager, FCM messaging service and call notification repositories.
- The Phase 5 schema includes call lifecycle and participant/event records. Its event metadata check rejects SDP/ICE-like keys, but that is signaling hygiene, not call media E2EE.

### Confirmed privacy boundaries from inspected source

- The message repository stores the domain message body in Room and sends it to the existing message RPC contract; remote message DTOs expose a string body. The message entity stores `body` as an ordinary Room string.
- The media remote data source streams the staged file to Supabase Storage using the source file bytes. The thumbnail upload follows the same direct-upload pattern. These are not E2EE uploads.
- Message reactions are persisted as ordinary reaction strings in the existing server schema. Receipts and deletion state are also server-visible metadata.
- Phase 5 call notifications are separate from message notification previews. A complete push privacy audit is still required before changing notification behavior.
- Existing call architecture does not prove SFU-blind media encryption. Do not claim group-call E2EE.

### Remaining audit work before dependent implementation

The current inspection establishes the primary plaintext paths, but is not a substitute for exhaustive tracing of every caller, UI preview, clipboard/share/export path, crash/analytics integration, local media cache, background worker, and every SQL RPC/policy. Those audits remain explicit work items. The protocol decision and schema design must not be finalized until library compatibility, license, supported Android ABI/build path, protocol group/multi-device semantics, key recovery, and server authorization are evidenced and reviewed.

### Current gate

Phase 5 is merged and its automated CI gate is green. Live calling acceptance is deferred to final QA by owner instruction. Phase 6 may now proceed with the remaining source-wide audit and protocol integration evaluation. No production E2EE is active, and no feature may be marked encrypted until ciphertext-only server paths and device-side authenticated decryption are implemented and tested.


## 12. Post-Phase-5 merge source audit addendum (2026-12-31)

This addendum supersedes the pre-merge Phase 5 blocker and earlier base-SHA statements above. Phase 5 PR #15 is merged into main at `8a90fa9d18bef7b9ee6db3eeb84fb7534f1ba0a2`. The Phase 6 branch is based on that merge. The owner has explicitly deferred live calling acceptance tests until the app is ready; those tests remain pending and are not represented as passed.

### Additional directly inspected code paths

- `SupabaseMessagingRemoteDataSource`: send maps plaintext to `send_message_v2.p_body`; edit maps plaintext to `edit_message.p_body`; history DTO decodes `body: String` and maps it directly into `RemoteMessage`.
- `MessageRepositoryImpl`: pending retry replays `message.body`; latest/older sync maps remote plaintext into Room; send inserts plaintext into Room before network send and reconciles plaintext acknowledgement; media message captions are also inserted as plaintext.
- `MediaDownloadProcessor`: downloads raw object bytes into `filesDir/media/cache/{accountId}`, verifies a server-provided checksum, renames the raw partial file to its final path, and separately downloads the thumbnail as raw bytes. Checksum validation detects corruption, not authenticity or confidentiality.
- `MediaDownloadRepositoryImpl`: durable transfer rows contain local file paths; WorkManager persists attachment/account identifiers and resumes downloads. These identifiers are not content keys, but recovery and logout cleanup must be designed around encrypted staging and cache lifecycle.
- `ChatScreen`: message text is rendered from `message.body`; edit UI initializes the editor from plaintext; attachment open/share flow creates a share copy and passes it to Android `FileProvider`. The share-copy path must only materialize authenticated plaintext on an explicit user action and must clean up safely.
- `TapChatDatabase`: Room schema version remains 6 on the audited Phase 5 merge. Existing message and media transfer entities therefore remain unencrypted at rest.
- Phase 3 SQL: `send_message_v2` and `edit_message` retain plaintext body parameters; message history RPCs return the messages row. Phase 4 SQL: attachment metadata includes optional `encryption_metadata`, but upload reservation, object policy and checksum do not encrypt file bytes.

### Remaining source-audit items before implementation

The following must still be enumerated with repository-wide search and direct inspection: every notification producer/consumer and FCM payload contract; notification preview rendering; analytics/crash reporting and exception serialization; clipboard, selection, Android Sharesheet and export flows; all image/video/audio thumbnail and transcoding temporary files; logout/account-switch cleanup; group membership mutation and Realtime ordering; all message SQL RPCs/triggers/RLS policies; attachment upload source and staged-file lifecycle; backup/Android Auto Backup policy; and all message/media tests and fixtures. A search returning no matches is not sufficient proof of absence.

### Audit conclusion

The existing product has multiple independent plaintext surfaces: server message rows and RPC payloads, Room message rows, media Storage objects, media cache/share copies, and potentially notification/UI/diagnostic surfaces that still require full enumeration. A future implementation must replace the full data path with authenticated ciphertext envelopes and protocol-managed state. No partial encryption rollout or silent legacy fallback is acceptable. No cryptographic implementation, migration, Edge Function, or production change has been made by this addendum.


### Notification and explicit-share review

- The merged Phase 5 `TapChatFirebaseMessagingService` handles only `tapchat_call_invite` and `tapchat_missed_call` data messages. The inspected Phase 5 FCM sender sends call identifiers, caller/conversation identifiers, call type and expiry metadata; it does not send chat message bodies. This is not evidence of an implemented encrypted chat-message notification pipeline. The chat-message notification path is not present in the inspected service and must be verified against all future push producers before enabling message notifications.
- `AndroidCallNotificationRepository` creates a Calls notification channel with `VISIBILITY_PUBLIC`; incoming call notification content contains caller name (or a generic contact label) and call type. This is call metadata, not message plaintext, but the lock-screen visibility setting should be reviewed under the final privacy controls.
- `MediaShareFileManager.createShareCopy` copies the cached attachment bytes verbatim into `filesDir/media/share`; cleanup is scheduled daily and removes files older than 30 days. Thus a future encrypted-media implementation must distinguish ciphertext cache from the explicitly user-requested plaintext export/share copy, use clear consent/UI, minimize retention, and ensure cancellation/logout cleanup. FileProvider grants access to the exported copy.
- Repository-wide GitHub code search did not surface notification/clipboard/analytics references reliably; therefore no absence claim is made for clipboard, analytics or crash logging. These remain open audit items pending complete local repository search and test coverage.


### Group membership and system-event review

- Android `SupabaseConversationRemoteDataSource` calls the existing `add_group_member`, `remove_group_member`, `set_group_member_admin` and `leave_group` RPCs directly. There is no client-side crypto epoch coordination in this path.
- The Phase 3 SQL RPCs mutate `conversation_members.is_active` and then insert a server-generated `message_type='system'` row whose `body` is plaintext (for example, “added a member”, “removed a member”, or “left the group”) and whose JSON metadata can contain the affected member UUID. These system events are currently ordinary message rows and are returned through the same message history DTO. The E2EE envelope design must define authenticated system-event semantics; the server may authorize membership and expose necessary event metadata, but must not inject unauthenticated protocol state or plaintext into encrypted conversation history.
- The hardened `add_group_member` RPC serializes concurrent additions and enforces the 200-member limit. A previously inactive member can be reactivated by the database membership upsert. From the E2EE protocol's perspective, reactivation must not restore old cryptographic membership or prior epoch secrets: it must create a new MLS leaf/KeyPackage-based join with a fresh Welcome and current-epoch authorization. Historical ciphertext visibility and retention must be an explicit policy.
- The current add/remove/leave RPCs do not atomically commit an MLS membership change, a new epoch number/hash, the corresponding Commit message, or a delivery outbox event. The Phase 6 backend design therefore needs a transactional membership-change intent/outbox boundary, deterministic commit ordering, replay/idempotency protection and fail-closed client behavior. Clients must reject application messages for an unknown/stale epoch until the required Commit is processed.
- Existing SQL enforces roles and membership authorization; it does not prove cryptographic membership, prevent a removed member from retaining previously obtained plaintext, or rotate group encryption keys. RLS removal only blocks future server reads; it cannot revoke ciphertext or keys already copied by a removed member.

This is a concrete integration blocker for group E2EE. Do not retrofit crypto by merely adding a key field to existing system messages or trusting the current `is_active` flag as the MLS tree. No code or schema changes have been made.


### Local database, backup, media lifecycle and diagnostics correction (2026-12-31)

**Correction to earlier audit text:** the merged Phase 5 code has Room schema version **7**, not version 6. Version 6 was the pre-Phase-5 baseline; migration `MIGRATION_6_7` adds local call tables. This addendum supersedes the earlier Room-version statement. Version 7 still stores `Message.body` as a plain Kotlin `String`, `metadata_json` as plain JSON text, attachment metadata, media transfer paths, and call metadata without database-level encryption.

- `AndroidManifest.xml` sets `android:allowBackup="false"`. This disables Android app backup/restore through the standard backup mechanism. It does not encrypt the on-device SQLite database and does not constitute a recovery/backup implementation. E2EE device-state recovery remains unsupported until explicitly designed and tested.
- `TapChatDatabase` registers migrations 1→2 through 6→7. The inspected instrumentation migration test constructs a legacy version-2 database, migrates through version 7, and checks that an existing plaintext message and attachment metadata survive. This is useful migration coverage but not coverage of every historical starting version or any E2EE conversion. A future encryption migration must be additive/transactional, preserve legacy rows as explicitly legacy, and test each supported starting schema.
- `MediaUploadProcessor` reads the staged media file and passes that file directly to `remote.upload`; the staged thumbnail is also uploaded as a separate raw file. No encryption transform is present in the inspected upload path. Upload retry/recovery operates on staged paths and transfer rows, so encryption must be deterministic per attachment/chunk or persist authenticated ciphertext staging and its immutable nonce/key metadata safely across process death.
- `MediaDownloadProcessor` writes remote bytes into `.part` files, validates an optional SHA-256 checksum, then renames to the final cache file; thumbnail download is raw. A plain SHA-256 checksum detects accidental corruption but is not a keyed authenticity check. With E2EE, AEAD tag verification must precede exposure/rename to a readable final cache path.
- `MediaCacheManager` uses account-scoped private cache paths, lease-aware eviction, attachment-delete cleanup, and account-switch cache purge. This is useful lifecycle scaffolding, but downloaded cache contents remain plaintext. The upload staging directory is `filesDir/media/staging`; source selection obtains a persistable URI grant, so URI permissions and staged plaintext files need explicit account-bound cleanup/revocation rules.
- `MediaAccountSessionCoordinator` cancels account-tagged work, stops playback/recording and purges the previous account's media cache on account change. It deliberately retains shared Room conversation/message rows. E2EE logout/device revocation must also clear or lock cryptographic session material and ensure another signed-in account cannot read the prior account's decrypted rows.
- The only discovered Android `Log.w` callsites include subscription startup failure logging by exception class and media cache/session cleanup logging with the throwable. No Firebase Analytics, Crashlytics, Sentry, or clipboard API match was found by targeted code search. Search coverage is not proof of absence; dependency manifest and full checkout review remain necessary. Diagnostic policy must prohibit serializing plaintext, keys, decrypted envelopes or raw protocol state in exception messages/logs.
- Manifest FileProvider exposes only app-private `media/` paths with temporary URI grants. The app's explicit share-copy path creates a plaintext export in `media/share` and retains it until 30-day cleanup; this is an intentional plaintext egress boundary that requires clear user action and a documented retention policy.

### Updated audit status

The current repository does have a backup-disable flag, account-scoped cache lifecycle, media cleanup, and a Room 2→7 instrumentation migration test. None of these features encrypts Room, staged media, remote media, or cryptographic state. The principal plaintext blockers remain. No protocol dependency, Kotlin cryptographic implementation, SQL migration, Edge Function, or production configuration has been changed.


### Messaging RPC, reaction, receipt and Storage policy audit

Direct inspection of the Phase 3 and Phase 4 migrations confirms:

- `send_message_v2(p_body text,...)` stores the body in `public.messages` and validates plaintext length. Its idempotency check compares the stored body and message relationship identifiers. An E2EE replacement must make idempotency compare the exact immutable ciphertext envelope/hash and bind sender device, conversation, epoch and client message ID; server RPCs must not accept plaintext as an alternate path.
- `edit_message(p_body text)` directly updates `messages.body` with plaintext. The current 15-minute author edit rule is authorization logic only, not cryptographic edit authentication. A future edit must be a signed/authenticated new envelope referencing the prior message/version, with replay/order protection.
- `delete_message_for_everyone` clears body and JSON metadata, but deletion cannot retract plaintext already read or copied. `delete_message_for_me` creates a per-user deletion marker. E2EE deletion must be specified as logical tombstone/control events and not represented as guaranteed remote erasure.
- `set_message_reaction(p_reaction text)` stores a plaintext reaction string in `message_reactions`. Reactions are therefore content, not merely innocuous metadata. If reactions are included in E2EE scope, their payloads must be encrypted/authenticated as envelopes or the protocol decision must explicitly exclude them with a user-visible scope statement. Receipts, timestamps, sender IDs, conversation IDs, and deletion markers remain server-visible metadata unless separately minimized.
- Phase 3 RLS allows authenticated active members to read messages and participant-visible reactions/receipts. The server currently needs plaintext to serve message history. E2EE requires ciphertext-only message rows and envelope/device authorization; RLS is still needed but cannot replace cryptographic validation.
- Phase 4 `message_attachments.encryption_metadata` is nullable JSON metadata. Its presence does not imply ciphertext upload or cryptographic enforcement. The Storage reservation and read policies authorize object paths and active conversation membership; the inspected SQL does not validate AEAD tags, encryption format, ciphertext length/nonce binding, or key distribution. Private bucket policies protect access boundaries, not contents from the service/storage operator.
- Existing attachment rows expose metadata such as filename, MIME type, size, dimensions, duration, waveform and object paths. Some of these can reveal sensitive content/context. The E2EE data minimization design must decide which metadata is encrypted, which is required for server-side quotas/routing, and which is padded or hidden.

### Implementation implications

Do not preserve old plaintext RPCs as a hidden compatibility path after E2EE is enabled. The backend should use versioned ciphertext envelope APIs with strict authenticated device membership and payload-size limits; legacy plaintext messages must be represented as legacy and remain isolated from encrypted conversations. A nullable `encryption_metadata` column is insufficient as an enforcement switch. No database or Storage policy changes have been applied.


## Post-spike exhaustive content egress and persistence audit (2026-12-31)

This addendum records additional direct source inspections. It supplements, and does not replace, the earlier audit sections.

### UI and content lifecycle

- `feature/chats/ChatScreen.kt` renders `MessageModel.body` directly as Compose text. The edit dialog is initialized from `message.body`; saving calls `ChatViewModel.editMessage`, which calls the plaintext repository edit path. No explicit message-text clipboard or copy action was found in this chat screen. A repository-wide search for ClipboardManager/setPrimaryClip/copyToClipboard did not return a match; this is bounded evidence, not a formal proof that no third-party or platform component can copy text.
- The chat screen renders reaction glyphs and counts from reaction strings returned by the repository. It sends reaction glyphs directly through `reactToMessage` to the plaintext reaction RPC. Reactions are content and must be encrypted or explicitly declared out of scope; current behavior exposes them to the backend.
- Message body is also used for the media-message caption. `MediaUploadProcessor` supplies `message.body` as the caption to `finalizeMessage`, so captions must be included in the encrypted payload and not left in attachment metadata or finalization RPC arguments.
- `Message` Room entity stores `body: String`; `AttachmentMetadata` stores filename, MIME type, byte size, local paths, dimensions, duration, thumbnail path, checksum, waveform JSON and error message. These fields can disclose message content or user activity. Encryption design must separate opaque routing/transfer metadata from content-bearing metadata and protect local paths/state where sensitive.

### Notifications and push

- The registered `TapChatFirebaseMessagingService` handles only `tapchat_call_invite` and `tapchat_missed_call` data messages. It validates call IDs, caller/conversation IDs, call type and expiry, then fetches call state and participant membership before displaying the call notification. The inspected handler does not process chat message bodies or render message previews.
- `AndroidCallNotificationRepository` includes caller name in incoming-call notification content and creates the Calls channel with `VISIBILITY_PUBLIC`. This is call metadata rather than chat plaintext, but lock-screen disclosure is currently allowed. A privacy setting should support private/hidden caller display. Do not treat this finding as evidence of a chat message notification pipeline.
- No chat-message FCM handler was found in the inspected manifest/service path. Any future message push must carry only opaque event identifiers and generic text; plaintext body, decrypted preview, reaction, attachment name, or key material must never be sent through FCM.

### Attachment staging, download and export

- `MediaUploadProcessor` reserves server paths using filename, MIME type, byte size, dimensions, duration, checksum, thumbnail size and waveform. It then uploads the staged file directly using `remote.upload(..., file)` and uploads the thumbnail file directly using `remote.uploadThumbnail`. There is no content-encryption transform in this path. Finalization sends the media caption as `message.body`.
- The staging path and transfer rows persist across process death to support retry. E2EE must encrypt into a durable staged ciphertext file before reservation/upload, persist nonce/chunk metadata and ciphertext hash, and ensure retries upload identical authenticated ciphertext rather than re-encrypting under reused nonces or changing bytes.
- `MediaDownloadProcessor` downloads to `.part`, optionally verifies a server-supplied SHA-256, renames to a final cache path and then marks the attachment available. Both main object and thumbnail are currently downloaded as raw bytes. For E2EE, both must be ciphertext; the AEAD tag must verify before any plaintext cache file is published or opened. The server checksum is not a substitute for AEAD authenticity.
- `MediaShareFileManager` validates that the source resides below `files/media/cache`, copies it to `files/media/share`, and retains the copy for 30 days. `ChatScreen` then creates a FileProvider URI with a temporary read grant and launches an external viewer. This is an explicit plaintext egress boundary after user action. E2EE implementation should decrypt only into a short-lived share file after confirmation, apply a much shorter configurable cleanup window, delete on launch failure/cancellation, and clearly communicate that external apps may retain copies. The existing 30-day cleanup is too long for decrypted E2EE share material.
- `media_file_paths.xml` exposes only the app-private `files/media/` subtree through a non-exported FileProvider with URI grants. This limits arbitrary filesystem exposure but does not protect content once a plaintext share file is granted to another app.

### Account and local storage boundaries

- `MediaAccountSessionCoordinator` cancels account-tagged WorkManager work, stops recording/playback and clears the previous account's media cache on account change. It deliberately retains shared Room conversation/message rows. This means E2EE must add account-bound crypto-state locking and decrypted-content invalidation; media cleanup alone is insufficient. Failure to purge old account plaintext from shared Room/UI flows could expose one account's decrypted data after switching accounts.
- `MediaCacheManager` uses per-account cache directories and leases to avoid deleting files during active playback/viewing. E2EE must preserve this lease discipline for decrypted cache, while ensuring logout/revocation marks leases invalid and prevents new opens. Account cache deletion currently defers active leased files; a secure logout path must not leave decrypted files readable while waiting for release.
- `android:allowBackup=false` is configured in the manifest. This disables standard Android app backup/restore, but does not encrypt Room, protect exported diagnostics, or provide a recovery mechanism. Room database version remains 7 and uses the default Room/SQLite builder without SQLCipher or a whole-database encryption layer.
- The `Message` entity's body and metadata fields remain plaintext in Room. The attachment entity stores descriptive metadata and filesystem paths. No claim of whole-database encryption is valid until a database-level solution is implemented and tested; field-level encrypted payloads alone still leave other metadata visible.

### Diagnostics and telemetry search scope

- Targeted repository searches for Firebase Analytics, Crashlytics, Sentry, ClipboardManager, setPrimaryClip and copyToClipboard did not produce matching source results. This is not proof of absence of all telemetry, third-party SDK capture, accessibility/screenshot leakage, OS task snapshots or external keyboard history.
- The inspected account coordinator logs exception objects for cache cleanup and WorkManager cancellation. E2EE code must not attach plaintext, decrypted payloads, key material, MLS serialized state, ciphertext envelopes or untrusted protocol payloads to exceptions. New crypto diagnostics should use stable error codes and correlation IDs only, and logging tests must assert that secrets and content never appear.

### Additional implementation requirements derived from this audit

1. Encrypt message body, edit payloads, media captions, reactions and any forward/reply content before crossing the repository/network boundary. Keep receipts, typing, presence and delivery timestamps classified as server-visible metadata unless separately minimized.
2. Remove plaintext body from RPC parameters and response DTOs. Use authenticated ciphertext envelopes bound to conversation ID, sender device ID, client message ID, message kind, protocol version and group epoch; server idempotency compares immutable envelope identity/hash rather than plaintext.
3. Keep push payloads content-free. Call notifications remain a separate privacy surface; add a lock-screen privacy preference for caller identity.
4. Encrypt thumbnails and all media variants before upload. Persist ciphertext staging for retry, authenticate before exposing downloads, and never use a server-provided checksum as an authenticity check.
5. Treat explicit file open/share as an audited plaintext export. Use short-lived temporary plaintext files, cleanup on all failure paths, and explain external-app retention risk.
6. Add account-scoped encrypted Room fields or an encrypted database strategy, account-scoped crypto state, logout/revocation locking, and a test proving account A's decrypted content cannot be observed after switching to account B.
7. Keep `allowBackup=false` until an explicit, reviewed encrypted recovery design exists; do not silently copy MLS serialized state or plaintext message history into Android backup.
8. Ensure logs, exceptions, analytics, crash reports, task-switcher snapshots and notification content are covered by privacy tests and a documented residual-risk statement.

No implementation or production backend change was made during this audit.


## Additional client-side plaintext egress and UI exposure review (2026-12-31)

The Phase 5 baseline UI and manifest were rechecked for additional places where decrypted content could escape the intended in-app rendering boundary.

### Confirmed source findings

- `app/src/main/java/com/ava2lon/tapchat/feature/chats/ChatScreen.kt` renders `MessageModel.body` directly in Compose. The edit action copies the body into a local Compose `editText` state and displays it in an ordinary `OutlinedTextField`. This is expected for a plaintext UI, but E2EE must ensure the editor receives plaintext only after an authorized decrypt, clears it on lock/logout/conversation change, and never persists the editor buffer or draft to unencrypted SavedState/Room/DataStore.
- The same screen renders reaction strings and counts from `state.reactions`; reactions are user-authored content, not harmless counters. The current UI sends fixed emoji values to the existing plaintext reaction RPC path. Encrypt/authenticate reaction events or explicitly exclude them from the E2EE promise; do not leave them as an unexamined plaintext side channel.
- `app/src/main/java/com/ava2lon/tapchat/media/data/upload/MediaUploadProcessor.kt` copies `message.body` into the media upload request as `caption`. Captions therefore follow the same plaintext message boundary as ordinary text and must be inside the encrypted message envelope, not attachment reservation metadata.
- `ChatScreen.kt` materializes attachment share copies and launches an external viewer using a FileProvider URI with a temporary read grant. This is explicit user-authorized plaintext egress. E2EE can protect storage and transport up to the point of export, but cannot guarantee that an external viewer does not retain, screenshot, cache or forward the decrypted file. Export should require explicit user action, use short-lived copies, revoke grants where possible, and clean up on completion/failure; communicate the residual risk.
- `app/src/main/AndroidManifest.xml` sets `android:allowBackup="false"`, which disables the standard Android backup path but does not encrypt Room, app files, process memory, screenshots or external exports. It is not a recovery mechanism.
- Code search did not find an explicit `FLAG_SECURE` usage or clipboard integration in the inspected main-branch source. This is a search result, not proof that no indirect screenshot/task-preview path exists. Before launch, inspect all Activity/window lifecycle paths and decide whether secure-window mode is required while chats are visible; add a privacy setting only if its semantics are clear. Also test Recents/task snapshots and screen recording on supported Android versions.
- The message composer and edit field use standard Compose text fields. No explicit IME no-personalized-learning option was found in the inspected ChatScreen. The OS keyboard is a separate trust boundary: consider setting a privacy-oriented IME option for message fields, document that third-party keyboards may still process typed text, and test supported OEM keyboards. Do not claim this prevents all keyboard collection.
- Searches for direct `Log.d`, `Log.e`, `Timber`, `println`, `ClipboardManager`, and `Intent.EXTRA_TEXT` references returned no matching indexed source results. This is not a complete proof of absence; dependency instrumentation, generated code, native libraries, crash reporters and indirect logging still require SBOM/configuration and runtime review.

### Required E2EE controls/tests added to audit backlog

1. Add a UI lock state that immediately prevents new plaintext reads after logout, account switch, device revocation, identity/key change, or app background timeout; cancel pending decrypt jobs and invalidate Compose state.
2. Keep decrypted message bodies, captions, edit buffers, search indexes, notification previews and accessibility descriptions out of durable unencrypted state. Define explicit in-memory cache lifetime and wipe/eviction behavior; acknowledge JVM/ART immutable String copies cannot be reliably zeroized.
3. Verify no plaintext in Android task snapshots, screenshots/recording policy, clipboard, keyboard personalization, accessibility, crash reports, analytics, logs, backups, external intents or share caches.
4. Make attachment export a clearly defined plaintext egress event with short retention and explicit user confirmation; test URI grant lifetime and cleanup after external activity return, cancellation and process death.
5. Encrypt reaction content and media captions, or narrow the published E2EE claim and make the exclusion visible. No accidental plaintext metadata fields.
6. Add instrumentation tests that inspect Room rows, WorkManager input data, notification payloads, logs, app-private files, task snapshots and outgoing network payloads for seeded canary plaintext.

No implementation change is made by this audit update. These are findings and requirements, not a claim that the current app is E2EE.


## Account-bound outbox, background work and conversation-preview review (2026-12-31)

### Confirmed findings from main

- `Message` Room rows have `sender_id` but no explicit owning-account/session generation field. The DAO selects all `Pending`/`Sending` text messages globally, without filtering by sender or current account. `MessageSyncWorker` has no account ID in its WorkManager input; it resolves the repository at execution time and calls `retryPendingMessages` against whichever Supabase session is current then.
- `MessageRepositoryImpl.retryPendingMessages` checks only that some authenticated user exists, then replays every globally pending text row. Its call to `sendMessage` obtains the currently authenticated sender and inserts/reconciles under that identity. This is a cross-account outbox isolation defect/risk on a shared device: an old account's pending plaintext can be retried after a different account signs in. E2EE must not simply encrypt the existing global queue; it must bind every outbox record to immutable account ID, device ID, crypto identity/key version, conversation ID, and message client ID, and require exact active-session match before decrypt/send. Account switch must cancel old work and old work must fail closed even if it races cancellation.
- The current retry exhaustion path `failPendingMessages()` also marks all accounts' pending text rows failed, rather than rows belonging to a single account. Account scoping must include retry/failure/cancel/reconciliation and migration paths.
- Media upload/download WorkManager requests already carry an account UUID and tag account work; their payloads are identifiers only, not message content or encryption keys. Upload/download processors must still validate current account against the immutable operation owner and crypto device/session before opening ciphertext or performing key operations. The global periodic cleanup/recovery workers have no per-account input; they must enumerate only durable operation metadata and enforce owner checks before processing.
- `ConversationLocalDataSource.getConversations()` currently sets `lastMessagePreview = null`; the chat list therefore displays a generic empty preview rather than a plaintext snippet. Preserve this property when E2EE introduces decrypted previews: derive them only in memory after successful decrypt and never persist them in the shared conversation table or DataStore.
- `TapChatDataStore` currently stores theme, notification preference, read-receipt preference and last navigation destination. No message content is stored there in the inspected implementation. Media download preferences are in SharedPreferences and are configuration values only.
- `AuthViewModel.signOut()` unregisters the push token and signs out; it does not itself synchronously lock or clear any future crypto state. The existing `MediaAccountSessionCoordinator` stops recording/playback, cancels account-tagged media work and purges that account's media cache, but intentionally retains shared Room conversation/message rows. This is insufficient as an E2EE lock boundary. A dedicated crypto/session coordinator must synchronously close the local plaintext gate on auth state transition before asynchronous cleanup, cancel decrypt/send jobs, zeroize or discard key handles, revoke in-memory caches, and bind each ViewModel operation to an auth-session generation.
- `ChatViewModel` owns a StateFlow containing message bodies and draft text; its scope is lifecycle-bound to the ViewModel, not explicitly bound to an auth-session generation. E2EE integration must ensure an old ChatViewModel cannot continue displaying or submitting decrypted state after sign-out/account replacement while navigation and asynchronous work settle.
- No dedicated message search implementation or analytics/crash-reporting integration was found by the inspected source search. Search-index exposure is therefore not established as present; analytics/crash SDK absence is also not proven by text search alone. Confirm through Gradle dependency graph, Firebase configuration, manifest providers and runtime instrumentation before release.

### Blocking security requirements

1. Add immutable `account_id`, `device_id`, `session_generation`, crypto identity version and operation status to every local message/outbox record. Use compound DAO queries and unique constraints that include owner identity.
2. Make message retry WorkManager work account-scoped: input only opaque account/device/operation identifiers, account-tag it, cancel on auth transition, and re-check current session owner + active crypto device + key version immediately before decrypt and network submission. Never rely on cancellation alone.
3. Scope failure/retry/cleanup/reconciliation queries by owner. A worker for account A must be unable to read, decrypt, mutate, mark failed, or send account B's outbox.
4. Implement an immediate crypto lock barrier on every non-authenticated or changed auth state. It must precede background cache cleanup and prevent all reads/decrypts/sends through repositories and UI state, not only hide the screen.
5. Keep conversation previews null/generic by default. Any optional decrypted preview must be memory-only, user privacy-controlled, and invalidated on lock; push payloads remain opaque/generic.
6. Add multi-account instrumentation tests: enqueue pending plaintext/ciphertext as A, sign out, sign in as B, run all workers, and prove A's operation is neither decrypted nor transmitted nor mutated; then sign A back in and verify only A's authorized device can resume it.

No implementation change is made by this audit update. The cross-account outbox issue is a prerequisite to safe E2EE migration and background retry, not an issue to defer until UI polish.


### Worker lifecycle and authentication-transition review (2026-12-31)

A follow-up inspection of the exact worker and coordinator implementations refines the account-isolation findings:

- `MessageSyncScheduler.enqueue()` creates one globally named unique work item (`tapchat-message-sync`) with no account/device/session input or account tag. `MessageSyncWorker` resolves the repository at execution time and calls `retryPendingMessages`. That repository checks only that some user is signed in, reads the global pending-message query, and retries each row through `sendMessage`, which obtains the current authenticated sender. The retry-exhaustion branch globally calls `failPendingMessages()`. This confirms the cross-account outbox issue is in the actual worker-to-repository path, not only a theoretical DAO concern.
- Message retry work uses exponential backoff and a unique KEEP policy, but those scheduling controls do not establish owner identity or prevent a queued worker from running after an account transition. Required fix: immutable owner/device/session-generation fields on each outbox item, account-scoped unique work and tags, owner-filtered DAO methods, and an authorization fence immediately before decryption and network submission. Failure/reconciliation operations must be owner-qualified too.
- Media upload and download work requests carry an account UUID and account tag. Their processors compare the expected account with the currently authenticated account. Upload recovery and stale-reservation cleanup query only the current user's operations and validate uploader ownership; download recovery filters by account in SQL before its bounded batch. This is materially safer than message sync, but still lacks a crypto-device/session-generation fence and a synchronous lock barrier. Periodic recovery workers themselves are globally scheduled, so every selected row and each operation must remain explicitly owner-scoped.
- `MediaAccountSessionCoordinator` observes auth state in an application coroutine. On account change it cancels prior account-tagged work, stops recording/playback and clears that account's media cache. It deliberately retains shared message/conversation Room rows. This is asynchronous cleanup, not an atomic security boundary; an in-flight worker or UI state can race the observer.
- `AuthViewModel.signOut()` attempts push-token unregistration before calling `AuthRepository.signOut()`. It does not first synchronously close a crypto read/decrypt/send gate. The application-level media coordinator is separate and is not invoked as a synchronous pre-signout lock operation.
- `RealtimeSessionCoordinator` uses `collectLatest` to stop/restart realtime subscriptions on session changes, but it does not invalidate message plaintext, crypto state or ViewModel StateFlows.

**Implementation gate:** before enabling E2EE or migrating the outbox, introduce a dedicated auth/crypto session coordinator with an atomic lock transition, session-generation token and repository-level access checks. Account A's pending message must be impossible to load, decrypt, mutate, fail or send while account B is active, even if A's WorkManager job was already running when cancellation occurred. Add deterministic multi-account worker tests and process-death/restart coverage.


### Android dependency and manifest privacy-surface review (2026-12-31)

The app module currently declares Firebase Messaging via the Firebase BOM and does not directly declare Firebase Analytics, Firebase Crashlytics or Sentry in the inspected version catalog/build file. The manifest declares the app's Firebase Messaging service, a non-exported FileProvider with URI grants, and no app-authored analytics/crash provider in the manifest text inspected. Firebase is initialized programmatically from Gradle-provided configuration; no `app/google-services.json` is present at the inspected branch path. These are bounded source observations only: transitive SDKs, merged-manifest contributions, runtime diagnostics and CI-only dependencies still require resolved dependency/SBOM and packaged-manifest review before release.

The Gradle app module enables dependency locking with `lockAllConfigurations()`. E2EE release review must preserve and inspect resolved lock state, native/JNI artifacts and their licenses, not rely only on direct dependency declarations. The current app uses Firebase Messaging for call notifications; keep future message notifications opaque and generic. A registered messaging service is not evidence that message-body notifications are currently implemented.


### Auth transition and UI-state race review (2026-12-31)

The concrete auth and UI implementations expose additional ordering constraints for the lock barrier:

- `SupabaseAuthRemoteDataSource.observeSession()` maps Supabase `sessionStatus` directly to `Initializing`, `SignedIn(userId)`, `SignedOut` or `RefreshFailed`. The domain state contains no monotonically increasing session generation and no local device identity. The crypto coordinator must own a process-local monotonic generation that increments on every transition out of a trusted signed-in identity, on account replacement, and on any session refresh failure/unknown state. A later sign-in must receive a new generation even if the same user returns.
- `AuthViewModel.signOut()` currently unregisters the push token before calling repository sign-out. For E2EE, the access gate must close synchronously before either network operation begins. Push-token unregistration is best-effort cleanup and must not keep the previous account's plaintext/key access open if the network is unavailable.
- `RealtimeSessionCoordinator` uses `collectLatest` to stop/start Realtime, but that lifecycle is asynchronous and independent of message access. It cannot serve as the crypto lock barrier. The media coordinator likewise observes the same auth flow in a separate coroutine and performs asynchronous cache cleanup.
- `ChatViewModel` creates message, reaction, presence and typing collectors in its own scope. It retains draft text and message data in StateFlows, and its initial sync/realtime callbacks can race an account transition. It has no auth-session generation input or check. Merely navigating away or cancelling the ViewModel is not a sufficient security boundary.
- The current `ChatViewModel` SavedStateHandle use is limited to conversation ID in the inspected source; the draft is currently an in-memory StateFlow. Preserve that property: do not add plaintext message bodies, drafts, decrypted previews, key material or crypto session state to SavedStateHandle, saved Compose state, WorkManager Data, or navigation arguments.

**Required lock-barrier semantics:** implement one singleton session-security coordinator as the authoritative owner of (a) gate state, (b) active account UUID, (c) local device UUID and (d) monotonically increasing generation. Unknown, initializing, signed-out, refresh-failed, malformed-user-ID and account-switch states are locked. A trusted signed-in state is not enough by itself: unlock only after the account's local crypto identity is loaded and validated for the active device. Repository entry points must require a captured generation and revalidate it immediately before any sensitive read/decrypt/send and again after suspending boundaries where the session may have changed. On transition, atomically increment generation and close the gate first; then cancel jobs, clear message/reaction/draft UI state, stop media, cancel account-owned workers and perform cache/key cleanup. Cancellation is defense in depth; generation validation is the enforcement boundary.

**Concurrency requirements:** do not hold a global mutex across network I/O. Use short critical sections to atomically capture/check generation and to claim an outbox operation. Before sending, atomically transition the claimed operation only if account/device/generation still match; re-check immediately before the network call. A request already accepted by the remote server at the instant of logout cannot be retroactively recalled, so the threat model must distinguish preventing new post-lock sends from retracting an already in-flight request. On process death, the in-memory gate starts locked and must be re-established only after identity validation.

**Tests required:** deterministic StateFlow transition tests for Initializing -> A -> SignedOut -> B, A -> RefreshFailed, A -> A (new generation), malformed identity and process restart; a suspend barrier test where A's worker pauses immediately before network submission, B becomes active, then A resumes and must be rejected; ViewModel tests proving messages, reactions, draft and preview state clear on lock; sign-out test proving lock occurs before push-token unregister and remote sign-out; repository tests proving stale generations cannot read/decrypt/send. These tests must run without relying on timing sleeps.

No runtime implementation change is made by this audit update. This is an explicit design contract for the security implementation, not evidence that the lock barrier already exists.


### Session gate foundation implementation (2026-12-31)

A first fail-closed process-local session gate has now been added on the Phase 6 branch:

- `SessionSecurityCoordinator` starts locked, observes Supabase auth state, tracks a monotonically increasing generation, parses account IDs strictly as UUIDs, and locks on signed-out/unknown/refresh-failed/malformed states.
- Account changes advance the generation and lock the gate. Duplicate authenticated emissions do not silently unlock or invalidate an already validated identity.
- `lockNow()` synchronously closes the gate and advances generation. `AuthViewModel.signOut()` invokes it before push-token unregistration and remote sign-out.
- `TapChatApplication` starts the gate observer before Realtime, media-session and push-token coordinators.
- `unlockAfterIdentityValidation(accountId, deviceId, expectedGeneration)` rejects stale bootstrap results. No production caller exists yet because the MLS/device identity subsystem is not selected or implemented; therefore the gate remains locked in production.
- Unit tests cover initial lock, validated unlock, duplicate auth events, stale bootstrap rejection, explicit lock, account switch, refresh failure and malformed account ID.

**Security boundary limitation:** this is a foundation, not yet enforcement over message access. Message/reaction/media repositories, workers, ViewModels and cache readers do not yet capture and validate the gate generation. The current auth observer is process-local and does not persist a generation across process death; a fresh process starts locked by default. No claim is made that the cross-account pending-message issue is fixed until the dedicated owner-bound outbox and all relevant repository/worker entry points are migrated and tested. Android CI for the implementation is running at the time of this note; results must be checked before treating the change as validated.


### Account-scoped conversation membership synchronization — corrected source finding (2027-01-01)

A deeper inspection of the Phase 3 SQL migration found that the backend already exposes an appropriate account-scoped source of truth: `public.list_my_conversations()`. It returns only rows where `conversation_members.user_id = auth.uid()` and `is_active = true`, and the underlying conversation SELECT policy also requires active membership. The backend membership relation is `public.conversation_members`; it is **not** the Android Room table `conversation_participants`.

This corrects the earlier broad statement that no server-to-Room membership source exists. The RPC exists; the missing component is the Android synchronization/reconciliation path.

Relevant existing contract:
- `list_my_conversations()` returns conversation ID, kind, display title, updated timestamp, unread count and last-read timestamp.
- The RPC is already used by the Phase 3 backend design and applies the authenticated user's active membership filter.
- `list_group_members(p_conversation_id)` is a separate group-details RPC and is not the correct source for the account's full conversation list.
- The Room `conversation_participants` table has a foreign key to `user_profiles`. A sync that inserts the active account's membership row must ensure the corresponding local profile row exists, and must perform profile/conversation/participant writes atomically.
- Existing `ConversationDao.getAll()` currently returns every cached conversation without an account-membership join. The earlier attempted filter was correctly reverted because no sync path populated the table.

Required implementation sequence:
1. Add a typed DTO and remote data-source method for `list_my_conversations()`; parse UUIDs and timestamps strictly and reject malformed rows rather than silently manufacturing identifiers.
2. For the currently authenticated account only, atomically upsert the conversation metadata, a minimal local profile row if needed for the Room foreign key, and that account's active `conversation_participants` row.
3. Reconcile membership only after a complete successful RPC response. Mark that account's previously active participant rows inactive when their conversation IDs are absent from the complete response. A network/decoding/authorization failure must not be treated as an empty membership list and must not revoke cached membership based on partial data.
4. Make conversation-list and conversation/message cache reads account-scoped through the active participant row. Keep shared conversation/message records shared; do not assign a single account owner to a group message.
5. Fence the flow with the active auth account and session generation. On account change or lock, emit no prior account's cached conversations or plaintext state.
6. Add migration, DAO transaction, RPC mapping, complete-vs-failed reconciliation, removed-member, A-to-B-to-A, malformed payload, and session-switch tests. Verify the exact SQL function signature/return columns against the deployed migration before implementation.

The existing RPC is an appropriate starting point for cache visibility, but it does not provide cryptographic membership or key rotation. It must not be treated as an E2EE authorization mechanism. No code change or runtime enforcement is claimed by this audit correction.
