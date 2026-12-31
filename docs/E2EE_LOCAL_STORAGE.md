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


## Source-audit constraints (2026-12-31)

Room is version 7 and `Message.body` is a plaintext `String`; attachment metadata also persists filename, MIME type, dimensions, duration, waveform, checksum and local paths. The database builder uses default Room/SQLite and the manifest sets `allowBackup=false`; neither setting encrypts the database or supplies recovery. The media account coordinator intentionally retains shared Room messages when switching accounts while clearing account-scoped media cache. Crypto state, decrypted message projections and account-specific keys therefore need explicit account binding, locking and invalidation on logout/account replacement. A test must switch from account A to account B and prove A's decrypted content and keys cannot be read or rendered.

The existing media cache manager uses playback/view leases and may defer physical file deletion while a consumer holds a lease. Decrypted cache needs the same lifetime discipline plus an immediate logical lock: logout/revocation must block reads and opens immediately even if physical deletion is deferred. MLS serialized group state and KeyPackage private material must be Keystore-wrapped, protected against rollback, excluded from Android backup, and overwritten when superseded.
