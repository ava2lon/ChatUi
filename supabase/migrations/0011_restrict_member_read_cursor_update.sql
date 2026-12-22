-- Restrict authenticated users to changing only their own read cursor.
-- The project's default table grants also include UPDATE, so remove that
-- table-level privilege before retaining the narrow column-level grant.
revoke update on table public.conversation_members from authenticated;
grant update (last_read_at) on table public.conversation_members to authenticated;
