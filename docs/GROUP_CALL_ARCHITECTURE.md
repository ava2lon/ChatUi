# Group call architecture

## Selected media model

TapChat uses Metered Global Cloud SFU for multiparty media. Do not use a full-mesh topology and do not model Metered as a LiveKit-style room service.

Metered's primitives are:
- **SFU application** — one application ID and server-only secret for the environment.
- **Session** — one native WebRTC PeerConnection.
- **Track** — an audio/video publication belonging to a session.

Each Android participant creates a native WebRTC PeerConnection. The trusted backend creates the corresponding Metered session using the participant's SDP offer. The SFU secret must never be sent to Android. Supabase remains the control plane for call lifecycle, membership and authorization; Metered is the media plane.

## Required server-mediated flow

1. Android calls the authenticated TapChat group-SFU Edge Function with a call ID and SDP offer.
2. The Edge Function verifies the Supabase JWT, active group call, accepted participant and call scope.
3. The Edge Function proxies the SDP offer to Metered Global SFU using server-only `METERED_SFU_APP_ID` and `METERED_SFU_SECRET`.
4. The backend records the returned Metered session ID against the TapChat call, user and device. It returns only the session ID and SFU SDP answer to that authorized participant.
5. The participant publishes local audio/video tracks using Metered's publish-track API.
6. The backend lists tracks only for sessions mapped to the same active TapChat call. It rejects cross-call session or track references.
7. A participant subscribes to authorized remote tracks. Android applies the returned remote SDP, creates the required answer and completes Metered renegotiation through the trusted backend.
8. When the participant leaves or the call becomes terminal, the app closes its PeerConnection and the backend marks the session mapping closed. Provider-side cleanup semantics must be verified against Metered's current API before promising immediate server-side session deletion.

## Security boundaries

- Never expose `METERED_SFU_SECRET` to Android, logs, analytics or client-readable database rows.
- Do not accept a client-supplied actor ID; derive identity from the verified Supabase JWT.
- Every session and track operation must be scoped to an active call and an accepted participant.
- Store only provider session/track identifiers and lifecycle metadata. Do not persist SDP or ICE payloads.
- Do not expose global Metered session listings to clients. Filter provider responses through TapChat's server-owned call/session mapping.
- Fail closed when Metered credentials are missing, malformed or rejected.
- DTLS-SRTP protects WebRTC transport. It is not end-to-end encryption across an SFU; TapChat makes no E2EE claim.

## Capacity and availability

The current call-creation policy permits at most 15 invitees plus the caller (16 participants). Confirm Metered account limits, concurrent session limits, bitrate and egress pricing before rollout. Do not enable group calling based only on successful API session creation.

## Implementation and deployment status

The repository previously contained a LiveKit token issuer. That implementation is not compatible with Metered Global SFU and must be replaced; a LiveKit room token must never be returned as a Metered credential.

The Metered SFU backend proxy, session mapping migration, Android multi-party PeerConnection orchestration, track publication/subscription and real multi-device verification remain required before group calls can be declared available. Configured dashboard secrets are not independently verifiable from repository CI.

## References

- Metered Global Cloud SFU overview: https://www.metered.ca/docs/metered-global-cloud-sfu/overview/
- Metered session and track model: https://www.metered.ca/docs/metered-global-cloud-sfu/key_terms/
- Metered quick start: https://www.metered.ca/docs/metered-global-cloud-sfu/quickstart/
