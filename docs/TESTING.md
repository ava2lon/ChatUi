# Messaging tests

The Phase 3 pgTAP suite runs on a disposable local Supabase stack. It does not create production test users or write production data. Before claiming production verification, test two independent accounts, concurrent direct chat creation, idempotent retries, offline reconnect, group admin/removed-member isolation, multi-device delivery, read receipt preferences, Realtime cursor recovery, edit/delete windows and Room migration from database version 2.
