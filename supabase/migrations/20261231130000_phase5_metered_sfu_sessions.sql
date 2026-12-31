begin;

create table public.call_sfu_sessions (
    id uuid primary key default gen_random_uuid(),
    call_id uuid not null,
    user_id uuid not null,
    device_id uuid not null,
    provider_session_id text not null unique,
    session_state text not null default 'active'
        check (session_state in ('active', 'closed', 'failed')),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    foreign key (call_id, user_id)
        references public.call_participants(call_id, user_id)
        on delete cascade
);

create index call_sfu_sessions_call_state_idx
    on public.call_sfu_sessions(call_id, session_state, created_at);
create index call_sfu_sessions_owner_idx
    on public.call_sfu_sessions(call_id, user_id, device_id, session_state);

create unique index call_sfu_sessions_one_active_device_idx
    on public.call_sfu_sessions(call_id, user_id, device_id)
    where session_state = 'active';

alter table public.call_sfu_sessions enable row level security;

-- Provider session IDs are sensitive routing metadata. Only trusted Edge
-- Functions using the service role may read or mutate this mapping.
revoke all on public.call_sfu_sessions from public, anon, authenticated;
grant all on public.call_sfu_sessions to service_role;

commit;
