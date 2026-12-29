# Offline synchronization

Persist a message locally before network I/O. Generate a stable client UUID and reuse it for every retry. Retry only transient transport/server failures with bounded exponential backoff and jitter. Do not retry authorization, membership or validation failures indefinitely. Reconcile by idempotency key and stable (created_at,id) cursor.
