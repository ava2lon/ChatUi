# Call signaling protocol

## Private topics
- `call:<call_uuid>`: active call participants only.
- `user:<user_uuid>:calls`: only the authenticated account matching the UUID.

The database migration adds SELECT policies for private Broadcast topics. No client INSERT policy is granted for call topics. The trusted Edge Functions use server-side Realtime HTTP Broadcast.

## Lifecycle
Clients call `tapchat-call-control` for start, accept, reject, cancel, end, media state and connection state. The Edge Function verifies the JWT and calls the corresponding server-authorized SQL RPC. Actor identity is never accepted from the client. Start is idempotent by the initiating user and idempotency key.

## WebRTC envelope
The Android client sends call ID, event ID, device ID, protocol version, event type and bounded SDP/ICE data to `tapchat-call-signaling`. The function verifies the JWT, checks active call participation, allocates a monotonic sequence for that device and records only event ID/type/expiry in the replay guard. It then broadcasts actor ID, device ID and sequence with ephemeral SDP/ICE. Realtime persistence is not enabled.

Allowed ephemeral types: `sdp_offer`, `sdp_answer`, `ice_candidate`, `ice_restart`. Lifecycle state is durable in SQL and does not travel as client-authored signaling.

## Recovery
Clients reload authoritative call and participant rows, resubscribe to the private topic and ignore repeated/out-of-order per-device sequence numbers. Candidates received before remote SDP are queued until the remote description is installed. Invitation expiry and replay-guard cleanup run from pg_cron.

## Operational caveat
Supabase migrations and Edge Functions in this feature branch are not production-deployed. Broadcast delivery is not a substitute for FCM wake-up when Android is backgrounded or terminated.
