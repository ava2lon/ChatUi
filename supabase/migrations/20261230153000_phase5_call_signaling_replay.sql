begin;

create table public.call_devices (
    id uuid primary key default gen_random_uuid(),
    call_id uuid not null references public.calls(id) on delete cascade,
    user_id uuid not null references auth.users(id) on delete cascade,
    device_id uuid not null,
    last_sequence bigint not null default 0 check (last_sequence >= 0),
    expires_at timestamptz not null,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    unique (call_id, user_id, device_id)
);

create table public.call_signal_replay_guard (
    id uuid primary key default gen_random_uuid(),
    call_id uuid not null references public.calls(id) on delete cascade,
    event_id uuid not null,
    user_id uuid not null references auth.users(id) on delete cascade,
    device_id uuid not null,
    sequence bigint not null check (sequence > 0),
    event_type text not null check (event_type in (
        'sdp_offer', 'sdp_answer', 'ice_candidate', 'ice_restart'
    )),
    expires_at timestamptz not null,
    created_at timestamptz not null default now(),
    unique (call_id, event_id),
    unique (call_id, user_id, device_id, sequence)
);

create index call_devices_expiry_idx on public.call_devices(expires_at);
create index call_signal_replay_guard_expiry_idx on public.call_signal_replay_guard(expires_at);

alter table public.call_devices enable row level security;
alter table public.call_signal_replay_guard enable row level security;

revoke all on public.call_devices, public.call_signal_replay_guard from public, anon, authenticated;
grant all on public.call_devices, public.call_signal_replay_guard to service_role;

create or replace function public.allocate_call_signal_sequence_service(
    p_call_id uuid,
    p_user_id uuid,
    p_device_id uuid
)
returns bigint
language plpgsql
security invoker
set search_path = ''
as $function$
declare
    v_sequence bigint;
begin
    if p_call_id is null or p_user_id is null or p_device_id is null then
        raise exception 'Call, user and device identifiers are required' using errcode = '22023';
    end if;
    if not exists (
        select 1
        from public.calls c
        join public.call_participants cp on cp.call_id = c.id
        where c.id = p_call_id
          and c.status in ('connecting', 'connected', 'reconnecting')
          and cp.user_id = p_user_id
          and cp.participant_status in ('accepted', 'joined')
    ) then
        raise exception 'Active call participant required' using errcode = '42501';
    end if;

    insert into public.call_devices(call_id, user_id, device_id, last_sequence, expires_at)
    values (p_call_id, p_user_id, p_device_id, 1, now() + interval '15 minutes')
    on conflict (call_id, user_id, device_id)
    do update set
        last_sequence = public.call_devices.last_sequence + 1,
        expires_at = excluded.expires_at,
        updated_at = now()
    returning last_sequence into v_sequence;

    return v_sequence;
end;
$function$;

create or replace function public.authorize_call_signal_service(
    p_call_id uuid,
    p_event_id uuid,
    p_user_id uuid,
    p_device_id uuid,
    p_sequence bigint,
    p_event_type text
)
returns boolean
language plpgsql
security invoker
set search_path = ''
as $function$
declare
    v_now timestamptz := now();
    v_inserted integer;
begin
    if p_event_id is null or p_sequence is null or p_sequence <= 0
       or p_event_type not in ('sdp_offer', 'sdp_answer', 'ice_candidate', 'ice_restart') then
        raise exception 'Invalid signaling event' using errcode = '22023';
    end if;
    if not exists (
        select 1
        from public.calls c
        join public.call_participants cp on cp.call_id = c.id
        where c.id = p_call_id
          and c.status in ('connecting', 'connected', 'reconnecting')
          and cp.user_id = p_user_id
          and cp.participant_status in ('accepted', 'joined')
    ) then
        raise exception 'Active call participant required' using errcode = '42501';
    end if;
    if not exists (
        select 1 from public.call_devices d
        where d.call_id = p_call_id
          and d.user_id = p_user_id
          and d.device_id = p_device_id
          and d.last_sequence = p_sequence
          and d.expires_at > v_now
    ) then
        raise exception 'Stale or unallocated signaling sequence' using errcode = '40001';
    end if;

    insert into public.call_signal_replay_guard(
        call_id, event_id, user_id, device_id, sequence, event_type, expires_at, created_at
    )
    values (
        p_call_id, p_event_id, p_user_id, p_device_id, p_sequence,
        p_event_type, v_now + interval '2 minutes', v_now
    )
    on conflict do nothing;

    get diagnostics v_inserted = row_count;
    if v_inserted <> 1 then
        raise exception 'Duplicate signaling event' using errcode = '23505';
    end if;

    return true;
end;
$function$;

create or replace function public.cleanup_expired_call_signals_service()
returns integer
language plpgsql
security invoker
set search_path = ''
as $function$
declare
    v_deleted integer := 0;
    v_rows integer := 0;
begin
    delete from public.call_signal_replay_guard where expires_at <= now();
    get diagnostics v_rows = row_count;
    v_deleted := v_deleted + v_rows;

    delete from public.call_devices where expires_at <= now();
    get diagnostics v_rows = row_count;
    v_deleted := v_deleted + v_rows;

    return v_deleted;
end;
$function$;

revoke all on function public.allocate_call_signal_sequence_service(uuid, uuid, uuid) from public, anon, authenticated;
revoke all on function public.authorize_call_signal_service(uuid, uuid, uuid, uuid, bigint, text) from public, anon, authenticated;
revoke all on function public.cleanup_expired_call_signals_service() from public, anon, authenticated;
grant execute on function public.allocate_call_signal_sequence_service(uuid, uuid, uuid) to service_role, postgres;
grant execute on function public.authorize_call_signal_service(uuid, uuid, uuid, uuid, bigint, text) to service_role, postgres;
grant execute on function public.cleanup_expired_call_signals_service() to service_role, postgres;

commit;
