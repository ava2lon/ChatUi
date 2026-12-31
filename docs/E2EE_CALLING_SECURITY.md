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


## Source-audit constraints (2026-12-31)

The registered Firebase messaging service currently handles call-invite and missed-call data messages only; it does not render chat message previews. Incoming-call notifications include caller identity and the Calls notification channel is configured with public lock-screen visibility. This is not a chat-content leak, but it is a separate privacy exposure. Add a lock-screen privacy preference that hides caller identity and sensitive call details. Any future chat push implementation must carry opaque event identifiers and generic notification text only; never send message plaintext, decrypted preview, reaction, attachment name or encryption keys through FCM.
