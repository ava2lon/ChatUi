begin;

create or replace function public.create_call(
    p_conversation_id uuid,
    p_call_type text,
    p_idempotency_key uuid,
    p_invited_user_ids uuid[] default null
)
returns uuid
language plpgsql
security definer
set search_path = ''
as $function$
declare
    v_actor uuid := auth.uid();
    v_scope text;
    v_invitees uuid[];
    v_call_id uuid;
    v_existing_conversation uuid;
    v_existing_type text;
    v_count integer;
    v_now timestamptz := now();
begin
    if v_actor is null then
        raise exception 'Authentication required' using errcode = '42501';
    end if;
    if p_idempotency_key is null or p_conversation_id is null then
        raise exception 'Conversation and idempotency key are required' using errcode = '22023';
    end if;
    if p_call_type is null or p_call_type not in ('voice', 'video') then
        raise exception 'Unsupported call type' using errcode = '22023';
    end if;

    select c.kind
      into v_scope
      from public.conversations c
     where c.id = p_conversation_id
       and private.is_active_conversation_member(c.id);

    if v_scope is null then
        raise exception 'Conversation unavailable' using errcode = '42501';
    end if;

    select c.id, c.conversation_id, c.call_type
      into v_call_id, v_existing_conversation, v_existing_type
      from public.calls c
     where c.initiated_by = v_actor
       and c.idempotency_key = p_idempotency_key;

    if v_call_id is not null then
        if v_existing_conversation <> p_conversation_id or v_existing_type <> p_call_type then
            raise exception 'Idempotency key reused with different call parameters' using errcode = '23505';
        end if;
        return v_call_id;
    end if;

    if v_scope = 'direct' then
        select array_agg(cm.user_id order by cm.user_id)
          into v_invitees
          from public.conversation_members cm
         where cm.conversation_id = p_conversation_id
           and cm.is_active
           and cm.user_id <> v_actor;

        select count(*) into v_count
          from public.conversation_members cm
         where cm.conversation_id = p_conversation_id
           and cm.is_active;

        if v_count <> 2 or coalesce(cardinality(v_invitees), 0) <> 1 then
            raise exception 'Direct call requires exactly two active members' using errcode = '22023';
        end if;
    elsif v_scope = 'group' then
        v_invitees := p_invited_user_ids;
        if coalesce(cardinality(v_invitees), 0) < 1 or cardinality(v_invitees) > 15 then
            raise exception 'Group calls require between one and fifteen invitees' using errcode = '22023';
        end if;
        select count(distinct invited.user_id)
          into v_count
          from unnest(v_invitees) as invited(user_id);
        if v_count <> cardinality(v_invitees) then
            raise exception 'Duplicate call invitees are not allowed' using errcode = '22023';
        end if;
        if v_actor = any(v_invitees) then
            raise exception 'Caller cannot invite themselves' using errcode = '22023';
        end if;
        select count(*)
          into v_count
          from unnest(v_invitees) as invited(user_id)
          join public.conversation_members cm
            on cm.conversation_id = p_conversation_id
           and cm.user_id = invited.user_id
           and cm.is_active;
        if v_count <> cardinality(v_invitees) then
            raise exception 'Every invitee must be an active conversation member' using errcode = '42501';
        end if;
    else
        raise exception 'Unsupported conversation scope' using errcode = '22023';
    end if;

    if exists (
        select 1
          from unnest(v_invitees) as invited(user_id)
          join public.user_blocks b
            on (b.blocker_id = v_actor and b.blocked_id = invited.user_id)
            or (b.blocker_id = invited.user_id and b.blocked_id = v_actor)
    ) then
        raise exception 'Call cannot be started with one or more selected members' using errcode = '42501';
    end if;

    insert into public.calls (
        conversation_id, call_type, call_scope, initiated_by, status,
        idempotency_key, invitation_expires_at, created_at, updated_at
    )
    values (
        p_conversation_id, p_call_type, v_scope, v_actor, 'ringing',
        p_idempotency_key, v_now + interval '45 seconds', v_now, v_now
    )
    returning id into v_call_id;

    insert into public.call_participants (
        call_id, user_id, participant_status, joined_at,
        audio_enabled, video_enabled, connection_state, created_at
    )
    values (
        v_call_id, v_actor, 'joined', v_now, true, false, 'connecting', v_now
    );

    insert into public.call_participants (
        call_id, user_id, participant_status, audio_enabled,
        video_enabled, connection_state, created_at
    )
    select v_call_id, invited.user_id, 'ringing', true, false, 'new', v_now
      from unnest(v_invitees) as invited(user_id);

    insert into public.call_events (call_id, actor_id, event_type, event_key, metadata, created_at)
    values (
        v_call_id, v_actor, 'call_created', p_idempotency_key,
        jsonb_build_object('call_type', p_call_type, 'call_scope', v_scope),
        v_now
    );

    return v_call_id;
end;
$function$;

create or replace function public.transition_call(
    p_call_id uuid,
    p_action text,
    p_event_key uuid,
    p_reason text default null
)
returns void
language plpgsql
security definer
set search_path = ''
as $function$
declare
    v_actor uuid := auth.uid();
    v_call public.calls%rowtype;
    v_participant public.call_participants%rowtype;
    v_event_type text;
    v_now timestamptz := now();
begin
    if v_actor is null then
        raise exception 'Authentication required' using errcode = '42501';
    end if;
    if p_event_key is null then
        raise exception 'Event idempotency key is required' using errcode = '22023';
    end if;
    if exists (
        select 1 from public.call_events e
        where e.call_id = p_call_id and e.event_key = p_event_key
    ) then
        return;
    end if;

    select * into v_call
      from public.calls c
     where c.id = p_call_id
     for update;
    if not found then
        raise exception 'Call unavailable' using errcode = 'P0002';
    end if;

    select * into v_participant
      from public.call_participants cp
     where cp.call_id = p_call_id and cp.user_id = v_actor
     for update;
    if not found then
        raise exception 'Call participant required' using errcode = '42501';
    end if;

    case p_action
        when 'accept' then
            if v_call.status not in ('ringing', 'connecting')
               or v_call.invitation_expires_at <= v_now
               or v_participant.participant_status not in ('invited', 'ringing') then
                raise exception 'Call invitation is no longer active' using errcode = '55000';
            end if;
            update public.call_participants
               set participant_status = 'accepted',
                   joined_at = coalesce(joined_at, v_now),
                   connection_state = 'connecting'
             where id = v_participant.id;
            update public.calls
               set status = 'connecting',
                   answered_at = coalesce(answered_at, v_now),
                   updated_at = v_now
             where id = p_call_id;
            v_event_type := 'call_accepted';

        when 'reject' then
            if v_call.status not in ('ringing', 'connecting')
               or v_call.invitation_expires_at <= v_now
               or v_participant.participant_status not in ('invited', 'ringing') then
                raise exception 'Call invitation is no longer active' using errcode = '55000';
            end if;
            update public.call_participants
               set participant_status = 'rejected', left_at = v_now, connection_state = 'closed'
             where id = v_participant.id;
            v_event_type := 'call_rejected';
            if v_call.call_scope = 'direct'
               or not exists (
                   select 1 from public.call_participants cp
                   where cp.call_id = p_call_id
                     and cp.user_id <> v_call.initiated_by
                     and cp.participant_status in ('invited', 'ringing', 'accepted', 'joined')
               ) then
                update public.calls
                   set status = 'rejected', ended_at = v_now, ended_reason = 'declined', updated_at = v_now
                 where id = p_call_id;
                update public.call_participants
                   set participant_status = 'left', left_at = v_now, connection_state = 'closed'
                 where call_id = p_call_id
                   and user_id = v_call.initiated_by
                   and participant_status in ('accepted', 'joined');
            end if;

        when 'cancel' then
            if v_call.initiated_by <> v_actor
               or v_call.status <> 'ringing'
               or exists (
                   select 1 from public.call_participants cp
                   where cp.call_id = p_call_id
                     and cp.user_id <> v_actor
                     and cp.participant_status in ('accepted', 'joined')
               ) then
                raise exception 'Only the caller can cancel an unanswered invitation' using errcode = '42501';
            end if;
            update public.call_participants
               set participant_status = 'cancelled', left_at = v_now, connection_state = 'closed'
             where call_id = p_call_id
               and participant_status in ('invited', 'ringing', 'joined');
            update public.calls
               set status = 'cancelled', ended_at = v_now, ended_reason = coalesce(p_reason, 'hangup'), updated_at = v_now
             where id = p_call_id;
            v_event_type := 'call_cancelled';

        when 'end' then
            if v_call.status not in ('connecting', 'connected', 'reconnecting')
               or v_participant.participant_status not in ('accepted', 'joined') then
                raise exception 'Only an active participant can end or leave a call' using errcode = '42501';
            end if;
            update public.call_participants
               set participant_status = 'left', left_at = v_now, connection_state = 'closed'
             where id = v_participant.id;
            v_event_type := case when v_call.call_scope = 'group' then 'participant_left' else 'call_ended' end;
            if v_call.call_scope = 'direct'
               or not exists (
                   select 1 from public.call_participants cp
                   where cp.call_id = p_call_id
                     and cp.id <> v_participant.id
                     and cp.participant_status in ('accepted', 'joined')
               ) then
                update public.call_participants
                   set participant_status = 'cancelled', left_at = v_now, connection_state = 'closed'
                 where call_id = p_call_id
                   and participant_status in ('invited', 'ringing');
                update public.call_participants
                   set participant_status = 'left',
                       left_at = coalesce(left_at, v_now),
                       connection_state = 'closed'
                 where call_id = p_call_id
                   and participant_status in ('accepted', 'joined');
                update public.calls
                   set status = 'ended', ended_at = v_now,
                       ended_reason = coalesce(p_reason, 'hangup'), updated_at = v_now
                 where id = p_call_id;
                v_event_type := 'call_ended';
            end if;

        else
            raise exception 'Unsupported call action' using errcode = '22023';
    end case;

    insert into public.call_events (call_id, actor_id, event_type, event_key, metadata, created_at)
    values (
        p_call_id, v_actor, v_event_type, p_event_key,
        jsonb_strip_nulls(jsonb_build_object('reason', p_reason, 'action', p_action)),
        v_now
    )
    on conflict (call_id, event_key) do nothing;
end;
$function$;

create or replace function public.set_call_media_state(
    p_call_id uuid,
    p_audio_enabled boolean,
    p_video_enabled boolean,
    p_event_key uuid
)
returns void
language plpgsql
security definer
set search_path = ''
as $function$
declare
    v_actor uuid := auth.uid();
    v_participant_id uuid;
    v_now timestamptz := now();
begin
    if v_actor is null then
        raise exception 'Authentication required' using errcode = '42501';
    end if;
    if p_event_key is null or p_audio_enabled is null or p_video_enabled is null then
        raise exception 'Media state and event idempotency key are required' using errcode = '22023';
    end if;
    if exists (
        select 1 from public.call_events e
        where e.call_id = p_call_id and e.event_key = p_event_key
    ) then
        return;
    end if;
    if p_video_enabled and not exists (
        select 1 from public.calls c where c.id = p_call_id and c.call_type = 'video'
    ) then
        raise exception 'Camera cannot be enabled in a voice call' using errcode = '22023';
    end if;

    update public.call_participants
       set audio_enabled = p_audio_enabled,
           video_enabled = p_video_enabled
     where call_id = p_call_id
       and user_id = v_actor
       and participant_status in ('accepted', 'joined')
    returning id into v_participant_id;

    if v_participant_id is null then
        raise exception 'Active call participant required' using errcode = '42501';
    end if;

    insert into public.call_events (call_id, actor_id, event_type, event_key, metadata, created_at)
    values (
        p_call_id, v_actor, 'media_state_changed', p_event_key,
        jsonb_build_object('audio_enabled', p_audio_enabled, 'video_enabled', p_video_enabled),
        v_now
    )
    on conflict (call_id, event_key) do nothing;
end;
$function$;

create or replace function public.report_call_connection_state(
    p_call_id uuid,
    p_connection_state text,
    p_event_key uuid
)
returns void
language plpgsql
security definer
set search_path = ''
as $function$
declare
    v_actor uuid := auth.uid();
    v_participant_id uuid;
    v_scope text;
    v_call_status text;
    v_now timestamptz := now();
    v_connected_count integer;
    v_event_type text := 'connection_state_changed';
begin
    if v_actor is null then
        raise exception 'Authentication required' using errcode = '42501';
    end if;
    if p_connection_state is null or p_connection_state not in ('connecting', 'connected', 'disconnected', 'failed') then
        raise exception 'Unsupported connection state' using errcode = '22023';
    end if;
    if p_event_key is null then
        raise exception 'Event idempotency key is required' using errcode = '22023';
    end if;
    if exists (
        select 1 from public.call_events e
        where e.call_id = p_call_id and e.event_key = p_event_key
    ) then
        return;
    end if;

    select c.call_scope, c.status
      into v_scope, v_call_status
      from public.calls c
     where c.id = p_call_id
     for update;
    if not found or v_call_status not in ('connecting', 'connected', 'reconnecting') then
        raise exception 'Call is not connecting' using errcode = '55000';
    end if;

    update public.call_participants
       set connection_state = p_connection_state,
           participant_status = case
               when p_connection_state = 'connected' then 'joined'
               else participant_status
           end,
           joined_at = case when p_connection_state = 'connected' then coalesce(joined_at, v_now) else joined_at end
     where call_id = p_call_id
       and user_id = v_actor
       and participant_status in ('accepted', 'joined')
    returning id into v_participant_id;

    if v_participant_id is null then
        raise exception 'Accepted call participant required' using errcode = '42501';
    end if;

    select count(*) filter (where participant_status = 'joined' and connection_state = 'connected')
      into v_connected_count
      from public.call_participants
     where call_id = p_call_id;

    if v_scope = 'direct' and v_connected_count = 2 then
        update public.calls
           set status = 'connected', started_at = coalesce(started_at, v_now), updated_at = v_now
         where id = p_call_id;
        v_event_type := case
            when v_call_status = 'reconnecting' then 'call_reconnected'
            when v_call_status <> 'connected' then 'call_connected'
            else 'connection_state_changed'
        end;
    elsif p_connection_state in ('disconnected', 'failed')
       and v_call_status in ('connected', 'reconnecting') then
        update public.calls set status = 'reconnecting', updated_at = v_now where id = p_call_id;
        v_event_type := case when v_call_status = 'connected' then 'call_reconnecting' else 'connection_state_changed' end;
    end if;

    insert into public.call_events (call_id, actor_id, event_type, event_key, metadata, created_at)
    values (
        p_call_id, v_actor, v_event_type, p_event_key,
        jsonb_build_object('connection_state', p_connection_state),
        v_now
    )
    on conflict (call_id, event_key) do nothing;
end;
$function$;

create or replace function public.expire_stale_calls_service()
returns integer
language plpgsql
security invoker
set search_path = ''
as $function$
declare
    v_now timestamptz := now();
    v_count integer := 0;
begin
    update public.call_participants cp
       set participant_status = 'missed',
           left_at = v_now,
           connection_state = 'closed'
      from public.calls c
     where cp.call_id = c.id
       and c.invitation_expires_at <= v_now
       and cp.participant_status in ('invited', 'ringing');

    get diagnostics v_count = row_count;

    insert into public.call_events (call_id, actor_id, event_type, event_key, metadata, created_at)
    select cp.call_id, null, 'participant_missed', gen_random_uuid(),
           jsonb_build_object('participant_id', cp.id), v_now
      from public.call_participants cp
      join public.calls c on c.id = cp.call_id
     where cp.participant_status = 'missed'
       and cp.left_at = v_now;

    update public.calls c
       set status = 'missed',
           ended_at = v_now,
           ended_reason = 'no_answer',
           updated_at = v_now
     where c.status in ('ringing', 'connecting')
       and c.invitation_expires_at <= v_now
       and not exists (
           select 1 from public.call_participants cp
           where cp.call_id = c.id
             and cp.user_id <> c.initiated_by
             and cp.participant_status in ('accepted', 'joined')
       );

    insert into public.call_events (call_id, actor_id, event_type, event_key, metadata, created_at)
    select c.id, null, 'call_missed', gen_random_uuid(),
           jsonb_build_object('reason', 'no_answer'), v_now
      from public.calls c
     where c.status = 'missed'
       and c.ended_at = v_now;

    update public.call_participants cp
       set participant_status = 'left',
           left_at = coalesce(cp.left_at, v_now),
           connection_state = 'closed'
      from public.calls c
     where cp.call_id = c.id
       and c.status = 'missed'
       and cp.user_id = c.initiated_by
       and cp.participant_status in ('accepted', 'joined');

    update public.calls c
       set status = 'failed',
           ended_at = v_now,
           ended_reason = 'network',
           updated_at = v_now
     where (
            (c.status = 'connecting'
             and c.answered_at <= v_now - interval '60 seconds'
             and (
                 (c.call_scope = 'direct' and (
                     select count(*) from public.call_participants cp
                     where cp.call_id = c.id and cp.connection_state = 'connected'
                 ) < 2)
                 or (c.call_scope = 'group' and not exists (
                     select 1 from public.call_participants cp
                     where cp.call_id = c.id and cp.connection_state = 'connected'
                 ))
             ))
            or (c.status = 'reconnecting'
                and c.updated_at <= v_now - interval '60 seconds')
       );

    update public.call_participants cp
       set participant_status = 'failed',
           left_at = coalesce(cp.left_at, v_now),
           connection_state = 'closed'
      from public.calls c
     where cp.call_id = c.id
       and c.status = 'failed'
       and cp.participant_status in ('accepted', 'joined');

    insert into public.call_events (call_id, actor_id, event_type, event_key, metadata, created_at)
    select c.id, null, 'call_failed', gen_random_uuid(),
           jsonb_build_object('reason', 'network_timeout'), v_now
      from public.calls c
     where c.status = 'failed'
       and c.ended_at = v_now;

    return v_count;
end;
$function$;

revoke all on function public.create_call(uuid, text, uuid, uuid[]) from public, anon;
revoke all on function public.transition_call(uuid, text, uuid, text) from public, anon;
revoke all on function public.set_call_media_state(uuid, boolean, boolean, uuid) from public, anon;
revoke all on function public.report_call_connection_state(uuid, text, uuid) from public, anon;
revoke all on function public.expire_stale_calls_service() from public, anon, authenticated;

grant execute on function public.create_call(uuid, text, uuid, uuid[]) to authenticated;
grant execute on function public.transition_call(uuid, text, uuid, text) to authenticated;
grant execute on function public.set_call_media_state(uuid, boolean, boolean, uuid) to authenticated;
grant execute on function public.report_call_connection_state(uuid, text, uuid) to authenticated;
grant execute on function public.expire_stale_calls_service() to service_role, postgres;

commit;
