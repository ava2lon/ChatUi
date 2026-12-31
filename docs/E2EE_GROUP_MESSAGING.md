# E2EE Group Messaging

**Status: not implemented; protocol choice pending.**

## Existing authority
Supabase conversation membership and group-admin RPCs remain authoritative for group membership. A client must never self-assert membership or distribute keys to an arbitrary user list.

## Required protocol properties
Use only the selected protocol's standardized group mechanism. If MLS is selected, use RFC 9420 epochs, KeyPackages, authenticated proposals/commits and application messages via a supported implementation. Do not approximate MLS or reuse a permanent shared group key.

## Required state transitions
- Group creation binds the cryptographic group identity to the server-authorized conversation and initial member-device set.
- Membership additions are accepted only after authoritative server membership change and authenticated group commit.
- Removal commits advance the epoch and exclude removed devices from all future application secrets.
- Each active device has its own cryptographic credential; account identity alone is not a cryptographic endpoint.
- Serialize commits and detect forks/replay using protocol-defined state and server-side idempotency metadata.
- Offline devices must catch up through authenticated protocol state; stale epochs fail closed.
- Group history remains decryptable only to devices holding authorized historical state; removal cannot erase content already legitimately received.

## Required tests
Concurrent commits, duplicate commits, replay, stale epoch, add/remove, removed-member ciphertext denial for new epoch, multi-device same-account membership, lost device and recovery.

No group encryption is currently active.
