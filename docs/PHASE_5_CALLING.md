# Phase 5 — Voice & Video Calling

## Architecture
- Direct 1:1 media uses one managed WebRTC PeerConnection per call. Audio and optional camera tracks stay on WebRTC.
- Supabase Realtime private Broadcast is signaling only. Client publishes are denied; trusted Edge Functions validate JWT, active participant, call status, device ID, event ID and payload limits before ephemeral server broadcast.
- Supabase Postgres owns call lifecycle and participant authorization. Durable event metadata excludes SDP and ICE.
- Room v7 stores account-scoped call history, participant snapshots and lifecycle audit metadata.
- Group calls use LiveKit SFU tokens, not mesh. Token issuance fails closed until LiveKit credentials are configured.
- Android declares microphone/camera foreground service types and permissions. Capture must follow an explicit in-app action and runtime permission grant.

## Dependencies
- WebRTC Android prefixed: `io.github.webrtc-sdk:android-prefixed:150.7871.10`.
- LiveKit Android: `io.livekit:livekit-android:2.32.0`.
- AndroidX Core-Telecom: `1.0.0`.
- Firebase Messaging: BoM `35.3.0`.

The WebRTC artifact uses `livekit.org.webrtc` to avoid an unprefixed package collision with LiveKit.

## Repository state
- Phase 4 source and CI are merged to main. Production Phase 4 SQL migrations have been applied. The trusted Phase 4 media cleanup Edge Function deployment must be checked separately before asserting the entire Phase 4 runtime is production-operational.
- Existing auth, profiles, direct/group conversations, active membership, block checks, push sender and device token schema are reused.
- Room source was version 6; Phase 5 adds a non-destructive 6→7 migration.
- Calls UI was a placeholder before this branch.

## Implemented in this branch
- Call tables, participant/event constraints, RLS, lifecycle RPCs, invitation expiry and transient signaling replay guard.
- Private Realtime receive policies for active call participants and per-user invitation topics.
- Trusted Edge Functions: `tapchat-call-control`, `tapchat-call-signaling`, `tapchat-call-ice-servers`, `tapchat-group-call-token`.
- Android call domain/state machine, Supabase call and signaling repositories, direct PeerConnection lifecycle, ICE candidate queueing, per-device sequence handling, Room v7 entities/DAOs and account-scoped history sync.
- Android media permission checks, audio route/audio focus adapter and active-call foreground service declarations/implementation.
- Disposable pgTAP and Android unit/instrumentation tests are being expanded. CI results must be checked against the final PR head.

## Not production verified
- No production Phase 5 migrations or Edge Functions have been deployed.
- No TURN provider, DNS, firewall or shared secret has been provisioned. ICE credentials return unavailable until `TURN_URLS` and `TURN_SHARED_SECRET` are configured.
- No LiveKit project or credentials have been provisioned. Group calls cannot connect until `LIVEKIT_URL`, `LIVEKIT_API_KEY` and `LIVEKIT_API_SECRET` are set and SFU connectivity is verified.
- The current call invitation delivery path includes private Realtime Broadcast only. FCM call delivery, Android incoming-call notifications and terminated-app delivery are not yet implemented.
- Physical two-device calling, Bluetooth manufacturer variance, network handover and full acceptance remain unverified.

## Required production configuration
- TURN: `STUN_URLS`, `TURN_URLS`, `TURN_SHARED_SECRET`; use Coturn REST credentials and keep the secret server-only.
- LiveKit: `LIVEKIT_URL`, `LIVEKIT_API_KEY`, `LIVEKIT_API_SECRET`.
- Supabase function secrets: project URL, anon/publishable key and service-role/secret key must be configured by Supabase; never commit them.
- FCM: Firebase Android config plus server credential and owner-scoped device-token registration.

## Costs and risks
TURN relay bandwidth is the dominant variable cost for direct calls; estimate from relay minutes × average bitrate × concurrent usage. SFU egress is the dominant group-call cost and scales with subscribed tracks. Obtain provider quotes and measure production bitrate/egress before rollout. No provider costs are represented as configured or paid by this repository change.

## Acceptance boundary
A green Gradle or SQL CI run does not prove physical microphone/camera, TURN relay, incoming push or SFU media works. Report source implementation, CI tests, local backend tests, device tests and production verification separately. WebRTC DTLS-SRTP is transport encryption; no end-to-end encryption claim is made.
