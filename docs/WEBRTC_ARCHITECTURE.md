# WebRTC architecture

## Direct calls
One-to-one voice and video use one managed PeerConnection per active call. The WebRTC engine owns the factory, EGL context, audio device module, camera capturer, local tracks, renderers and peer connection. The engine is application-scoped; per-call resources are released when the call reaches a terminal state.

Supabase Realtime is signaling only. It carries lifecycle messages and ephemeral SDP/ICE payloads on private call topics after a trusted Edge Function validates the authenticated sender, call membership, event type and call state. The function broadcasts with persistence disabled. SDP and ICE are never written to Postgres history or logs.

ICE server configuration comes from a trusted backend. STUN-only operation is a development fallback, not a production connectivity guarantee. Production calls require short-lived TURN credentials and relay fallback.

## Group calls
Group calls use LiveKit SFU. Each publisher sends one encoded media stream to the SFU; the SFU forwards selected tracks to subscribers. This avoids the upload fan-out and CPU/bandwidth growth of a full peer mesh.

Supabase remains authoritative for conversation membership, invitations, call history and app-level lifecycle. A trusted backend issues short-lived LiveKit participant tokens only after checking current conversation membership, call status, privacy settings and block relationships. LiveKit handles the SFU's internal media signaling and reconnection.

## Resource ownership
- Exactly one direct-call peer connection per call session.
- Camera capturer starts only after camera permission and explicit video-call acceptance.
- Audio-only fallback is available if camera initialization fails.
- Local and remote renderers are attached/detached with Compose lifecycle.
- ICE restart and bounded reconnection are state-machine transitions, not unbounded retries.
- Terminal state cancels signaling subscriptions and releases peer connection, capturer, tracks, sources, EGL/renderers and audio resources.

## Encryption
WebRTC uses DTLS-SRTP for transport protection. This is not an E2EE claim. No custom cryptography or key exchange is introduced. Group media passes through the SFU; end-to-end media encryption requires a separately audited key-management design.
