# E2EE Migration of Existing Conversations

**Status: no migration implemented. Existing conversations are legacy plaintext.**

## Policy
Historical messages and existing attachment objects cannot be retroactively made E2EE. Their state must be displayed as legacy/unprotected. No background process may label old rows encrypted.

## Conversation transition
- Introduce explicit conversation security mode: legacy, transition_pending, e2ee_active, security_blocked.
- E2EE activation requires a versioned handshake and confirmation by authorized participants/devices.
- For groups, activation binds current server-authorized membership to protocol group state and handles offline members explicitly.
- Once e2ee_active, the server rejects legacy plaintext send/edit operations for that conversation.
- Clients unable to support the active protocol cannot send; no automatic downgrade.
- Legacy history remains readable according to current authorization and is visually distinguished from encrypted messages.
- New messages after activation are ciphertext-only. Do not mix modes in one message send operation.

## Compatibility and rollout
Use additive, versioned RPC/envelope contracts. Existing app versions must not be able to write plaintext into an E2EE conversation. Stage feature flags only for deployment control, not as a bypass. Keep rollback one-way: once a conversation is E2EE active, rollback cannot re-enable plaintext sending.

No backfill or destructive migration is proposed.
