# Call testing plan

## Unit tests
- Call state machine and legal transitions.
- Event schema, actor ownership, sequence and duplicate detection.
- Invitation expiry and idempotency.
- ICE and PeerConnection state mapping.
- Bounded reconnect and ICE restart policy.
- Audio route and mute/camera state reducers.
- ViewModel state and terminal cleanup.

## Local integration tests
Use disposable Supabase only. Verify direct/group membership authorization, blocked-user rules, RLS, unauthorized signaling rejection, no persistent SDP/ICE, call history and Room migration 6→7. Do not run destructive fixtures against production.

## Two-device acceptance
Use isolated accounts and physical Android devices on separate Wi-Fi/mobile networks. Verify incoming/outgoing voice/video, accept/reject/cancel/end, microphone/camera, camera switch, earpiece/speaker/Bluetooth/wired routes, screen lock/background, permission denial, TURN relay, network switch, ICE restart, missed-call notification and history synchronization.

## Group acceptance
Verify SFU token authorization, group membership, participant cap, join/leave, audio/video track publication, adaptive subscriptions, active speaker, reconnect and server-side participant removal.

## Reporting
Report separately: implemented, unit-tested, disposable-backend-tested, emulator-tested, physical-device-tested and production-verified. Ordinary CI is not physical hardware validation. No connected state is simulated.
