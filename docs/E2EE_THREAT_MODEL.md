# TapChat E2EE Threat Model

**Status: initial design; implementation absent.**

## Assets
Plaintext message bodies, edits/replies/forwards/reactions; attachment bytes, thumbnails, filenames and keys; device identity private keys; session/ratchet state; group epochs; recovery secrets/backups; verification state; push tokens and account/device metadata.

## Trust boundaries
Android app process and OS; Android Keystore; Room and app-private files; Supabase Auth/PostgREST/Realtime/Storage/Edge Functions/PostgreSQL; FCM; Metered TURN/SFU; other participant devices; backup/device-transfer mechanisms.

## Adversaries
Compromised or malicious backend operator/service-role function; network attacker; stolen/unlocked device; malicious group member; compromised recipient device; malicious or revoked linked device; replaying or downgrading client; compromised backup; notification/analytics/crash pipeline.

## Attack surfaces
Device registration/linking, public-key/prekey directory, message send/edit/retry/history, Realtime invalidation, reactions, group membership, attachment reservation/upload/download/share/cache, Room/WAL, notification payloads, logs, backups, calling signaling and SFU media.

## Security goals
- Server cannot decrypt E2EE message bodies or attachment bytes.
- Only authenticated authorized devices can decrypt new content.
- Session and group state provide the selected protocol's documented forward secrecy/post-compromise security.
- Device/key changes and revocation are visible and enforced.
- Tampering/replay/downgrade fails closed.
- Private key and recovery material never appear in backend records or telemetry.

## Key compromise scenarios
A stolen unlocked device may expose current plaintext and keys available to that device. Keystore wrapping limits extraction but does not defend against a fully compromised running OS/process. Session compromise can expose a bounded set of messages depending on ratchet and state. Recovery key compromise may expose backup contents.

## Lost device
Revoke device server-side, prevent new sessions/prekey use, advance relevant group state, notify other devices and require identity re-verification. Previously received plaintext cannot be remotely erased.

## Malicious server
Can withhold/reorder/replay public key material, manipulate directory availability, observe metadata and deny service. Client-side identity verification/transparency and authenticated protocol state are required; backend authorization alone does not defeat malicious key substitution.

## Malicious group member
Can disclose messages legitimately decrypted while a member. Removal plus rekey protects future epochs, not content already received. Membership commits must be authenticated and serialized.

## Metadata leakage
Conversation/user/device identifiers, timestamps, sizes, delivery/read state, group membership changes, IP/network data and call metadata may remain visible. E2EE does not hide metadata by default.

## Residual risks
Endpoint compromise, screenshots/copying, malicious accessibility services, OS backups, notification surfaces, unverified identity keys, traffic analysis, denial of service and SFU access to group-call media absent a separate frame-encryption design.

No security guarantee is active until the protocol, code, backend policy and tests are implemented and independently reviewed.
