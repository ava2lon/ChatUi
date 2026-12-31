# E2EE Media and Attachments

**Status: not implemented.** Current Phase 4 upload sends staged bytes directly to private Supabase Storage; thumbnail upload also sends raw bytes.

## Required design after protocol approval
- Encrypt image/video/audio/voice/document bytes on device before reservation finalization and upload.
- Use an established library's approved AEAD interface and per-object key/nonce derivation contract; no custom cipher or KDF.
- Transmit attachment key material only inside an authenticated E2EE message envelope.
- Keep object paths opaque and random. Never put keys, nonce secrets, original names or plaintext previews in paths or public URLs.
- Encrypt thumbnails, waveforms and derived previews independently or derive them locally after decrypting.
- Authenticate each chunk with protocol-approved unique nonces and associated data binding attachment ID, chunk index, total/chunk framing and version. Resume only at authenticated chunk boundaries.
- Verify all tags before exposing bytes to image decoders, media players or document viewers.
- Keep plaintext temporary files in app-private no-backup storage; clean on cancellation, logout, failure and message deletion. Use bounded buffers and best-effort zeroization.
- Ensure WorkManager retries operate on ciphertext artifacts only.
- Keep filename, MIME type, size, dimensions, duration and checksums private/encrypted where product requirements permit.

## Existing plaintext exposure
The remote upload data source streams a local file directly to Storage. Downloads become local files before media playback/viewing. Share-copy management duplicates downloaded plaintext into app-private share files. These paths must be refactored together.

No attachment is currently E2EE.
