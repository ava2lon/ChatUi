-- Return only conversations that belong to the authenticated user.
-- The function is SECURITY INVOKER so table grants and RLS remain enforced.
create or replace function public.list_my_conversations()
returns table (
    id uuid,
    kind text,
    title text,
    updated_at timestamptz
)
language sql
stable
security invoker
set search_path = ''
as $$
    select c.id, c.kind, c.title, c.updated_at
    from public.conversations c
    inner join public.conversation_members cm
        on cm.conversation_id = c.id
    where cm.user_id = auth.uid()
    order by c.updated_at desc, c.created_at desc;
$$;

revoke all on function public.list_my_conversations() from public, anon;
grant execute on function public.list_my_conversations() to authenticated;
