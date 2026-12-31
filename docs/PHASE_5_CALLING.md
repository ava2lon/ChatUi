# Phase 5 — Voice & Video Calling

## Architecture

- Direct 1:1 media uses native WebRTC PeerConnections. Audio and optional camera tracks remain on WebRTC.
- Supabase Realtime private Broadcast is signaling only. Client publishes are denied; trusted Edge Functions validate JWT, active participant, call status, device ID, event ID and payload limits before ephemeral server broadcast.
- Supabase Postgres owns call lifecycle and participant authorization. Durable event metadata excludes SDP and ICE.
- Room v7 stores account-scoped call history, participant snapshots and lifecycle audit metadata.
- Multiparty media uses Metered Global Cloud SFU: one native WebRTC PeerConnection session per participant/device plus publish/subscribe track APIs. Metered does not issue LiveKit-style room tokens.
- Android call surfaces integrate Core-Telecom, CallStyle notifications, microphone/camera foreground-service types, audio focus and communication-device routing.

## Dependencies

- WebRTC Android: `io.github.webrtc-sdk:android-prefixed:150.7871.10`.
- AndroidX Core-Telecom: `1.0.0`.
- Firebase Messaging: BoM `35.3.0`.

The WebRTC artifact uses the `livekit.org.webrtc` namespace to avoid an unprefixed package collision. This namespace does not mean TapChat uses the LiveKit media service.

## Implemented on feat/tapchat-calling

- Call tables, participant/event constraints, RLS, lifecycle RPCs, invitation expiry and transient signaling replay guard.
- Private Realtime receive policies for active call participants and per-user invitation topics.
- Trusted Edge Functions for call control, signaling, ICE configuration, push delivery, maintenance and push-token registration.
- Metered TURN ICE server configuration using dashboard-provisioned username/password credentials, gated by JWT and active participant status.
- Metered Global SFU proxy, call-scoped session mapping, membership checks, track publication/listing/subscription and renegotiation.
- FCM incoming-call and missed-call source paths, owner-bound token registration, retryable missed-call outbox and scheduled maintenance.
- Android call domain/state machine, direct PeerConnection lifecycle, ICE candidate queueing, per-device sequence handling and bounded ICE restart on network handover.
- Native group SFU session orchestration, audio/video publication, remote-track discovery/subscription, serialized negotiation, ICE restart and local resource cleanup.
- Room v7 entities/DAOs and account-scoped history sync.
- Compose incoming/active call surfaces, direct-call controls in chats, call history, Android CallStyle notifications, foreground service, Core-Telecom adapter, audio focus and route selection.
- Group video track observation and multi-tile rendering.

## Automated verification

Latest branch SHA: `f9bee55880dd7546837f4b6e89b2bf1d72618bd2`.

- Android CI passed Kotlin compilation, unit tests, instrumented UI tests, Android lint, debug APK assembly and artifact upload.
- Supabase SQL CI passed disposable migrations, Phase 5 pgTAP security tests and Deno type-checks for calling Edge Functions.
- CI generated a debug APK artifact. It is not a production release APK.

## Outstanding acceptance and deployment work

- Add focused automated tests for Metered SFU SDP negotiation, failure/retry and teardown; current automated Android tests do not provide dedicated coverage for those paths.
- Verify Metered TURN relay-only connectivity and group audio/video publication/subscription on physical devices.
- Verify incoming/missed FCM delivery, including background, Doze and terminated-app behavior.
- Verify foreground/background lifecycle, permissions, Bluetooth/audio route behavior, network handover and multi-device operation.
- Verify provider-side Metered SFU session cleanup. Current database triggers close local session mappings only; remote provider-side termination is not verified or implemented.
- Confirm production Firebase/FCM configuration and Supabase secrets without exposing secret values.
- Deploy Phase 5 migrations and Edge Functions only after acceptance. No Phase 5 production deployment has occurred.

## Required server-side configuration

- TURN: `METERED_TURN_USERNAME`, `METERED_TURN_PASSWORD`; optional `METERED_TURN_HOST`.
- Global SFU: `METERED_SFU_APP_ID`, `METERED_SFU_SECRET`, `METERED_SFU_URL`. Never embed the SFU secret in Android.
- FCM: `FIREBASE_PROJECT_ID`, `FIREBASE_CLIENT_EMAIL`, `FIREBASE_PRIVATE_KEY` as Edge Function secrets; configure matching Firebase Android values in build configuration.
- Supabase function secrets must be configured in Supabase and never committed.

The project owner reports that the Metered TURN and SFU secrets are configured. Their values have not been independently inspected. Firebase delivery configuration remains unverified.

## Costs and risks

TURN relay bandwidth is a variable cost for direct calls. SFU egress is the dominant group-call cost and scales with subscribed tracks. Confirm current Metered plan limits, concurrent session limits and pricing before rollout.

## Acceptance boundary

A green Gradle or SQL CI run does not prove physical microphone/camera, TURN relay, incoming push or SFU media works. Report source implementation, CI tests, local backend tests, emulator tests, physical-device tests and production verification separately. WebRTC DTLS-SRTP is transport encryption; no end-to-end encryption claim is made.
