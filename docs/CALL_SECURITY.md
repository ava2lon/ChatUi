# Call security and privacy

- Every lifecycle and signaling request requires a valid Supabase user JWT.
- Server derives actor identity from the verified JWT; client-supplied actor IDs and call status are ignored.
- Call creation and transitions use trusted RPCs with explicit legal-transition checks and idempotency keys.
- Calls, participants and history have RLS; only current participants can read a call. Clients cannot directly insert/update lifecycle rows.
- Private Realtime call topics authorize only current participants. Clients subscribe but publish signaling only through a trusted Edge Function.
- SDP and ICE are ephemeral and never persisted or logged. Lifecycle events store sanitized metadata only.
- TURN credentials are short-lived and returned only to authenticated participants. No TURN shared secret, service-role key, LiveKit API secret or FCM service-account key is placed in the APK.
- Group join tokens are short-lived and restricted to a specific room and participant identity.
- Block and call privacy settings are checked server-side for both direct and group invitations.
- WebRTC DTLS-SRTP is transport encryption, not proof of end-to-end encryption. No E2EE claim is made for SFU-routed media.
