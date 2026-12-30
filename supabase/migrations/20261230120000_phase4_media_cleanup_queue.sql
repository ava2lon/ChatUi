-- Phase 4: durable, uploader-scoped cleanup for finalized media objects.
-- This migration only defines server-side authorization and queueing. It is not
-- applied automatically to the production Supabase project.
begin;

create table if not exists public.media_object_cleanup_queue (
    id uuid primary key default gen_random_uuid(),
    bucket_id text not null check (bucket_id = 'chat-attachments'),
    object_path text not null,
    uploader_id uuid not null,
    message_id uuid not null,
    created_at timestamptz not null default now(),
    available_at timestamptz not null default now(),
    lease_expires_at timestamptz,
    attempt_count integer not null default 0 check (attempt_count >= 0),
    last_error text,
    unique (bucket_id, object_path)
);

create index if not exists media_object_cleanup_claim_idx
    on public.media_object_cleanup_queue(uploader_id, available_at, created_at)
    where lease_expires_at is null;

alter table public.media_object_cleanup_queue enable row level security;
revoke all on public.media_object_cleanup_queue from public, anon, authenticated;

-- Called only by the message soft-delete transition. Attachment paths are read
-- from the authoritative registration table, never supplied by an Android client.
create or replace function private.enqueue_deleted_message_media()
returns trigger
language plpgsql
security definer
set search_path = ''
as $function$
begin
    if old.deleted_at is null and new.deleted_at is not null then
        insert into public.media_object_cleanup_queue(
            bucket_id, object_path, uploader_id, message_id
        )
        select 'chat-attachments', a.storage_path, a.uploader_id, a.message_id
        from public.message_attachments a
        where a.message_id = new.id
        on conflict (bucket_id, object_path) do nothing;

        insert into public.media_object_cleanup_queue(
            bucket_id, object_path, uploader_id, message_id
        )
        select 'chat-attachments', a.thumbnail_storage_path, a.uploader_id, a.message_id
        from public.message_attachments a
        where a.message_id = new.id
          and a.thumbnail_storage_path is not null
        on conflict (bucket_id, object_path) do nothing;
    end if;
    return new;
end;
$function$;
revoke all on function private.enqueue_deleted_message_media() from public, anon, authenticated;

drop trigger if exists tapchat_enqueue_deleted_message_media on public.messages;
create trigger tapchat_enqueue_deleted_message_media
after update of deleted_at on public.messages
for each row execute function private.enqueue_deleted_message_media();

-- Claim a bounded batch belonging to the authenticated uploader. A lease makes
-- claims recoverable after process death; SKIP LOCKED avoids duplicate claims
-- across concurrent devices for the same account.
create or replace function public.claim_media_object_cleanup(p_limit integer default 20)
returns table(cleanup_id uuid, bucket_id text, object_path text, attempt_count integer)
language plpgsql
security definer
set search_path = ''
as $function$
begin
    if auth.uid() is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    if p_limit is null or p_limit not between 1 and 50 then
        raise exception 'Invalid cleanup batch size' using errcode = '22023';
    end if;

    return query
    with candidates as (
        select q.id
        from public.media_object_cleanup_queue q
        where q.uploader_id = auth.uid()
          and q.available_at <= now()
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

-- Acknowledge only a queue row owned by this user. Clients call this only after
-- Storage.remove succeeds or the object is confirmed absent. Failures use the
-- retry RPC and never discard the durable queue item.
create or replace function public.complete_media_object_cleanup(p_cleanup_id uuid)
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
    if auth.uid() is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;

    -- Completion is acknowledged only after Storage confirms that the exact
    -- queued object no longer exists. This also safely handles Storage DELETE
    -- returning a not-found error after an earlier successful deletion.
    select q.bucket_id, q.object_path into v_bucket, v_path
    from public.media_object_cleanup_queue q
    where q.id = p_cleanup_id
      and q.uploader_id = auth.uid()
      and q.lease_expires_at > now()
    for update;

    if v_path is null then
        return false;
    end if;

    if exists (
        select 1 from storage.objects o
        where o.bucket_id = v_bucket and o.name = v_path
    ) then
        return false;
    end if;

    delete from public.media_object_cleanup_queue q
    where q.id = p_cleanup_id and q.uploader_id = auth.uid();
    get diagnostics v_deleted = row_count;
    return v_deleted = 1;
end;
$function$;

create or replace function public.retry_media_object_cleanup(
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
    if auth.uid() is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    update public.media_object_cleanup_queue q
    set lease_expires_at = null,
        available_at = now() + least(
            interval '6 hours',
            interval '30 seconds' * power(2::double precision, least(q.attempt_count, 10))
        ),
        last_error = left(coalesce(p_error, 'Storage deletion failed'), 500)
    where q.id = p_cleanup_id
      and q.uploader_id = auth.uid()
      and q.lease_expires_at > now();
    get diagnostics v_updated = row_count;
    return v_updated = 1;
end;
$function$;

create or replace function private.can_delete_queued_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1
        from public.media_object_cleanup_queue q
        where q.bucket_id = 'chat-attachments'
          and q.object_path = p_path
          and q.uploader_id = auth.uid()
          and q.lease_expires_at > now()
    );
$function$;

revoke all on function private.can_delete_queued_chat_attachment_path(text) from public, anon;
grant execute on function private.can_delete_queued_chat_attachment_path(text) to authenticated;

revoke all on function public.claim_media_object_cleanup(integer) from public, anon;
revoke all on function public.complete_media_object_cleanup(uuid) from public, anon;
revoke all on function public.retry_media_object_cleanup(uuid, text) from public, anon;
grant execute on function public.claim_media_object_cleanup(integer) to authenticated;
grant execute on function public.complete_media_object_cleanup(uuid) to authenticated;
grant execute on function public.retry_media_object_cleanup(uuid, text) to authenticated;

-- Preserve cancelled-upload cleanup while permitting deletion of finalized
-- objects only when the uploader holds a live lease for the exact queued path.
drop policy if exists "TapChat owners delete cancelled uploads" on storage.objects;
create policy "TapChat owners delete cancelled or queued media"
on storage.objects for delete to authenticated
using (
    bucket_id = 'chat-attachments'
    and (
        private.can_delete_chat_attachment_path(name)
        or private.can_delete_queued_chat_attachment_path(name)
    )
);

commit;
