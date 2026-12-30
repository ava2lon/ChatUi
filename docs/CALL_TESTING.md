# Call testing plan

## Automated unit tests
- Call state machine and legal transitions.
- Signaling event decoding, per-device ordering and replay rejection.
- ICE state mapping and candidate queueing.
- Room v6→7 migration and account-scoped call history.
- Audio route selection and call lifecycle reducers.

## Disposable backend tests
- Apply Phase 5 migrations after the existing Phase 1–4 fixture path.
- Verify call table constraints, RLS, lifecycle RPC permissions, direct/group membership, blocked users, invitation expiry, duplicate event IDs, per-device sequences and private Realtime policies.
- Verify missed-call outbox enqueue, claim/lease, completion, retry scheduling and cron registration.
- Verify no SDP/ICE columns or payloads are persisted.
- Type-check every call Edge Function.
- Never run destructive tests against production data.

## Two-device acceptance still required
Use isolated Supabase accounts and physical Android devices on separate Wi-Fi/mobile networks. Verify incoming/outgoing voice/video, accept/reject/cancel/end, microphone/camera controls, camera switching, earpiece/speaker/Bluetooth/wired routes, background, screen lock, permission denial, TURN relay, network switch, ICE restart, incoming and missed-call push, and history sync.

## Group acceptance still required
Provision LiveKit, test real publishers/subscribers, token expiry and membership rejection, participant cap, join/leave, track state, active speaker, adaptive subscriptions and reconnect.

## Reporting
Separate implemented source, unit-tested, disposable-backend-tested, emulator-tested, physical-device-tested and production-verified. Ordinary CI is not physical hardware validation. No connected state may be simulated.
