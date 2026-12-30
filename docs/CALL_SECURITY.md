# Call security and privacy

- Every call lifecycle and signaling request requires a valid Supabase user JWT.
- The server derives actor identity from the verified JWT. Client-supplied actor IDs and call status are ignored.
- SQL lifecycle RPCs verify conversation membership, group invitee membership, blocks, active participant status and legal transitions. Call creation and lifecycle operations use idempotency keys.
- Calls, participants and events have RLS. Only call participants can read their call history. Clients cannot directly insert/update call lifecycle rows.
- Private Realtime topics authorize only active call participants or the matching account's invitation topic. Clients cannot publish directly to call topics.
- The signaling Edge Function verifies active participation and event bounds, allocates per-device sequence numbers and rejects replayed event IDs. SDP/ICE are ephemeral and not stored in call history.
- TURN credentials are short-lived and returned only to active participants. TURN, service-role and LiveKit secrets are server-side only.
- Group join tokens are short-lived and room-scoped, but group media is not production-ready until the SFU is configured and tested.
- WebRTC DTLS-SRTP is transport encryption, not proof of end-to-end encryption across an SFU. No E2EE claim is made.
- Incoming push delivery is not yet integrated for calls. Realtime invitations alone do not guarantee delivery when the app is suspended or terminated.
