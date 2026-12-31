# E2EE Calling Security

**Status: no calling E2EE implemented or claimed.**

## Distinctions
- Transport encryption: TLS protects client-to-service connections.
- WebRTC media transport: DTLS-SRTP protects each negotiated media leg.
- Peer-to-peer media: direct media may be encrypted between endpoints, subject to endpoint trust and signaling integrity.
- SFU-terminated media: an SFU commonly terminates DTLS-SRTP from each participant and forwards media; it can access decoded media unless a separate sender-side media encryption layer is applied.
- True E2EE against the SFU requires sender-side frame encryption, receiver-side decryption, authenticated key distribution, membership rekeying, replay protection and codec/frame compatibility.

## TapChat Phase 5
Phase 5 includes direct WebRTC calls and Metered Global SFU group calling. Its transport encryption must not be described as E2EE against the SFU. The group SFU session API alone does not prove encrypted media frames are opaque to the provider.

## Scope
Phase 6 will not modify call media encryption unless a supported, independently verified frame-encryption design compatible with the deployed Metered SFU is established. Messaging E2EE and call E2EE are separate acceptance items.
