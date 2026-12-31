# E2EE Database Security

**Status: design only; no migration or production change.**

## Existing schema observations
- Phase 2 `public.user_devices` is a push/device-registration table, not a cryptographic identity registry.
- Phase 3 `public.messages.body` and reaction text are server-readable plaintext.
- Conversation membership and RLS authorize access but do not provide E2EE.
- Phase 5 call records/events are separate; signaling SDP/ICE is transient and must not be repurposed as message crypto storage.

## Proposed additive model (subject to selected protocol)
- `crypto_devices`: user ID, opaque device ID, public identity credential, protocol/suite version, creation/last-seen timestamps, revoked_at, identity fingerprint and verification metadata. Never private keys.
- `crypto_device_prekeys`: device ID, prekey kind/ID, public key, signature, expiry, consumed_at/consumed_by metadata with atomic one-time consumption.
- `conversation_crypto_state`: conversation ID, mode (legacy/e2ee), protocol/version, state epoch/generation, activation timestamp and migration policy.
- `encrypted_message_envelopes`: message ID, recipient device ID, sender device ID, protocol version, ciphertext bytes/base64, envelope type, epoch and bounded non-secret metadata. Alternatively version the existing message table after compatibility review; do not duplicate message identity/order tables.
- Group protocol state/distribution records only as defined by selected library; ciphertext or opaque public protocol objects only.

## Authorization requirements
- RLS on every table; deny anonymous access.
- Device rows visible only to the owning account and narrowly scoped public-key directory operations.
- Prekey publication and atomic consumption through trusted RPC/Edge Function with authenticated user/device binding, rate limits and idempotency.
- Conversation envelope writes validate active membership and registered, non-revoked sender device.
- Recipient reads are scoped to recipient devices belonging to authenticated account and active conversation membership.
- Revocation increments a server-controlled device/conversation generation so stale clients cannot publish new envelopes.
- Service role stays server-side. Never return it to Android.
- No private identity key, ratchet state, recovery secret, attachment key or plaintext body in PostgreSQL, Storage metadata, logs or analytics.

## Migration constraints
- Additive migrations only; preserve legacy message history.
- Existing production migration ledger drift is known. Do not use `supabase db push` until ledger reconciliation is completed.
- No production migration is authorized by this design note.
- Required pgTAP: ownership, cross-account isolation, revoked-device rejection, one-time prekey atomicity, stale epoch rejection, ciphertext-only envelope schema and no direct table write bypass.

## Metadata risks
Conversation IDs, sender/recipient device IDs, message timing, message size, delivery/read state, membership changes and attachment sizes can remain observable. Document and minimize them; do not claim metadata secrecy.
