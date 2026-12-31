# E2EE Backup and Recovery

**Status: no backup/recovery mechanism selected or implemented.**

## Security requirements
- Server stores only opaque ciphertext backup blobs and non-secret version/size metadata.
- Backup encryption key must be random or derived from a user recovery secret with an established, reviewed password KDF and strong parameters. Never use an account password directly.
- Recovery secret is shown once, not uploaded or logged, and must have a documented entropy/rotation policy.
- Device-to-device linking should use an authenticated, short-lived, user-confirmed QR/code handshake and an encrypted channel authenticated by the existing device.
- Lost original device flow must not silently reset identity keys or mark new identity trusted.
- Account deletion/revocation must invalidate server directory records and make backup deletion semantics explicit.

## Unresolved decision
A safe recovery UX, KDF selection/parameters, backup format, key escrow avoidance, versioning, restore anti-rollback and recovery verification remain open. Do not ship server-readable key backups.

If all devices and recovery material are lost, prior E2EE history may be unrecoverable. Communicate this clearly rather than inventing server-side recovery.
