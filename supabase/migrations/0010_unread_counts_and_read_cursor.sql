-- Unread counts and authenticated per-member read cursors.
drop function if exists public.list_my_conversations();

create function public.list_my_conversations()
returns table (
    id uuid,
    kind text,
    title text,
    updated_at timestamptz,
    unread_count integer,
    last_read_at timestamptz
)
language sql
stable
security invoker
set search_path = ''
as $$
    select
        c.id,
        c.kind,
        c.title,
        c.updated_at,
        (
            select count(*)::integer
            from public.messages m
            where m.conversation_id = c.id
              and m.sender_id <> auth.uid()
              and m.created_at > coalesce(cm.last_read_at, cm.joined_at)
        ) as unread_count,
        cm.last_read_at
    from public.conversations c
    inner join public.conversation_members cm
        on cm.conversation_id = c.id
    where cm.user_id = auth.uid()
    order by c.updated_at desc, c.created_at desc;
$$;

revoke all on function public.list_my_conversations() from public, anon;
grant execute on function public.list_my_conversations() to authenticated;

create policy "Users can update their own conversation read cursor"
on public.conversation_members
for update
to authenticated
using (user_id = (select auth.uid()))
with check (user_id = (select auth.uid()));

grant update (last_read_at) on public.conversation_members to authenticated;

create or replace function public.mark_conversation_read(p_conversation_id uuid)
returns timestamptz
language plpgsql
security invoker
set search_path = ''
as $$
declare
    v_last_read_at timestamptz;
begin
    if auth.uid() is null then
        raise exception 'Authentication required';
    end if;

    update public.conversation_members
    set last_read_at = greatest(coalesce(last_read_at, '-infinity'::timestamptz), now())
    where conversation_id = p_conversation_id
      and user_id = auth.uid()
    returning last_read_at into v_last_read_at;

    if v_last_read_at is null then
        raise exception 'Conversation not found';
    end if;

    return v_last_read_at;
end;
$$;

revoke all on function public.mark_conversation_read(uuid) from public, anon;
grant execute on function public.mark_conversation_read(uuid) to authenticated;
