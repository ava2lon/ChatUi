-- Incremental history catch-up for background inbox synchronization.
create or replace function public.list_messages_after(
    p_conversation_id uuid,
    p_after timestamptz,
    p_after_id uuid,
    p_limit integer default 100
)
returns setof public.messages
language sql
stable
security invoker
set search_path = ''
as $$
    select m.*
    from public.messages m
    where m.conversation_id = p_conversation_id
      and p_after is not null
      and p_after_id is not null
      and (
        date_trunc('milliseconds', m.created_at) > p_after
        or (
          date_trunc('milliseconds', m.created_at) = p_after
          and m.id > p_after_id
        )
      )
    order by date_trunc('milliseconds', m.created_at) asc, m.id asc
    limit greatest(1, least(coalesce(p_limit, 100), 100));
$$;

revoke all on function public.list_messages_after(uuid, timestamptz, uuid, integer) from public, anon;
grant execute on function public.list_messages_after(uuid, timestamptz, uuid, integer) to authenticated;
