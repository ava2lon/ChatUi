begin;

create table public.calls (
    id uuid primary key default gen_random_uuid(),
    conversation_id uuid null references public.conversations(id) on delete set null,
    call_type text not null check (call_type in ('voice', 'video')),
    call_scope text not null check (call_scope in ('direct', 'group')),
    initiated_by uuid not null references auth.users(id) on delete cascade,
    status text not null check (status in (
        'initiating', 'ringing', 'connecting', 'connected', 'reconnecting',
        'ended', 'rejected', 'missed', 'failed', 'cancelled'
    )),
    started_at timestamptz,
    answered_at timestamptz,
    ended_at timestamptz,
    ended_reason text check (ended_reason is null or ended_reason in (
        'hangup', 'declined', 'no_answer', 'busy', 'network',
        'permission_denied', 'server_error', 'participant_removed',
        'privacy_restriction', 'unknown'
    )),
    idempotency_key uuid not null,
    invitation_expires_at timestamptz,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    unique (initiated_by, idempotency_key),
    check (ended_at is null or status in ('ended', 'rejected', 'missed', 'failed', 'cancelled'))
);

create table public.call_participants (
    id uuid primary key default gen_random_uuid(),
    call_id uuid not null references public.calls(id) on delete cascade,
    user_id uuid not null references auth.users(id) on delete cascade,
    participant_status text not null check (participant_status in (
        'invited', 'ringing', 'accepted', 'joined', 'left',
        'rejected', 'missed', 'failed', 'removed', 'cancelled'
    )),
    joined_at timestamptz,
    left_at timestamptz,
    audio_enabled boolean not null default true,
    video_enabled boolean not null default false,
    connection_state text not null default 'new' check (connection_state in (
        'new', 'connecting', 'connected', 'disconnected', 'failed', 'closed'
    )),
    created_at timestamptz not null default now(),
    unique (call_id, user_id),
    check (left_at is null or participant_status in (
        'left', 'rejected', 'missed', 'failed', 'removed', 'cancelled'
    ))
);

create table public.call_events (
    id uuid primary key default gen_random_uuid(),
    call_id uuid not null references public.calls(id) on delete cascade,
    actor_id uuid references auth.users(id) on delete set null,
    event_type text not null check (event_type in (
        'call_created', 'call_accepted', 'call_rejected', 'call_cancelled',
        'call_ended', 'call_missed', 'call_failed', 'call_connected', 'call_reconnecting', 'call_reconnected', 'participant_joined',
        'participant_left', 'participant_missed', 'media_state_changed',
        'connection_state_changed'
    )),
    event_key uuid not null,
    metadata jsonb not null default '{}'::jsonb,
    created_at timestamptz not null default now(),
    unique (call_id, event_key),
    check (
        jsonb_typeof(metadata) = 'object'
        and pg_column_size(metadata) <= 8192
        and not (metadata ?| array['sdp', 'ice', 'candidate', 'offer', 'answer'])
    )
);

create index calls_conversation_created_idx
    on public.calls(conversation_id, created_at desc);
create index calls_status_expiry_idx
    on public.calls(status, invitation_expires_at)
    where status in ('ringing', 'connecting');
create index calls_initiator_created_idx
    on public.calls(initiated_by, created_at desc);
create index call_participants_user_status_idx
    on public.call_participants(user_id, participant_status, created_at desc);
create index call_participants_call_status_idx
    on public.call_participants(call_id, participant_status);
create index call_events_call_created_idx
    on public.call_events(call_id, created_at desc);

alter table public.calls enable row level security;
alter table public.call_participants enable row level security;
alter table public.call_events enable row level security;

create or replace function private.is_call_participant(p_call_id uuid)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select exists (
        select 1
        from public.call_participants cp
        where cp.call_id = p_call_id
          and cp.user_id = (select auth.uid())
    );
$function$;

create or replace function private.is_active_call_participant(p_call_id uuid)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select exists (
        select 1
        from public.call_participants cp
        join public.calls c on c.id = cp.call_id
        where cp.call_id = p_call_id
          and cp.user_id = (select auth.uid())
          and cp.participant_status in ('invited', 'ringing', 'accepted', 'joined')
          and c.status in ('initiating', 'ringing', 'connecting', 'connected', 'reconnecting')
    );
$function$;

revoke all on function private.is_call_participant(uuid) from public, anon;
revoke all on function private.is_active_call_participant(uuid) from public, anon;
grant usage on schema private to authenticated;
grant execute on function private.is_call_participant(uuid) to authenticated;
grant execute on function private.is_active_call_participant(uuid) to authenticated;

create policy "Call participants can read their calls"
    on public.calls for select to authenticated
    using (private.is_call_participant(id));

create policy "Call participants can read participant states"
    on public.call_participants for select to authenticated
    using (private.is_call_participant(call_id));

create policy "Call participants can read lifecycle events"
    on public.call_events for select to authenticated
    using (private.is_active_call_participant(call_id));

revoke all on public.calls from anon, authenticated;
revoke all on public.call_participants from anon, authenticated;
revoke all on public.call_events from anon, authenticated;
grant select on public.calls, public.call_participants, public.call_events to authenticated;
grant all on public.calls, public.call_participants, public.call_events to service_role;

create policy "TapChat participants receive private call signals"
    on realtime.messages for select to authenticated
    using (
        realtime.messages."extension" = 'broadcast'
        and split_part(realtime.topic(), ':', 1) = 'call'
        and array_length(string_to_array(realtime.topic(), ':'), 1) = 2
        and case
            when split_part(realtime.topic(), ':', 2) ~* '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}

create policy "TapChat users receive their private call invitations"
    on realtime.messages for select to authenticated
    using (
        realtime.messages."extension" = 'broadcast'
        and split_part(realtime.topic(), ':', 1) = 'user'
        and split_part(realtime.topic(), ':', 2) = (select auth.uid())::text
        and split_part(realtime.topic(), ':', 3) = 'calls'
    );

commit;

            then private.is_active_call_participant(split_part(realtime.topic(), ':', 2)::uuid)
            else false
        end
    );

create policy "TapChat users receive their private call invitations"
    on realtime.messages for select to authenticated
    using (
        realtime.messages."extension" = 'broadcast'
        and split_part(realtime.topic(), ':', 1) = 'user'
        and split_part(realtime.topic(), ':', 2) = (select auth.uid())::text
        and split_part(realtime.topic(), ':', 3) = 'calls'
    );

commit;
