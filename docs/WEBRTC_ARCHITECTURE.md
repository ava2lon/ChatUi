# WebRTC architecture

## Direct 1:1 calls
The Android implementation owns one PeerConnection per call ID, one shared PeerConnectionFactory/EGL context, audio tracks, optional camera capturer/video track and the call-scoped resources. PeerConnections are closed and disposed when the call ends. Camera initialization is attempted only for video calls; camera failure emits an audio-only fallback event.

ICE server configuration is requested from `tapchat-call-ice-servers`. The endpoint verifies the caller's active participant status and returns STUN/TURN URLs with short-lived Coturn REST credentials. It fails closed if no ICE server configuration exists.

SDP and ICE are sent through `tapchat-call-signaling`. The server derives the sender from the Supabase JWT, checks participant/call status, allocates a per-device sequence, rejects replayed event IDs and broadcasts ephemeral payloads on `call:<uuid>`. Realtime is never used for audio/video media.

The client queues remote ICE candidates received before the remote SDP is installed and ignores repeated or stale sequence values per sender device. ICE restart creates a restart offer. Connection state is reported separately from call state; the backend marks a direct call connected only after both participants report media connectivity.

## Group calls
Group calls use LiveKit SFU. `tapchat-group-call-token` checks the authenticated user is an accepted participant of an active group call before issuing a short-lived room token. The Android LiveKit room integration and production SFU deployment still require completion and verification. Do not present group calls as connected before actual room and media-track connection.

## Security and operations
- No static TURN credentials or LiveKit secrets in Android.
- No SDP/ICE persistence or payload logging.
- ICE relay and SFU traffic costs are usage-based.
- DTLS-SRTP protects WebRTC transport; this is not a verified end-to-end encryption design.


## Android video rendering lifecycle
The direct-call WebRTC owner exposes a renderer boundary for local and remote video. The active-call Compose screen creates SurfaceViewRenderer instances only while a video call screen is visible, attaches each renderer to the corresponding WebRTC track, and detaches/releases it from DisposableEffect when the screen leaves composition. A renderer is not evidence of a connected call; UI state continues to come from server-authoritative call state and WebRTC connection events.
