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
6. Keep the media subsystem behind domain repository interfaces and Hilt bindings. Use ContentResolver streams and SAF/Photo Picker contracts; do not derive filesystem paths from content URIs. Generate bounded JPEG video thumbnails in private staging and persist their paths alongside attachment metadata.
7. Use WorkManager for durable upload/download tasks with network constraints, bounded concurrency, stable operation IDs, capped exponential retry, cancellation and process-death recovery.
8. Use AndroidX Media3 ExoPlayer for playback. Use MediaRecorder for voice capture with explicit RECORD_AUDIO permission, minimum-duration validation, file-size validation and unconditional resource release.
9. Treat client MIME type, filename, file size and checksum as claims. Validate path, membership, reservation, size and allowed content type server-side; perform content sniffing on-device as an early filter, not as the security boundary.
10. No E2EE is implemented. Keep encryption metadata nullable and the processing/storage interfaces capable of accepting future ciphertext and authenticated integrity metadata; do not invent cryptography.

## Implementation sequence

- [x] Inspect Git state, base branch, Phase 3 implementation, Room entities/migrations, message RPCs, WorkManager, Realtime and Supabase Storage configuration.
- [x] Read current Supabase Storage and Android Photo Picker / MediaRecorder / Media3 documentation.
- [x] Create `feat/tapchat-media` from `main`.
- [x] Record this implementation plan before database or Storage changes.
- [x] Add pinned Media3 dependencies and media domain/data/storage interfaces.
- [x] Author additive Supabase migration for attachment metadata, upload reservations, typed-message finalization and Storage RLS hardening.
- [x] Add Room v4 attachment/transfer entities, DAOs, and v3→v4 migration coverage.
- [x] Implement URI inspection, allowlist/size validation, private staging, safe filenames, image processing and video thumbnails.
- [x] Reserve deterministic private thumbnail object paths with the parent upload; upload thumbnails through the authenticated Storage session and finalize only after server-side exact-size checks.
- [x] Download remote thumbnails with the parent video, persist their app-private cache paths, render them in chat, and evict them with the parent media item.
- [x] Implement private Storage upload/download, checksum and exact-size verification, and transfer progress.
- [x] Implement unique WorkManager upload/download work, retry/backoff, cancellation and durable Room transfer state.
- [x] Schedule periodic cleanup of uploads inactive for 24 hours; cancellation returns the uploader-owned cancelled path so Storage deletion can be retried after process death.
- [x] Recover upload/download work from durable Room state when transfer records have been inactive for at least one hour; recovery excludes terminal failures/cancellations and avoids racing recently active workers.
- [x] Integrate typed media messages with the existing message row, receipt and Realtime lifecycle.
- [x] Implement Compose picker actions, attachment previews, image viewer, document opening, video playback and voice recorder/player.
- [ ] Run disposable Supabase migration/pgTAP validation and Android CI after the implementation sequence is complete, per user direction.
- [ ] Complete repository-level edge-case review, remaining tests, and Phase 4 documentation.
- [x] Add bounded download-cache eviction with app-private path validation and reference-counted leases for visible chat media, image dialogs and Media3 playback.
- [x] Open documents through an isolated app-private share copy rather than the evictable download-cache file; retain share copies for 30 days and schedule daily cleanup so external viewers are not dependent on the original cache entry.
- [x] Verify FileProvider is non-exported, has URI grants enabled, and exposes only the app-private `files-path` under `media/`; the share-copy directory is inside this allowlisted subtree. Runtime Android-version acceptance testing remains deferred.
- [x] Open draft PR #13 targeting `main`; keep it unmerged pending final verification and explicit approval.

## Current implementation checkpoint

The implementation now covers the primary media path end-to-end in source: content URI staging, client-side media inspection, upload reservation, authenticated Storage transfer, server-side finalization into the existing typed message table, Room-backed transfer state, downloads, playback and voice recording. The migration is present on `feat/tapchat-media` but has **not** been applied to production. No production Storage policy or bucket change has been deployed.

A follow-up hardening change makes media finalization compare the complete attachment-ID list on message retries and reject an attachment ID that already refers to different metadata. This prevents idempotency-key reuse from silently accepting a different attachment payload.

Permanent upload failures now also attempt to cancel each outstanding server reservation and delete its partial Storage object before the local attachment is marked failed. Cleanup is deliberately best-effort so a cleanup outage does not hide the original upload failure; the reservation remains constrained by the authenticated cancellation and Storage delete policies.

Download completion is committed locally only after the `.part` file has passed exact-size and optional SHA-256 verification and has been renamed to its final cache path. Remote progress events cannot set the Room row to `AVAILABLE`; the row remains `DOWNLOADING` until that local commit succeeds, so process death during verification or rename leaves a recoverable transfer rather than a false available record.

A separate six-hour download recovery task also resumes stale queued/downloading records. Recovery only selects rows inactive for at least one hour, so a currently progressing transfer is not started a second time. Upload recovery only resumes messages whose attachment operations are all in resumable states; failed and cancelled operations are excluded.

The local download cache is capped at 500 MiB and evicts least-recently-updated available entries first. Eviction only deletes canonical files under the app-private `filesDir/media/cache` directory, then clears the corresponding Room download/local-path metadata. The currently downloaded item is excluded. Reference-counted in-memory leases protect media while its chat preview is composed, while the image dialog is visible, and while the shared Media3 player has audio/video loaded. Lease acquisition and deletion share a monitor, closing the acquire-versus-delete race; playback leases are released on replacement, stop, player error or process lifecycle destruction. Cache leases are process-local and are not a cross-process file-lock mechanism. Opening a document in another app uses a separate app-private `media/share` copy exposed through the existing non-exported FileProvider. This decouples external readers from download-cache eviction. Because Android does not provide a dependable callback for when arbitrary external document viewers finish reading, share copies are retained for 30 days and a daily WorkManager cleanup removes expired files; an app may therefore use additional temporary storage until cleanup runs.

A unique six-hour WorkManager task now revisits local upload operations that have had no persisted activity for at least 24 hours. The cancellation RPC returns the storage path only for the authenticated uploader's reserved/cancelled operation. That makes object deletion retryable even if the app died after creating the reservation but before persisting its path locally. Finalization locks the matching reservation rows before validation, so cleanup and finalization cannot race into deleting an object that is being registered as a message attachment. If finalization already succeeded, the RPC does not return a path and Storage RLS continues to protect the registered attachment. The cleanup worker does not alter message or attachment delivery state.

Full Android/Supabase test execution and cross-account/device/microphone acceptance testing remain deferred until all phases are complete, as instructed. No test result is claimed here.


The Storage authorization audit confirmed the Android FileProvider is non-exported, has URI grants enabled, and exposes only the app-private `files/media/` subtree; the isolated share directory is covered without exposing cache or arbitrary filesystem paths. The Storage policy audit also removed the cancelled-reservation exception from attachment reads: cancelled objects remain deletable by their authenticated uploader for cleanup, but are no longer readable through the download policy. The migration now fails closed if an existing `chat-attachments` bucket is public or its size/MIME configuration differs from the required private 50 MiB allowlist, rather than silently accepting a conflicting bucket. These are source-level migration changes only; the migration has not been applied to production.

## Initial limits and explicit non-goals

- Per-object hard maximum: 50 MiB, enforced by the existing bucket; initial app-level policy will be lower for voice and images and no greater than the bucket ceiling for video/documents.
- Camera capture is deferred unless CameraX is implemented and tested; no nonfunctional camera button will be shown.
- Live video calls, E2EE/key exchange and production acceptance testing are outside this implementation iteration.
- Production migrations and Storage policy changes require explicit deployment approval. Local/disposable CI validation is allowed.
- Full cross-account, device and physical microphone/camera acceptance testing will be performed after all phases, as directed by the user.


Voice recorder lifecycle operations (`start`, `finish` and `cancel`) now share a coroutine `Mutex`; metering reads the active recorder under the same lock. This prevents overlapping UI/lifecycle calls from stopping, releasing or sampling a `MediaRecorder` while another operation is changing its state. Process `onStop` cancellation and `onDestroy` cleanup are serialized through the same repository path, with the recorder released before the repository scope is closed. This is a source-level concurrency hardening change; microphone/device acceptance tests remain deferred.


Video thumbnails now follow the attachment's private Storage lifecycle. Video staging creates an optional JPEG thumbnail capped at 2 MiB. The authenticated upload reservation derives a deterministic thumbnail object path and records its expected size; the uploader may write that path only while its reservation is active. Message finalization verifies both the original object and optional thumbnail object exist in the private bucket at their exact reserved sizes before registering `thumbnail_storage_path`. Cancellation returns both object paths for retryable uploader-owned cleanup. Attachment sync exposes the registered remote thumbnail path; on download, the app retrieves the thumbnail into the bounded private cache, stores its local path in Room, and displays the preview in chat. Cache eviction removes the thumbnail with the parent download and accounts for thumbnail bytes. No public URL or public bucket is introduced.


Voice-recording output is now constrained to the canonical app-private `filesDir/media/staging` directory and the generated `voice-<UUID>.m4a` filename pattern. The repository validates the canonical parent and regular-file type before deleting a pre-existing output, preventing an invalid caller path or symlink from redirecting cleanup outside staging. This is a source-level path-safety hardening change; device and microphone acceptance tests remain deferred.


Download completion ordering is crash-consistent: after the verified media and optional thumbnail are renamed into the cache, Room first receives the attachment's local media/thumbnail paths, and only then is the transfer row marked `AVAILABLE`. A process death between those writes leaves the transfer recoverable as `DOWNLOADING` rather than exposing a completed transfer with a missing attachment path.


Message deletion now requests cancellation of the message's unique WorkManager upload before changing local transfer states. Cancellation is persisted to Room before best-effort remote reservation cancellation, and the upload processor re-checks both message existence and durable operation state at each attachment boundary and immediately before finalization. This prevents a worker that resumes after deletion from intentionally proceeding to reserve, upload, or finalize cancelled work; the server-side reservation/finalization lock remains the final race arbiter. Removing an unsent attachment also deletes its staged video thumbnail as well as its primary staged file. Remote cleanup remains retryable through the existing stale-reservation cleanup worker when the device is offline.

Message deletion now captures local attachment metadata before the Room message cascade removes attachment and transfer rows. It cancels each attachment's unique download work before the remote deletion request, then removes only canonical app-private staging/cache files after the server accepts deletion. Cache/playback leases defer physical file deletion until the last consumer releases the attachment. Cleanup also catches orphaned `.part` files whose destination was not yet committed to Room. Isolated FileProvider share copies are not force-deleted because external document viewers have no reliable completion callback; the existing 30-day cleanup remains responsible for those copies.

Deletion semantics remain intentionally asymmetric: “delete for me” removes this device's local files but does not delete shared Storage objects. “Delete for everyone” marks the server message deleted, which makes registered objects unreadable through the existing Storage read policy. Finalized Storage objects are not physically deleted by the Android client: the current delete policy authorizes only cancelled upload reservations, and widening it without a durable server cleanup mechanism would risk unsafe or incomplete object deletion. A server-owned retention/cleanup workflow remains a separate deployment decision.

### Durable remote cleanup for messages deleted for everyone

A new migration adds a private `media_object_cleanup_queue`. An AFTER UPDATE trigger on `messages.deleted_at` enqueues the registered original and optional thumbnail paths exactly once when a message transitions from live to deleted. It does not enqueue on “delete for me”, which remains a per-user visibility/local-cache operation. The queue has no client table grants or RLS read surface.

Authenticated clients claim a bounded batch through an RPC scoped to `auth.uid()`, with a ten-minute lease and `SKIP LOCKED` concurrency control. Storage DELETE authorization accepts a finalized object only when its exact bucket/path has a live queue lease owned by the current uploader; the pre-existing cancelled-reservation cleanup authorization remains intact. After Storage deletion succeeds (or the object is independently confirmed absent), the client acknowledges the queue row. On failure it releases the lease with exponential backoff; an expired lease is reclaimable after process death. Queue rows are not discarded on a failed deletion.

This migration is source-only and has not been applied to the production Supabase project. Android claim/delete/ack worker integration is the next implementation step. The Storage SDK's exact not-found behavior must be handled explicitly before treating a missing object as successful deletion. Tests and builds remain deferred until all phases are complete.


### Android remote cleanup worker integration

The authenticated Android remote data source now claims cleanup jobs through the RPC, validates that each job targets the private `chat-attachments` bucket and a normalized relative object path, then calls the Storage SDK delete API with the current user's session. It does not treat a Storage 404 or other delete exception as proof of success. Instead, it calls the acknowledgement RPC, which independently checks `storage.objects` and removes the queue row only when the exact object is absent. If the object still exists, the worker requests server-side retry with exponential backoff; if the retry RPC is unreachable, the ten-minute lease expires and makes the job reclaimable.

A WorkManager task runs every six hours on a connected network, claims up to five batches of twenty objects per run, and relies on unique periodic scheduling. Each item is independently acknowledged or rescheduled so one bad object does not block unrelated queue entries. The worker uses only authenticated Supabase APIs and no service-role credential. This worker and migration are source changes only; production deployment and device/runtime validation have not occurred. Full tests/builds remain deferred until all phases are complete.


### Cascade deletion coverage and account-deletion limitation

A follow-up migration adds a BEFORE DELETE trigger on `message_attachments`. It copies each original and optional thumbnail Storage path into the durable cleanup queue before attachment metadata is physically removed. This covers hard message deletion, conversation deletion that cascades to attachments, and Auth-user deletion that cascades through attachment ownership. The queue has no foreign key to the source message or uploader, so the cleanup record survives those cascades. The existing unique bucket/path constraint makes this idempotent with the soft-delete trigger.

Removing one participant from a conversation does not delete shared media: remaining active participants may still need those attachments. Membership removal therefore does not enqueue object deletion. “Delete for me” likewise does not delete shared Storage objects.

**Known limitation:** cleanup claims and Storage DELETE authorization are uploader-scoped. If an account is deleted, its queued rows survive but that user can no longer authenticate to claim them. A trusted server-side sweeper (for example, a narrowly scoped Edge Function using server credentials, with queue leasing and audit controls) is still required to process orphaned-account jobs. This is not implemented or deployed in this change. No service-role key is included in Android.


### Trusted cleanup for deleted uploader accounts

Added a server-only cleanup path for queue records whose uploader has been deleted and can no longer authenticate from Android:

- `supabase/functions/tapchat-media-cleanup/index.ts` accepts POST only and requires the `x-tapchat-cleanup-secret` header. The function verifies its value through `public.verify_media_cleanup_cron_secret(text)`, which compares it with a high-entropy secret stored in Supabase Vault and is executable only by `service_role`. The function endpoint has platform JWT verification disabled because this independent request-authentication check is enforced inside the handler.
- The function uses the Edge Function's server-side `SUPABASE_SERVICE_ROLE_KEY`; it is never bundled into Android or returned to clients.
- Dedicated service-only RPCs claim jobs across uploader IDs, acknowledge deletion only after the database confirms the exact Storage object is absent, and reschedule failures with capped exponential backoff. The RPCs check the JWT role claim and grant EXECUTE only to `service_role`.
- Each service-worker success and retry is recorded in `media_object_cleanup_audit`. The audit table has RLS enabled and no client/service-role table grants; writes occur inside trusted security-definer RPCs.
- Each invocation claims at most 100 jobs (four batches of 25). Production scheduling runs every five minutes using `pg_cron` + `pg_net`; the cron command reads the dedicated request secret from Vault and passes it in `x-tapchat-cleanup-secret`.

**Production deployment is complete for the cleanup runtime.** The production Edge Function is ACTIVE and obtains `SUPABASE_SERVICE_ROLE_KEY` from its server-side runtime. The dedicated cron secret is stored in Vault and is checked by the service-role-only RPC; it is not configured as a separate Edge Function environment variable. The active `pg_cron` job is `tapchat-media-cleanup-every-five-minutes`. The cron caller does not hold or transmit a service-role key.

Operational checks: inspect `cron.job` and `cron.job_run_details`; query the audit table through an authorized operator SQL session; alert on sustained `retry_scheduled` growth or old queue rows. Do not expose the audit table through the Data API.


### Account-scoped upload recovery and server-side reservation expiry

A shared Room database and WorkManager queue can outlive an authentication session. Upload processing now reads the active Supabase session user ID and compares it with each staged attachment's persisted `uploader_id` before changing message status, reserving, uploading, or finalizing. The ownership check is repeated at upload lifecycle checkpoints. If the session is absent or belongs to another account, the worker exits without marking the message failed or mutating another account's transfer. Periodic recovery only resumes operations owned by the currently signed-in user. Stale local reservation cancellation is also restricted to the matching uploader; missing local metadata is left to server-side expiry cleanup.

Added `20261230142951_phase4_media_reservation_expiry.sql` (production ledger version):

- A service-role-only RPC selects expired `reserved` reservations and older `cancelled` reservations using bounded `FOR UPDATE SKIP LOCKED` batches.
- It enqueues original and optional thumbnail paths into the same durable object cleanup queue before changing expired reservations to `expired`.
- A `BEFORE DELETE` trigger on `media_uploads` queues object paths before reservation rows disappear during conversation or Auth-user cascades. This covers abandoned reservations that have no finalized `message_attachments` row.
- The Edge Function invokes the expiry RPC before claiming object cleanup jobs. Each invocation sweeps at most 100 reservations and claims at most 100 cleanup objects.

Reservation expiry is serialized against finalization by row locks. Finalized reservations are never selected by the expiry sweep. Cancellation gives the client five minutes to perform its best-effort immediate delete before the service sweeper queues the objects. Storage deletion remains restricted to the private bucket and the exact registered path.


Room recovery and stale-operation queries now join attachment metadata and filter by the persisted uploader ID in SQL before applying their 100-row limit. This prevents another account's queued rows from filling the result window and starving the currently signed-in owner's recovery work.

The upload worker also rechecks attachment ownership before classifying an in-flight request error as permanent, so a 401/403 caused by a session change cannot mark the previous account's local upload as failed.


### Account-scoped local media cache
- Downloaded originals and video thumbnails are written under `files/media/cache/<active-supabase-user-uuid>/`, not a shared account-independent cache directory.
- A download captures the active account before transfer and rechecks the session before committing local paths. If the account changes, the partial/final files are discarded and the durable download remains recoverable rather than being published as a successful download for the new account.
- Room-to-domain mapping exposes cached files only when their canonical path is inside the currently signed-in account's cache partition. Local staging files are exposed only to the attachment uploader while that uploader is the active account. Legacy files in the old shared cache path are therefore not exposed by the media domain model.
- Cache eviction and message-deletion cleanup are restricted to the active account's cache partition; staging cleanup is uploader-scoped. This prevents one account's local deletion/eviction from removing another account's cached copy.
- The existing Room database and conversation/message rows remain shared across account sessions; this change specifically isolates media file visibility and cache operations. A broader per-account Room data partition remains a separate authentication/data-sync hardening item.


Room schema version 6 adds `media_downloads.account_id`, recording the account that requested each download independently of the attachment uploader. This distinction is required because any authorized conversation participant may download another participant's attachment. Download enqueue, recovery, failure-state updates, and cache-eviction queries now use this downloader account ID; recovery filters by it in SQL before applying the batch limit. Existing v5 rows receive a zero-UUID sentinel and are not resumed as belonging to an arbitrary account; they must be re-enqueued while signed in. Media playback validates the canonical path against the active account cache and stops/clears the player if the Supabase account changes while playback progress is active.

Download WorkManager requests now carry both attachment ID and the scheduling account ID, and unique work names are account-qualified. A worker verifies the expected account against the live Supabase session before starting; progress, cancellation, and failure writes are conditional on the matching `media_downloads.account_id`. A stale worker from a previous login therefore cannot update a new account's transfer row. Pre-account-scoped queued work lacking the account input is ignored and can be recreated by the authenticated recovery path.

The application-level `MediaAccountSessionCoordinator` observes authentication transitions. When a previously signed-in account is replaced or signed out, it stops Media3 playback first, then purges that account's private cache directory and clears its AVAILABLE download metadata. Canonical-path checks constrain deletion to the account's cache subtree. Files with active cache leases are queued for deletion and removed when the final consumer releases them. Conversation/message Room data and shared remote Storage objects are not deleted during logout.

On application startup, the same coordinator removes legacy files directly under the former shared `media/cache/` root while leaving the new per-account UUID subdirectories untouched. This prevents pre-partition cache contents from remaining on disk after the account-scoping change.

Account-boundary cleanup is coordinated from `TapChatApplication` through `MediaAccountSessionCoordinator`. On logout or account replacement it cancels WorkManager downloads tagged with the previous account UUID, stops Media3 playback and releases its cache lease, clears only that account's download metadata and cache partition, and retains shared conversation/message/attachment records. The account purge includes queued/downloading rows, not only completed cache entries. Attachment local-path writes and clears are conditional on a matching account-owned download row; transfer deletion is account-qualified. Download failure no longer changes shared attachment transfer state, avoiding a prior account's failed worker marking a shared message attachment failed for another participant. Room metadata clear runs before transfer-row deletion so its ownership predicate remains valid.

Voice recording now captures the authenticated Supabase user UUID at start and revalidates it before finalization. A session mismatch cancels the recorder and deletes the incomplete staged output. `MediaAccountSessionCoordinator` also cancels an active recording on logout/account replacement. Existing foreground lifecycle behavior remains privacy-first: backgrounding the app cancels an unfinished recording. Upload WorkManager requests now include the originating account UUID, use account-qualified unique work names and account tags, and verify that the live session and every attachment uploader match that expected account before processing. Worker failure handling is bound to the expected account, and upload cancellation refuses to mutate another account's staged operations.

The upload processor additionally rechecks the expected account inside every upload-progress callback and immediately before finalization and before publishing local SENT state after server finalization. If the session changes during an in-flight upload, it stops local progress writes; a remotely finalized message remains recoverable when its owning account signs in again.
## Production deployment status — 2026-12-30

This operational status supersedes earlier historical notes in this document that describe Phase 4 migrations or the trusted cleanup worker as undeployed:

- All six Phase 4 media migrations and the cleanup-cron authorization migration are applied to the production TapChat Supabase project.
- The production `tapchat-media-cleanup` Edge Function is ACTIVE (version 1). It uses the platform-provided service-role credential only inside the Edge Function. The cleanup bearer secret is generated and stored in Supabase Vault; the function validates it through a SECURITY DEFINER RPC executable only by `service_role`. The function does not require a separate Edge Function environment secret.
- A `pg_cron` job named `tapchat-media-cleanup-every-five-minutes` invokes the function every five minutes through `pg_net`, passing the Vault-held secret in the `x-tapchat-cleanup-secret` header.
- Verified: the authenticated cleanup path returned HTTP 200; a request without the secret returned HTTP 401; the scheduled invocation at 14:40 UTC returned HTTP 200. The smoke tests found no pending work and did not delete or modify media objects or user records.
- The migration filenames tracked by the reconciliation branch now match the production migration versions exactly. Do not run `supabase db push` from `main` until PR #14 is merged; its branch contains the filename and CI workflow reconciliation.
- Full cross-account/device Android acceptance and media cleanup under real queued workloads remain unverified. The production worker is operational, but no claim is made that a non-empty cleanup batch has been exercised in production.

