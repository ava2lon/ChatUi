-- Phase 4: enqueue media when attachment metadata is physically cascaded.
-- Covers hard message deletion, conversation deletion, and auth-user cascades.
-- Queue records intentionally outlive their source rows.
begin;

create or replace function private.enqueue_deleted_attachment_media()
returns trigger
language plpgsql
security definer
set search_path = ''
as $function$
begin
    insert into public.media_object_cleanup_queue(
        bucket_id, object_path, uploader_id, message_id
    )
    values ('chat-attachments', old.storage_path, old.uploader_id, old.message_id)
    on conflict (bucket_id, object_path) do nothing;

    if old.thumbnail_storage_path is not null then
        insert into public.media_object_cleanup_queue(
            bucket_id, object_path, uploader_id, message_id
        )
        values ('chat-attachments', old.thumbnail_storage_path, old.uploader_id, old.message_id)
        on conflict (bucket_id, object_path) do nothing;
    end if;

    return old;
end;
$function$;

revoke all on function private.enqueue_deleted_attachment_media() from public, anon, authenticated;

drop trigger if exists tapchat_enqueue_deleted_attachment_media on public.message_attachments;
create trigger tapchat_enqueue_deleted_attachment_media
before delete on public.message_attachments
for each row execute function private.enqueue_deleted_attachment_media();

commit;
