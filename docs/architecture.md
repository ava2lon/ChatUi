# TapChat architecture

## Core guarantees
- Room is the device's durable source for the local chat timeline.
- Outgoing messages are inserted into Room before any network request.
- Supabase PostgreSQL is the durable cross-device synchronization source.
- Supabase Realtime is a low-latency event channel, not the only delivery mechanism.
- After reconnect, the sync layer must fetch messages newer than the last server cursor to recover missed Realtime events.
- Client-generated UUIDs provide idempotency through the unique sender and client message ID constraint.

## Android layers
- Compose UI: presentation only.
- Domain: message and conversation use cases.
- Data/local: Room entities, DAOs and local repositories.
- Data/remote: Supabase Auth, PostgREST, Realtime and Storage.
- Data/sync: WorkManager outbox uploader and history reconciler.

## Message lifecycle
1. Generate a UUID on the device.
2. Insert the outgoing message into Room with PENDING state.
3. Render immediately from Room.
4. Upload with the same client message ID.
5. Mark the local row SENT after server acknowledgement.
6. Receive recipient delivery/read state and persist it locally.
7. On reconnect, reconcile from the server cursor before trusting the live stream.

## Security
- Only the Supabase publishable key belongs in the Android client.
- Never ship a service-role key in the APK.
- All exposed tables use RLS.
- Conversation membership gates message reads and writes.
- Local account/session data must be protected; message encryption-at-rest and end-to-end encryption are separate security workstreams.

## Group administration
- Group members are read through an authenticated, RLS-aware RPC.
- Only group admins can rename groups, add/remove other members, and promote/demote members.
- A member can leave their own group; the final administrator cannot leave, be removed, or be demoted.
- Membership mutations serialize on the group conversation row to enforce the 500-participant limit and final-admin invariant under concurrent requests.
- Mutations run in private SECURITY DEFINER functions with an empty search path. Public RPC wrappers are SECURITY INVOKER.
