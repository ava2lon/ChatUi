# Group call architecture

## Selected model
Use LiveKit SFU, not full mesh. Each publisher sends encoded tracks to the SFU; the SFU forwards selected tracks to subscribers. This avoids unbounded mesh upload fan-out and CPU growth.

## Authorization flow
1. User requests a group call through `tapchat-call-control`.
2. SQL verifies current conversation membership, group invitee membership, privacy/block restrictions and participant limits.
3. Accepted participants request a LiveKit token from `tapchat-group-call-token`.
4. The token issuer verifies an active group call and accepted participant membership, then issues a 10-minute token scoped to that room and identity.
5. Android connects to the configured LiveKit SFU, publishes permitted tracks and synchronizes lifecycle through trusted call-control operations.

## Limits and state
The SQL creation path currently accepts at most 15 invitees plus the caller (16 total). The Android LiveKit room UI, participant grid, active-speaker layout and production SFU integration are not yet verified. No mesh fallback is used. No group call is complete until a deployed SFU and two or more real media publishers/subscribers are tested.

## Deployment
LiveKit Cloud is the initial provider target. Configure `LIVEKIT_URL`, `LIVEKIT_API_KEY` and `LIVEKIT_API_SECRET` as Edge Function secrets. Self-hosting requires compute-optimized nodes, public UDP/TCP media ports, TURN fallback, TLS, observability and autoscaling. Price depends on participant minutes and downstream egress; verify current provider pricing before production.
