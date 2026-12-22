-- Return a useful title for direct chats without changing the RPC result shape.
create or replace function public.list_my_conversations()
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
        case
            when c.kind = 'direct'
                then coalesce(nullif(other_profile.display_name, ''), other_profile.username)
            else c.title
        end as title,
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
    left join lateral (
        select p.display_name, p.username
        from public.conversation_members other_member
        inner join public.profiles p on p.id = other_member.user_id
        where other_member.conversation_id = c.id
          and other_member.user_id <> auth.uid()
        order by other_member.joined_at asc
        limit 1
    ) other_profile on c.kind = 'direct'
    where cm.user_id = auth.uid()
    order by c.updated_at desc, c.created_at desc;
$$;

revoke all on function public.list_my_conversations() from public, anon;
grant execute on function public.list_my_conversations() to authenticated;
