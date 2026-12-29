-- Route all text-message creation through the validated RPC.
-- The private implementation runs with its owner privileges so authenticated
-- clients do not need direct INSERT/UPDATE rights on public.messages.

create or replace function private.send_message(
  p_conversation_id uuid,
  p_client_message_id uuid,
  p_body text
)
returns setof public.messages
language plpgsql
security definer
set search_path = ''
as $function$
declare
  v_message public.messages%rowtype;
  v_sender_id uuid := auth.uid();
begin
  if v_sender_id is null then
    raise exception 'Authentication required' using errcode = '28000';
  end if;

  if p_conversation_id is null or p_client_message_id is null then
    raise exception 'Conversation and client message identifiers are required'
      using errcode = '22023';
  end if;

  if p_body is null or length(trim(p_body)) = 0 or length(p_body) > 10000 then
    raise exception 'Message body must contain 1 to 10000 characters'
      using errcode = '22023';
  end if;

  if not private.is_conversation_member(p_conversation_id) then
    raise exception 'Conversation not found' using errcode = 'P0001';
  end if;

  insert into public.messages(
    id, conversation_id, sender_id, client_message_id, body, message_type
  )
  values (
    p_client_message_id, p_conversation_id, v_sender_id,
    p_client_message_id, p_body, 'text'
  )
  on conflict (sender_id, client_message_id) do nothing;

  select *
    into v_message
    from public.messages
   where sender_id = v_sender_id
     and client_message_id = p_client_message_id;

  if v_message.id is null
     or v_message.conversation_id <> p_conversation_id
     or v_message.body <> p_body
     or v_message.message_type <> 'text' then
    raise exception 'Idempotency key was already used for a different message'
      using errcode = 'P0001';
  end if;

  return next v_message;
end;
$function$;

-- The private schema is not exposed through PostgREST. Restrict execution to
-- authenticated callers; the function still validates auth.uid() and membership.
revoke all on function private.send_message(uuid, uuid, text)
  from public, anon, authenticated;
grant execute on function private.send_message(uuid, uuid, text)
  to authenticated;

-- Preserve the existing public RPC contract as an invoker wrapper.
create or replace function public.send_message(
  p_conversation_id uuid,
  p_client_message_id uuid,
  p_body text
)
returns setof public.messages
language sql
security invoker
set search_path = ''
as $function$
  select *
    from private.send_message(
      p_conversation_id,
      p_client_message_id,
      p_body
    );
$function$;

revoke all on function public.send_message(uuid, uuid, text)
  from public, anon;
grant execute on function public.send_message(uuid, uuid, text)
  to authenticated;

-- Remove table-level grants and any separately-issued column grants. The
-- column-level revoke is explicit so future grant history cannot leave a gap.
revoke insert, update on table public.messages from authenticated;

do $migration$
declare
  v_columns text;
begin
  select string_agg(format('%I', column_name), ', ' order by ordinal_position)
    into v_columns
    from information_schema.columns
   where table_schema = 'public'
     and table_name = 'messages';

  if v_columns is not null then
    execute format(
      'revoke insert (%1$s), update (%1$s) on table public.messages from authenticated',
      v_columns
    );
  end if;
end;
$migration$;
