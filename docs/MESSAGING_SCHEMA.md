# Messaging schema

Reuse conversations, conversation_members and messages. Additive relations: message_receipts, message_reactions, message_user_deletions and conversation_settings. History cursor is (conversation_id, created_at DESC, id DESC). Direct-pair uniqueness is enforced by a canonical key plus transaction advisory lock. Receipt/reaction writes are RPC-only.
