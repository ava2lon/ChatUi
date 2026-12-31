# Phase 5 — Voice & Video Calling

## Architecture

- Direct 1:1 media uses one managed WebRTC PeerConnection per call. Audio and optional camera tracks stay on WebRTC.
- Supabase Realtime private Broadcast is signaling only. Client publishes are denied; trusted Edge Functions validate JWT, active participant, call status, device ID, event ID and payload limits before ephemeral server broadcast.
- Supabase Postgres owns call lifecycle and participant authorization. Durable event metadata excludes SDP and ICE.
- Room v7 stores account-scoped call history, participant snapshots and lifecycle audit metadata.
- Multiparty media target is Metered Global Cloud SFU. Metered uses one WebRTC PeerConnection session per participant plus publish/subscribe track APIs; it does not issue LiveKit-style room tokens.
- Android call surfaces use Core-Telecom, CallStyle notifications, microphone/camera foreground-service types, audio focus and communication-device routing.

## Dependencies

- WebRTC Android: `io.github.webrtc-sdk:android-prefixed:150.7871.10`.
- AndroidX Core-Telecom: `1.0.0`.
- Firebase Messaging: BoM `35.3.0`.

The WebRTC artifact uses the `livekit.org.webrtc` namespace to avoid an unprefixed package collision. This namespace does not mean TapChat uses the LiveKit media service.

## Implemented in this branch

- Call tables, participant/event constraints, RLS, lifecycle RPCs, invitation expiry and transient signaling replay guard.
- Private Realtime receive policies for active call participants and per-user invitation topics.
- Trusted Edge Functions: `tapchat-call-control`, `tapchat-call-signaling`, `tapchat-call-ice-servers`, legacy `tapchat-group-call-token`, `tapchat-call-push`, `tapchat-call-maintenance`, `tapchat-register-push-token`.
- Metered TURN ICE server configuration using dashboard-provisioned username/password credentials, gated by JWT and active participant status.
- FCM incoming call and missed-call source paths, owner-bound token registration, retryable missed-call outbox and scheduled maintenance.
- Android call domain/state machine, direct PeerConnection lifecycle, ICE candidate queueing, per-device sequence handling, bounded ICE restart on network handover.
- Room v7 entities/DAOs and account-scoped history sync.
- Compose incoming/active call surface, direct-call controls in chats, call history, Android CallStyle notifications, foreground service, Core-Telecom adapter, audio focus and route selection.

## Not production verified / remaining work

- No Phase 5 production migrations or Edge Functions have been deployed.
- Metered TURN secrets were reported as configured by the project owner, but their values and live relay behavior have not been independently verified. No physical relay-only test has passed.
- Metered Global SFU credentials were reported as configured by the project owner. The current legacy group-token function is still LiveKit-specific and is not a valid Metered integration. Replace it with a trusted Metered session/track proxy and call-scoped session mapping.
- Android Metered SFU multi-participant PeerConnection orchestration, track publication/subscription and renegotiation are incomplete. Group calling must remain unavailable until implemented and verified.
- The Android video surface currently presents an explicit waiting state; local/remote SurfaceViewRenderer binding and adaptive video quality remain incomplete.
- Incoming/missed FCM delivery source is implemented, but deployment secrets, database URL setting and physical Doze/background/terminated-app delivery remain unverified.
- Physical two-device calling, Bluetooth manufacturer variance, network handover and full acceptance remain unverified.

## Required production configuration

- TURN: `METERED_TURN_USERNAME`, `METERED_TURN_PASSWORD`; optional `METERED_TURN_HOST` selects the Metered standard or global relay hostname supported by the account.
- Global SFU: `METERED_SFU_APP_ID`, `METERED_SFU_SECRET`, and `METERED_SFU_URL` as server-side Edge Function secrets. Never embed the SFU secret in Android.
- FCM: `FIREBASE_PROJECT_ID`, `FIREBASE_CLIENT_EMAIL`, `FIREBASE_PRIVATE_KEY` as Edge Function secrets; configure matching Firebase Android values in build configuration.
- Supabase function secrets: project URL, anon/publishable key and service-role/secret key must be configured by Supabase; never commit them.

## Costs and risks

TURN relay bandwidth is the dominant variable cost for direct calls; estimate from relay minutes × average bitrate × concurrent usage. SFU egress is the dominant group-call cost and scales with subscribed tracks. Confirm current Metered plan limits and pricing before rollout. No provider costs are represented as configured or paid by this repository change.

## Acceptance boundary

A green Gradle or SQL CI run does not prove physical microphone/camera, TURN relay, incoming push or SFU media works. Report source implementation, CI tests, local backend tests, device tests and production verification separately. WebRTC DTLS-SRTP is transport encryption; no end-to-end encryption claim is made.
