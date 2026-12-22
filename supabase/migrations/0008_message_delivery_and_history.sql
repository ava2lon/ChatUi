create or replace function public.send_message(
    p_conversation_id uuid,
    p_client_message_id uuid,
    p_body text
)
returns setof public.messages
language plpgsql
security invoker
set search_path = ''
as $$
declare
    v_message public.messages%rowtype;
    v_sender_id uuid := auth.uid();
begin
    if v_sender_id is null then raise exception 'Authentication required'; end if;
    if p_body is null or length(trim(p_body)) = 0 or length(p_body) > 10000 then
        raise exception 'Message body must contain 1 to 10000 characters';
    end if;
    if not public.is_conversation_member(p_conversation_id) then
        raise exception 'Conversation not found';
    end if;
    insert into public.messages (
        id, conversation_id, sender_id, client_message_id, body, message_type
    ) values (
        p_client_message_id, p_conversation_id, v_sender_id, p_client_message_id, p_body, 'text'
    )
    on conflict (sender_id, client_message_id) do nothing;
    select * into v_message
    from public.messages
    where sender_id = v_sender_id and client_message_id = p_client_message_id;
    if v_message.id is null
       or v_message.conversation_id <> p_conversation_id
       or v_message.body <> p_body then
        raise exception 'Idempotency key was already used for a different message';
    end if;
    return next v_message;
end;
$$;

revoke all on function public.send_message(uuid, uuid, text) from public, anon;
grant execute on function public.send_message(uuid, uuid, text) to authenticated;

create or replace function public.list_messages(
    p_conversation_id uuid,
    p_before timestamptz default null,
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
      and (p_before is null or m.created_at < p_before)
    order by m.created_at desc, m.id desc
    limit greatest(1, least(coalesce(p_limit, 50), 100));
$$;

revoke all on function public.list_messages(uuid, timestamptz, integer) from public, anon;
grant execute on function public.list_messages(uuid, timestamptz, integer) to authenticated;