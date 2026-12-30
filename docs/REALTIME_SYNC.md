# Realtime synchronization

## Channel authorization

Each chat observes the private `conversation:<uuid>` topic. Realtime RLS authorizes subscription through `private.is_active_conversation_member`. Client publication is restricted to Presence events; clients cannot directly publish Broadcast events. Durable message changes are broadcast by database triggers, and typing is broadcast through the server-attributed `broadcast_typing_status` RPC. Removed members cannot subscribe to or publish Presence on the conversation topic.

## Event handling

Broadcast events are synchronization/invalidation signals, not a durable message log. The client must reconcile with PostgreSQL using the bounded `list_messages` RPC and stable `(created_at,id)` cursor. The subscription flow emits once after a successful subscribe so the ViewModel performs an initial history and receipt reconciliation. Subsequent events trigger the same reconciliation path.

## Reconnection

The chat ViewModel retries a failed subscription with exponential backoff and jitter:
- Base delay: 1 second.
- Multiplier: 2.
- Maximum base delay: 32 seconds.
- Additional random jitter: up to 25% of the current base delay.

After a successful resubscription, the flow emits its initial signal and the ViewModel fetches missed history and refreshes read state. Subscription cleanup removes the channel when collection is cancelled.

## Ephemeral events

Typing uses a server-attributed Broadcast RPC. The database derives the sender from `auth.uid()` and checks active conversation membership; clients cannot set another user's sender ID in the event payload. Typing state expires client-side after four seconds if a stop event is missed.

Presence uses a private `conversation:<uuid>:presence` channel and is tracked only while the chat screen is actively collecting the presence flow. The client untracks and removes the channel when collection is cancelled. The UI label therefore means **online in this chat**, not globally online across TapChat. Presence payloads are client-reported advisory state and must never be used for authorization or other security decisions.

## Operational constraints

Keep subscriptions scoped to visible/active chat screens. Avoid one channel per message. PostgreSQL remains the source of truth after reconnects, duplicate events, out-of-order events, and process restoration.


Per-user message deletion is synchronized across the account's devices with a content-free `message_visibility_changed` Realtime invalidation. Each client fetches only its own tombstone IDs and removes matching Room rows during latest and older-history reconciliation; the broadcast never includes the tombstone row or deleting user's identity.
