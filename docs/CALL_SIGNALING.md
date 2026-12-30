# Call signaling protocol

## Topics
- call:<call_uuid>: private channel for active call participants.
- user:<user_uuid>:calls: private invitation and missed-call channel for one account.

Call-topic subscription is authorized against call_participants and active participant state. User-topic subscription is authorized only when the topic user UUID equals auth.uid().

## Trusted publishing
Android clients subscribe to private channels but do not publish directly to call topics. Clients invoke a JWT-protected signaling Edge Function. The function derives the sender from the verified JWT, checks call membership and legal state, validates event schema and size, then broadcasts ephemerally through Supabase Realtime with persistence disabled.

## Events
Lifecycle: invite, ringing, accept, reject, cancel, end, join, leave, participant_state.
Direct WebRTC: sdp_offer, sdp_answer, ice_candidate, ice_restart.

Every event includes a call UUID, event UUID, monotonically increasing sender sequence, protocol version and server-authorized actor identity. The server rejects stale calls, invalid transitions, duplicate event IDs, non-members and out-of-order lifecycle events. ICE/SDP are not persisted. Durable call_events contains lifecycle audit metadata only.

## Recovery
After reconnect, the client reloads the authoritative call and participant snapshot through an authenticated RPC, resubscribes, then applies only events newer than its last accepted sequence. Retry windows are bounded by invitation expiry and call state.
