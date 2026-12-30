-- Phase 4: server-side expiry and cascade cleanup for abandoned reservations.
-- Requires the attachment and durable cleanup-queue migrations to be applied first.
begin;

create index if not exists media_uploads_cancelled_cleanup_idx
    on public.media_uploads(updated_at, id)
    where upload_status = 'cancelled';

create or replace function private.enqueue_deleted_media_upload()
returns trigger
language plpgsql
security definer
set search_path = ''
as $function$
begin
    insert into public.media_object_cleanup_queue(
        bucket_id, object_path, uploader_id, message_id
    ) values (
        'chat-attachments', old.storage_path, old.uploader_id, old.message_id
    )
    on conflict (bucket_id, object_path) do nothing;

    if old.thumbnail_storage_path is not null then
        insert into public.media_object_cleanup_queue(
            bucket_id, object_path, uploader_id, message_id
        ) values (
            'chat-attachments', old.thumbnail_storage_path, old.uploader_id, old.message_id
        )
        on conflict (bucket_id, object_path) do nothing;
    end if;

    return old;
end;
$function$;

revoke all on function private.enqueue_deleted_media_upload() from public, anon, authenticated;

drop trigger if exists tapchat_enqueue_deleted_media_upload on public.media_uploads;
create trigger tapchat_enqueue_deleted_media_upload
before delete on public.media_uploads
for each row execute function private.enqueue_deleted_media_upload();

create or replace function public.expire_media_upload_reservations_service(p_limit integer default 50)
returns integer
language plpgsql
security definer
set search_path = ''
as $function$
declare
    v_upload public.media_uploads%rowtype;
    v_processed integer := 0;
begin
    if coalesce(auth.jwt() ->> 'role', '') <> 'service_role' then
        raise exception 'Service role required' using errcode = '42501';
    end if;
    if p_limit is null or p_limit not between 1 and 100 then
        raise exception 'Invalid reservation expiry batch size' using errcode = '22023';
    end if;

    for v_upload in
        select u.*
        from public.media_uploads u
        where (
            (u.upload_status = 'reserved' and u.expires_at <= now())
            or (u.upload_status = 'cancelled' and u.updated_at <= now() - interval '5 minutes')
        )
        order by u.expires_at, u.id
        for update skip locked
        limit p_limit
    loop
        insert into public.media_object_cleanup_queue(
            bucket_id, object_path, uploader_id, message_id
        ) values (
            'chat-attachments', v_upload.storage_path, v_upload.uploader_id, v_upload.message_id
        )
        on conflict (bucket_id, object_path) do nothing;

        if v_upload.thumbnail_storage_path is not null then
            insert into public.media_object_cleanup_queue(
                bucket_id, object_path, uploader_id, message_id
            ) values (
                'chat-attachments', v_upload.thumbnail_storage_path, v_upload.uploader_id, v_upload.message_id
            )
            on conflict (bucket_id, object_path) do nothing;
        end if;

        -- Move both expired reservations and aged cancellations out of the
        -- candidate set so the same rows cannot starve later cleanup batches.
        update public.media_uploads
        set upload_status = 'expired', updated_at = now(), expires_at = now()
        where id = v_upload.id
          and upload_status in ('reserved', 'cancelled');

        v_processed := v_processed + 1;
    end loop;

    return v_processed;
end;
$function$;

revoke all on function public.expire_media_upload_reservations_service(integer) from public, anon, authenticated;
grant execute on function public.expire_media_upload_reservations_service(integer) to service_role;

commit;
