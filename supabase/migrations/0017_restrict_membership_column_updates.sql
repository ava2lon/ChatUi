-- Restrict membership updates to the member's own read cursor only.
revoke update on table public.conversation_members from authenticated;
grant update (last_read_at) on table public.conversation_members to authenticated;
