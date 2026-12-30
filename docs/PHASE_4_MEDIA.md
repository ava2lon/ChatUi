# TapChat Phase 4 — Media, Attachments & Voice Messaging

## Pre-implementation inspection (2026-12-30)

- Base branch: `main`; Phase 3 merge commit: `40f727f145f5d5df9fb6b2294bc040c55c3a54de`.
- Phase 4 branch created: `feat/tapchat-media`, based on `main`.
- Phase 3 message persistence is in `public.messages`, with `message_type` and JSONB `metadata` already present. The deployed `send_message_v2(uuid,uuid,text,uuid,uuid)` currently hardcodes `message_type='text'`; media must use a typed, idempotent server RPC that writes to the same table and preserves the existing conversation, receipt, Realtime, and deletion semantics.
- The current Room database is version 3. It already contains an `AttachmentMetadata` entity/table, but this is only local metadata (message ID, name, MIME type, byte size and optional local path). The Room `Message` entity currently exposes one `attachment_id` and does not yet model a collection of typed attachments.
- Existing Supabase Storage bucket `chat-attachments` is private, with a 50 MiB object limit and an allowlist covering image, video, audio, PDF, Office and ZIP MIME types. It is the preferred bucket to reuse; do not create redundant public buckets.
- Existing Storage policies require active conversation membership for reads and uploads. The legacy upload path convention is `conversation_id/uploader_id/...`; the new subsystem will preserve that compatible prefix and add stable message/attachment identifiers.
- Existing client stack already includes Supabase Kotlin Storage, WorkManager, Hilt, Room and Compose. No service-role credential is present in the Android build configuration.
- Existing message retry is a durable WorkManager worker; media work will use separate unique WorkManager operations and Room state, without putting file bytes in Room or replacing the message sync worker.
- Existing Realtime subscription listens to message INSERT/UPDATE/DELETE and per-user visibility invalidation. Attachment availability will be synchronized through the same message row / existing conversation topic, not a second delivery system.
- Supabase production project and migration ledger were inspected read-only. No Phase 4 database, bucket, policy or production data changes have been made.

## Architecture decisions

1. Reuse the existing private `chat-attachments` bucket. Keep its current 50 MiB maximum and MIME allowlist as the initial hard ceiling; application-level limits will be stricter per media class. Bucket configuration is not changed in this phase plan.
2. Use one attachment metadata table in Postgres, `message_attachments`, linked to the existing `messages` row and conversation. Do not create a second message table.
3. Use a short-lived, database-backed `media_uploads` reservation to authorize a deterministic object path before the message exists. Finalization validates completed Storage objects and atomically creates/reconciles the existing typed message plus attachment rows. Expired reservations are cleaned without deleting arbitrary Storage objects through SQL.
4. Storage policies authorize only active members and reservation/registered attachment paths. Android uses the user's Supabase session; service-role credentials never ship to the app.
5. Room moves from v3 to v4 additively. Extend/replace the existing local attachment metadata shape only with a non-destructive migration. Store app-private file paths and transfer state, never media bytes.
6. Keep the media subsystem behind domain repository interfaces and Hilt bindings. Use ContentResolver streams and SAF/Photo Picker contracts; do not derive filesystem paths from content URIs.
7. Use WorkManager for durable upload/download tasks with network constraints, bounded concurrency, stable operation IDs, capped exponential retry, cancellation and process-death recovery.
8. Use AndroidX Media3 ExoPlayer for playback. Use MediaRecorder for voice capture with explicit RECORD_AUDIO permission, bounded recording duration and unconditional resource release.
9. Treat client MIME type, filename, file size and checksum as claims. Validate path, membership, reservation, size and allowed content type server-side; perform content sniffing on-device as an early filter, not as the security boundary.
10. No E2EE is implemented. Keep encryption metadata nullable and the processing/storage interfaces capable of accepting future ciphertext and authenticated integrity metadata; do not invent cryptography.

## Implementation sequence

- [x] Inspect Git state, base branch, Phase 3 implementation, Room entities/migrations, message RPCs, WorkManager, Realtime and Supabase Storage configuration.
- [x] Read current Supabase Storage and Android Photo Picker / MediaRecorder / Media3 documentation.
- [x] Create `feat/tapchat-media` from `main`.
- [x] Record this implementation plan before database or Storage changes.
- [ ] Add pinned Media3 dependencies and media domain/data/storage interfaces.
- [ ] Add additive Supabase migration for attachment metadata, upload reservations, RPC finalization and Storage RLS hardening; validate in disposable local Supabase before requesting production deployment.
- [ ] Add Room v4 entities, DAOs, converters, and v3→v4 migration tests.
- [ ] Implement URI inspection, allowlist/size validation, streaming copy, safe filenames, image processing and thumbnails.
- [ ] Implement private Storage upload/download, integrity verification, signed/authenticated access and progress.
- [ ] Implement idempotent upload scheduling and offline recovery.
- [ ] Integrate typed media messages with existing message delivery and Realtime.
- [ ] Implement Compose attachment picker, previews, image viewer, document UI, video playback and voice recorder/player.
- [ ] Add unit/repository/security/integration test coverage and CI jobs.
- [ ] Complete the required documentation set, push branch and open a draft PR targeting `main`.

## Initial limits and explicit non-goals

- Per-object hard maximum: 50 MiB, enforced by the existing bucket; initial app-level policy will be lower for voice and images and no greater than the bucket ceiling for video/documents.
- Camera capture is deferred unless CameraX is implemented and tested; no nonfunctional camera button will be shown.
- Live video calls, E2EE/key exchange and production acceptance testing are outside this implementation iteration.
- Production migrations and Storage policy changes require explicit deployment approval. Local/disposable CI validation is allowed.
- Full cross-account, device and physical microphone/camera acceptance testing will be performed after all phases, as directed by the user.
