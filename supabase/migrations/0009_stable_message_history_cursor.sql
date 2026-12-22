drop function if exists public.list_messages(uuid, timestamptz, integer);

create function public.list_messages(
    p_conversation_id uuid,
    p_before timestamptz default null,
    p_before_id uuid default null,
    p_limit integer default 50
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
      and (
        p_before is null
        or date_trunc('milliseconds', m.created_at) < p_before
        or (
          p_before_id is not null
          and date_trunc('milliseconds', m.created_at) = p_before
          and m.id < p_before_id
        )
      )
    order by date_trunc('milliseconds', m.created_at) desc, m.id desc
    limit greatest(1, least(coalesce(p_limit, 50), 100));
$$;

revoke all on function public.list_messages(uuid, timestamptz, uuid, integer) from public, anon;
grant execute on function public.list_messages(uuid, timestamptz, uuid, integer) to authenticated;