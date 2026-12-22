-- Expose only other members' read cursors to authenticated conversation members.
create or replace function public.list_conversation_read_cursors(p_conversation_id uuid)
returns table (
    user_id uuid,
    last_read_at timestamptz
)
language sql
stable
security invoker
set search_path = ''
as $$
    select cm.user_id, cm.last_read_at
    from public.conversation_members cm
    where cm.conversation_id = p_conversation_id
      and cm.user_id <> auth.uid()
    order by cm.joined_at asc;
$$;

revoke all on function public.list_conversation_read_cursors(uuid) from public, anon;
grant execute on function public.list_conversation_read_cursors(uuid) to authenticated;

do $$
begin
    alter publication supabase_realtime add table public.conversation_members;
exception
    when duplicate_object then null;
    when undefined_object then null;
end;
$$;
