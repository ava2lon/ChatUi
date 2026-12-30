# Phase 3 — Conversations and real-time messaging

This phase extends the deployed schema. The deployed participant relation is public.conversation_members, not conversation_participants. Existing conversations/messages are reused. Message writes remain RPC-only.

Implemented in the initial database slice: direct conversation uniqueness, group creation and membership operations, idempotent message send with reply/forward references, recipient delivery acknowledgements, read cursors, edit/delete tombstones, reactions, per-user settings, and private Realtime topic authorization.

Limitations: E2EE is not implemented; group avatar is metadata only; read receipts respect user_settings; edit window is 15 minutes; delete-for-everyone window is one hour. Live two-account verification is still required.
