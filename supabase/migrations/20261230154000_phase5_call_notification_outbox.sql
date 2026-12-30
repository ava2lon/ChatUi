begin;

create extension if not exists pg_net;

create table public.call_notification_outbox (
    id uuid primary key default gen_random_uuid(),
    call_id uuid not null references public.calls(id) on delete cascade,
    user_id uuid not null references auth.users(id) on delete cascade,
    notification_type text not null check (notification_type in ('incoming_call', 'missed_call')),
    status text not null default 'pending' check (status in ('pending', 'processing', 'sent', 'failed')),
    attempt_count integer not null default 0 check (attempt_count >= 0),
    available_at timestamptz not null default now(),
    lease_expires_at timestamptz,
    last_error text,
    created_at timestamptz not null default now(),
    sent_at timestamptz,
    unique (call_id, user_id, notification_type)
);

create index call_notification_outbox_claim_idx
    on public.call_notification_outbox(status, available_at, created_at);

alter table public.call_notification_outbox enable row level security;
revoke all on public.call_notification_outbox from public, anon, authenticated;
grant all on public.call_notification_outbox to service_role, postgres;

create or replace function public.enqueue_call_notifications_service(
    p_call_id uuid,
    p_notification_type text
)
returns integer
language plpgsql
security invoker
set search_path = ''
as $function$
declare
    v_count integer := 0;
begin
    if p_notification_type is null or p_notification_type not in ('incoming_call', 'missed_call') then
        raise exception 'Unsupported call notification type' using errcode = '22023';
    end if;

    if p_notification_type = 'incoming_call' then
        insert into public.call_notification_outbox(call_id, user_id, notification_type)
        select cp.call_id, cp.user_id, 'incoming_call'
          from public.call_participants cp
          join public.calls c on c.id = cp.call_id
         where cp.call_id = p_call_id
           and cp.user_id <> c.initiated_by
           and cp.participant_status in ('invited', 'ringing')
        on conflict (call_id, user_id, notification_type) do nothing;
    else
        insert into public.call_notification_outbox(call_id, user_id, notification_type)
        select cp.call_id, cp.user_id, 'missed_call'
          from public.call_participants cp
         where cp.call_id = p_call_id
           and cp.participant_status = 'missed'
        on conflict (call_id, user_id, notification_type) do nothing;
    end if;

    get diagnostics v_count = row_count;
    return v_count;
end;
$function$;

create or replace function public.claim_call_notifications_service(p_limit integer default 25)
returns table (
    id uuid,
    call_id uuid,
    user_id uuid,
    notification_type text,
    attempt_count integer
)
language plpgsql
security invoker
set search_path = ''
as $function$
begin
    if p_limit is null or p_limit < 1 or p_limit > 100 then
        raise exception 'Invalid notification claim limit' using errcode = '22023';
    end if;

    update public.call_notification_outbox o
       set status = 'failed',
           lease_expires_at = null,
           last_error = coalesce(o.last_error, 'delivery_attempt_limit_reached')
     where o.status = 'processing'
       and o.lease_expires_at <= now()
       and o.attempt_count >= 5;

    return query
    with candidates as (
        select o.id
          from public.call_notification_outbox o
         where o.attempt_count < 5
           and (
               (o.status = 'pending' and o.available_at <= now())
               or (o.status = 'processing' and o.lease_expires_at <= now())
           )
         order by o.created_at
         for update skip locked
         limit p_limit
    )
    update public.call_notification_outbox o
       set status = 'processing',
           attempt_count = o.attempt_count + 1,
           lease_expires_at = now() + interval '90 seconds'
      from candidates c
     where o.id = c.id
    returning o.id, o.call_id, o.user_id, o.notification_type, o.attempt_count;
end;
$function$;

create or replace function public.complete_call_notification_service(p_id uuid)
returns boolean
language plpgsql
security invoker
set search_path = ''
as $function$
declare
    v_count integer;
begin
    update public.call_notification_outbox
       set status = 'sent',
           sent_at = now(),
           lease_expires_at = null,
           last_error = null
     where id = p_id
       and status = 'processing';
    get diagnostics v_count = row_count;
    return v_count = 1;
end;
$function$;

create or replace function public.retry_call_notification_service(p_id uuid, p_error text)
returns boolean
language plpgsql
security invoker
set search_path = ''
as $function$
declare
    v_count integer;
begin
    update public.call_notification_outbox
       set status = case when attempt_count >= 5 then 'failed' else 'pending' end,
           available_at = now() + make_interval(
               secs => least(300, (15 * power(2, greatest(attempt_count - 1, 0)))::integer)
           ),
           lease_expires_at = null,
           last_error = left(coalesce(p_error, 'delivery_failed'), 400)
     where id = p_id
       and status = 'processing';
    get diagnostics v_count = row_count;
    return v_count = 1;
end;
$function$;

create or replace function private.enqueue_missed_call_notification_outbox()
returns trigger
language plpgsql
security definer
set search_path = ''
as $function$
begin
    if new.event_type in ('call_missed', 'participant_missed') then
        perform public.enqueue_call_notifications_service(new.call_id, 'missed_call');
    end if;
    return new;
end;
$function$;

create trigger enqueue_missed_call_notifications
after insert on public.call_events
for each row
when (new.event_type in ('call_missed', 'participant_missed'))
execute function private.enqueue_missed_call_notification_outbox();

do $secret$
begin
    if not exists (
        select 1 from vault.decrypted_secrets
        where name = 'tapchat_call_maintenance_secret'
    ) then
        perform vault.create_secret(
            encode(extensions.gen_random_bytes(32), 'hex'),
            'tapchat_call_maintenance_secret',
            'Authenticates the scheduled TapChat call notification maintenance worker.'
        );
    end if;
end;
$secret$;

create or replace function public.verify_call_maintenance_cron_secret(p_secret text)
returns boolean
language plpgsql
security definer
set search_path = ''
as $function$
declare
    v_expected text;
begin
    if coalesce(auth.jwt() ->> 'role', '') <> 'service_role' then
        raise exception 'Service role required' using errcode = '42501';
    end if;

    select decrypted_secret
      into v_expected
      from vault.decrypted_secrets
     where name = 'tapchat_call_maintenance_secret';

    if v_expected is null
       or p_secret is null
       or length(p_secret) <> length(v_expected) then
        return false;
    end if;

    return extensions.digest(convert_to(p_secret, 'UTF8'), 'sha256')
        = extensions.digest(convert_to(v_expected, 'UTF8'), 'sha256');
end;
$function$;

create or replace function public.invoke_call_maintenance_cron()
returns bigint
language plpgsql
security definer
set search_path = ''
as $function$
declare
    v_secret text;
    v_supabase_url text;
    v_request_id bigint;
begin
    select decrypted_secret
      into v_secret
      from vault.decrypted_secrets
     where name = 'tapchat_call_maintenance_secret';

    v_supabase_url := current_setting('app.settings.supabase_url', true);
    if v_secret is null or v_supabase_url is null then
        raise exception 'Call maintenance cron is not configured';
    end if;

    select net.http_post(
        url := rtrim(v_supabase_url, '/') || '/functions/v1/tapchat-call-maintenance',
        body := '{}'::jsonb,
        headers := jsonb_build_object(
            'content-type', 'application/json',
            'x-tapchat-call-maintenance-secret', v_secret
        ),
        timeout_milliseconds := 10000
    ) into v_request_id;

    return v_request_id;
end;
$function$;

do $schedule$
begin
    if not exists (
        select 1 from cron.job
        where jobname = 'tapchat-call-maintenance-every-minute'
    ) then
        perform cron.schedule(
            'tapchat-call-maintenance-every-minute',
            '* * * * *',
            'select public.invoke_call_maintenance_cron();'
        );
    end if;
end;
$schedule$;

revoke all on function public.enqueue_call_notifications_service(uuid, text) from public, anon, authenticated;
revoke all on function public.claim_call_notifications_service(integer) from public, anon, authenticated;
revoke all on function public.complete_call_notification_service(uuid) from public, anon, authenticated;
revoke all on function public.retry_call_notification_service(uuid, text) from public, anon, authenticated;
revoke all on function public.verify_call_maintenance_cron_secret(text) from public, anon, authenticated;
revoke all on function public.invoke_call_maintenance_cron() from public, anon, authenticated;

grant execute on function public.enqueue_call_notifications_service(uuid, text) to service_role, postgres;
grant execute on function public.claim_call_notifications_service(integer) to service_role, postgres;
grant execute on function public.complete_call_notification_service(uuid) to service_role, postgres;
grant execute on function public.retry_call_notification_service(uuid, text) to service_role, postgres;
grant execute on function public.verify_call_maintenance_cron_secret(text) to service_role;
grant execute on function public.invoke_call_maintenance_cron() to postgres;

commit;
