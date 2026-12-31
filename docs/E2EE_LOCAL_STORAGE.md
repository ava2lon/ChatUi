# E2EE Local Storage

**Status: design only; Room message bodies remain plaintext at rest.**

## Current boundary
Room database schema version 6 stores `Message.body` as an ordinary string. Existing encrypted authentication storage does not protect message rows. Media cache, staging, playback and share copies may contain plaintext files. No whole-database encryption claim is made.

## Target boundary
- Encrypt message bodies and sensitive metadata before Room persistence using a maintained, reviewed storage primitive approved by protocol/security review.
- Store protocol session state only in the selected library's supported serialized form, protected by a Keystore-backed wrapping key where compatible.
- Use Android Keystore for device-bound wrapping/authentication keys; do not assume it can execute protocol primitives or export private keys.
- Encrypt cached attachment keys and backup blobs.
- Add a Room migration that changes body representation/version without logging or exporting plaintext. Avoid destructive schema migration.
- Prevent plaintext from entering WorkManager input/output Data, logs, analytics, crash breadcrumbs, clipboard by default, notification extras or saved-state bundles.
- Exclude crypto state, message DB and plaintext caches from Android Auto Backup/device transfer unless a reviewed encrypted transfer mechanism is implemented.
- Define logout/account switch, app reinstall, key invalidation, biometric/device credential change, restore and lost-key behavior.

## Explicit limitation
Field-level encryption protects only the fields actually encrypted. It does not encrypt table structure, IDs, timestamps, relationship metadata, WAL/journal files unless handled by the chosen database/storage design, or plaintext media files outside the protected cache. Do not call the whole Room database encrypted unless whole-database encryption is actually deployed and verified.
