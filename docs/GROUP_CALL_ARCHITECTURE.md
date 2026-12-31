# Group call architecture

## Selected media model

TapChat uses Metered Global Cloud SFU for multiparty media. Do not use a full-mesh topology or model Metered as a LiveKit-style room service.

Metered primitives:
- **SFU application** — environment-specific application ID and server-only secret.
- **Session** — one native WebRTC PeerConnection per participant/device.
- **Track** — an audio/video publication belonging to a session.

Supabase is the control plane for call lifecycle, membership and authorization. Metered is the media plane. The SFU secret must never reach Android.

## Server-mediated flow

1. Android calls the authenticated TapChat group-SFU Edge Function with a call ID and SDP offer.
2. The Edge Function verifies the Supabase JWT, active group call, accepted participant and call scope.
3. The Edge Function proxies the offer to Metered Global SFU using server-only `METERED_SFU_APP_ID` and `METERED_SFU_SECRET`.
4. The backend records the returned Metered session ID against the TapChat call, user and device. It returns the session ID and SFU SDP answer only to that authorized participant.
5. Android publishes local audio/video tracks through Metered's publish-track API.
6. The backend lists tracks only for sessions mapped to the same active TapChat call and rejects cross-call session or track references.
7. Android subscribes to authorized remote tracks, applies the returned remote SDP offer, creates a local answer and completes Metered renegotiation through the trusted backend.
8. On participant leave or terminal call state, Android closes its PeerConnection and the backend marks the local session mapping closed.

## Security boundaries

- Never expose `METERED_SFU_SECRET` to Android, logs, analytics or client-readable database rows.
- Derive actor identity from the verified Supabase JWT; do not trust client-supplied actor IDs.
- Scope every session and track operation to an active call and accepted participant.
- Store provider session/track identifiers and lifecycle metadata only. Do not persist SDP or ICE payloads.
- Filter provider track responses through TapChat's server-owned call/session mapping.
- Fail closed when Metered credentials are missing, malformed or rejected.
- DTLS-SRTP protects WebRTC transport. It is not end-to-end encryption across an SFU; TapChat makes no E2EE claim.

## Capacity and availability

The current call-creation policy permits at most 15 invitees plus the caller (16 participants). Confirm Metered account limits, concurrent session limits, bitrate and egress pricing before rollout. API session creation alone is not proof that group media works.

## Repository implementation status

Implemented on `feat/tapchat-calling`:
- Authenticated Metered SFU proxy for session creation, track publication/listing/subscription and renegotiation.
- Call/user/device-scoped provider session mappings and authorization checks.
- Android native WebRTC session orchestration, audio/video publication, remote-track subscription, serialized SDP negotiation, ICE restart and multi-tile video rendering.
- Local session mapping cleanup when a call or participant reaches a terminal state.

Not yet verified:
- Provider-side Metered session termination. Current lifecycle triggers close local mappings; they do not establish that Metered deletes the remote session.
- Real multi-device audio/video publication and subscription.
- Metered account capacity, bitrate and egress limits under expected load.

The Phase 5 branch has passing Android and Supabase CI. That is not physical-device or production verification. Phase 5 migrations and Edge Functions have not been deployed to production.

## References

- Metered Global Cloud SFU overview: https://www.metered.ca/docs/metered-global-cloud-sfu/overview/
- Metered session and track model: https://www.metered.ca/docs/metered-global-cloud-sfu/key_terms/
- Metered quick start: https://www.metered.ca/docs/metered-global-cloud-sfu/quickstart/
