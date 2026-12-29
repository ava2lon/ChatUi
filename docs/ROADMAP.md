# TapChat Rebuild Roadmap

This roadmap is ordered by dependency. Each phase is a reviewable, CI-tested pull request.

## Phase 0 — Baseline and architecture
- [x] Reset repository to a clean baseline while preserving Git history.
- [x] Record product and architecture constraints.
- [ ] Agree and pin the audited E2EE protocol/library before handling real message content.

## Phase 1 — Android foundation
- [x] Establish Gradle wrapper, settings, version catalog and Android application module.
- [x] Configure Kotlin, Compose, Material 3, Navigation, Hilt, Room, DataStore and WorkManager.
- [x] Add app theme, design tokens, and the main navigation shell with explicit Phase 1 empty states.
- [x] Add CI for Kotlin compilation, unit tests, Compose instrumentation tests, lint and debug APK assembly.
- [x] Verify the branch head builds in GitHub Actions: Kotlin compilation, unit tests, instrumented UI tests, lint and debug APK assembly all pass.
- [x] Archive the successful debug APK as the `tapchat-debug-apk` CI artifact (run `52366380223`).

## Phase 2 — Identity and device model
- [ ] Supabase Auth phone OTP integration.
- [ ] Profile and device registration.
- [ ] Session persistence, sign-out and account deletion foundations.
- [ ] Contact discovery with explicit consent and privacy-preserving matching.

## Phase 3 — Secure messaging foundation
- [ ] Integrate selected audited E2EE protocol.
- [ ] Device identity, prekey publication and session establishment.
- [ ] Room conversation/message schema and encrypted local persistence.
- [ ] Supabase schema, RLS, idempotent message submission and encrypted envelopes.
- [ ] Realtime event handling plus reconnect/history reconciliation.

## Phase 4 — WhatsApp-style chat experience
- [ ] Chat list, one-to-one conversation and group conversation.
- [ ] Text messages, replies, forwards, reactions, edits and deletion.
- [ ] Delivery/read receipts, typing indicators, presence and pagination.
- [ ] Offline queue, retries, deduplication and conflict handling.

## Phase 5 — Media and status
- [ ] Encrypted image/video/document attachments and upload lifecycle.
- [ ] Camera/gallery/document pickers, voice recording and playback.
- [ ] Status/Updates with privacy controls and expiry.
- [ ] Communities, group administration and announcement groups.

## Phase 6 — Calls and notifications
- [ ] FCM push registration and generic privacy-safe notifications.
- [ ] WebRTC audio/video calling, signaling, TURN and incoming-call lifecycle.
- [ ] Call history and permission/foreground-service handling.

## Phase 7 — Hardening and release
- [ ] Block/report, spam controls, privacy settings and account deletion.
- [ ] Accessibility, localization, performance and battery/network testing.
- [ ] Security review, dependency review, migration tests and release checklist.
- [ ] Signed release pipeline and staged rollout.

## Definition of done

A feature is complete only when it is implemented end-to-end, handles loading/empty/error/offline states, has appropriate automated tests, enforces authorization server-side, and passes CI. A visual mock or a successful compile alone is not feature completion.
