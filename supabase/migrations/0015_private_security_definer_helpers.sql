-- Keep SECURITY DEFINER helpers out of the exposed public API schema.
-- Public RPC wrappers remain SECURITY INVOKER and delegate only after auth.uid()
-- has been validated by the private implementation.

create schema if not exists private;
revoke all on schema private from public, anon, authenticated;
grant usage on schema private to authenticated;

create or replace function private.is_conversation_member(p_conversation_id uuid)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
    select auth.uid() is not null
       and exists (
            select 1
            from public.conversation_members cm
            where cm.conversation_id = p_conversation_id
              and cm.user_id = auth.uid()
       );
$$;

revoke all on function private.is_conversation_member(uuid) from public, anon, authenticated;
grant execute on function private.is_conversation_member(uuid) to authenticated;

create or replace function private.create_conversation(
    p_kind text,
    p_title text,
    p_participant_ids uuid[]
)
returns uuid
language plpgsql
security definer
set search_path = ''
as $$
declare
    v_user_id uuid := auth.uid();
    v_conversation_id uuid;
    v_participant_ids uuid[];
    v_participant_count integer;
    v_title text;
begin
    if v_user_id is null then
        raise exception 'Authentication required';
    end if;
    if p_kind not in ('direct', 'group') then
        raise exception 'Invalid conversation kind';
    end if;

    select coalesce(array_agg(participant_id), '{}'::uuid[])
    into v_participant_ids
    from (
        select distinct u.participant_id
        from unnest(coalesce(p_participant_ids, '{}'::uuid[])) as u(participant_id)
        where u.participant_id is not null
        union
        select v_user_id
    ) participants;

    select cardinality(v_participant_ids) into v_participant_count;
    if v_participant_count < 2 then
        raise exception 'A conversation requires at least two participants';
    end if;
    if v_participant_count > 500 then
        raise exception 'Too many participants';
    end if;
    if p_kind = 'direct' and v_participant_count <> 2 then
        raise exception 'A direct conversation must have exactly two participants';
    end if;

    v_title := nullif(trim(coalesce(p_title, '')), '');
    if v_title is not null and char_length(v_title) > 80 then
        raise exception 'Conversation title must be 80 characters or fewer';
    end if;

    insert into public.conversations(kind, title, created_by)
    values (p_kind, case when p_kind = 'group' then v_title else null end, v_user_id)
    returning id into v_conversation_id;

    insert into public.conversation_members(conversation_id, user_id, role)
    select
        v_conversation_id,
        u.participant_id,
        case when u.participant_id = v_user_id then 'admin' else 'member' end
    from unnest(v_participant_ids) as u(participant_id);

    return v_conversation_id;
end;
$$;

revoke all on function private.create_conversation(text, text, uuid[]) from public, anon, authenticated;
grant execute on function private.create_conversation(text, text, uuid[]) to authenticated;

-- Compatibility RPCs are invoker functions; privileged writes stay private.
create or replace function public.is_conversation_member(p_conversation_id uuid)
returns boolean
language sql
stable
security invoker
set search_path = ''
as $$
    select private.is_conversation_member(p_conversation_id);
$$;
revoke all on function public.is_conversation_member(uuid) from public, anon, authenticated;
grant execute on function public.is_conversation_member(uuid) to authenticated;

create or replace function public.create_conversation(
    p_kind text,
    p_title text,
    p_participant_ids uuid[]
)
returns uuid
language sql
security invoker
set search_path = ''
as $$
    select private.create_conversation(p_kind, p_title, p_participant_ids);
$$;
revoke all on function public.create_conversation(text, text, uuid[]) from public, anon, authenticated;
grant execute on function public.create_conversation(text, text, uuid[]) to authenticated;

-- Policies use the private membership predicate, avoiding recursive RLS.
drop policy if exists "Members can read conversation membership" on public.conversation_members;
create policy "Members can read conversation membership"
on public.conversation_members for select to authenticated
using (private.is_conversation_member(conversation_id));

drop policy if exists "Members can read their conversations" on public.conversations;
create policy "Members can read their conversations"
on public.conversations for select to authenticated
using (private.is_conversation_member(id));

drop policy if exists "Members can read messages" on public.messages;
create policy "Members can read messages"
on public.messages for select to authenticated
using (private.is_conversation_member(conversation_id));

drop policy if exists "Members can send as themselves" on public.messages;
create policy "Members can send as themselves"
on public.messages for insert to authenticated
with check (
    sender_id = (select auth.uid())
    and private.is_conversation_member(conversation_id)
);

drop policy if exists "Senders can edit their own messages" on public.messages;
create policy "Senders can edit their own messages"
on public.messages for update to authenticated
using (
    sender_id = (select auth.uid())
    and private.is_conversation_member(conversation_id)
)
with check (
    sender_id = (select auth.uid())
    and private.is_conversation_member(conversation_id)
);

-- Keep send_message on the same membership guard without exposing the definer helper.
create or replace function public.send_message(
    p_conversation_id uuid,
    p_client_message_id uuid,
    p_body text
)
returns setof public.messages
language plpgsql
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
    if not private.is_conversation_member(p_conversation_id) then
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
