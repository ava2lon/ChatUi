-- Durable audit trail for trusted media-object cleanup.
begin;

create table if not exists public.media_object_cleanup_audit (
    id bigint generated always as identity primary key,
    cleanup_id uuid not null,
    bucket_id text not null check (bucket_id = 'chat-attachments'),
    object_path text not null,
    uploader_id uuid not null,
    message_id uuid not null,
    outcome text not null check (outcome in ('deleted','retry_scheduled')),
    attempt_count integer not null check (attempt_count >= 1),
    error_code text,
    created_at timestamptz not null default now()
);

create index if not exists media_object_cleanup_audit_created_idx
    on public.media_object_cleanup_audit(created_at desc);
create index if not exists media_object_cleanup_audit_uploader_idx
    on public.media_object_cleanup_audit(uploader_id, created_at desc);

alter table public.media_object_cleanup_audit enable row level security;
revoke all on public.media_object_cleanup_audit from public, anon, authenticated, service_role;

create or replace function public.complete_media_object_cleanup_service(p_cleanup_id uuid)
returns boolean
language plpgsql
security definer
set search_path = ''
as $function$
declare
    v_job public.media_object_cleanup_queue%rowtype;
    v_deleted integer;
begin
    if coalesce(auth.jwt() ->> 'role', '') <> 'service_role' then
        raise exception 'Service role required' using errcode = '42501';
    end if;

    select * into v_job
    from public.media_object_cleanup_queue q
    where q.id = p_cleanup_id and q.lease_expires_at > now()
    for update;

    if not found then return false; end if;
    if exists (
        select 1 from storage.objects o
        where o.bucket_id = v_job.bucket_id and o.name = v_job.object_path
    ) then return false; end if;

    insert into public.media_object_cleanup_audit(
        cleanup_id, bucket_id, object_path, uploader_id, message_id,
        outcome, attempt_count
    ) values (
        v_job.id, v_job.bucket_id, v_job.object_path, v_job.uploader_id, v_job.message_id,
        'deleted', v_job.attempt_count
    );

    delete from public.media_object_cleanup_queue q where q.id = p_cleanup_id;
    get diagnostics v_deleted = row_count;
    return v_deleted = 1;
end;
$function$;

create or replace function public.retry_media_object_cleanup_service(
    p_cleanup_id uuid,
    p_error text default null
)
returns boolean
language plpgsql
security definer
set search_path = ''
as $function$
declare
    v_job public.media_object_cleanup_queue%rowtype;
    v_updated integer;
begin
    if coalesce(auth.jwt() ->> 'role', '') <> 'service_role' then
        raise exception 'Service role required' using errcode = '42501';
    end if;

    select * into v_job
    from public.media_object_cleanup_queue q
    where q.id = p_cleanup_id and q.lease_expires_at > now()
    for update;

    if not found then return false; end if;

    insert into public.media_object_cleanup_audit(
        cleanup_id, bucket_id, object_path, uploader_id, message_id,
        outcome, attempt_count, error_code
    ) values (
        v_job.id, v_job.bucket_id, v_job.object_path, v_job.uploader_id, v_job.message_id,
        'retry_scheduled', v_job.attempt_count,
        left(coalesce(p_error, 'storage_delete_failed'), 500)
    );

    update public.media_object_cleanup_queue q
    set lease_expires_at = null,
        available_at = now() + least(
            interval '6 hours',
            interval '30 seconds' * power(2::double precision, least(q.attempt_count, 10))
        ),
        last_error = left(coalesce(p_error, 'Storage deletion failed'), 500)
    where q.id = p_cleanup_id and q.lease_expires_at > now();
    get diagnostics v_updated = row_count;
    return v_updated = 1;
end;
$function$;

commit;
