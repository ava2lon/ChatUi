# One-to-One E2EE

**Status: not implemented.** Existing message flow remains plaintext.

## Current verified flow
The Android message repository stores `Message.body` in Room and sends it through `send_message_v2(p_body)`; history DTOs return a string body; edit uses `edit_message(p_body)`; retry replays the body. The server's `public.messages.body` is therefore plaintext. This must remain clearly marked legacy until a ciphertext-only protocol is deployed.

## Target flow after protocol approval
1. Resolve recipient account's active cryptographic devices and sender account's other active devices.
2. Validate identity fingerprints and verification/change state.
3. Fetch signed/prekey material through an authenticated, rate-limited, atomic directory operation.
4. Establish or reuse protocol sessions independently for each recipient device, including sender's linked devices as the protocol design requires.
5. Encrypt a versioned envelope using only selected library APIs.
6. Persist only ciphertext envelopes remotely; local decrypted text is stored only through the approved encrypted local-storage layer.
7. On receive, verify sender/device binding and protocol envelope, decrypt, authenticate, then expose plaintext to UI.
8. Retry the same immutable ciphertext envelope; do not re-encrypt with reused message IDs unless protocol rules explicitly support it.
9. Edits are new authenticated encrypted events; replies/forwards carry references plus encrypted quoted content only when necessary.
10. Reactions are encrypted content events unless product policy explicitly classifies them as visible metadata. Receipts remain metadata and are documented as such.

## Fail-closed rules
- No plaintext fallback for an E2EE conversation.
- Missing, revoked, unverified-after-change, expired, or unsupported recipient device blocks send with actionable error.
- Do not silently trust a newly registered device.
- Legacy conversations remain visibly legacy until an explicit user-visible transition completes.
- Decryption failure never renders raw ciphertext as message text or substitutes plaintext from a server preview.

## Pending proof
No encryption, session establishment, fan-out, device trust, replay protection, or ciphertext-only transport is implemented or tested yet.
