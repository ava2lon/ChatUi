# Call security and privacy

- Every call lifecycle and signaling request requires a valid Supabase user JWT.
- The server derives actor identity from the verified JWT. Client-supplied actor IDs and call status are ignored.
- SQL lifecycle RPCs verify conversation membership, group invitee membership, blocks, active participant status and legal transitions. Call creation and lifecycle operations use idempotency keys.
- Calls, participants and events have RLS. Only call participants can read their call history. Clients cannot directly insert/update call lifecycle rows.
- Private Realtime topics authorize only active call participants or the matching account's invitation topic. Clients cannot publish directly to call topics.
- The signaling Edge Function verifies active participation and event bounds, allocates per-device sequence numbers and rejects replayed event IDs. SDP/ICE are ephemeral and not stored in call history.
- Metered TURN credentials are returned only to authenticated active call participants. TURN username/password values remain server-side and responses use no-store caching.
- Metered Global SFU app ID and secret are server-side only. The secret must never be embedded in Android, returned by an Edge Function or written to logs.
- Metered session/track APIs must be proxied through a trusted Edge Function. Every operation must prove ownership of the session and same-call membership of any remote track/session reference. Never expose account-wide SFU session listings.
- Provider session IDs are routing metadata, not authorization. Supabase call membership remains authoritative.
- Do not persist SDP, ICE candidates or SDP offers/answers in Postgres, call history, analytics or logs.
- Close local PeerConnections and media tracks on leave, terminal state, logout and process teardown. Provider-side session cleanup must follow a documented Metered API or verified peer-disconnect behavior.
- Incoming push delivery requires configured FCM credentials and physical Doze/background/terminated-app tests; Realtime invitations alone do not guarantee delivery.
- WebRTC DTLS-SRTP is transport encryption, not proof of end-to-end encryption across an SFU. No E2EE claim is made.
- Group calls remain unavailable until the Metered Global SFU proxy, Android publish/subscribe path and multi-device media tests pass.
