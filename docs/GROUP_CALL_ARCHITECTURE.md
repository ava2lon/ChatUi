# Group call architecture

## Selected model
Use LiveKit SFU, not full mesh. LiveKit routes encoded WebRTC tracks and adapts subscriptions to participant bandwidth. Supabase remains the source of truth for conversation membership and call authorization.

## Authorization flow
1. Authenticated user requests a group-call join token through a trusted Edge Function.
2. Backend verifies current group membership, call status, block/privacy restrictions and participant capacity.
3. Backend creates or reuses the authorized LiveKit room and issues a short-lived participant token with least-privilege grants.
4. Android joins the room and publishes only permitted audio/video tracks.
5. Join/leave and call history are synchronized to Supabase through trusted lifecycle operations.

## Limits
Initial app-level participant cap: 16, subject to SFU deployment capacity and device/network testing. Video subscriptions should be adaptive and bounded by visible tiles; audio remains prioritized. Do not create fake participants or present a group call as connected until the SFU room and media tracks are actually connected.

## Deployment
LiveKit Cloud is the initial provider target; no project, API key or room service is provisioned yet. The LiveKit Cloud Build plan currently includes 5,000 WebRTC participant minutes and 50 GB downstream transfer per month; overage and plan pricing are usage-based and must be checked before production rollout. Self-hosting requires a compute-optimized VM, public DNS/TLS, Redis for production multi-node deployments, and open UDP/TCP/TURN ports.

## Current state
The Android SDK integration is being added, but group calls are not production-enabled until a LiveKit project or approved self-hosted SFU is configured and tested.
