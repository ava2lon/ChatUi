# Phase 5 — Voice & Video Calling

## Scope
Implement direct one-to-one voice/video calls and SFU-routed group voice/video calls. Reuse existing Supabase Auth, profiles, conversations, group membership, privacy/blocking, Realtime and notification infrastructure. WebRTC carries media; Supabase Realtime never carries media bytes.

## Architecture decisions
- Direct calls: native WebRTC peer connections; Supabase Realtime private Broadcast channels carry authenticated lifecycle and ephemeral SDP/ICE signaling.
- Group calls: LiveKit SFU, not an unbounded peer mesh.
- Android integration: AndroidX Core-Telecom for OS call lifecycle, audio focus and audio endpoints.
- Local state: Room v7; durable call history and participant snapshots only.
- Notifications: extend the existing FCM sender and add Android token registration.
- TURN: short-lived credentials from a trusted backend. No static TURN credentials in the APK.
- Group provider: LiveKit Cloud is the initial integration target; no project is provisioned by this source change.

## Dependency baseline
- WebRTC Android: io.github.webrtc-sdk:android-prefixed:150.7871.10.
- LiveKit Android: io.livekit:livekit-android:2.32.0.
- AndroidX Core-Telecom: 1.0.0.
- Firebase Android BoM: 35.3.0.

The prefixed WebRTC artifact uses the livekit.org.webrtc namespace and is aligned with the WebRTC version used by LiveKit 2.32.0, avoiding a second unprefixed WebRTC native runtime.

## Verified prerequisites
- Phase 4 is merged and its media cleanup runtime is deployed.
- Supabase Auth, profiles, direct/group conversations, membership and block records exist.
- Room is version 6; calling requires additive migration 6→7.
- No call tables, call-specific Realtime policies, WebRTC dependency, Android call service or camera permission existed before Phase 5.
- The deployed FCM sender currently handles message inserts only. Android source has no FCM token registration service.

## External prerequisites — not provisioned
1. Coturn or managed TURN service with shared secret, public DNS and UDP/TCP/TLS reachability.
2. LiveKit Cloud project credentials or an approved self-hosted LiveKit deployment.
3. Firebase Android app configuration (API key, app ID, project ID and sender ID). Server-side FCM credentials remain server-only.
4. Physical Android devices and isolated Supabase test accounts for final end-to-end acceptance.

The app must fail closed when these services are unconfigured. It must never display a connected state without confirmed media connectivity.

## Implementation status
- [x] Dependency and infrastructure inspection.
- [x] Select WebRTC, LiveKit and Core-Telecom dependencies.
- [ ] Add call domain, state machine and repositories.
- [ ] Add additive Supabase call schema, RLS and trusted lifecycle RPCs.
- [ ] Add ephemeral Realtime signaling.
- [ ] Add direct WebRTC media engine and ICE/TURN credential provider.
- [ ] Add LiveKit group-call adapter and backend token issuer.
- [ ] Add Room v7 call history.
- [ ] Add Android Telecom, audio routing, notifications and foreground lifecycle.
- [ ] Add call UI, history, tests and operational documentation.
- [ ] Verify deployment and physical-device acceptance.

No production call migrations, Edge Functions, TURN server or SFU are deployed by this phase branch.
