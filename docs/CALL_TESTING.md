# Call testing plan

## Automated Android tests

- Call state machine and legal transitions.
- Signaling event decoding, per-device ordering and replay rejection.
- ICE state mapping and candidate queueing.
- Room v6→7 migration and account-scoped call history.
- Audio route selection and call lifecycle reducers.
- Add dedicated Metered SFU tests for SDP offer/answer sequencing, publication, subscription, renegotiation serialization, failure cleanup, retry and close/start races.

## Disposable backend tests

- Apply Phase 5 migrations after the existing Phase 1–4 fixture path.
- Verify call table constraints, RLS, lifecycle RPC permissions, direct/group membership, blocked users, invitation expiry, duplicate event IDs, per-device sequences and private Realtime policies.
- Verify missed-call outbox enqueue, claim/lease, completion, retry scheduling and cron registration.
- Verify no SDP/ICE columns or payloads are persisted.
- Type-check every call Edge Function.
- Exercise Metered proxy authorization: unauthenticated requests, non-participants, terminal calls, cross-call session/track references, missing provider secrets, malformed provider responses and upstream timeouts.
- Never run destructive tests against production data.

## Two-device acceptance

Use isolated Supabase accounts and physical Android devices on separate Wi-Fi/mobile networks. Verify incoming/outgoing voice/video, accept/reject/cancel/end, microphone/camera controls, camera switching, earpiece/speaker/Bluetooth/wired routes, background, screen lock, permission denial, TURN relay, network switch, ICE restart, incoming and missed-call push, and history sync.

## Metered group-call acceptance

Use at least three physical Android devices and an active Metered Global Cloud SFU application.

1. Verify each accepted participant creates exactly one Metered session for their call/device.
2. Verify the initial SDP offer/answer establishes the PeerConnection.
3. Publish microphone tracks and, for video calls, camera tracks.
4. Verify the backend lists only tracks mapped to the same TapChat call.
5. Subscribe to tracks from other participants and complete the Metered offer/answer renegotiation.
6. Verify every participant receives expected remote audio/video and that muting/disabling camera updates media as expected.
7. Verify participant leave, call termination, app process death, network handover and ICE restart.
8. Verify local PeerConnections and renderers are released. Separately verify provider-side Metered session expiry/termination; local mapping closure is not proof of remote cleanup.
9. Test authorization failures, expired/invalid credentials, provider timeouts and retry without duplicate sessions.

## Push and lifecycle acceptance

Verify FCM delivery for foreground, background, Doze and terminated-app states. Verify notification answer/reject actions, notification cancellation, foreground-service restrictions and Android 13+ notification permission behavior.

## Reporting

Separate implemented source, unit-tested, disposable-backend-tested, emulator-tested, physical-device-tested and production-verified. Ordinary CI is not physical hardware validation. No connected state may be simulated.
