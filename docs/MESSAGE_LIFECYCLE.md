# Message lifecycle

PENDING → SENDING → SENT → DELIVERED → READ; permanent authorization/validation errors become FAILED. SENT is assigned only after the RPC returns the persisted row. DELIVERED requires a recipient-device acknowledgement RPC. READ requires mark_conversation_read and is suppressed when read receipts are disabled. Realtime events never imply delivery or read. Sender edits are limited to 15 minutes; delete-for-everyone to one hour; delete-for-me is a per-user tombstone.
