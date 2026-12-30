-- Trusted server-side cleanup for objects whose uploader account no longer exists.
-- The Edge Function authenticates with the project's server key; no client role can
-- claim or acknowledge these jobs.
begin;

create or replace function public.claim_media_object_cleanup_service(p_limit integer default 25)
returns table(cleanup_id uuid, bucket_id text, object_path text, attempt_count integer)
language plpgsql
security definer
set search_path = ''
as $function$
begin
    if coalesce(auth.jwt() ->> 'role', '') <> 'service_role' then
        raise exception 'Service role required' using errcode = '42501';
    end if;
    if p_limit is null or p_limit not between 1 and 50 then
        raise exception 'Invalid cleanup batch size' using errcode = '22023';
    end if;

    return query
    with candidates as (
        select q.id
        from public.media_object_cleanup_queue q
        where q.available_at <= now()
          and (q.lease_expires_at is null or q.lease_expires_at <= now())
        order by q.created_at, q.id
        for update skip locked
        limit p_limit
    )
    update public.media_object_cleanup_queue q
    set lease_expires_at = now() + interval '10 minutes',
        attempt_count = q.attempt_count + 1,
        last_error = null
    from candidates c
    where q.id = c.id
    returning q.id, q.bucket_id, q.object_path, q.attempt_count;
end;
$function$;

create or replace function public.complete_media_object_cleanup_service(p_cleanup_id uuid)
returns boolean
language plpgsql
security definer
set search_path = ''
as $function$
declare
    v_bucket text;
    v_path text;
    v_deleted integer;
begin
    if coalesce(auth.jwt() ->> 'role', '') <> 'service_role' then
        raise exception 'Service role required' using errcode = '42501';
    end if;

    select q.bucket_id, q.object_path into v_bucket, v_path
    from public.media_object_cleanup_queue q
    where q.id = p_cleanup_id
      and q.lease_expires_at > now()
    for update;

    if v_path is null then return false; end if;
    if exists (
        select 1 from storage.objects o
        where o.bucket_id = v_bucket and o.name = v_path
    ) then return false; end if;

    delete from public.media_object_cleanup_queue q
    where q.id = p_cleanup_id;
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
    v_updated integer;
begin
    if coalesce(auth.jwt() ->> 'role', '') <> 'service_role' then
        raise exception 'Service role required' using errcode = '42501';
    end if;

    update public.media_object_cleanup_queue q
    set lease_expires_at = null,
        available_at = now() + least(
            interval '6 hours',
            interval '30 seconds' * power(2::double precision, least(q.attempt_count, 10))
        ),
        last_error = left(coalesce(p_error, 'Storage deletion failed'), 500)
    where q.id = p_cleanup_id
      and q.lease_expires_at > now();
    get diagnostics v_updated = row_count;
    return v_updated = 1;
end;
$function$;

revoke all on function public.claim_media_object_cleanup_service(integer) from public, anon, authenticated;
revoke all on function public.complete_media_object_cleanup_service(uuid) from public, anon, authenticated;
revoke all on function public.retry_media_object_cleanup_service(uuid, text) from public, anon, authenticated;
grant execute on function public.claim_media_object_cleanup_service(integer) to service_role;
grant execute on function public.complete_media_object_cleanup_service(uuid) to service_role;
grant execute on function public.retry_media_object_cleanup_service(uuid, text) to service_role;

commit;
