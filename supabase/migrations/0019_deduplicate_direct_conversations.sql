-- Make direct-chat creation idempotent under concurrent requests.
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
    v_other_user_id uuid;
    v_participant_ids uuid[];
    v_participant_count integer;
    v_title text;
    v_pair_lock_key text;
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

    if p_kind = 'direct' then
        select participant_id
        into v_other_user_id
        from unnest(v_participant_ids) as u(participant_id)
        where participant_id <> v_user_id
        limit 1;

        v_pair_lock_key :=
            least(v_user_id, v_other_user_id)::text || ':' ||
            greatest(v_user_id, v_other_user_id)::text;

        perform pg_catalog.pg_advisory_xact_lock(
            pg_catalog.hashtextextended(v_pair_lock_key, 0)
        );

        select c.id
        into v_conversation_id
        from public.conversations c
        where c.kind = 'direct'
          and exists (
              select 1 from public.conversation_members mine
              where mine.conversation_id = c.id
                and mine.user_id = v_user_id
          )
          and exists (
              select 1 from public.conversation_members other_member
              where other_member.conversation_id = c.id
                and other_member.user_id = v_other_user_id
          )
          and (
              select count(*)
              from public.conversation_members all_members
              where all_members.conversation_id = c.id
          ) = 2
        order by c.created_at asc, c.id asc
        limit 1;

        if v_conversation_id is not null then
            return v_conversation_id;
        end if;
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
