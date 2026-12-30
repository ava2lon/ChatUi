-- Phase 4 media metadata and upload authorization.
-- Reuses the existing private chat-attachments bucket. No service-role access is granted to clients.
begin;

alter table public.messages
    drop constraint if exists messages_message_type_check;
alter table public.messages
    add constraint messages_message_type_check
    check (message_type = any (array['text','image','video','audio','voice','document','system']));

create table if not exists public.message_attachments (
    id uuid primary key,
    message_id uuid not null references public.messages(id) on delete cascade,
    conversation_id uuid not null references public.conversations(id) on delete cascade,
    uploader_id uuid not null references auth.users(id) on delete cascade,
    attachment_type text not null check (attachment_type in ('IMAGE','VIDEO','AUDIO','VOICE','DOCUMENT')),
    storage_path text not null unique,
    original_filename text not null check (
        length(original_filename) between 1 and 255
        and position('/' in original_filename) = 0
        and position(chr(92) in original_filename) = 0
        and original_filename !~ '[[:cntrl:]]'
    ),
    mime_type text not null check (mime_type in (
        'image/jpeg','image/png','image/webp','image/gif',
        'video/mp4','video/quicktime','video/webm',
        'audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm',
        'application/pdf','text/plain','application/msword',
        'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
        'application/vnd.ms-excel',
        'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
        'application/vnd.ms-powerpoint',
        'application/vnd.openxmlformats-officedocument.presentationml.presentation',
        'application/zip'
    )),
    file_size_bytes bigint not null check (file_size_bytes between 1 and 52428800),
    width integer check (width is null or width between 1 and 50000),
    height integer check (height is null or height between 1 and 50000),
    duration_ms bigint check (duration_ms is null or duration_ms between 0 and 86400000),
    thumbnail_storage_path text,
    checksum_sha256 text check (checksum_sha256 is null or checksum_sha256 ~ '^[0-9a-f]{64}$'),
    encryption_metadata jsonb,
    created_at timestamptz not null default now(),
    constraint message_attachments_dimensions_pair check ((width is null) = (height is null)),
    constraint message_attachments_path_format check (
        storage_path ~* '^[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}\.(jpg|png|webp|gif|mp4|mov|webm|mp3|m4a|aac|ogg|wav|weba|pdf|txt|doc|docx|xls|xlsx|ppt|pptx|zip)$'
    ),
    constraint message_attachments_thumbnail_path_format check (
        thumbnail_storage_path is null
        or thumbnail_storage_path ~* '^[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}\.(jpg|png|webp|gif)$'
    )
);

create index if not exists message_attachments_message_created_idx
    on public.message_attachments(message_id, created_at, id);
create index if not exists message_attachments_conversation_created_idx
    on public.message_attachments(conversation_id, created_at desc);
create index if not exists message_attachments_uploader_idx
    on public.message_attachments(uploader_id, created_at desc);

create table if not exists public.media_uploads (
    id uuid primary key,
    uploader_id uuid not null references auth.users(id) on delete cascade,
    conversation_id uuid not null references public.conversations(id) on delete cascade,
    message_id uuid not null,
    attachment_id uuid not null unique,
    attachment_type text not null check (attachment_type in ('IMAGE','VIDEO','AUDIO','VOICE','DOCUMENT')),
    storage_path text not null unique,
    original_filename text not null check (
        length(original_filename) between 1 and 255
        and position('/' in original_filename) = 0
        and position(chr(92) in original_filename) = 0
        and original_filename !~ '[[:cntrl:]]'
    ),
    mime_type text not null,
    file_size_bytes bigint not null check (file_size_bytes between 1 and 52428800),
    width integer check (width is null or width between 1 and 50000),
    height integer check (height is null or height between 1 and 50000),
    duration_ms bigint check (duration_ms is null or duration_ms between 0 and 86400000),
    checksum_sha256 text check (checksum_sha256 is null or checksum_sha256 ~ '^[0-9a-f]{64} text not null default 'reserved' check (upload_status in ('reserved','finalized','cancelled','expired')),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    expires_at timestamptz not null default (now() + interval '24 hours'),
    constraint media_uploads_dimensions_pair check ((width is null) = (height is null)),
    constraint media_uploads_path_format check (
        storage_path ~* '^[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}\.(jpg|png|webp|gif|mp4|mov|webm|mp3|m4a|aac|ogg|wav|weba|pdf|txt|doc|docx|xls|xlsx|ppt|pptx|zip)$'
    )
);
create index if not exists media_uploads_expiry_idx
    on public.media_uploads(expires_at) where upload_status = 'reserved';
create index if not exists media_uploads_conversation_idx
    on public.media_uploads(conversation_id, created_at desc);

alter table public.message_attachments enable row level security;
alter table public.media_uploads enable row level security;
revoke all on public.message_attachments from public, anon, authenticated;
revoke all on public.media_uploads from public, anon, authenticated;
grant select on public.message_attachments to authenticated;

drop policy if exists "Active members can read message attachments" on public.message_attachments;
create policy "Active members can read message attachments"
on public.message_attachments for select to authenticated
using (
    private.is_active_conversation_member(conversation_id)
    and exists (
        select 1 from public.messages m
        where m.id = message_id
          and m.conversation_id = message_attachments.conversation_id
          and m.deleted_at is null
    )
    and not exists (
        select 1 from public.message_user_deletions d
        where d.message_id = message_attachments.message_id
          and d.user_id = (select auth.uid())
    )
);

create or replace function private.can_upload_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1
        from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status = 'reserved'
          and u.expires_at > now()
          and private.is_active_conversation_member(u.conversation_id)
    );
$function$;

create or replace function private.can_read_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1
        from public.message_attachments a
        join public.messages m on m.id = a.message_id and m.conversation_id = a.conversation_id
        where (a.storage_path = p_path or a.thumbnail_storage_path = p_path)
          and m.deleted_at is null
          and private.is_active_conversation_member(a.conversation_id)
          and not exists (
              select 1 from public.message_user_deletions d
              where d.message_id = a.message_id and d.user_id = auth.uid()
          )
    ) or exists (
        select 1 from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status in ('reserved','cancelled')
    );
$function$;
revoke all on function private.can_upload_chat_attachment_path(text) from public, anon;
revoke all on function private.can_read_chat_attachment_path(text) from public, anon;
create or replace function private.can_delete_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1 from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status = 'cancelled'
    );
$function$;
revoke all on function private.can_delete_chat_attachment_path(text) from public, anon;
grant execute on function private.can_upload_chat_attachment_path(text) to authenticated;
grant execute on function private.can_read_chat_attachment_path(text) to authenticated;
grant execute on function private.can_delete_chat_attachment_path(text) to authenticated;

create or replace function public.create_media_upload(
    p_operation_id uuid,
    p_conversation_id uuid,
    p_message_id uuid,
    p_attachment_id uuid,
    p_attachment_type text,
    p_original_filename text,
    p_mime_type text,
    p_file_size_bytes bigint,
    p_width integer,
    p_height integer,
    p_duration_ms bigint,
    p_checksum_sha256 text
)
returns table(attachment_id uuid, storage_path text, expires_at timestamptz)
language plpgsql
security definer
set search_path = ''
as $function$
declare
    v_user uuid := auth.uid();
    v_path text;
    v_extension text;
    v_existing public.media_uploads%rowtype;
    v_expires timestamptz;
    v_mime_allowed boolean;
begin
    if v_user is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    if p_operation_id is null or p_conversation_id is null or p_message_id is null or p_attachment_id is null then
        raise exception 'Invalid media upload identifiers' using errcode = '22023';
    end if;
    if not private.is_active_conversation_member(p_conversation_id) then
        raise exception 'Conversation not found' using errcode = 'P0001';
    end if;
    if p_attachment_type not in ('IMAGE','VIDEO','AUDIO','VOICE','DOCUMENT')
       or p_file_size_bytes not between 1 and 52428800
       or p_original_filename is null
       or length(p_original_filename) not between 1 and 255
       or position('/' in p_original_filename) > 0
       or position(chr(92) in p_original_filename) > 0
       or p_original_filename ~ '[[:cntrl:]]'
       or (p_width is null) <> (p_height is null)
       or (p_width is not null and p_width not between 1 and 50000)
       or (p_height is not null and p_height not between 1 and 50000)
       or (p_duration_ms is not null and p_duration_ms not between 0 and 86400000)
       or (p_checksum_sha256 is not null and p_checksum_sha256 !~ '^[0-9a-f]{64}$') then
        raise exception 'Invalid attachment metadata' using errcode = '22023';
    end if;

    v_mime_allowed := case p_attachment_type
        when 'IMAGE' then p_mime_type in ('image/jpeg','image/png','image/webp','image/gif')
        when 'VIDEO' then p_mime_type in ('video/mp4','video/quicktime','video/webm')
        when 'AUDIO' then p_mime_type in ('audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm')
        when 'VOICE' then p_mime_type in ('audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm')
        when 'DOCUMENT' then p_mime_type in (
            'application/pdf','text/plain','application/msword',
            'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
            'application/vnd.ms-excel',
            'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
            'application/vnd.ms-powerpoint',
            'application/vnd.openxmlformats-officedocument.presentationml.presentation',
            'application/zip'
        )
        else false
    end;
    if not coalesce(v_mime_allowed,false) then
        raise exception 'Unsupported attachment MIME type' using errcode = '22023';
    end if;

    v_extension := case p_mime_type
        when 'image/jpeg' then 'jpg' when 'image/png' then 'png' when 'image/webp' then 'webp' when 'image/gif' then 'gif'
        when 'video/mp4' then 'mp4' when 'video/quicktime' then 'mov' when 'video/webm' then 'webm'
        when 'audio/mpeg' then 'mp3' when 'audio/mp4' then 'm4a' when 'audio/aac' then 'aac'
        when 'audio/ogg' then 'ogg' when 'audio/wav' then 'wav' when 'audio/webm' then 'weba'
        when 'application/pdf' then 'pdf' when 'text/plain' then 'txt' when 'application/msword' then 'doc'
        when 'application/vnd.openxmlformats-officedocument.wordprocessingml.document' then 'docx'
        when 'application/vnd.ms-excel' then 'xls'
        when 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet' then 'xlsx'
        when 'application/vnd.ms-powerpoint' then 'ppt'
        when 'application/vnd.openxmlformats-officedocument.presentationml.presentation' then 'pptx'
        when 'application/zip' then 'zip'
        else null end;
    if v_extension is null then raise exception 'Unsupported attachment extension' using errcode = '22023'; end if;
    v_path := p_conversation_id::text || '/' || v_user::text || '/' || p_message_id::text || '/' || p_attachment_id::text || '.' || v_extension;
    select * into v_existing from public.media_uploads u where u.id = p_operation_id for update;
    if found then
        if v_existing.uploader_id is distinct from v_user
           or v_existing.conversation_id is distinct from p_conversation_id
           or v_existing.message_id is distinct from p_message_id
           or v_existing.attachment_id is distinct from p_attachment_id
           or v_existing.attachment_type is distinct from p_attachment_type
           or v_existing.original_filename is distinct from p_original_filename
           or v_existing.mime_type is distinct from p_mime_type
           or v_existing.file_size_bytes is distinct from p_file_size_bytes
           or v_existing.width is distinct from p_width
           or v_existing.height is distinct from p_height
           or v_existing.duration_ms is distinct from p_duration_ms
           or v_existing.checksum_sha256 is distinct from p_checksum_sha256
           or v_existing.storage_path is distinct from v_path
           or v_existing.upload_status not in ('reserved','finalized')
           or (v_existing.upload_status = 'reserved' and v_existing.expires_at <= now()) then
            raise exception 'Upload operation ID is expired or was reused with different metadata' using errcode = 'P0001';
        end if;
        return query select v_existing.attachment_id, v_existing.storage_path, v_existing.expires_at;
        return;
    end if;

    v_expires := now() + interval '24 hours';
    insert into public.media_uploads(
        id,uploader_id,conversation_id,message_id,attachment_id,attachment_type,
        storage_path,original_filename,mime_type,file_size_bytes,width,height,duration_ms,checksum_sha256,expires_at
    ) values (
        p_operation_id,v_user,p_conversation_id,p_message_id,p_attachment_id,p_attachment_type,
        v_path,p_original_filename,p_mime_type,p_file_size_bytes,p_width,p_height,p_duration_ms,p_checksum_sha256,v_expires
    );
    return query select p_attachment_id, v_path, v_expires;
end;
$function$;

create or replace function public.finalize_media_message(
    p_conversation_id uuid,
    p_message_id uuid,
    p_client_message_id uuid,
    p_caption text,
    p_message_type text,
    p_reply_to_message_id uuid,
    p_forwarded_from_message_id uuid,
    p_attachment_ids uuid[]
)
returns setof public.messages
language plpgsql
security definer
set search_path = ''
as $function$
declare
    v_user uuid := auth.uid();
    v_message public.messages%rowtype;
    v_count integer;
    v_expected_type text;
begin
    if v_user is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    if not private.is_active_conversation_member(p_conversation_id) then
        raise exception 'Conversation not found' using errcode = 'P0001';
    end if;
    if p_message_id is null or p_client_message_id is null
       or p_message_type not in ('image','video','audio','voice','document')
       or p_caption is null or length(p_caption) > 10000
       or p_attachment_ids is null
       or cardinality(p_attachment_ids) not between 1 and 10 then
        raise exception 'Invalid media message payload' using errcode = '22023';
    end if;
    if cardinality(p_attachment_ids) <> (select count(distinct x) from unnest(p_attachment_ids) as x) then
        raise exception 'Duplicate attachment identifiers' using errcode = '22023';
    end if;
    if p_reply_to_message_id is not null and not exists (
        select 1 from public.messages m
        where m.id=p_reply_to_message_id and m.conversation_id=p_conversation_id and m.deleted_at is null
    ) then
        raise exception 'Reply target unavailable' using errcode = '22023';
    end if;
    if p_forwarded_from_message_id is not null and not exists (
        select 1 from public.messages m
        where m.id=p_forwarded_from_message_id
          and private.is_active_conversation_member(m.conversation_id)
          and m.deleted_at is null
    ) then
        raise exception 'Forward source unavailable' using errcode = '22023';
    end if;

    v_expected_type := upper(p_message_type);
    select count(*) into v_count
    from public.media_uploads u
    where u.attachment_id = any(p_attachment_ids)
      and u.uploader_id = v_user
      and u.conversation_id = p_conversation_id
      and u.message_id = p_message_id
      and u.attachment_type = v_expected_type
      and u.upload_status in ('reserved','finalized')
      and (u.upload_status = 'finalized' or u.expires_at > now());
    if v_count <> cardinality(p_attachment_ids) then
        raise exception 'One or more attachment upload reservations are unavailable' using errcode = 'P0001';
    end if;

    if exists (
        select 1
        from public.media_uploads u
        where u.attachment_id = any(p_attachment_ids)
          and not exists (
              select 1
              from storage.objects o
              where o.bucket_id = 'chat-attachments'
                and o.name = u.storage_path
                and coalesce(nullif(o.metadata->>'size','')::bigint,-1) = u.file_size_bytes
          )
    ) then
        raise exception 'Uploaded object missing or size verification failed' using errcode = 'P0001';
    end if;

    insert into public.messages(
        id,conversation_id,sender_id,client_message_id,body,message_type,
        reply_to_id,forwarded_from_message_id,metadata
    ) values (
        p_message_id,p_conversation_id,v_user,p_client_message_id,p_caption,p_message_type,
        p_reply_to_message_id,p_forwarded_from_message_id,
        jsonb_build_object('attachment_ids',to_jsonb(p_attachment_ids))
    ) on conflict(sender_id,client_message_id) do nothing;

    select * into v_message
    from public.messages m
    where m.sender_id=v_user and m.client_message_id=p_client_message_id;
    if v_message.id is null
       or v_message.id <> p_message_id
       or v_message.conversation_id <> p_conversation_id
       or v_message.body <> p_caption
       or v_message.message_type <> p_message_type
       or v_message.reply_to_id is distinct from p_reply_to_message_id
       or v_message.forwarded_from_message_id is distinct from p_forwarded_from_message_id then
        raise exception 'Message idempotency key reused with different payload' using errcode = 'P0001';
    end if;

    insert into public.message_attachments(
        id,message_id,conversation_id,uploader_id,attachment_type,storage_path,
        original_filename,mime_type,file_size_bytes,width,height,duration_ms,checksum_sha256
    )
    select u.attachment_id,p_message_id,p_conversation_id,v_user,u.attachment_type,u.storage_path,
           u.original_filename,u.mime_type,u.file_size_bytes,u.width,u.height,u.duration_ms,u.checksum_sha256
    from public.media_uploads u
    where u.attachment_id = any(p_attachment_ids)
    on conflict(id) do nothing;

    if (select count(*) from public.message_attachments a where a.id=any(p_attachment_ids) and a.message_id=p_message_id) <> cardinality(p_attachment_ids) then
        raise exception 'Attachment registration did not complete' using errcode = 'P0001';
    end if;

    update public.media_uploads
    set upload_status='finalized', uploaded_bytes=file_size_bytes, updated_at=now(), expires_at=now()
    where attachment_id=any(p_attachment_ids);

    return next v_message;
end;
$function$;

create or replace function public.cancel_media_upload(p_operation_id uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $function$
begin
    if auth.uid() is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    update public.media_uploads
    set upload_status='cancelled', updated_at=now(), expires_at=now()
    where id=p_operation_id
      and uploader_id=auth.uid()
      and upload_status='reserved';
end;
$function$;

revoke all on function public.create_media_upload(uuid,uuid,uuid,uuid,text,text,text,bigint,integer,integer,bigint,text) from public, anon;
revoke all on function public.finalize_media_message(uuid,uuid,uuid,text,text,uuid,uuid,uuid[]) from public, anon;
revoke all on function public.cancel_media_upload(uuid) from public, anon;
grant execute on function public.create_media_upload(uuid,uuid,uuid,uuid,text,text,text,bigint,integer,integer,bigint,text) to authenticated;
grant execute on function public.finalize_media_message(uuid,uuid,uuid,text,text,uuid,uuid,uuid[]) to authenticated;
grant execute on function public.cancel_media_upload(uuid) to authenticated;

insert into storage.buckets(id,name,public,file_size_limit,allowed_mime_types)
values (
    'chat-attachments','chat-attachments',false,52428800,
    array[
        'image/jpeg','image/png','image/webp','image/gif',
        'video/mp4','video/quicktime','video/webm',
        'audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm',
        'application/pdf','text/plain','application/msword',
        'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
        'application/vnd.ms-excel',
        'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
        'application/vnd.ms-powerpoint',
        'application/vnd.openxmlformats-officedocument.presentationml.presentation',
        'application/zip'
    ]
)
on conflict(id) do nothing;

drop policy if exists "Conversation members upload attachments" on storage.objects;
drop policy if exists "Conversation members read attachments" on storage.objects;
drop policy if exists "TapChat media reservation uploads" on storage.objects;
drop policy if exists "TapChat registered media reads" on storage.objects;

create policy "TapChat media reservation uploads"
on storage.objects for insert to authenticated
with check (
    bucket_id = 'chat-attachments'
    and private.can_upload_chat_attachment_path(name)
);

create policy "TapChat registered media reads"
on storage.objects for select to authenticated
using (
    bucket_id = 'chat-attachments'
    and private.can_read_chat_attachment_path(name)
);

drop policy if exists "TapChat owners delete cancelled uploads" on storage.objects;
create policy "TapChat owners delete cancelled uploads"
on storage.objects for delete to authenticated
using (
    bucket_id = 'chat-attachments'
    and private.can_delete_chat_attachment_path(name)
);

commit;

    ),
    constraint message_attachments_thumbnail_path_format check (
        thumbnail_storage_path is null
        or thumbnail_storage_path ~* '^[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}\.(jpg|png|webp|gif)$'
    )
);

create index if not exists message_attachments_message_created_idx
    on public.message_attachments(message_id, created_at, id);
create index if not exists message_attachments_conversation_created_idx
    on public.message_attachments(conversation_id, created_at desc);
create index if not exists message_attachments_uploader_idx
    on public.message_attachments(uploader_id, created_at desc);

create table if not exists public.media_uploads (
    id uuid primary key,
    uploader_id uuid not null references auth.users(id) on delete cascade,
    conversation_id uuid not null references public.conversations(id) on delete cascade,
    message_id uuid not null,
    attachment_id uuid not null unique,
    attachment_type text not null check (attachment_type in ('IMAGE','VIDEO','AUDIO','VOICE','DOCUMENT')),
    storage_path text not null unique,
    original_filename text not null check (
        length(original_filename) between 1 and 255
        and position('/' in original_filename) = 0
        and position(chr(92) in original_filename) = 0
        and original_filename !~ '[[:cntrl:]]'
    ),
    mime_type text not null,
    file_size_bytes bigint not null check (file_size_bytes between 1 and 52428800),
    uploaded_bytes bigint not null default 0 check (uploaded_bytes between 0 and file_size_bytes),
    upload_status text not null default 'reserved' check (upload_status in ('reserved','finalized','cancelled','expired')),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    expires_at timestamptz not null default (now() + interval '24 hours'),
    constraint media_uploads_path_format check (
        storage_path ~* '^[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}\.(jpg|png|webp|gif|mp4|mov|webm|mp3|m4a|aac|ogg|wav|weba|pdf|txt|doc|docx|xls|xlsx|ppt|pptx|zip)$'
    )
);
create index if not exists media_uploads_expiry_idx
    on public.media_uploads(expires_at) where upload_status = 'reserved';
create index if not exists media_uploads_conversation_idx
    on public.media_uploads(conversation_id, created_at desc);

alter table public.message_attachments enable row level security;
alter table public.media_uploads enable row level security;
revoke all on public.message_attachments from public, anon, authenticated;
revoke all on public.media_uploads from public, anon, authenticated;
grant select on public.message_attachments to authenticated;

drop policy if exists "Active members can read message attachments" on public.message_attachments;
create policy "Active members can read message attachments"
on public.message_attachments for select to authenticated
using (
    private.is_active_conversation_member(conversation_id)
    and exists (
        select 1 from public.messages m
        where m.id = message_id
          and m.conversation_id = message_attachments.conversation_id
          and m.deleted_at is null
    )
    and not exists (
        select 1 from public.message_user_deletions d
        where d.message_id = message_attachments.message_id
          and d.user_id = (select auth.uid())
    )
);

create or replace function private.can_upload_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1
        from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status = 'reserved'
          and u.expires_at > now()
          and private.is_active_conversation_member(u.conversation_id)
    );
$function$;

create or replace function private.can_read_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1
        from public.message_attachments a
        join public.messages m on m.id = a.message_id and m.conversation_id = a.conversation_id
        where (a.storage_path = p_path or a.thumbnail_storage_path = p_path)
          and m.deleted_at is null
          and private.is_active_conversation_member(a.conversation_id)
          and not exists (
              select 1 from public.message_user_deletions d
              where d.message_id = a.message_id and d.user_id = auth.uid()
          )
    ) or exists (
        select 1 from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status in ('reserved','cancelled')
    );
$function$;
revoke all on function private.can_upload_chat_attachment_path(text) from public, anon;
revoke all on function private.can_read_chat_attachment_path(text) from public, anon;
create or replace function private.can_delete_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1 from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status = 'cancelled'
    );
$function$;
revoke all on function private.can_delete_chat_attachment_path(text) from public, anon;
grant execute on function private.can_upload_chat_attachment_path(text) to authenticated;
grant execute on function private.can_read_chat_attachment_path(text) to authenticated;
grant execute on function private.can_delete_chat_attachment_path(text) to authenticated;

create or replace function public.create_media_upload(
    p_operation_id uuid,
    p_conversation_id uuid,
    p_message_id uuid,
    p_attachment_id uuid,
    p_attachment_type text,
    p_original_filename text,
    p_mime_type text,
    p_file_size_bytes bigint
)
returns table(attachment_id uuid, storage_path text, expires_at timestamptz)
language plpgsql
security definer
set search_path = ''
as $function$
declare
    v_user uuid := auth.uid();
    v_path text;
    v_existing public.media_uploads%rowtype;
    v_expires timestamptz;
    v_mime_allowed boolean;
begin
    if v_user is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    if p_operation_id is null or p_conversation_id is null or p_message_id is null or p_attachment_id is null then
        raise exception 'Invalid media upload identifiers' using errcode = '22023';
    end if;
    if not private.is_active_conversation_member(p_conversation_id) then
        raise exception 'Conversation not found' using errcode = 'P0001';
    end if;
    if p_attachment_type not in ('IMAGE','VIDEO','AUDIO','VOICE','DOCUMENT')
       or p_file_size_bytes not between 1 and 52428800
       or p_original_filename is null
       or length(p_original_filename) not between 1 and 255
       or position('/' in p_original_filename) > 0
       or position(chr(92) in p_original_filename) > 0
       or p_original_filename ~ '[[:cntrl:]]' then
        raise exception 'Invalid attachment metadata' using errcode = '22023';
    end if;

    v_mime_allowed := case p_attachment_type
        when 'IMAGE' then p_mime_type in ('image/jpeg','image/png','image/webp','image/gif')
        when 'VIDEO' then p_mime_type in ('video/mp4','video/quicktime','video/webm')
        when 'AUDIO' then p_mime_type in ('audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm')
        when 'VOICE' then p_mime_type in ('audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm')
        when 'DOCUMENT' then p_mime_type in (
            'application/pdf','text/plain','application/msword',
            'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
            'application/vnd.ms-excel',
            'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
            'application/vnd.ms-powerpoint',
            'application/vnd.openxmlformats-officedocument.presentationml.presentation',
            'application/zip'
        )
        else false
    end;
    if not coalesce(v_mime_allowed,false) then
        raise exception 'Unsupported attachment MIME type' using errcode = '22023';
    end if;

    v_path := p_conversation_id::text || '/' || v_user::text || '/' || p_message_id::text || '/' || p_attachment_id::text;
    select * into v_existing from public.media_uploads u where u.id = p_operation_id for update;
    if found then
        if v_existing.uploader_id is distinct from v_user
           or v_existing.conversation_id is distinct from p_conversation_id
           or v_existing.message_id is distinct from p_message_id
           or v_existing.attachment_id is distinct from p_attachment_id
           or v_existing.attachment_type is distinct from p_attachment_type
           or v_existing.original_filename is distinct from p_original_filename
           or v_existing.mime_type is distinct from p_mime_type
           or v_existing.file_size_bytes is distinct from p_file_size_bytes
           or v_existing.storage_path is distinct from v_path
           or v_existing.upload_status not in ('reserved','finalized')
           or (v_existing.upload_status = 'reserved' and v_existing.expires_at <= now()) then
            raise exception 'Upload operation ID is expired or was reused with different metadata' using errcode = 'P0001';
        end if;
        return query select v_existing.attachment_id, v_existing.storage_path, v_existing.expires_at;
        return;
    end if;

    v_expires := now() + interval '24 hours';
    insert into public.media_uploads(
        id,uploader_id,conversation_id,message_id,attachment_id,attachment_type,
        storage_path,original_filename,mime_type,file_size_bytes,expires_at
    ) values (
        p_operation_id,v_user,p_conversation_id,p_message_id,p_attachment_id,p_attachment_type,
        v_path,p_original_filename,p_mime_type,p_file_size_bytes,v_expires
    );
    return query select p_attachment_id, v_path, v_expires;
end;
$function$;

create or replace function public.finalize_media_message(
    p_conversation_id uuid,
    p_message_id uuid,
    p_client_message_id uuid,
    p_caption text,
    p_message_type text,
    p_reply_to_message_id uuid,
    p_forwarded_from_message_id uuid,
    p_attachment_ids uuid[]
)
returns setof public.messages
language plpgsql
security definer
set search_path = ''
as $function$
declare
    v_user uuid := auth.uid();
    v_message public.messages%rowtype;
    v_count integer;
    v_expected_type text;
begin
    if v_user is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    if not private.is_active_conversation_member(p_conversation_id) then
        raise exception 'Conversation not found' using errcode = 'P0001';
    end if;
    if p_message_id is null or p_client_message_id is null
       or p_message_type not in ('image','video','audio','voice','document')
       or p_caption is null or length(p_caption) > 10000
       or p_attachment_ids is null
       or cardinality(p_attachment_ids) not between 1 and 10 then
        raise exception 'Invalid media message payload' using errcode = '22023';
    end if;
    if cardinality(p_attachment_ids) <> (select count(distinct x) from unnest(p_attachment_ids) as x) then
        raise exception 'Duplicate attachment identifiers' using errcode = '22023';
    end if;
    if p_reply_to_message_id is not null and not exists (
        select 1 from public.messages m
        where m.id=p_reply_to_message_id and m.conversation_id=p_conversation_id and m.deleted_at is null
    ) then
        raise exception 'Reply target unavailable' using errcode = '22023';
    end if;
    if p_forwarded_from_message_id is not null and not exists (
        select 1 from public.messages m
        where m.id=p_forwarded_from_message_id
          and private.is_active_conversation_member(m.conversation_id)
          and m.deleted_at is null
    ) then
        raise exception 'Forward source unavailable' using errcode = '22023';
    end if;

    v_expected_type := upper(p_message_type);
    select count(*) into v_count
    from public.media_uploads u
    where u.attachment_id = any(p_attachment_ids)
      and u.uploader_id = v_user
      and u.conversation_id = p_conversation_id
      and u.message_id = p_message_id
      and u.attachment_type = v_expected_type
      and u.upload_status in ('reserved','finalized')
      and (u.upload_status = 'finalized' or u.expires_at > now());
    if v_count <> cardinality(p_attachment_ids) then
        raise exception 'One or more attachment upload reservations are unavailable' using errcode = 'P0001';
    end if;

    if exists (
        select 1
        from public.media_uploads u
        where u.attachment_id = any(p_attachment_ids)
          and not exists (
              select 1
              from storage.objects o
              where o.bucket_id = 'chat-attachments'
                and o.name = u.storage_path
                and coalesce(nullif(o.metadata->>'size','')::bigint,-1) = u.file_size_bytes
          )
    ) then
        raise exception 'Uploaded object missing or size verification failed' using errcode = 'P0001';
    end if;

    insert into public.messages(
        id,conversation_id,sender_id,client_message_id,body,message_type,
        reply_to_id,forwarded_from_message_id,metadata
    ) values (
        p_message_id,p_conversation_id,v_user,p_client_message_id,p_caption,p_message_type,
        p_reply_to_message_id,p_forwarded_from_message_id,
        jsonb_build_object('attachment_ids',to_jsonb(p_attachment_ids))
    ) on conflict(sender_id,client_message_id) do nothing;

    select * into v_message
    from public.messages m
    where m.sender_id=v_user and m.client_message_id=p_client_message_id;
    if v_message.id is null
       or v_message.id <> p_message_id
       or v_message.conversation_id <> p_conversation_id
       or v_message.body <> p_caption
       or v_message.message_type <> p_message_type
       or v_message.reply_to_id is distinct from p_reply_to_message_id
       or v_message.forwarded_from_message_id is distinct from p_forwarded_from_message_id then
        raise exception 'Message idempotency key reused with different payload' using errcode = 'P0001';
    end if;

    insert into public.message_attachments(
        id,message_id,conversation_id,uploader_id,attachment_type,storage_path,
        original_filename,mime_type,file_size_bytes
    )
    select u.attachment_id,p_message_id,p_conversation_id,v_user,u.attachment_type,u.storage_path,
           u.original_filename,u.mime_type,u.file_size_bytes
    from public.media_uploads u
    where u.attachment_id = any(p_attachment_ids)
    on conflict(id) do nothing;

    if (select count(*) from public.message_attachments a where a.id=any(p_attachment_ids) and a.message_id=p_message_id) <> cardinality(p_attachment_ids) then
        raise exception 'Attachment registration did not complete' using errcode = 'P0001';
    end if;

    update public.media_uploads
    set upload_status='finalized', uploaded_bytes=file_size_bytes, updated_at=now(), expires_at=now()
    where attachment_id=any(p_attachment_ids);

    return next v_message;
end;
$function$;

create or replace function public.cancel_media_upload(p_operation_id uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $function$
begin
    if auth.uid() is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    update public.media_uploads
    set upload_status='cancelled', updated_at=now(), expires_at=now()
    where id=p_operation_id
      and uploader_id=auth.uid()
      and upload_status='reserved';
end;
$function$;

revoke all on function public.create_media_upload(uuid,uuid,uuid,uuid,text,text,text,bigint) from public, anon;
revoke all on function public.finalize_media_message(uuid,uuid,uuid,text,text,uuid,uuid,uuid[]) from public, anon;
revoke all on function public.cancel_media_upload(uuid) from public, anon;
grant execute on function public.create_media_upload(uuid,uuid,uuid,uuid,text,text,text,bigint) to authenticated;
grant execute on function public.finalize_media_message(uuid,uuid,uuid,text,text,uuid,uuid,uuid[]) to authenticated;
grant execute on function public.cancel_media_upload(uuid) to authenticated;

insert into storage.buckets(id,name,public,file_size_limit,allowed_mime_types)
values (
    'chat-attachments','chat-attachments',false,52428800,
    array[
        'image/jpeg','image/png','image/webp','image/gif',
        'video/mp4','video/quicktime','video/webm',
        'audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm',
        'application/pdf','text/plain','application/msword',
        'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
        'application/vnd.ms-excel',
        'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
        'application/vnd.ms-powerpoint',
        'application/vnd.openxmlformats-officedocument.presentationml.presentation',
        'application/zip'
    ]
)
on conflict(id) do nothing;

drop policy if exists "Conversation members upload attachments" on storage.objects;
drop policy if exists "Conversation members read attachments" on storage.objects;
drop policy if exists "TapChat media reservation uploads" on storage.objects;
drop policy if exists "TapChat registered media reads" on storage.objects;

create policy "TapChat media reservation uploads"
on storage.objects for insert to authenticated
with check (
    bucket_id = 'chat-attachments'
    and private.can_upload_chat_attachment_path(name)
);

create policy "TapChat registered media reads"
on storage.objects for select to authenticated
using (
    bucket_id = 'chat-attachments'
    and private.can_read_chat_attachment_path(name)
);

drop policy if exists "TapChat owners delete cancelled uploads" on storage.objects;
create policy "TapChat owners delete cancelled uploads"
on storage.objects for delete to authenticated
using (
    bucket_id = 'chat-attachments'
    and private.can_delete_chat_attachment_path(name)
);

commit;

    )
);

create index if not exists message_attachments_message_created_idx
    on public.message_attachments(message_id, created_at, id);
create index if not exists message_attachments_conversation_created_idx
    on public.message_attachments(conversation_id, created_at desc);
create index if not exists message_attachments_uploader_idx
    on public.message_attachments(uploader_id, created_at desc);

create table if not exists public.media_uploads (
    id uuid primary key,
    uploader_id uuid not null references auth.users(id) on delete cascade,
    conversation_id uuid not null references public.conversations(id) on delete cascade,
    message_id uuid not null,
    attachment_id uuid not null unique,
    attachment_type text not null check (attachment_type in ('IMAGE','VIDEO','AUDIO','VOICE','DOCUMENT')),
    storage_path text not null unique,
    original_filename text not null check (
        length(original_filename) between 1 and 255
        and position('/' in original_filename) = 0
        and position(chr(92) in original_filename) = 0
        and original_filename !~ '[[:cntrl:]]'
    ),
    mime_type text not null,
    file_size_bytes bigint not null check (file_size_bytes between 1 and 52428800),
    uploaded_bytes bigint not null default 0 check (uploaded_bytes between 0 and file_size_bytes),
    upload_status text not null default 'reserved' check (upload_status in ('reserved','finalized','cancelled','expired')),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    expires_at timestamptz not null default (now() + interval '24 hours'),
    constraint media_uploads_path_format check (
        storage_path ~* '^[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}\.(jpg|png|webp|gif|mp4|mov|webm|mp3|m4a|aac|ogg|wav|weba|pdf|txt|doc|docx|xls|xlsx|ppt|pptx|zip)$'
    )
);
create index if not exists media_uploads_expiry_idx
    on public.media_uploads(expires_at) where upload_status = 'reserved';
create index if not exists media_uploads_conversation_idx
    on public.media_uploads(conversation_id, created_at desc);

alter table public.message_attachments enable row level security;
alter table public.media_uploads enable row level security;
revoke all on public.message_attachments from public, anon, authenticated;
revoke all on public.media_uploads from public, anon, authenticated;
grant select on public.message_attachments to authenticated;

drop policy if exists "Active members can read message attachments" on public.message_attachments;
create policy "Active members can read message attachments"
on public.message_attachments for select to authenticated
using (
    private.is_active_conversation_member(conversation_id)
    and exists (
        select 1 from public.messages m
        where m.id = message_id
          and m.conversation_id = message_attachments.conversation_id
          and m.deleted_at is null
    )
    and not exists (
        select 1 from public.message_user_deletions d
        where d.message_id = message_attachments.message_id
          and d.user_id = (select auth.uid())
    )
);

create or replace function private.can_upload_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1
        from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status = 'reserved'
          and u.expires_at > now()
          and private.is_active_conversation_member(u.conversation_id)
    );
$function$;

create or replace function private.can_read_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1
        from public.message_attachments a
        join public.messages m on m.id = a.message_id and m.conversation_id = a.conversation_id
        where (a.storage_path = p_path or a.thumbnail_storage_path = p_path)
          and m.deleted_at is null
          and private.is_active_conversation_member(a.conversation_id)
          and not exists (
              select 1 from public.message_user_deletions d
              where d.message_id = a.message_id and d.user_id = auth.uid()
          )
    ) or exists (
        select 1 from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status in ('reserved','cancelled')
    );
$function$;
revoke all on function private.can_upload_chat_attachment_path(text) from public, anon;
revoke all on function private.can_read_chat_attachment_path(text) from public, anon;
create or replace function private.can_delete_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1 from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status = 'cancelled'
    );
$function$;
revoke all on function private.can_delete_chat_attachment_path(text) from public, anon;
grant execute on function private.can_upload_chat_attachment_path(text) to authenticated;
grant execute on function private.can_read_chat_attachment_path(text) to authenticated;
grant execute on function private.can_delete_chat_attachment_path(text) to authenticated;

create or replace function public.create_media_upload(
    p_operation_id uuid,
    p_conversation_id uuid,
    p_message_id uuid,
    p_attachment_id uuid,
    p_attachment_type text,
    p_original_filename text,
    p_mime_type text,
    p_file_size_bytes bigint
)
returns table(attachment_id uuid, storage_path text, expires_at timestamptz)
language plpgsql
security definer
set search_path = ''
as $function$
declare
    v_user uuid := auth.uid();
    v_path text;
    v_existing public.media_uploads%rowtype;
    v_expires timestamptz;
    v_mime_allowed boolean;
begin
    if v_user is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    if p_operation_id is null or p_conversation_id is null or p_message_id is null or p_attachment_id is null then
        raise exception 'Invalid media upload identifiers' using errcode = '22023';
    end if;
    if not private.is_active_conversation_member(p_conversation_id) then
        raise exception 'Conversation not found' using errcode = 'P0001';
    end if;
    if p_attachment_type not in ('IMAGE','VIDEO','AUDIO','VOICE','DOCUMENT')
       or p_file_size_bytes not between 1 and 52428800
       or p_original_filename is null
       or length(p_original_filename) not between 1 and 255
       or position('/' in p_original_filename) > 0
       or position(chr(92) in p_original_filename) > 0
       or p_original_filename ~ '[[:cntrl:]]' then
        raise exception 'Invalid attachment metadata' using errcode = '22023';
    end if;

    v_mime_allowed := case p_attachment_type
        when 'IMAGE' then p_mime_type in ('image/jpeg','image/png','image/webp','image/gif')
        when 'VIDEO' then p_mime_type in ('video/mp4','video/quicktime','video/webm')
        when 'AUDIO' then p_mime_type in ('audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm')
        when 'VOICE' then p_mime_type in ('audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm')
        when 'DOCUMENT' then p_mime_type in (
            'application/pdf','text/plain','application/msword',
            'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
            'application/vnd.ms-excel',
            'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
            'application/vnd.ms-powerpoint',
            'application/vnd.openxmlformats-officedocument.presentationml.presentation',
            'application/zip'
        )
        else false
    end;
    if not coalesce(v_mime_allowed,false) then
        raise exception 'Unsupported attachment MIME type' using errcode = '22023';
    end if;

    v_path := p_conversation_id::text || '/' || v_user::text || '/' || p_message_id::text || '/' || p_attachment_id::text;
    select * into v_existing from public.media_uploads u where u.id = p_operation_id for update;
    if found then
        if v_existing.uploader_id is distinct from v_user
           or v_existing.conversation_id is distinct from p_conversation_id
           or v_existing.message_id is distinct from p_message_id
           or v_existing.attachment_id is distinct from p_attachment_id
           or v_existing.attachment_type is distinct from p_attachment_type
           or v_existing.original_filename is distinct from p_original_filename
           or v_existing.mime_type is distinct from p_mime_type
           or v_existing.file_size_bytes is distinct from p_file_size_bytes
           or v_existing.storage_path is distinct from v_path
           or v_existing.upload_status not in ('reserved','finalized')
           or (v_existing.upload_status = 'reserved' and v_existing.expires_at <= now()) then
            raise exception 'Upload operation ID is expired or was reused with different metadata' using errcode = 'P0001';
        end if;
        return query select v_existing.attachment_id, v_existing.storage_path, v_existing.expires_at;
        return;
    end if;

    v_expires := now() + interval '24 hours';
    insert into public.media_uploads(
        id,uploader_id,conversation_id,message_id,attachment_id,attachment_type,
        storage_path,original_filename,mime_type,file_size_bytes,expires_at
    ) values (
        p_operation_id,v_user,p_conversation_id,p_message_id,p_attachment_id,p_attachment_type,
        v_path,p_original_filename,p_mime_type,p_file_size_bytes,v_expires
    );
    return query select p_attachment_id, v_path, v_expires;
end;
$function$;

create or replace function public.finalize_media_message(
    p_conversation_id uuid,
    p_message_id uuid,
    p_client_message_id uuid,
    p_caption text,
    p_message_type text,
    p_reply_to_message_id uuid,
    p_forwarded_from_message_id uuid,
    p_attachment_ids uuid[]
)
returns setof public.messages
language plpgsql
security definer
set search_path = ''
as $function$
declare
    v_user uuid := auth.uid();
    v_message public.messages%rowtype;
    v_count integer;
    v_expected_type text;
begin
    if v_user is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    if not private.is_active_conversation_member(p_conversation_id) then
        raise exception 'Conversation not found' using errcode = 'P0001';
    end if;
    if p_message_id is null or p_client_message_id is null
       or p_message_type not in ('image','video','audio','voice','document')
       or p_caption is null or length(p_caption) > 10000
       or p_attachment_ids is null
       or cardinality(p_attachment_ids) not between 1 and 10 then
        raise exception 'Invalid media message payload' using errcode = '22023';
    end if;
    if cardinality(p_attachment_ids) <> (select count(distinct x) from unnest(p_attachment_ids) as x) then
        raise exception 'Duplicate attachment identifiers' using errcode = '22023';
    end if;
    if p_reply_to_message_id is not null and not exists (
        select 1 from public.messages m
        where m.id=p_reply_to_message_id and m.conversation_id=p_conversation_id and m.deleted_at is null
    ) then
        raise exception 'Reply target unavailable' using errcode = '22023';
    end if;
    if p_forwarded_from_message_id is not null and not exists (
        select 1 from public.messages m
        where m.id=p_forwarded_from_message_id
          and private.is_active_conversation_member(m.conversation_id)
          and m.deleted_at is null
    ) then
        raise exception 'Forward source unavailable' using errcode = '22023';
    end if;

    v_expected_type := upper(p_message_type);
    select count(*) into v_count
    from public.media_uploads u
    where u.attachment_id = any(p_attachment_ids)
      and u.uploader_id = v_user
      and u.conversation_id = p_conversation_id
      and u.message_id = p_message_id
      and u.attachment_type = v_expected_type
      and u.upload_status in ('reserved','finalized')
      and (u.upload_status = 'finalized' or u.expires_at > now());
    if v_count <> cardinality(p_attachment_ids) then
        raise exception 'One or more attachment upload reservations are unavailable' using errcode = 'P0001';
    end if;

    if exists (
        select 1
        from public.media_uploads u
        where u.attachment_id = any(p_attachment_ids)
          and not exists (
              select 1
              from storage.objects o
              where o.bucket_id = 'chat-attachments'
                and o.name = u.storage_path
                and coalesce(nullif(o.metadata->>'size','')::bigint,-1) = u.file_size_bytes
          )
    ) then
        raise exception 'Uploaded object missing or size verification failed' using errcode = 'P0001';
    end if;

    insert into public.messages(
        id,conversation_id,sender_id,client_message_id,body,message_type,
        reply_to_id,forwarded_from_message_id,metadata
    ) values (
        p_message_id,p_conversation_id,v_user,p_client_message_id,p_caption,p_message_type,
        p_reply_to_message_id,p_forwarded_from_message_id,
        jsonb_build_object('attachment_ids',to_jsonb(p_attachment_ids))
    ) on conflict(sender_id,client_message_id) do nothing;

    select * into v_message
    from public.messages m
    where m.sender_id=v_user and m.client_message_id=p_client_message_id;
    if v_message.id is null
       or v_message.id <> p_message_id
       or v_message.conversation_id <> p_conversation_id
       or v_message.body <> p_caption
       or v_message.message_type <> p_message_type
       or v_message.reply_to_id is distinct from p_reply_to_message_id
       or v_message.forwarded_from_message_id is distinct from p_forwarded_from_message_id then
        raise exception 'Message idempotency key reused with different payload' using errcode = 'P0001';
    end if;

    insert into public.message_attachments(
        id,message_id,conversation_id,uploader_id,attachment_type,storage_path,
        original_filename,mime_type,file_size_bytes
    )
    select u.attachment_id,p_message_id,p_conversation_id,v_user,u.attachment_type,u.storage_path,
           u.original_filename,u.mime_type,u.file_size_bytes
    from public.media_uploads u
    where u.attachment_id = any(p_attachment_ids)
    on conflict(id) do nothing;

    if (select count(*) from public.message_attachments a where a.id=any(p_attachment_ids) and a.message_id=p_message_id) <> cardinality(p_attachment_ids) then
        raise exception 'Attachment registration did not complete' using errcode = 'P0001';
    end if;

    update public.media_uploads
    set upload_status='finalized', uploaded_bytes=file_size_bytes, updated_at=now(), expires_at=now()
    where attachment_id=any(p_attachment_ids);

    return next v_message;
end;
$function$;

create or replace function public.cancel_media_upload(p_operation_id uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $function$
begin
    if auth.uid() is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    update public.media_uploads
    set upload_status='cancelled', updated_at=now(), expires_at=now()
    where id=p_operation_id
      and uploader_id=auth.uid()
      and upload_status='reserved';
end;
$function$;

revoke all on function public.create_media_upload(uuid,uuid,uuid,uuid,text,text,text,bigint) from public, anon;
revoke all on function public.finalize_media_message(uuid,uuid,uuid,text,text,uuid,uuid,uuid[]) from public, anon;
revoke all on function public.cancel_media_upload(uuid) from public, anon;
grant execute on function public.create_media_upload(uuid,uuid,uuid,uuid,text,text,text,bigint) to authenticated;
grant execute on function public.finalize_media_message(uuid,uuid,uuid,text,text,uuid,uuid,uuid[]) to authenticated;
grant execute on function public.cancel_media_upload(uuid) to authenticated;

insert into storage.buckets(id,name,public,file_size_limit,allowed_mime_types)
values (
    'chat-attachments','chat-attachments',false,52428800,
    array[
        'image/jpeg','image/png','image/webp','image/gif',
        'video/mp4','video/quicktime','video/webm',
        'audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm',
        'application/pdf','text/plain','application/msword',
        'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
        'application/vnd.ms-excel',
        'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
        'application/vnd.ms-powerpoint',
        'application/vnd.openxmlformats-officedocument.presentationml.presentation',
        'application/zip'
    ]
)
on conflict(id) do nothing;

drop policy if exists "Conversation members upload attachments" on storage.objects;
drop policy if exists "Conversation members read attachments" on storage.objects;
drop policy if exists "TapChat media reservation uploads" on storage.objects;
drop policy if exists "TapChat registered media reads" on storage.objects;

create policy "TapChat media reservation uploads"
on storage.objects for insert to authenticated
with check (
    bucket_id = 'chat-attachments'
    and private.can_upload_chat_attachment_path(name)
);

create policy "TapChat registered media reads"
on storage.objects for select to authenticated
using (
    bucket_id = 'chat-attachments'
    and private.can_read_chat_attachment_path(name)
);

drop policy if exists "TapChat owners delete cancelled uploads" on storage.objects;
create policy "TapChat owners delete cancelled uploads"
on storage.objects for delete to authenticated
using (
    bucket_id = 'chat-attachments'
    and private.can_delete_chat_attachment_path(name)
);

commit;

    ),
    constraint message_attachments_thumbnail_path_format check (
        thumbnail_storage_path is null
        or thumbnail_storage_path ~* '^[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}\.(jpg|png|webp|gif)$'
    )
);

create index if not exists message_attachments_message_created_idx
    on public.message_attachments(message_id, created_at, id);
create index if not exists message_attachments_conversation_created_idx
    on public.message_attachments(conversation_id, created_at desc);
create index if not exists message_attachments_uploader_idx
    on public.message_attachments(uploader_id, created_at desc);

create table if not exists public.media_uploads (
    id uuid primary key,
    uploader_id uuid not null references auth.users(id) on delete cascade,
    conversation_id uuid not null references public.conversations(id) on delete cascade,
    message_id uuid not null,
    attachment_id uuid not null unique,
    attachment_type text not null check (attachment_type in ('IMAGE','VIDEO','AUDIO','VOICE','DOCUMENT')),
    storage_path text not null unique,
    original_filename text not null check (
        length(original_filename) between 1 and 255
        and position('/' in original_filename) = 0
        and position(chr(92) in original_filename) = 0
        and original_filename !~ '[[:cntrl:]]'
    ),
    mime_type text not null,
    file_size_bytes bigint not null check (file_size_bytes between 1 and 52428800),
    uploaded_bytes bigint not null default 0 check (uploaded_bytes between 0 and file_size_bytes),
    upload_status text not null default 'reserved' check (upload_status in ('reserved','finalized','cancelled','expired')),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    expires_at timestamptz not null default (now() + interval '24 hours'),
    constraint media_uploads_path_format check (
        storage_path ~* '^[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}\.(jpg|png|webp|gif|mp4|mov|webm|mp3|m4a|aac|ogg|wav|weba|pdf|txt|doc|docx|xls|xlsx|ppt|pptx|zip)$'
    )
);
create index if not exists media_uploads_expiry_idx
    on public.media_uploads(expires_at) where upload_status = 'reserved';
create index if not exists media_uploads_conversation_idx
    on public.media_uploads(conversation_id, created_at desc);

alter table public.message_attachments enable row level security;
alter table public.media_uploads enable row level security;
revoke all on public.message_attachments from public, anon, authenticated;
revoke all on public.media_uploads from public, anon, authenticated;
grant select on public.message_attachments to authenticated;

drop policy if exists "Active members can read message attachments" on public.message_attachments;
create policy "Active members can read message attachments"
on public.message_attachments for select to authenticated
using (
    private.is_active_conversation_member(conversation_id)
    and exists (
        select 1 from public.messages m
        where m.id = message_id
          and m.conversation_id = message_attachments.conversation_id
          and m.deleted_at is null
    )
    and not exists (
        select 1 from public.message_user_deletions d
        where d.message_id = message_attachments.message_id
          and d.user_id = (select auth.uid())
    )
);

create or replace function private.can_upload_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1
        from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status = 'reserved'
          and u.expires_at > now()
          and private.is_active_conversation_member(u.conversation_id)
    );
$function$;

create or replace function private.can_read_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1
        from public.message_attachments a
        join public.messages m on m.id = a.message_id and m.conversation_id = a.conversation_id
        where (a.storage_path = p_path or a.thumbnail_storage_path = p_path)
          and m.deleted_at is null
          and private.is_active_conversation_member(a.conversation_id)
          and not exists (
              select 1 from public.message_user_deletions d
              where d.message_id = a.message_id and d.user_id = auth.uid()
          )
    ) or exists (
        select 1 from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status in ('reserved','cancelled')
    );
$function$;
revoke all on function private.can_upload_chat_attachment_path(text) from public, anon;
revoke all on function private.can_read_chat_attachment_path(text) from public, anon;
create or replace function private.can_delete_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1 from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status = 'cancelled'
    );
$function$;
revoke all on function private.can_delete_chat_attachment_path(text) from public, anon;
grant execute on function private.can_upload_chat_attachment_path(text) to authenticated;
grant execute on function private.can_read_chat_attachment_path(text) to authenticated;
grant execute on function private.can_delete_chat_attachment_path(text) to authenticated;

create or replace function public.create_media_upload(
    p_operation_id uuid,
    p_conversation_id uuid,
    p_message_id uuid,
    p_attachment_id uuid,
    p_attachment_type text,
    p_original_filename text,
    p_mime_type text,
    p_file_size_bytes bigint
)
returns table(attachment_id uuid, storage_path text, expires_at timestamptz)
language plpgsql
security definer
set search_path = ''
as $function$
declare
    v_user uuid := auth.uid();
    v_path text;
    v_existing public.media_uploads%rowtype;
    v_expires timestamptz;
    v_mime_allowed boolean;
begin
    if v_user is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    if p_operation_id is null or p_conversation_id is null or p_message_id is null or p_attachment_id is null then
        raise exception 'Invalid media upload identifiers' using errcode = '22023';
    end if;
    if not private.is_active_conversation_member(p_conversation_id) then
        raise exception 'Conversation not found' using errcode = 'P0001';
    end if;
    if p_attachment_type not in ('IMAGE','VIDEO','AUDIO','VOICE','DOCUMENT')
       or p_file_size_bytes not between 1 and 52428800
       or p_original_filename is null
       or length(p_original_filename) not between 1 and 255
       or position('/' in p_original_filename) > 0
       or position(chr(92) in p_original_filename) > 0
       or p_original_filename ~ '[[:cntrl:]]' then
        raise exception 'Invalid attachment metadata' using errcode = '22023';
    end if;

    v_mime_allowed := case p_attachment_type
        when 'IMAGE' then p_mime_type in ('image/jpeg','image/png','image/webp','image/gif')
        when 'VIDEO' then p_mime_type in ('video/mp4','video/quicktime','video/webm')
        when 'AUDIO' then p_mime_type in ('audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm')
        when 'VOICE' then p_mime_type in ('audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm')
        when 'DOCUMENT' then p_mime_type in (
            'application/pdf','text/plain','application/msword',
            'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
            'application/vnd.ms-excel',
            'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
            'application/vnd.ms-powerpoint',
            'application/vnd.openxmlformats-officedocument.presentationml.presentation',
            'application/zip'
        )
        else false
    end;
    if not coalesce(v_mime_allowed,false) then
        raise exception 'Unsupported attachment MIME type' using errcode = '22023';
    end if;

    v_path := p_conversation_id::text || '/' || v_user::text || '/' || p_message_id::text || '/' || p_attachment_id::text;
    select * into v_existing from public.media_uploads u where u.id = p_operation_id for update;
    if found then
        if v_existing.uploader_id is distinct from v_user
           or v_existing.conversation_id is distinct from p_conversation_id
           or v_existing.message_id is distinct from p_message_id
           or v_existing.attachment_id is distinct from p_attachment_id
           or v_existing.attachment_type is distinct from p_attachment_type
           or v_existing.original_filename is distinct from p_original_filename
           or v_existing.mime_type is distinct from p_mime_type
           or v_existing.file_size_bytes is distinct from p_file_size_bytes
           or v_existing.storage_path is distinct from v_path
           or v_existing.upload_status not in ('reserved','finalized')
           or (v_existing.upload_status = 'reserved' and v_existing.expires_at <= now()) then
            raise exception 'Upload operation ID is expired or was reused with different metadata' using errcode = 'P0001';
        end if;
        return query select v_existing.attachment_id, v_existing.storage_path, v_existing.expires_at;
        return;
    end if;

    v_expires := now() + interval '24 hours';
    insert into public.media_uploads(
        id,uploader_id,conversation_id,message_id,attachment_id,attachment_type,
        storage_path,original_filename,mime_type,file_size_bytes,expires_at
    ) values (
        p_operation_id,v_user,p_conversation_id,p_message_id,p_attachment_id,p_attachment_type,
        v_path,p_original_filename,p_mime_type,p_file_size_bytes,v_expires
    );
    return query select p_attachment_id, v_path, v_expires;
end;
$function$;

create or replace function public.finalize_media_message(
    p_conversation_id uuid,
    p_message_id uuid,
    p_client_message_id uuid,
    p_caption text,
    p_message_type text,
    p_reply_to_message_id uuid,
    p_forwarded_from_message_id uuid,
    p_attachment_ids uuid[]
)
returns setof public.messages
language plpgsql
security definer
set search_path = ''
as $function$
declare
    v_user uuid := auth.uid();
    v_message public.messages%rowtype;
    v_count integer;
    v_expected_type text;
begin
    if v_user is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    if not private.is_active_conversation_member(p_conversation_id) then
        raise exception 'Conversation not found' using errcode = 'P0001';
    end if;
    if p_message_id is null or p_client_message_id is null
       or p_message_type not in ('image','video','audio','voice','document')
       or p_caption is null or length(p_caption) > 10000
       or p_attachment_ids is null
       or cardinality(p_attachment_ids) not between 1 and 10 then
        raise exception 'Invalid media message payload' using errcode = '22023';
    end if;
    if cardinality(p_attachment_ids) <> (select count(distinct x) from unnest(p_attachment_ids) as x) then
        raise exception 'Duplicate attachment identifiers' using errcode = '22023';
    end if;
    if p_reply_to_message_id is not null and not exists (
        select 1 from public.messages m
        where m.id=p_reply_to_message_id and m.conversation_id=p_conversation_id and m.deleted_at is null
    ) then
        raise exception 'Reply target unavailable' using errcode = '22023';
    end if;
    if p_forwarded_from_message_id is not null and not exists (
        select 1 from public.messages m
        where m.id=p_forwarded_from_message_id
          and private.is_active_conversation_member(m.conversation_id)
          and m.deleted_at is null
    ) then
        raise exception 'Forward source unavailable' using errcode = '22023';
    end if;

    v_expected_type := upper(p_message_type);
    select count(*) into v_count
    from public.media_uploads u
    where u.attachment_id = any(p_attachment_ids)
      and u.uploader_id = v_user
      and u.conversation_id = p_conversation_id
      and u.message_id = p_message_id
      and u.attachment_type = v_expected_type
      and u.upload_status in ('reserved','finalized')
      and (u.upload_status = 'finalized' or u.expires_at > now());
    if v_count <> cardinality(p_attachment_ids) then
        raise exception 'One or more attachment upload reservations are unavailable' using errcode = 'P0001';
    end if;

    if exists (
        select 1
        from public.media_uploads u
        where u.attachment_id = any(p_attachment_ids)
          and not exists (
              select 1
              from storage.objects o
              where o.bucket_id = 'chat-attachments'
                and o.name = u.storage_path
                and coalesce(nullif(o.metadata->>'size','')::bigint,-1) = u.file_size_bytes
          )
    ) then
        raise exception 'Uploaded object missing or size verification failed' using errcode = 'P0001';
    end if;

    insert into public.messages(
        id,conversation_id,sender_id,client_message_id,body,message_type,
        reply_to_id,forwarded_from_message_id,metadata
    ) values (
        p_message_id,p_conversation_id,v_user,p_client_message_id,p_caption,p_message_type,
        p_reply_to_message_id,p_forwarded_from_message_id,
        jsonb_build_object('attachment_ids',to_jsonb(p_attachment_ids))
    ) on conflict(sender_id,client_message_id) do nothing;

    select * into v_message
    from public.messages m
    where m.sender_id=v_user and m.client_message_id=p_client_message_id;
    if v_message.id is null
       or v_message.id <> p_message_id
       or v_message.conversation_id <> p_conversation_id
       or v_message.body <> p_caption
       or v_message.message_type <> p_message_type
       or v_message.reply_to_id is distinct from p_reply_to_message_id
       or v_message.forwarded_from_message_id is distinct from p_forwarded_from_message_id then
        raise exception 'Message idempotency key reused with different payload' using errcode = 'P0001';
    end if;

    insert into public.message_attachments(
        id,message_id,conversation_id,uploader_id,attachment_type,storage_path,
        original_filename,mime_type,file_size_bytes
    )
    select u.attachment_id,p_message_id,p_conversation_id,v_user,u.attachment_type,u.storage_path,
           u.original_filename,u.mime_type,u.file_size_bytes
    from public.media_uploads u
    where u.attachment_id = any(p_attachment_ids)
    on conflict(id) do nothing;

    if (select count(*) from public.message_attachments a where a.id=any(p_attachment_ids) and a.message_id=p_message_id) <> cardinality(p_attachment_ids) then
        raise exception 'Attachment registration did not complete' using errcode = 'P0001';
    end if;

    update public.media_uploads
    set upload_status='finalized', uploaded_bytes=file_size_bytes, updated_at=now(), expires_at=now()
    where attachment_id=any(p_attachment_ids);

    return next v_message;
end;
$function$;

create or replace function public.cancel_media_upload(p_operation_id uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $function$
begin
    if auth.uid() is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    update public.media_uploads
    set upload_status='cancelled', updated_at=now(), expires_at=now()
    where id=p_operation_id
      and uploader_id=auth.uid()
      and upload_status='reserved';
end;
$function$;

revoke all on function public.create_media_upload(uuid,uuid,uuid,uuid,text,text,text,bigint) from public, anon;
revoke all on function public.finalize_media_message(uuid,uuid,uuid,text,text,uuid,uuid,uuid[]) from public, anon;
revoke all on function public.cancel_media_upload(uuid) from public, anon;
grant execute on function public.create_media_upload(uuid,uuid,uuid,uuid,text,text,text,bigint) to authenticated;
grant execute on function public.finalize_media_message(uuid,uuid,uuid,text,text,uuid,uuid,uuid[]) to authenticated;
grant execute on function public.cancel_media_upload(uuid) to authenticated;

insert into storage.buckets(id,name,public,file_size_limit,allowed_mime_types)
values (
    'chat-attachments','chat-attachments',false,52428800,
    array[
        'image/jpeg','image/png','image/webp','image/gif',
        'video/mp4','video/quicktime','video/webm',
        'audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm',
        'application/pdf','text/plain','application/msword',
        'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
        'application/vnd.ms-excel',
        'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
        'application/vnd.ms-powerpoint',
        'application/vnd.openxmlformats-officedocument.presentationml.presentation',
        'application/zip'
    ]
)
on conflict(id) do nothing;

drop policy if exists "Conversation members upload attachments" on storage.objects;
drop policy if exists "Conversation members read attachments" on storage.objects;
drop policy if exists "TapChat media reservation uploads" on storage.objects;
drop policy if exists "TapChat registered media reads" on storage.objects;

create policy "TapChat media reservation uploads"
on storage.objects for insert to authenticated
with check (
    bucket_id = 'chat-attachments'
    and private.can_upload_chat_attachment_path(name)
);

create policy "TapChat registered media reads"
on storage.objects for select to authenticated
using (
    bucket_id = 'chat-attachments'
    and private.can_read_chat_attachment_path(name)
);

drop policy if exists "TapChat owners delete cancelled uploads" on storage.objects;
create policy "TapChat owners delete cancelled uploads"
on storage.objects for delete to authenticated
using (
    bucket_id = 'chat-attachments'
    and private.can_delete_chat_attachment_path(name)
);

commit;
),
    uploaded_bytes bigint not null default 0 check (uploaded_bytes between 0 and file_size_bytes),
    upload_status text not null default 'reserved' check (upload_status in ('reserved','finalized','cancelled','expired')),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    expires_at timestamptz not null default (now() + interval '24 hours'),
    constraint media_uploads_path_format check (
        storage_path ~* '^[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}\.(jpg|png|webp|gif|mp4|mov|webm|mp3|m4a|aac|ogg|wav|weba|pdf|txt|doc|docx|xls|xlsx|ppt|pptx|zip)$'
    )
);
create index if not exists media_uploads_expiry_idx
    on public.media_uploads(expires_at) where upload_status = 'reserved';
create index if not exists media_uploads_conversation_idx
    on public.media_uploads(conversation_id, created_at desc);

alter table public.message_attachments enable row level security;
alter table public.media_uploads enable row level security;
revoke all on public.message_attachments from public, anon, authenticated;
revoke all on public.media_uploads from public, anon, authenticated;
grant select on public.message_attachments to authenticated;

drop policy if exists "Active members can read message attachments" on public.message_attachments;
create policy "Active members can read message attachments"
on public.message_attachments for select to authenticated
using (
    private.is_active_conversation_member(conversation_id)
    and exists (
        select 1 from public.messages m
        where m.id = message_id
          and m.conversation_id = message_attachments.conversation_id
          and m.deleted_at is null
    )
    and not exists (
        select 1 from public.message_user_deletions d
        where d.message_id = message_attachments.message_id
          and d.user_id = (select auth.uid())
    )
);

create or replace function private.can_upload_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1
        from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status = 'reserved'
          and u.expires_at > now()
          and private.is_active_conversation_member(u.conversation_id)
    );
$function$;

create or replace function private.can_read_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1
        from public.message_attachments a
        join public.messages m on m.id = a.message_id and m.conversation_id = a.conversation_id
        where (a.storage_path = p_path or a.thumbnail_storage_path = p_path)
          and m.deleted_at is null
          and private.is_active_conversation_member(a.conversation_id)
          and not exists (
              select 1 from public.message_user_deletions d
              where d.message_id = a.message_id and d.user_id = auth.uid()
          )
    ) or exists (
        select 1 from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status in ('reserved','cancelled')
    );
$function$;
revoke all on function private.can_upload_chat_attachment_path(text) from public, anon;
revoke all on function private.can_read_chat_attachment_path(text) from public, anon;
create or replace function private.can_delete_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1 from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status = 'cancelled'
    );
$function$;
revoke all on function private.can_delete_chat_attachment_path(text) from public, anon;
grant execute on function private.can_upload_chat_attachment_path(text) to authenticated;
grant execute on function private.can_read_chat_attachment_path(text) to authenticated;
grant execute on function private.can_delete_chat_attachment_path(text) to authenticated;

create or replace function public.create_media_upload(
    p_operation_id uuid,
    p_conversation_id uuid,
    p_message_id uuid,
    p_attachment_id uuid,
    p_attachment_type text,
    p_original_filename text,
    p_mime_type text,
    p_file_size_bytes bigint
)
returns table(attachment_id uuid, storage_path text, expires_at timestamptz)
language plpgsql
security definer
set search_path = ''
as $function$
declare
    v_user uuid := auth.uid();
    v_path text;
    v_extension text;
    v_existing public.media_uploads%rowtype;
    v_expires timestamptz;
    v_mime_allowed boolean;
begin
    if v_user is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    if p_operation_id is null or p_conversation_id is null or p_message_id is null or p_attachment_id is null then
        raise exception 'Invalid media upload identifiers' using errcode = '22023';
    end if;
    if not private.is_active_conversation_member(p_conversation_id) then
        raise exception 'Conversation not found' using errcode = 'P0001';
    end if;
    if p_attachment_type not in ('IMAGE','VIDEO','AUDIO','VOICE','DOCUMENT')
       or p_file_size_bytes not between 1 and 52428800
       or p_original_filename is null
       or length(p_original_filename) not between 1 and 255
       or position('/' in p_original_filename) > 0
       or position(chr(92) in p_original_filename) > 0
       or p_original_filename ~ '[[:cntrl:]]' then
        raise exception 'Invalid attachment metadata' using errcode = '22023';
    end if;

    v_mime_allowed := case p_attachment_type
        when 'IMAGE' then p_mime_type in ('image/jpeg','image/png','image/webp','image/gif')
        when 'VIDEO' then p_mime_type in ('video/mp4','video/quicktime','video/webm')
        when 'AUDIO' then p_mime_type in ('audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm')
        when 'VOICE' then p_mime_type in ('audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm')
        when 'DOCUMENT' then p_mime_type in (
            'application/pdf','text/plain','application/msword',
            'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
            'application/vnd.ms-excel',
            'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
            'application/vnd.ms-powerpoint',
            'application/vnd.openxmlformats-officedocument.presentationml.presentation',
            'application/zip'
        )
        else false
    end;
    if not coalesce(v_mime_allowed,false) then
        raise exception 'Unsupported attachment MIME type' using errcode = '22023';
    end if;

    v_extension := case p_mime_type
        when 'image/jpeg' then 'jpg' when 'image/png' then 'png' when 'image/webp' then 'webp' when 'image/gif' then 'gif'
        when 'video/mp4' then 'mp4' when 'video/quicktime' then 'mov' when 'video/webm' then 'webm'
        when 'audio/mpeg' then 'mp3' when 'audio/mp4' then 'm4a' when 'audio/aac' then 'aac'
        when 'audio/ogg' then 'ogg' when 'audio/wav' then 'wav' when 'audio/webm' then 'weba'
        when 'application/pdf' then 'pdf' when 'text/plain' then 'txt' when 'application/msword' then 'doc'
        when 'application/vnd.openxmlformats-officedocument.wordprocessingml.document' then 'docx'
        when 'application/vnd.ms-excel' then 'xls'
        when 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet' then 'xlsx'
        when 'application/vnd.ms-powerpoint' then 'ppt'
        when 'application/vnd.openxmlformats-officedocument.presentationml.presentation' then 'pptx'
        when 'application/zip' then 'zip'
        else null end;
    if v_extension is null then raise exception 'Unsupported attachment extension' using errcode = '22023'; end if;
    v_path := p_conversation_id::text || '/' || v_user::text || '/' || p_message_id::text || '/' || p_attachment_id::text || '.' || v_extension;
    select * into v_existing from public.media_uploads u where u.id = p_operation_id for update;
    if found then
        if v_existing.uploader_id is distinct from v_user
           or v_existing.conversation_id is distinct from p_conversation_id
           or v_existing.message_id is distinct from p_message_id
           or v_existing.attachment_id is distinct from p_attachment_id
           or v_existing.attachment_type is distinct from p_attachment_type
           or v_existing.original_filename is distinct from p_original_filename
           or v_existing.mime_type is distinct from p_mime_type
           or v_existing.file_size_bytes is distinct from p_file_size_bytes
           or v_existing.storage_path is distinct from v_path
           or v_existing.upload_status not in ('reserved','finalized')
           or (v_existing.upload_status = 'reserved' and v_existing.expires_at <= now()) then
            raise exception 'Upload operation ID is expired or was reused with different metadata' using errcode = 'P0001';
        end if;
        return query select v_existing.attachment_id, v_existing.storage_path, v_existing.expires_at;
        return;
    end if;

    v_expires := now() + interval '24 hours';
    insert into public.media_uploads(
        id,uploader_id,conversation_id,message_id,attachment_id,attachment_type,
        storage_path,original_filename,mime_type,file_size_bytes,expires_at
    ) values (
        p_operation_id,v_user,p_conversation_id,p_message_id,p_attachment_id,p_attachment_type,
        v_path,p_original_filename,p_mime_type,p_file_size_bytes,v_expires
    );
    return query select p_attachment_id, v_path, v_expires;
end;
$function$;

create or replace function public.finalize_media_message(
    p_conversation_id uuid,
    p_message_id uuid,
    p_client_message_id uuid,
    p_caption text,
    p_message_type text,
    p_reply_to_message_id uuid,
    p_forwarded_from_message_id uuid,
    p_attachment_ids uuid[]
)
returns setof public.messages
language plpgsql
security definer
set search_path = ''
as $function$
declare
    v_user uuid := auth.uid();
    v_message public.messages%rowtype;
    v_count integer;
    v_expected_type text;
begin
    if v_user is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    if not private.is_active_conversation_member(p_conversation_id) then
        raise exception 'Conversation not found' using errcode = 'P0001';
    end if;
    if p_message_id is null or p_client_message_id is null
       or p_message_type not in ('image','video','audio','voice','document')
       or p_caption is null or length(p_caption) > 10000
       or p_attachment_ids is null
       or cardinality(p_attachment_ids) not between 1 and 10 then
        raise exception 'Invalid media message payload' using errcode = '22023';
    end if;
    if cardinality(p_attachment_ids) <> (select count(distinct x) from unnest(p_attachment_ids) as x) then
        raise exception 'Duplicate attachment identifiers' using errcode = '22023';
    end if;
    if p_reply_to_message_id is not null and not exists (
        select 1 from public.messages m
        where m.id=p_reply_to_message_id and m.conversation_id=p_conversation_id and m.deleted_at is null
    ) then
        raise exception 'Reply target unavailable' using errcode = '22023';
    end if;
    if p_forwarded_from_message_id is not null and not exists (
        select 1 from public.messages m
        where m.id=p_forwarded_from_message_id
          and private.is_active_conversation_member(m.conversation_id)
          and m.deleted_at is null
    ) then
        raise exception 'Forward source unavailable' using errcode = '22023';
    end if;

    v_expected_type := upper(p_message_type);
    select count(*) into v_count
    from public.media_uploads u
    where u.attachment_id = any(p_attachment_ids)
      and u.uploader_id = v_user
      and u.conversation_id = p_conversation_id
      and u.message_id = p_message_id
      and u.attachment_type = v_expected_type
      and u.upload_status in ('reserved','finalized')
      and (u.upload_status = 'finalized' or u.expires_at > now());
    if v_count <> cardinality(p_attachment_ids) then
        raise exception 'One or more attachment upload reservations are unavailable' using errcode = 'P0001';
    end if;

    if exists (
        select 1
        from public.media_uploads u
        where u.attachment_id = any(p_attachment_ids)
          and not exists (
              select 1
              from storage.objects o
              where o.bucket_id = 'chat-attachments'
                and o.name = u.storage_path
                and coalesce(nullif(o.metadata->>'size','')::bigint,-1) = u.file_size_bytes
          )
    ) then
        raise exception 'Uploaded object missing or size verification failed' using errcode = 'P0001';
    end if;

    insert into public.messages(
        id,conversation_id,sender_id,client_message_id,body,message_type,
        reply_to_id,forwarded_from_message_id,metadata
    ) values (
        p_message_id,p_conversation_id,v_user,p_client_message_id,p_caption,p_message_type,
        p_reply_to_message_id,p_forwarded_from_message_id,
        jsonb_build_object('attachment_ids',to_jsonb(p_attachment_ids))
    ) on conflict(sender_id,client_message_id) do nothing;

    select * into v_message
    from public.messages m
    where m.sender_id=v_user and m.client_message_id=p_client_message_id;
    if v_message.id is null
       or v_message.id <> p_message_id
       or v_message.conversation_id <> p_conversation_id
       or v_message.body <> p_caption
       or v_message.message_type <> p_message_type
       or v_message.reply_to_id is distinct from p_reply_to_message_id
       or v_message.forwarded_from_message_id is distinct from p_forwarded_from_message_id then
        raise exception 'Message idempotency key reused with different payload' using errcode = 'P0001';
    end if;

    insert into public.message_attachments(
        id,message_id,conversation_id,uploader_id,attachment_type,storage_path,
        original_filename,mime_type,file_size_bytes
    )
    select u.attachment_id,p_message_id,p_conversation_id,v_user,u.attachment_type,u.storage_path,
           u.original_filename,u.mime_type,u.file_size_bytes
    from public.media_uploads u
    where u.attachment_id = any(p_attachment_ids)
    on conflict(id) do nothing;

    if (select count(*) from public.message_attachments a where a.id=any(p_attachment_ids) and a.message_id=p_message_id) <> cardinality(p_attachment_ids) then
        raise exception 'Attachment registration did not complete' using errcode = 'P0001';
    end if;

    update public.media_uploads
    set upload_status='finalized', uploaded_bytes=file_size_bytes, updated_at=now(), expires_at=now()
    where attachment_id=any(p_attachment_ids);

    return next v_message;
end;
$function$;

create or replace function public.cancel_media_upload(p_operation_id uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $function$
begin
    if auth.uid() is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    update public.media_uploads
    set upload_status='cancelled', updated_at=now(), expires_at=now()
    where id=p_operation_id
      and uploader_id=auth.uid()
      and upload_status='reserved';
end;
$function$;

revoke all on function public.create_media_upload(uuid,uuid,uuid,uuid,text,text,text,bigint) from public, anon;
revoke all on function public.finalize_media_message(uuid,uuid,uuid,text,text,uuid,uuid,uuid[]) from public, anon;
revoke all on function public.cancel_media_upload(uuid) from public, anon;
grant execute on function public.create_media_upload(uuid,uuid,uuid,uuid,text,text,text,bigint) to authenticated;
grant execute on function public.finalize_media_message(uuid,uuid,uuid,text,text,uuid,uuid,uuid[]) to authenticated;
grant execute on function public.cancel_media_upload(uuid) to authenticated;

insert into storage.buckets(id,name,public,file_size_limit,allowed_mime_types)
values (
    'chat-attachments','chat-attachments',false,52428800,
    array[
        'image/jpeg','image/png','image/webp','image/gif',
        'video/mp4','video/quicktime','video/webm',
        'audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm',
        'application/pdf','text/plain','application/msword',
        'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
        'application/vnd.ms-excel',
        'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
        'application/vnd.ms-powerpoint',
        'application/vnd.openxmlformats-officedocument.presentationml.presentation',
        'application/zip'
    ]
)
on conflict(id) do nothing;

drop policy if exists "Conversation members upload attachments" on storage.objects;
drop policy if exists "Conversation members read attachments" on storage.objects;
drop policy if exists "TapChat media reservation uploads" on storage.objects;
drop policy if exists "TapChat registered media reads" on storage.objects;

create policy "TapChat media reservation uploads"
on storage.objects for insert to authenticated
with check (
    bucket_id = 'chat-attachments'
    and private.can_upload_chat_attachment_path(name)
);

create policy "TapChat registered media reads"
on storage.objects for select to authenticated
using (
    bucket_id = 'chat-attachments'
    and private.can_read_chat_attachment_path(name)
);

drop policy if exists "TapChat owners delete cancelled uploads" on storage.objects;
create policy "TapChat owners delete cancelled uploads"
on storage.objects for delete to authenticated
using (
    bucket_id = 'chat-attachments'
    and private.can_delete_chat_attachment_path(name)
);

commit;

    ),
    constraint message_attachments_thumbnail_path_format check (
        thumbnail_storage_path is null
        or thumbnail_storage_path ~* '^[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}\.(jpg|png|webp|gif)$'
    )
);

create index if not exists message_attachments_message_created_idx
    on public.message_attachments(message_id, created_at, id);
create index if not exists message_attachments_conversation_created_idx
    on public.message_attachments(conversation_id, created_at desc);
create index if not exists message_attachments_uploader_idx
    on public.message_attachments(uploader_id, created_at desc);

create table if not exists public.media_uploads (
    id uuid primary key,
    uploader_id uuid not null references auth.users(id) on delete cascade,
    conversation_id uuid not null references public.conversations(id) on delete cascade,
    message_id uuid not null,
    attachment_id uuid not null unique,
    attachment_type text not null check (attachment_type in ('IMAGE','VIDEO','AUDIO','VOICE','DOCUMENT')),
    storage_path text not null unique,
    original_filename text not null check (
        length(original_filename) between 1 and 255
        and position('/' in original_filename) = 0
        and position(chr(92) in original_filename) = 0
        and original_filename !~ '[[:cntrl:]]'
    ),
    mime_type text not null,
    file_size_bytes bigint not null check (file_size_bytes between 1 and 52428800),
    uploaded_bytes bigint not null default 0 check (uploaded_bytes between 0 and file_size_bytes),
    upload_status text not null default 'reserved' check (upload_status in ('reserved','finalized','cancelled','expired')),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    expires_at timestamptz not null default (now() + interval '24 hours'),
    constraint media_uploads_path_format check (
        storage_path ~* '^[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}\.(jpg|png|webp|gif|mp4|mov|webm|mp3|m4a|aac|ogg|wav|weba|pdf|txt|doc|docx|xls|xlsx|ppt|pptx|zip)$'
    )
);
create index if not exists media_uploads_expiry_idx
    on public.media_uploads(expires_at) where upload_status = 'reserved';
create index if not exists media_uploads_conversation_idx
    on public.media_uploads(conversation_id, created_at desc);

alter table public.message_attachments enable row level security;
alter table public.media_uploads enable row level security;
revoke all on public.message_attachments from public, anon, authenticated;
revoke all on public.media_uploads from public, anon, authenticated;
grant select on public.message_attachments to authenticated;

drop policy if exists "Active members can read message attachments" on public.message_attachments;
create policy "Active members can read message attachments"
on public.message_attachments for select to authenticated
using (
    private.is_active_conversation_member(conversation_id)
    and exists (
        select 1 from public.messages m
        where m.id = message_id
          and m.conversation_id = message_attachments.conversation_id
          and m.deleted_at is null
    )
    and not exists (
        select 1 from public.message_user_deletions d
        where d.message_id = message_attachments.message_id
          and d.user_id = (select auth.uid())
    )
);

create or replace function private.can_upload_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1
        from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status = 'reserved'
          and u.expires_at > now()
          and private.is_active_conversation_member(u.conversation_id)
    );
$function$;

create or replace function private.can_read_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1
        from public.message_attachments a
        join public.messages m on m.id = a.message_id and m.conversation_id = a.conversation_id
        where (a.storage_path = p_path or a.thumbnail_storage_path = p_path)
          and m.deleted_at is null
          and private.is_active_conversation_member(a.conversation_id)
          and not exists (
              select 1 from public.message_user_deletions d
              where d.message_id = a.message_id and d.user_id = auth.uid()
          )
    ) or exists (
        select 1 from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status in ('reserved','cancelled')
    );
$function$;
revoke all on function private.can_upload_chat_attachment_path(text) from public, anon;
revoke all on function private.can_read_chat_attachment_path(text) from public, anon;
create or replace function private.can_delete_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1 from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status = 'cancelled'
    );
$function$;
revoke all on function private.can_delete_chat_attachment_path(text) from public, anon;
grant execute on function private.can_upload_chat_attachment_path(text) to authenticated;
grant execute on function private.can_read_chat_attachment_path(text) to authenticated;
grant execute on function private.can_delete_chat_attachment_path(text) to authenticated;

create or replace function public.create_media_upload(
    p_operation_id uuid,
    p_conversation_id uuid,
    p_message_id uuid,
    p_attachment_id uuid,
    p_attachment_type text,
    p_original_filename text,
    p_mime_type text,
    p_file_size_bytes bigint
)
returns table(attachment_id uuid, storage_path text, expires_at timestamptz)
language plpgsql
security definer
set search_path = ''
as $function$
declare
    v_user uuid := auth.uid();
    v_path text;
    v_existing public.media_uploads%rowtype;
    v_expires timestamptz;
    v_mime_allowed boolean;
begin
    if v_user is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    if p_operation_id is null or p_conversation_id is null or p_message_id is null or p_attachment_id is null then
        raise exception 'Invalid media upload identifiers' using errcode = '22023';
    end if;
    if not private.is_active_conversation_member(p_conversation_id) then
        raise exception 'Conversation not found' using errcode = 'P0001';
    end if;
    if p_attachment_type not in ('IMAGE','VIDEO','AUDIO','VOICE','DOCUMENT')
       or p_file_size_bytes not between 1 and 52428800
       or p_original_filename is null
       or length(p_original_filename) not between 1 and 255
       or position('/' in p_original_filename) > 0
       or position(chr(92) in p_original_filename) > 0
       or p_original_filename ~ '[[:cntrl:]]' then
        raise exception 'Invalid attachment metadata' using errcode = '22023';
    end if;

    v_mime_allowed := case p_attachment_type
        when 'IMAGE' then p_mime_type in ('image/jpeg','image/png','image/webp','image/gif')
        when 'VIDEO' then p_mime_type in ('video/mp4','video/quicktime','video/webm')
        when 'AUDIO' then p_mime_type in ('audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm')
        when 'VOICE' then p_mime_type in ('audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm')
        when 'DOCUMENT' then p_mime_type in (
            'application/pdf','text/plain','application/msword',
            'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
            'application/vnd.ms-excel',
            'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
            'application/vnd.ms-powerpoint',
            'application/vnd.openxmlformats-officedocument.presentationml.presentation',
            'application/zip'
        )
        else false
    end;
    if not coalesce(v_mime_allowed,false) then
        raise exception 'Unsupported attachment MIME type' using errcode = '22023';
    end if;

    v_path := p_conversation_id::text || '/' || v_user::text || '/' || p_message_id::text || '/' || p_attachment_id::text;
    select * into v_existing from public.media_uploads u where u.id = p_operation_id for update;
    if found then
        if v_existing.uploader_id is distinct from v_user
           or v_existing.conversation_id is distinct from p_conversation_id
           or v_existing.message_id is distinct from p_message_id
           or v_existing.attachment_id is distinct from p_attachment_id
           or v_existing.attachment_type is distinct from p_attachment_type
           or v_existing.original_filename is distinct from p_original_filename
           or v_existing.mime_type is distinct from p_mime_type
           or v_existing.file_size_bytes is distinct from p_file_size_bytes
           or v_existing.storage_path is distinct from v_path
           or v_existing.upload_status not in ('reserved','finalized')
           or (v_existing.upload_status = 'reserved' and v_existing.expires_at <= now()) then
            raise exception 'Upload operation ID is expired or was reused with different metadata' using errcode = 'P0001';
        end if;
        return query select v_existing.attachment_id, v_existing.storage_path, v_existing.expires_at;
        return;
    end if;

    v_expires := now() + interval '24 hours';
    insert into public.media_uploads(
        id,uploader_id,conversation_id,message_id,attachment_id,attachment_type,
        storage_path,original_filename,mime_type,file_size_bytes,expires_at
    ) values (
        p_operation_id,v_user,p_conversation_id,p_message_id,p_attachment_id,p_attachment_type,
        v_path,p_original_filename,p_mime_type,p_file_size_bytes,v_expires
    );
    return query select p_attachment_id, v_path, v_expires;
end;
$function$;

create or replace function public.finalize_media_message(
    p_conversation_id uuid,
    p_message_id uuid,
    p_client_message_id uuid,
    p_caption text,
    p_message_type text,
    p_reply_to_message_id uuid,
    p_forwarded_from_message_id uuid,
    p_attachment_ids uuid[]
)
returns setof public.messages
language plpgsql
security definer
set search_path = ''
as $function$
declare
    v_user uuid := auth.uid();
    v_message public.messages%rowtype;
    v_count integer;
    v_expected_type text;
begin
    if v_user is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    if not private.is_active_conversation_member(p_conversation_id) then
        raise exception 'Conversation not found' using errcode = 'P0001';
    end if;
    if p_message_id is null or p_client_message_id is null
       or p_message_type not in ('image','video','audio','voice','document')
       or p_caption is null or length(p_caption) > 10000
       or p_attachment_ids is null
       or cardinality(p_attachment_ids) not between 1 and 10 then
        raise exception 'Invalid media message payload' using errcode = '22023';
    end if;
    if cardinality(p_attachment_ids) <> (select count(distinct x) from unnest(p_attachment_ids) as x) then
        raise exception 'Duplicate attachment identifiers' using errcode = '22023';
    end if;
    if p_reply_to_message_id is not null and not exists (
        select 1 from public.messages m
        where m.id=p_reply_to_message_id and m.conversation_id=p_conversation_id and m.deleted_at is null
    ) then
        raise exception 'Reply target unavailable' using errcode = '22023';
    end if;
    if p_forwarded_from_message_id is not null and not exists (
        select 1 from public.messages m
        where m.id=p_forwarded_from_message_id
          and private.is_active_conversation_member(m.conversation_id)
          and m.deleted_at is null
    ) then
        raise exception 'Forward source unavailable' using errcode = '22023';
    end if;

    v_expected_type := upper(p_message_type);
    select count(*) into v_count
    from public.media_uploads u
    where u.attachment_id = any(p_attachment_ids)
      and u.uploader_id = v_user
      and u.conversation_id = p_conversation_id
      and u.message_id = p_message_id
      and u.attachment_type = v_expected_type
      and u.upload_status in ('reserved','finalized')
      and (u.upload_status = 'finalized' or u.expires_at > now());
    if v_count <> cardinality(p_attachment_ids) then
        raise exception 'One or more attachment upload reservations are unavailable' using errcode = 'P0001';
    end if;

    if exists (
        select 1
        from public.media_uploads u
        where u.attachment_id = any(p_attachment_ids)
          and not exists (
              select 1
              from storage.objects o
              where o.bucket_id = 'chat-attachments'
                and o.name = u.storage_path
                and coalesce(nullif(o.metadata->>'size','')::bigint,-1) = u.file_size_bytes
          )
    ) then
        raise exception 'Uploaded object missing or size verification failed' using errcode = 'P0001';
    end if;

    insert into public.messages(
        id,conversation_id,sender_id,client_message_id,body,message_type,
        reply_to_id,forwarded_from_message_id,metadata
    ) values (
        p_message_id,p_conversation_id,v_user,p_client_message_id,p_caption,p_message_type,
        p_reply_to_message_id,p_forwarded_from_message_id,
        jsonb_build_object('attachment_ids',to_jsonb(p_attachment_ids))
    ) on conflict(sender_id,client_message_id) do nothing;

    select * into v_message
    from public.messages m
    where m.sender_id=v_user and m.client_message_id=p_client_message_id;
    if v_message.id is null
       or v_message.id <> p_message_id
       or v_message.conversation_id <> p_conversation_id
       or v_message.body <> p_caption
       or v_message.message_type <> p_message_type
       or v_message.reply_to_id is distinct from p_reply_to_message_id
       or v_message.forwarded_from_message_id is distinct from p_forwarded_from_message_id then
        raise exception 'Message idempotency key reused with different payload' using errcode = 'P0001';
    end if;

    insert into public.message_attachments(
        id,message_id,conversation_id,uploader_id,attachment_type,storage_path,
        original_filename,mime_type,file_size_bytes
    )
    select u.attachment_id,p_message_id,p_conversation_id,v_user,u.attachment_type,u.storage_path,
           u.original_filename,u.mime_type,u.file_size_bytes
    from public.media_uploads u
    where u.attachment_id = any(p_attachment_ids)
    on conflict(id) do nothing;

    if (select count(*) from public.message_attachments a where a.id=any(p_attachment_ids) and a.message_id=p_message_id) <> cardinality(p_attachment_ids) then
        raise exception 'Attachment registration did not complete' using errcode = 'P0001';
    end if;

    update public.media_uploads
    set upload_status='finalized', uploaded_bytes=file_size_bytes, updated_at=now(), expires_at=now()
    where attachment_id=any(p_attachment_ids);

    return next v_message;
end;
$function$;

create or replace function public.cancel_media_upload(p_operation_id uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $function$
begin
    if auth.uid() is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    update public.media_uploads
    set upload_status='cancelled', updated_at=now(), expires_at=now()
    where id=p_operation_id
      and uploader_id=auth.uid()
      and upload_status='reserved';
end;
$function$;

revoke all on function public.create_media_upload(uuid,uuid,uuid,uuid,text,text,text,bigint) from public, anon;
revoke all on function public.finalize_media_message(uuid,uuid,uuid,text,text,uuid,uuid,uuid[]) from public, anon;
revoke all on function public.cancel_media_upload(uuid) from public, anon;
grant execute on function public.create_media_upload(uuid,uuid,uuid,uuid,text,text,text,bigint) to authenticated;
grant execute on function public.finalize_media_message(uuid,uuid,uuid,text,text,uuid,uuid,uuid[]) to authenticated;
grant execute on function public.cancel_media_upload(uuid) to authenticated;

insert into storage.buckets(id,name,public,file_size_limit,allowed_mime_types)
values (
    'chat-attachments','chat-attachments',false,52428800,
    array[
        'image/jpeg','image/png','image/webp','image/gif',
        'video/mp4','video/quicktime','video/webm',
        'audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm',
        'application/pdf','text/plain','application/msword',
        'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
        'application/vnd.ms-excel',
        'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
        'application/vnd.ms-powerpoint',
        'application/vnd.openxmlformats-officedocument.presentationml.presentation',
        'application/zip'
    ]
)
on conflict(id) do nothing;

drop policy if exists "Conversation members upload attachments" on storage.objects;
drop policy if exists "Conversation members read attachments" on storage.objects;
drop policy if exists "TapChat media reservation uploads" on storage.objects;
drop policy if exists "TapChat registered media reads" on storage.objects;

create policy "TapChat media reservation uploads"
on storage.objects for insert to authenticated
with check (
    bucket_id = 'chat-attachments'
    and private.can_upload_chat_attachment_path(name)
);

create policy "TapChat registered media reads"
on storage.objects for select to authenticated
using (
    bucket_id = 'chat-attachments'
    and private.can_read_chat_attachment_path(name)
);

drop policy if exists "TapChat owners delete cancelled uploads" on storage.objects;
create policy "TapChat owners delete cancelled uploads"
on storage.objects for delete to authenticated
using (
    bucket_id = 'chat-attachments'
    and private.can_delete_chat_attachment_path(name)
);

commit;

    )
);

create index if not exists message_attachments_message_created_idx
    on public.message_attachments(message_id, created_at, id);
create index if not exists message_attachments_conversation_created_idx
    on public.message_attachments(conversation_id, created_at desc);
create index if not exists message_attachments_uploader_idx
    on public.message_attachments(uploader_id, created_at desc);

create table if not exists public.media_uploads (
    id uuid primary key,
    uploader_id uuid not null references auth.users(id) on delete cascade,
    conversation_id uuid not null references public.conversations(id) on delete cascade,
    message_id uuid not null,
    attachment_id uuid not null unique,
    attachment_type text not null check (attachment_type in ('IMAGE','VIDEO','AUDIO','VOICE','DOCUMENT')),
    storage_path text not null unique,
    original_filename text not null check (
        length(original_filename) between 1 and 255
        and position('/' in original_filename) = 0
        and position(chr(92) in original_filename) = 0
        and original_filename !~ '[[:cntrl:]]'
    ),
    mime_type text not null,
    file_size_bytes bigint not null check (file_size_bytes between 1 and 52428800),
    uploaded_bytes bigint not null default 0 check (uploaded_bytes between 0 and file_size_bytes),
    upload_status text not null default 'reserved' check (upload_status in ('reserved','finalized','cancelled','expired')),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    expires_at timestamptz not null default (now() + interval '24 hours'),
    constraint media_uploads_path_format check (
        storage_path ~* '^[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}\.(jpg|png|webp|gif|mp4|mov|webm|mp3|m4a|aac|ogg|wav|weba|pdf|txt|doc|docx|xls|xlsx|ppt|pptx|zip)$'
    )
);
create index if not exists media_uploads_expiry_idx
    on public.media_uploads(expires_at) where upload_status = 'reserved';
create index if not exists media_uploads_conversation_idx
    on public.media_uploads(conversation_id, created_at desc);

alter table public.message_attachments enable row level security;
alter table public.media_uploads enable row level security;
revoke all on public.message_attachments from public, anon, authenticated;
revoke all on public.media_uploads from public, anon, authenticated;
grant select on public.message_attachments to authenticated;

drop policy if exists "Active members can read message attachments" on public.message_attachments;
create policy "Active members can read message attachments"
on public.message_attachments for select to authenticated
using (
    private.is_active_conversation_member(conversation_id)
    and exists (
        select 1 from public.messages m
        where m.id = message_id
          and m.conversation_id = message_attachments.conversation_id
          and m.deleted_at is null
    )
    and not exists (
        select 1 from public.message_user_deletions d
        where d.message_id = message_attachments.message_id
          and d.user_id = (select auth.uid())
    )
);

create or replace function private.can_upload_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1
        from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status = 'reserved'
          and u.expires_at > now()
          and private.is_active_conversation_member(u.conversation_id)
    );
$function$;

create or replace function private.can_read_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1
        from public.message_attachments a
        join public.messages m on m.id = a.message_id and m.conversation_id = a.conversation_id
        where (a.storage_path = p_path or a.thumbnail_storage_path = p_path)
          and m.deleted_at is null
          and private.is_active_conversation_member(a.conversation_id)
          and not exists (
              select 1 from public.message_user_deletions d
              where d.message_id = a.message_id and d.user_id = auth.uid()
          )
    ) or exists (
        select 1 from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status in ('reserved','cancelled')
    );
$function$;
revoke all on function private.can_upload_chat_attachment_path(text) from public, anon;
revoke all on function private.can_read_chat_attachment_path(text) from public, anon;
create or replace function private.can_delete_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1 from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status = 'cancelled'
    );
$function$;
revoke all on function private.can_delete_chat_attachment_path(text) from public, anon;
grant execute on function private.can_upload_chat_attachment_path(text) to authenticated;
grant execute on function private.can_read_chat_attachment_path(text) to authenticated;
grant execute on function private.can_delete_chat_attachment_path(text) to authenticated;

create or replace function public.create_media_upload(
    p_operation_id uuid,
    p_conversation_id uuid,
    p_message_id uuid,
    p_attachment_id uuid,
    p_attachment_type text,
    p_original_filename text,
    p_mime_type text,
    p_file_size_bytes bigint
)
returns table(attachment_id uuid, storage_path text, expires_at timestamptz)
language plpgsql
security definer
set search_path = ''
as $function$
declare
    v_user uuid := auth.uid();
    v_path text;
    v_existing public.media_uploads%rowtype;
    v_expires timestamptz;
    v_mime_allowed boolean;
begin
    if v_user is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    if p_operation_id is null or p_conversation_id is null or p_message_id is null or p_attachment_id is null then
        raise exception 'Invalid media upload identifiers' using errcode = '22023';
    end if;
    if not private.is_active_conversation_member(p_conversation_id) then
        raise exception 'Conversation not found' using errcode = 'P0001';
    end if;
    if p_attachment_type not in ('IMAGE','VIDEO','AUDIO','VOICE','DOCUMENT')
       or p_file_size_bytes not between 1 and 52428800
       or p_original_filename is null
       or length(p_original_filename) not between 1 and 255
       or position('/' in p_original_filename) > 0
       or position(chr(92) in p_original_filename) > 0
       or p_original_filename ~ '[[:cntrl:]]' then
        raise exception 'Invalid attachment metadata' using errcode = '22023';
    end if;

    v_mime_allowed := case p_attachment_type
        when 'IMAGE' then p_mime_type in ('image/jpeg','image/png','image/webp','image/gif')
        when 'VIDEO' then p_mime_type in ('video/mp4','video/quicktime','video/webm')
        when 'AUDIO' then p_mime_type in ('audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm')
        when 'VOICE' then p_mime_type in ('audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm')
        when 'DOCUMENT' then p_mime_type in (
            'application/pdf','text/plain','application/msword',
            'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
            'application/vnd.ms-excel',
            'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
            'application/vnd.ms-powerpoint',
            'application/vnd.openxmlformats-officedocument.presentationml.presentation',
            'application/zip'
        )
        else false
    end;
    if not coalesce(v_mime_allowed,false) then
        raise exception 'Unsupported attachment MIME type' using errcode = '22023';
    end if;

    v_path := p_conversation_id::text || '/' || v_user::text || '/' || p_message_id::text || '/' || p_attachment_id::text;
    select * into v_existing from public.media_uploads u where u.id = p_operation_id for update;
    if found then
        if v_existing.uploader_id is distinct from v_user
           or v_existing.conversation_id is distinct from p_conversation_id
           or v_existing.message_id is distinct from p_message_id
           or v_existing.attachment_id is distinct from p_attachment_id
           or v_existing.attachment_type is distinct from p_attachment_type
           or v_existing.original_filename is distinct from p_original_filename
           or v_existing.mime_type is distinct from p_mime_type
           or v_existing.file_size_bytes is distinct from p_file_size_bytes
           or v_existing.storage_path is distinct from v_path
           or v_existing.upload_status not in ('reserved','finalized')
           or (v_existing.upload_status = 'reserved' and v_existing.expires_at <= now()) then
            raise exception 'Upload operation ID is expired or was reused with different metadata' using errcode = 'P0001';
        end if;
        return query select v_existing.attachment_id, v_existing.storage_path, v_existing.expires_at;
        return;
    end if;

    v_expires := now() + interval '24 hours';
    insert into public.media_uploads(
        id,uploader_id,conversation_id,message_id,attachment_id,attachment_type,
        storage_path,original_filename,mime_type,file_size_bytes,expires_at
    ) values (
        p_operation_id,v_user,p_conversation_id,p_message_id,p_attachment_id,p_attachment_type,
        v_path,p_original_filename,p_mime_type,p_file_size_bytes,v_expires
    );
    return query select p_attachment_id, v_path, v_expires;
end;
$function$;

create or replace function public.finalize_media_message(
    p_conversation_id uuid,
    p_message_id uuid,
    p_client_message_id uuid,
    p_caption text,
    p_message_type text,
    p_reply_to_message_id uuid,
    p_forwarded_from_message_id uuid,
    p_attachment_ids uuid[]
)
returns setof public.messages
language plpgsql
security definer
set search_path = ''
as $function$
declare
    v_user uuid := auth.uid();
    v_message public.messages%rowtype;
    v_count integer;
    v_expected_type text;
begin
    if v_user is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    if not private.is_active_conversation_member(p_conversation_id) then
        raise exception 'Conversation not found' using errcode = 'P0001';
    end if;
    if p_message_id is null or p_client_message_id is null
       or p_message_type not in ('image','video','audio','voice','document')
       or p_caption is null or length(p_caption) > 10000
       or p_attachment_ids is null
       or cardinality(p_attachment_ids) not between 1 and 10 then
        raise exception 'Invalid media message payload' using errcode = '22023';
    end if;
    if cardinality(p_attachment_ids) <> (select count(distinct x) from unnest(p_attachment_ids) as x) then
        raise exception 'Duplicate attachment identifiers' using errcode = '22023';
    end if;
    if p_reply_to_message_id is not null and not exists (
        select 1 from public.messages m
        where m.id=p_reply_to_message_id and m.conversation_id=p_conversation_id and m.deleted_at is null
    ) then
        raise exception 'Reply target unavailable' using errcode = '22023';
    end if;
    if p_forwarded_from_message_id is not null and not exists (
        select 1 from public.messages m
        where m.id=p_forwarded_from_message_id
          and private.is_active_conversation_member(m.conversation_id)
          and m.deleted_at is null
    ) then
        raise exception 'Forward source unavailable' using errcode = '22023';
    end if;

    v_expected_type := upper(p_message_type);
    select count(*) into v_count
    from public.media_uploads u
    where u.attachment_id = any(p_attachment_ids)
      and u.uploader_id = v_user
      and u.conversation_id = p_conversation_id
      and u.message_id = p_message_id
      and u.attachment_type = v_expected_type
      and u.upload_status in ('reserved','finalized')
      and (u.upload_status = 'finalized' or u.expires_at > now());
    if v_count <> cardinality(p_attachment_ids) then
        raise exception 'One or more attachment upload reservations are unavailable' using errcode = 'P0001';
    end if;

    if exists (
        select 1
        from public.media_uploads u
        where u.attachment_id = any(p_attachment_ids)
          and not exists (
              select 1
              from storage.objects o
              where o.bucket_id = 'chat-attachments'
                and o.name = u.storage_path
                and coalesce(nullif(o.metadata->>'size','')::bigint,-1) = u.file_size_bytes
          )
    ) then
        raise exception 'Uploaded object missing or size verification failed' using errcode = 'P0001';
    end if;

    insert into public.messages(
        id,conversation_id,sender_id,client_message_id,body,message_type,
        reply_to_id,forwarded_from_message_id,metadata
    ) values (
        p_message_id,p_conversation_id,v_user,p_client_message_id,p_caption,p_message_type,
        p_reply_to_message_id,p_forwarded_from_message_id,
        jsonb_build_object('attachment_ids',to_jsonb(p_attachment_ids))
    ) on conflict(sender_id,client_message_id) do nothing;

    select * into v_message
    from public.messages m
    where m.sender_id=v_user and m.client_message_id=p_client_message_id;
    if v_message.id is null
       or v_message.id <> p_message_id
       or v_message.conversation_id <> p_conversation_id
       or v_message.body <> p_caption
       or v_message.message_type <> p_message_type
       or v_message.reply_to_id is distinct from p_reply_to_message_id
       or v_message.forwarded_from_message_id is distinct from p_forwarded_from_message_id then
        raise exception 'Message idempotency key reused with different payload' using errcode = 'P0001';
    end if;

    insert into public.message_attachments(
        id,message_id,conversation_id,uploader_id,attachment_type,storage_path,
        original_filename,mime_type,file_size_bytes
    )
    select u.attachment_id,p_message_id,p_conversation_id,v_user,u.attachment_type,u.storage_path,
           u.original_filename,u.mime_type,u.file_size_bytes
    from public.media_uploads u
    where u.attachment_id = any(p_attachment_ids)
    on conflict(id) do nothing;

    if (select count(*) from public.message_attachments a where a.id=any(p_attachment_ids) and a.message_id=p_message_id) <> cardinality(p_attachment_ids) then
        raise exception 'Attachment registration did not complete' using errcode = 'P0001';
    end if;

    update public.media_uploads
    set upload_status='finalized', uploaded_bytes=file_size_bytes, updated_at=now(), expires_at=now()
    where attachment_id=any(p_attachment_ids);

    return next v_message;
end;
$function$;

create or replace function public.cancel_media_upload(p_operation_id uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $function$
begin
    if auth.uid() is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    update public.media_uploads
    set upload_status='cancelled', updated_at=now(), expires_at=now()
    where id=p_operation_id
      and uploader_id=auth.uid()
      and upload_status='reserved';
end;
$function$;

revoke all on function public.create_media_upload(uuid,uuid,uuid,uuid,text,text,text,bigint) from public, anon;
revoke all on function public.finalize_media_message(uuid,uuid,uuid,text,text,uuid,uuid,uuid[]) from public, anon;
revoke all on function public.cancel_media_upload(uuid) from public, anon;
grant execute on function public.create_media_upload(uuid,uuid,uuid,uuid,text,text,text,bigint) to authenticated;
grant execute on function public.finalize_media_message(uuid,uuid,uuid,text,text,uuid,uuid,uuid[]) to authenticated;
grant execute on function public.cancel_media_upload(uuid) to authenticated;

insert into storage.buckets(id,name,public,file_size_limit,allowed_mime_types)
values (
    'chat-attachments','chat-attachments',false,52428800,
    array[
        'image/jpeg','image/png','image/webp','image/gif',
        'video/mp4','video/quicktime','video/webm',
        'audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm',
        'application/pdf','text/plain','application/msword',
        'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
        'application/vnd.ms-excel',
        'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
        'application/vnd.ms-powerpoint',
        'application/vnd.openxmlformats-officedocument.presentationml.presentation',
        'application/zip'
    ]
)
on conflict(id) do nothing;

drop policy if exists "Conversation members upload attachments" on storage.objects;
drop policy if exists "Conversation members read attachments" on storage.objects;
drop policy if exists "TapChat media reservation uploads" on storage.objects;
drop policy if exists "TapChat registered media reads" on storage.objects;

create policy "TapChat media reservation uploads"
on storage.objects for insert to authenticated
with check (
    bucket_id = 'chat-attachments'
    and private.can_upload_chat_attachment_path(name)
);

create policy "TapChat registered media reads"
on storage.objects for select to authenticated
using (
    bucket_id = 'chat-attachments'
    and private.can_read_chat_attachment_path(name)
);

drop policy if exists "TapChat owners delete cancelled uploads" on storage.objects;
create policy "TapChat owners delete cancelled uploads"
on storage.objects for delete to authenticated
using (
    bucket_id = 'chat-attachments'
    and private.can_delete_chat_attachment_path(name)
);

commit;

    ),
    constraint message_attachments_thumbnail_path_format check (
        thumbnail_storage_path is null
        or thumbnail_storage_path ~* '^[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}\.(jpg|png|webp|gif)$'
    )
);

create index if not exists message_attachments_message_created_idx
    on public.message_attachments(message_id, created_at, id);
create index if not exists message_attachments_conversation_created_idx
    on public.message_attachments(conversation_id, created_at desc);
create index if not exists message_attachments_uploader_idx
    on public.message_attachments(uploader_id, created_at desc);

create table if not exists public.media_uploads (
    id uuid primary key,
    uploader_id uuid not null references auth.users(id) on delete cascade,
    conversation_id uuid not null references public.conversations(id) on delete cascade,
    message_id uuid not null,
    attachment_id uuid not null unique,
    attachment_type text not null check (attachment_type in ('IMAGE','VIDEO','AUDIO','VOICE','DOCUMENT')),
    storage_path text not null unique,
    original_filename text not null check (
        length(original_filename) between 1 and 255
        and position('/' in original_filename) = 0
        and position(chr(92) in original_filename) = 0
        and original_filename !~ '[[:cntrl:]]'
    ),
    mime_type text not null,
    file_size_bytes bigint not null check (file_size_bytes between 1 and 52428800),
    uploaded_bytes bigint not null default 0 check (uploaded_bytes between 0 and file_size_bytes),
    upload_status text not null default 'reserved' check (upload_status in ('reserved','finalized','cancelled','expired')),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    expires_at timestamptz not null default (now() + interval '24 hours'),
    constraint media_uploads_path_format check (
        storage_path ~* '^[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}\.(jpg|png|webp|gif|mp4|mov|webm|mp3|m4a|aac|ogg|wav|weba|pdf|txt|doc|docx|xls|xlsx|ppt|pptx|zip)$'
    )
);
create index if not exists media_uploads_expiry_idx
    on public.media_uploads(expires_at) where upload_status = 'reserved';
create index if not exists media_uploads_conversation_idx
    on public.media_uploads(conversation_id, created_at desc);

alter table public.message_attachments enable row level security;
alter table public.media_uploads enable row level security;
revoke all on public.message_attachments from public, anon, authenticated;
revoke all on public.media_uploads from public, anon, authenticated;
grant select on public.message_attachments to authenticated;

drop policy if exists "Active members can read message attachments" on public.message_attachments;
create policy "Active members can read message attachments"
on public.message_attachments for select to authenticated
using (
    private.is_active_conversation_member(conversation_id)
    and exists (
        select 1 from public.messages m
        where m.id = message_id
          and m.conversation_id = message_attachments.conversation_id
          and m.deleted_at is null
    )
    and not exists (
        select 1 from public.message_user_deletions d
        where d.message_id = message_attachments.message_id
          and d.user_id = (select auth.uid())
    )
);

create or replace function private.can_upload_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1
        from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status = 'reserved'
          and u.expires_at > now()
          and private.is_active_conversation_member(u.conversation_id)
    );
$function$;

create or replace function private.can_read_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1
        from public.message_attachments a
        join public.messages m on m.id = a.message_id and m.conversation_id = a.conversation_id
        where (a.storage_path = p_path or a.thumbnail_storage_path = p_path)
          and m.deleted_at is null
          and private.is_active_conversation_member(a.conversation_id)
          and not exists (
              select 1 from public.message_user_deletions d
              where d.message_id = a.message_id and d.user_id = auth.uid()
          )
    ) or exists (
        select 1 from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status in ('reserved','cancelled')
    );
$function$;
revoke all on function private.can_upload_chat_attachment_path(text) from public, anon;
revoke all on function private.can_read_chat_attachment_path(text) from public, anon;
create or replace function private.can_delete_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1 from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status = 'cancelled'
    );
$function$;
revoke all on function private.can_delete_chat_attachment_path(text) from public, anon;
grant execute on function private.can_upload_chat_attachment_path(text) to authenticated;
grant execute on function private.can_read_chat_attachment_path(text) to authenticated;
grant execute on function private.can_delete_chat_attachment_path(text) to authenticated;

create or replace function public.create_media_upload(
    p_operation_id uuid,
    p_conversation_id uuid,
    p_message_id uuid,
    p_attachment_id uuid,
    p_attachment_type text,
    p_original_filename text,
    p_mime_type text,
    p_file_size_bytes bigint
)
returns table(attachment_id uuid, storage_path text, expires_at timestamptz)
language plpgsql
security definer
set search_path = ''
as $function$
declare
    v_user uuid := auth.uid();
    v_path text;
    v_existing public.media_uploads%rowtype;
    v_expires timestamptz;
    v_mime_allowed boolean;
begin
    if v_user is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    if p_operation_id is null or p_conversation_id is null or p_message_id is null or p_attachment_id is null then
        raise exception 'Invalid media upload identifiers' using errcode = '22023';
    end if;
    if not private.is_active_conversation_member(p_conversation_id) then
        raise exception 'Conversation not found' using errcode = 'P0001';
    end if;
    if p_attachment_type not in ('IMAGE','VIDEO','AUDIO','VOICE','DOCUMENT')
       or p_file_size_bytes not between 1 and 52428800
       or p_original_filename is null
       or length(p_original_filename) not between 1 and 255
       or position('/' in p_original_filename) > 0
       or position(chr(92) in p_original_filename) > 0
       or p_original_filename ~ '[[:cntrl:]]' then
        raise exception 'Invalid attachment metadata' using errcode = '22023';
    end if;

    v_mime_allowed := case p_attachment_type
        when 'IMAGE' then p_mime_type in ('image/jpeg','image/png','image/webp','image/gif')
        when 'VIDEO' then p_mime_type in ('video/mp4','video/quicktime','video/webm')
        when 'AUDIO' then p_mime_type in ('audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm')
        when 'VOICE' then p_mime_type in ('audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm')
        when 'DOCUMENT' then p_mime_type in (
            'application/pdf','text/plain','application/msword',
            'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
            'application/vnd.ms-excel',
            'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
            'application/vnd.ms-powerpoint',
            'application/vnd.openxmlformats-officedocument.presentationml.presentation',
            'application/zip'
        )
        else false
    end;
    if not coalesce(v_mime_allowed,false) then
        raise exception 'Unsupported attachment MIME type' using errcode = '22023';
    end if;

    v_path := p_conversation_id::text || '/' || v_user::text || '/' || p_message_id::text || '/' || p_attachment_id::text;
    select * into v_existing from public.media_uploads u where u.id = p_operation_id for update;
    if found then
        if v_existing.uploader_id is distinct from v_user
           or v_existing.conversation_id is distinct from p_conversation_id
           or v_existing.message_id is distinct from p_message_id
           or v_existing.attachment_id is distinct from p_attachment_id
           or v_existing.attachment_type is distinct from p_attachment_type
           or v_existing.original_filename is distinct from p_original_filename
           or v_existing.mime_type is distinct from p_mime_type
           or v_existing.file_size_bytes is distinct from p_file_size_bytes
           or v_existing.storage_path is distinct from v_path
           or v_existing.upload_status not in ('reserved','finalized')
           or (v_existing.upload_status = 'reserved' and v_existing.expires_at <= now()) then
            raise exception 'Upload operation ID is expired or was reused with different metadata' using errcode = 'P0001';
        end if;
        return query select v_existing.attachment_id, v_existing.storage_path, v_existing.expires_at;
        return;
    end if;

    v_expires := now() + interval '24 hours';
    insert into public.media_uploads(
        id,uploader_id,conversation_id,message_id,attachment_id,attachment_type,
        storage_path,original_filename,mime_type,file_size_bytes,expires_at
    ) values (
        p_operation_id,v_user,p_conversation_id,p_message_id,p_attachment_id,p_attachment_type,
        v_path,p_original_filename,p_mime_type,p_file_size_bytes,v_expires
    );
    return query select p_attachment_id, v_path, v_expires;
end;
$function$;

create or replace function public.finalize_media_message(
    p_conversation_id uuid,
    p_message_id uuid,
    p_client_message_id uuid,
    p_caption text,
    p_message_type text,
    p_reply_to_message_id uuid,
    p_forwarded_from_message_id uuid,
    p_attachment_ids uuid[]
)
returns setof public.messages
language plpgsql
security definer
set search_path = ''
as $function$
declare
    v_user uuid := auth.uid();
    v_message public.messages%rowtype;
    v_count integer;
    v_expected_type text;
begin
    if v_user is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    if not private.is_active_conversation_member(p_conversation_id) then
        raise exception 'Conversation not found' using errcode = 'P0001';
    end if;
    if p_message_id is null or p_client_message_id is null
       or p_message_type not in ('image','video','audio','voice','document')
       or p_caption is null or length(p_caption) > 10000
       or p_attachment_ids is null
       or cardinality(p_attachment_ids) not between 1 and 10 then
        raise exception 'Invalid media message payload' using errcode = '22023';
    end if;
    if cardinality(p_attachment_ids) <> (select count(distinct x) from unnest(p_attachment_ids) as x) then
        raise exception 'Duplicate attachment identifiers' using errcode = '22023';
    end if;
    if p_reply_to_message_id is not null and not exists (
        select 1 from public.messages m
        where m.id=p_reply_to_message_id and m.conversation_id=p_conversation_id and m.deleted_at is null
    ) then
        raise exception 'Reply target unavailable' using errcode = '22023';
    end if;
    if p_forwarded_from_message_id is not null and not exists (
        select 1 from public.messages m
        where m.id=p_forwarded_from_message_id
          and private.is_active_conversation_member(m.conversation_id)
          and m.deleted_at is null
    ) then
        raise exception 'Forward source unavailable' using errcode = '22023';
    end if;

    v_expected_type := upper(p_message_type);
    select count(*) into v_count
    from public.media_uploads u
    where u.attachment_id = any(p_attachment_ids)
      and u.uploader_id = v_user
      and u.conversation_id = p_conversation_id
      and u.message_id = p_message_id
      and u.attachment_type = v_expected_type
      and u.upload_status in ('reserved','finalized')
      and (u.upload_status = 'finalized' or u.expires_at > now());
    if v_count <> cardinality(p_attachment_ids) then
        raise exception 'One or more attachment upload reservations are unavailable' using errcode = 'P0001';
    end if;

    if exists (
        select 1
        from public.media_uploads u
        where u.attachment_id = any(p_attachment_ids)
          and not exists (
              select 1
              from storage.objects o
              where o.bucket_id = 'chat-attachments'
                and o.name = u.storage_path
                and coalesce(nullif(o.metadata->>'size','')::bigint,-1) = u.file_size_bytes
          )
    ) then
        raise exception 'Uploaded object missing or size verification failed' using errcode = 'P0001';
    end if;

    insert into public.messages(
        id,conversation_id,sender_id,client_message_id,body,message_type,
        reply_to_id,forwarded_from_message_id,metadata
    ) values (
        p_message_id,p_conversation_id,v_user,p_client_message_id,p_caption,p_message_type,
        p_reply_to_message_id,p_forwarded_from_message_id,
        jsonb_build_object('attachment_ids',to_jsonb(p_attachment_ids))
    ) on conflict(sender_id,client_message_id) do nothing;

    select * into v_message
    from public.messages m
    where m.sender_id=v_user and m.client_message_id=p_client_message_id;
    if v_message.id is null
       or v_message.id <> p_message_id
       or v_message.conversation_id <> p_conversation_id
       or v_message.body <> p_caption
       or v_message.message_type <> p_message_type
       or v_message.reply_to_id is distinct from p_reply_to_message_id
       or v_message.forwarded_from_message_id is distinct from p_forwarded_from_message_id then
        raise exception 'Message idempotency key reused with different payload' using errcode = 'P0001';
    end if;

    insert into public.message_attachments(
        id,message_id,conversation_id,uploader_id,attachment_type,storage_path,
        original_filename,mime_type,file_size_bytes
    )
    select u.attachment_id,p_message_id,p_conversation_id,v_user,u.attachment_type,u.storage_path,
           u.original_filename,u.mime_type,u.file_size_bytes
    from public.media_uploads u
    where u.attachment_id = any(p_attachment_ids)
    on conflict(id) do nothing;

    if (select count(*) from public.message_attachments a where a.id=any(p_attachment_ids) and a.message_id=p_message_id) <> cardinality(p_attachment_ids) then
        raise exception 'Attachment registration did not complete' using errcode = 'P0001';
    end if;

    update public.media_uploads
    set upload_status='finalized', uploaded_bytes=file_size_bytes, updated_at=now(), expires_at=now()
    where attachment_id=any(p_attachment_ids);

    return next v_message;
end;
$function$;

create or replace function public.cancel_media_upload(p_operation_id uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $function$
begin
    if auth.uid() is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    update public.media_uploads
    set upload_status='cancelled', updated_at=now(), expires_at=now()
    where id=p_operation_id
      and uploader_id=auth.uid()
      and upload_status='reserved';
end;
$function$;

revoke all on function public.create_media_upload(uuid,uuid,uuid,uuid,text,text,text,bigint) from public, anon;
revoke all on function public.finalize_media_message(uuid,uuid,uuid,text,text,uuid,uuid,uuid[]) from public, anon;
revoke all on function public.cancel_media_upload(uuid) from public, anon;
grant execute on function public.create_media_upload(uuid,uuid,uuid,uuid,text,text,text,bigint) to authenticated;
grant execute on function public.finalize_media_message(uuid,uuid,uuid,text,text,uuid,uuid,uuid[]) to authenticated;
grant execute on function public.cancel_media_upload(uuid) to authenticated;

insert into storage.buckets(id,name,public,file_size_limit,allowed_mime_types)
values (
    'chat-attachments','chat-attachments',false,52428800,
    array[
        'image/jpeg','image/png','image/webp','image/gif',
        'video/mp4','video/quicktime','video/webm',
        'audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm',
        'application/pdf','text/plain','application/msword',
        'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
        'application/vnd.ms-excel',
        'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
        'application/vnd.ms-powerpoint',
        'application/vnd.openxmlformats-officedocument.presentationml.presentation',
        'application/zip'
    ]
)
on conflict(id) do nothing;

drop policy if exists "Conversation members upload attachments" on storage.objects;
drop policy if exists "Conversation members read attachments" on storage.objects;
drop policy if exists "TapChat media reservation uploads" on storage.objects;
drop policy if exists "TapChat registered media reads" on storage.objects;

create policy "TapChat media reservation uploads"
on storage.objects for insert to authenticated
with check (
    bucket_id = 'chat-attachments'
    and private.can_upload_chat_attachment_path(name)
);

create policy "TapChat registered media reads"
on storage.objects for select to authenticated
using (
    bucket_id = 'chat-attachments'
    and private.can_read_chat_attachment_path(name)
);

drop policy if exists "TapChat owners delete cancelled uploads" on storage.objects;
create policy "TapChat owners delete cancelled uploads"
on storage.objects for delete to authenticated
using (
    bucket_id = 'chat-attachments'
    and private.can_delete_chat_attachment_path(name)
);

commit;
) then
        raise exception 'Invalid attachment metadata' using errcode = '22023';
    end if;

    v_mime_allowed := case p_attachment_type
        when 'IMAGE' then p_mime_type in ('image/jpeg','image/png','image/webp','image/gif')
        when 'VIDEO' then p_mime_type in ('video/mp4','video/quicktime','video/webm')
        when 'AUDIO' then p_mime_type in ('audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm')
        when 'VOICE' then p_mime_type in ('audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm')
        when 'DOCUMENT' then p_mime_type in (
            'application/pdf','text/plain','application/msword',
            'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
            'application/vnd.ms-excel',
            'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
            'application/vnd.ms-powerpoint',
            'application/vnd.openxmlformats-officedocument.presentationml.presentation',
            'application/zip'
        )
        else false
    end;
    if not coalesce(v_mime_allowed,false) then
        raise exception 'Unsupported attachment MIME type' using errcode = '22023';
    end if;

    v_extension := case p_mime_type
        when 'image/jpeg' then 'jpg' when 'image/png' then 'png' when 'image/webp' then 'webp' when 'image/gif' then 'gif'
        when 'video/mp4' then 'mp4' when 'video/quicktime' then 'mov' when 'video/webm' then 'webm'
        when 'audio/mpeg' then 'mp3' when 'audio/mp4' then 'm4a' when 'audio/aac' then 'aac'
        when 'audio/ogg' then 'ogg' when 'audio/wav' then 'wav' when 'audio/webm' then 'weba'
        when 'application/pdf' then 'pdf' when 'text/plain' then 'txt' when 'application/msword' then 'doc'
        when 'application/vnd.openxmlformats-officedocument.wordprocessingml.document' then 'docx'
        when 'application/vnd.ms-excel' then 'xls'
        when 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet' then 'xlsx'
        when 'application/vnd.ms-powerpoint' then 'ppt'
        when 'application/vnd.openxmlformats-officedocument.presentationml.presentation' then 'pptx'
        when 'application/zip' then 'zip'
        else null end;
    if v_extension is null then raise exception 'Unsupported attachment extension' using errcode = '22023'; end if;
    v_path := p_conversation_id::text || '/' || v_user::text || '/' || p_message_id::text || '/' || p_attachment_id::text || '.' || v_extension;
    select * into v_existing from public.media_uploads u where u.id = p_operation_id for update;
    if found then
        if v_existing.uploader_id is distinct from v_user
           or v_existing.conversation_id is distinct from p_conversation_id
           or v_existing.message_id is distinct from p_message_id
           or v_existing.attachment_id is distinct from p_attachment_id
           or v_existing.attachment_type is distinct from p_attachment_type
           or v_existing.original_filename is distinct from p_original_filename
           or v_existing.mime_type is distinct from p_mime_type
           or v_existing.file_size_bytes is distinct from p_file_size_bytes
           or v_existing.storage_path is distinct from v_path
           or v_existing.upload_status not in ('reserved','finalized')
           or (v_existing.upload_status = 'reserved' and v_existing.expires_at <= now()) then
            raise exception 'Upload operation ID is expired or was reused with different metadata' using errcode = 'P0001';
        end if;
        return query select v_existing.attachment_id, v_existing.storage_path, v_existing.expires_at;
        return;
    end if;

    v_expires := now() + interval '24 hours';
    insert into public.media_uploads(
        id,uploader_id,conversation_id,message_id,attachment_id,attachment_type,
        storage_path,original_filename,mime_type,file_size_bytes,expires_at
    ) values (
        p_operation_id,v_user,p_conversation_id,p_message_id,p_attachment_id,p_attachment_type,
        v_path,p_original_filename,p_mime_type,p_file_size_bytes,v_expires
    );
    return query select p_attachment_id, v_path, v_expires;
end;
$function$;

create or replace function public.finalize_media_message(
    p_conversation_id uuid,
    p_message_id uuid,
    p_client_message_id uuid,
    p_caption text,
    p_message_type text,
    p_reply_to_message_id uuid,
    p_forwarded_from_message_id uuid,
    p_attachment_ids uuid[]
)
returns setof public.messages
language plpgsql
security definer
set search_path = ''
as $function$
declare
    v_user uuid := auth.uid();
    v_message public.messages%rowtype;
    v_count integer;
    v_expected_type text;
begin
    if v_user is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    if not private.is_active_conversation_member(p_conversation_id) then
        raise exception 'Conversation not found' using errcode = 'P0001';
    end if;
    if p_message_id is null or p_client_message_id is null
       or p_message_type not in ('image','video','audio','voice','document')
       or p_caption is null or length(p_caption) > 10000
       or p_attachment_ids is null
       or cardinality(p_attachment_ids) not between 1 and 10 then
        raise exception 'Invalid media message payload' using errcode = '22023';
    end if;
    if cardinality(p_attachment_ids) <> (select count(distinct x) from unnest(p_attachment_ids) as x) then
        raise exception 'Duplicate attachment identifiers' using errcode = '22023';
    end if;
    if p_reply_to_message_id is not null and not exists (
        select 1 from public.messages m
        where m.id=p_reply_to_message_id and m.conversation_id=p_conversation_id and m.deleted_at is null
    ) then
        raise exception 'Reply target unavailable' using errcode = '22023';
    end if;
    if p_forwarded_from_message_id is not null and not exists (
        select 1 from public.messages m
        where m.id=p_forwarded_from_message_id
          and private.is_active_conversation_member(m.conversation_id)
          and m.deleted_at is null
    ) then
        raise exception 'Forward source unavailable' using errcode = '22023';
    end if;

    v_expected_type := upper(p_message_type);
    select count(*) into v_count
    from public.media_uploads u
    where u.attachment_id = any(p_attachment_ids)
      and u.uploader_id = v_user
      and u.conversation_id = p_conversation_id
      and u.message_id = p_message_id
      and u.attachment_type = v_expected_type
      and u.upload_status in ('reserved','finalized')
      and (u.upload_status = 'finalized' or u.expires_at > now());
    if v_count <> cardinality(p_attachment_ids) then
        raise exception 'One or more attachment upload reservations are unavailable' using errcode = 'P0001';
    end if;

    if exists (
        select 1
        from public.media_uploads u
        where u.attachment_id = any(p_attachment_ids)
          and not exists (
              select 1
              from storage.objects o
              where o.bucket_id = 'chat-attachments'
                and o.name = u.storage_path
                and coalesce(nullif(o.metadata->>'size','')::bigint,-1) = u.file_size_bytes
          )
    ) then
        raise exception 'Uploaded object missing or size verification failed' using errcode = 'P0001';
    end if;

    insert into public.messages(
        id,conversation_id,sender_id,client_message_id,body,message_type,
        reply_to_id,forwarded_from_message_id,metadata
    ) values (
        p_message_id,p_conversation_id,v_user,p_client_message_id,p_caption,p_message_type,
        p_reply_to_message_id,p_forwarded_from_message_id,
        jsonb_build_object('attachment_ids',to_jsonb(p_attachment_ids))
    ) on conflict(sender_id,client_message_id) do nothing;

    select * into v_message
    from public.messages m
    where m.sender_id=v_user and m.client_message_id=p_client_message_id;
    if v_message.id is null
       or v_message.id <> p_message_id
       or v_message.conversation_id <> p_conversation_id
       or v_message.body <> p_caption
       or v_message.message_type <> p_message_type
       or v_message.reply_to_id is distinct from p_reply_to_message_id
       or v_message.forwarded_from_message_id is distinct from p_forwarded_from_message_id then
        raise exception 'Message idempotency key reused with different payload' using errcode = 'P0001';
    end if;

    insert into public.message_attachments(
        id,message_id,conversation_id,uploader_id,attachment_type,storage_path,
        original_filename,mime_type,file_size_bytes
    )
    select u.attachment_id,p_message_id,p_conversation_id,v_user,u.attachment_type,u.storage_path,
           u.original_filename,u.mime_type,u.file_size_bytes
    from public.media_uploads u
    where u.attachment_id = any(p_attachment_ids)
    on conflict(id) do nothing;

    if (select count(*) from public.message_attachments a where a.id=any(p_attachment_ids) and a.message_id=p_message_id) <> cardinality(p_attachment_ids) then
        raise exception 'Attachment registration did not complete' using errcode = 'P0001';
    end if;

    update public.media_uploads
    set upload_status='finalized', uploaded_bytes=file_size_bytes, updated_at=now(), expires_at=now()
    where attachment_id=any(p_attachment_ids);

    return next v_message;
end;
$function$;

create or replace function public.cancel_media_upload(p_operation_id uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $function$
begin
    if auth.uid() is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    update public.media_uploads
    set upload_status='cancelled', updated_at=now(), expires_at=now()
    where id=p_operation_id
      and uploader_id=auth.uid()
      and upload_status='reserved';
end;
$function$;

revoke all on function public.create_media_upload(uuid,uuid,uuid,uuid,text,text,text,bigint) from public, anon;
revoke all on function public.finalize_media_message(uuid,uuid,uuid,text,text,uuid,uuid,uuid[]) from public, anon;
revoke all on function public.cancel_media_upload(uuid) from public, anon;
grant execute on function public.create_media_upload(uuid,uuid,uuid,uuid,text,text,text,bigint) to authenticated;
grant execute on function public.finalize_media_message(uuid,uuid,uuid,text,text,uuid,uuid,uuid[]) to authenticated;
grant execute on function public.cancel_media_upload(uuid) to authenticated;

insert into storage.buckets(id,name,public,file_size_limit,allowed_mime_types)
values (
    'chat-attachments','chat-attachments',false,52428800,
    array[
        'image/jpeg','image/png','image/webp','image/gif',
        'video/mp4','video/quicktime','video/webm',
        'audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm',
        'application/pdf','text/plain','application/msword',
        'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
        'application/vnd.ms-excel',
        'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
        'application/vnd.ms-powerpoint',
        'application/vnd.openxmlformats-officedocument.presentationml.presentation',
        'application/zip'
    ]
)
on conflict(id) do nothing;

drop policy if exists "Conversation members upload attachments" on storage.objects;
drop policy if exists "Conversation members read attachments" on storage.objects;
drop policy if exists "TapChat media reservation uploads" on storage.objects;
drop policy if exists "TapChat registered media reads" on storage.objects;

create policy "TapChat media reservation uploads"
on storage.objects for insert to authenticated
with check (
    bucket_id = 'chat-attachments'
    and private.can_upload_chat_attachment_path(name)
);

create policy "TapChat registered media reads"
on storage.objects for select to authenticated
using (
    bucket_id = 'chat-attachments'
    and private.can_read_chat_attachment_path(name)
);

drop policy if exists "TapChat owners delete cancelled uploads" on storage.objects;
create policy "TapChat owners delete cancelled uploads"
on storage.objects for delete to authenticated
using (
    bucket_id = 'chat-attachments'
    and private.can_delete_chat_attachment_path(name)
);

commit;

    ),
    constraint message_attachments_thumbnail_path_format check (
        thumbnail_storage_path is null
        or thumbnail_storage_path ~* '^[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}\.(jpg|png|webp|gif)$'
    )
);

create index if not exists message_attachments_message_created_idx
    on public.message_attachments(message_id, created_at, id);
create index if not exists message_attachments_conversation_created_idx
    on public.message_attachments(conversation_id, created_at desc);
create index if not exists message_attachments_uploader_idx
    on public.message_attachments(uploader_id, created_at desc);

create table if not exists public.media_uploads (
    id uuid primary key,
    uploader_id uuid not null references auth.users(id) on delete cascade,
    conversation_id uuid not null references public.conversations(id) on delete cascade,
    message_id uuid not null,
    attachment_id uuid not null unique,
    attachment_type text not null check (attachment_type in ('IMAGE','VIDEO','AUDIO','VOICE','DOCUMENT')),
    storage_path text not null unique,
    original_filename text not null check (
        length(original_filename) between 1 and 255
        and position('/' in original_filename) = 0
        and position(chr(92) in original_filename) = 0
        and original_filename !~ '[[:cntrl:]]'
    ),
    mime_type text not null,
    file_size_bytes bigint not null check (file_size_bytes between 1 and 52428800),
    uploaded_bytes bigint not null default 0 check (uploaded_bytes between 0 and file_size_bytes),
    upload_status text not null default 'reserved' check (upload_status in ('reserved','finalized','cancelled','expired')),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    expires_at timestamptz not null default (now() + interval '24 hours'),
    constraint media_uploads_path_format check (
        storage_path ~* '^[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}\.(jpg|png|webp|gif|mp4|mov|webm|mp3|m4a|aac|ogg|wav|weba|pdf|txt|doc|docx|xls|xlsx|ppt|pptx|zip)$'
    )
);
create index if not exists media_uploads_expiry_idx
    on public.media_uploads(expires_at) where upload_status = 'reserved';
create index if not exists media_uploads_conversation_idx
    on public.media_uploads(conversation_id, created_at desc);

alter table public.message_attachments enable row level security;
alter table public.media_uploads enable row level security;
revoke all on public.message_attachments from public, anon, authenticated;
revoke all on public.media_uploads from public, anon, authenticated;
grant select on public.message_attachments to authenticated;

drop policy if exists "Active members can read message attachments" on public.message_attachments;
create policy "Active members can read message attachments"
on public.message_attachments for select to authenticated
using (
    private.is_active_conversation_member(conversation_id)
    and exists (
        select 1 from public.messages m
        where m.id = message_id
          and m.conversation_id = message_attachments.conversation_id
          and m.deleted_at is null
    )
    and not exists (
        select 1 from public.message_user_deletions d
        where d.message_id = message_attachments.message_id
          and d.user_id = (select auth.uid())
    )
);

create or replace function private.can_upload_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1
        from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status = 'reserved'
          and u.expires_at > now()
          and private.is_active_conversation_member(u.conversation_id)
    );
$function$;

create or replace function private.can_read_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1
        from public.message_attachments a
        join public.messages m on m.id = a.message_id and m.conversation_id = a.conversation_id
        where (a.storage_path = p_path or a.thumbnail_storage_path = p_path)
          and m.deleted_at is null
          and private.is_active_conversation_member(a.conversation_id)
          and not exists (
              select 1 from public.message_user_deletions d
              where d.message_id = a.message_id and d.user_id = auth.uid()
          )
    ) or exists (
        select 1 from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status in ('reserved','cancelled')
    );
$function$;
revoke all on function private.can_upload_chat_attachment_path(text) from public, anon;
revoke all on function private.can_read_chat_attachment_path(text) from public, anon;
create or replace function private.can_delete_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1 from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status = 'cancelled'
    );
$function$;
revoke all on function private.can_delete_chat_attachment_path(text) from public, anon;
grant execute on function private.can_upload_chat_attachment_path(text) to authenticated;
grant execute on function private.can_read_chat_attachment_path(text) to authenticated;
grant execute on function private.can_delete_chat_attachment_path(text) to authenticated;

create or replace function public.create_media_upload(
    p_operation_id uuid,
    p_conversation_id uuid,
    p_message_id uuid,
    p_attachment_id uuid,
    p_attachment_type text,
    p_original_filename text,
    p_mime_type text,
    p_file_size_bytes bigint
)
returns table(attachment_id uuid, storage_path text, expires_at timestamptz)
language plpgsql
security definer
set search_path = ''
as $function$
declare
    v_user uuid := auth.uid();
    v_path text;
    v_existing public.media_uploads%rowtype;
    v_expires timestamptz;
    v_mime_allowed boolean;
begin
    if v_user is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    if p_operation_id is null or p_conversation_id is null or p_message_id is null or p_attachment_id is null then
        raise exception 'Invalid media upload identifiers' using errcode = '22023';
    end if;
    if not private.is_active_conversation_member(p_conversation_id) then
        raise exception 'Conversation not found' using errcode = 'P0001';
    end if;
    if p_attachment_type not in ('IMAGE','VIDEO','AUDIO','VOICE','DOCUMENT')
       or p_file_size_bytes not between 1 and 52428800
       or p_original_filename is null
       or length(p_original_filename) not between 1 and 255
       or position('/' in p_original_filename) > 0
       or position(chr(92) in p_original_filename) > 0
       or p_original_filename ~ '[[:cntrl:]]' then
        raise exception 'Invalid attachment metadata' using errcode = '22023';
    end if;

    v_mime_allowed := case p_attachment_type
        when 'IMAGE' then p_mime_type in ('image/jpeg','image/png','image/webp','image/gif')
        when 'VIDEO' then p_mime_type in ('video/mp4','video/quicktime','video/webm')
        when 'AUDIO' then p_mime_type in ('audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm')
        when 'VOICE' then p_mime_type in ('audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm')
        when 'DOCUMENT' then p_mime_type in (
            'application/pdf','text/plain','application/msword',
            'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
            'application/vnd.ms-excel',
            'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
            'application/vnd.ms-powerpoint',
            'application/vnd.openxmlformats-officedocument.presentationml.presentation',
            'application/zip'
        )
        else false
    end;
    if not coalesce(v_mime_allowed,false) then
        raise exception 'Unsupported attachment MIME type' using errcode = '22023';
    end if;

    v_path := p_conversation_id::text || '/' || v_user::text || '/' || p_message_id::text || '/' || p_attachment_id::text;
    select * into v_existing from public.media_uploads u where u.id = p_operation_id for update;
    if found then
        if v_existing.uploader_id is distinct from v_user
           or v_existing.conversation_id is distinct from p_conversation_id
           or v_existing.message_id is distinct from p_message_id
           or v_existing.attachment_id is distinct from p_attachment_id
           or v_existing.attachment_type is distinct from p_attachment_type
           or v_existing.original_filename is distinct from p_original_filename
           or v_existing.mime_type is distinct from p_mime_type
           or v_existing.file_size_bytes is distinct from p_file_size_bytes
           or v_existing.storage_path is distinct from v_path
           or v_existing.upload_status not in ('reserved','finalized')
           or (v_existing.upload_status = 'reserved' and v_existing.expires_at <= now()) then
            raise exception 'Upload operation ID is expired or was reused with different metadata' using errcode = 'P0001';
        end if;
        return query select v_existing.attachment_id, v_existing.storage_path, v_existing.expires_at;
        return;
    end if;

    v_expires := now() + interval '24 hours';
    insert into public.media_uploads(
        id,uploader_id,conversation_id,message_id,attachment_id,attachment_type,
        storage_path,original_filename,mime_type,file_size_bytes,expires_at
    ) values (
        p_operation_id,v_user,p_conversation_id,p_message_id,p_attachment_id,p_attachment_type,
        v_path,p_original_filename,p_mime_type,p_file_size_bytes,v_expires
    );
    return query select p_attachment_id, v_path, v_expires;
end;
$function$;

create or replace function public.finalize_media_message(
    p_conversation_id uuid,
    p_message_id uuid,
    p_client_message_id uuid,
    p_caption text,
    p_message_type text,
    p_reply_to_message_id uuid,
    p_forwarded_from_message_id uuid,
    p_attachment_ids uuid[]
)
returns setof public.messages
language plpgsql
security definer
set search_path = ''
as $function$
declare
    v_user uuid := auth.uid();
    v_message public.messages%rowtype;
    v_count integer;
    v_expected_type text;
begin
    if v_user is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    if not private.is_active_conversation_member(p_conversation_id) then
        raise exception 'Conversation not found' using errcode = 'P0001';
    end if;
    if p_message_id is null or p_client_message_id is null
       or p_message_type not in ('image','video','audio','voice','document')
       or p_caption is null or length(p_caption) > 10000
       or p_attachment_ids is null
       or cardinality(p_attachment_ids) not between 1 and 10 then
        raise exception 'Invalid media message payload' using errcode = '22023';
    end if;
    if cardinality(p_attachment_ids) <> (select count(distinct x) from unnest(p_attachment_ids) as x) then
        raise exception 'Duplicate attachment identifiers' using errcode = '22023';
    end if;
    if p_reply_to_message_id is not null and not exists (
        select 1 from public.messages m
        where m.id=p_reply_to_message_id and m.conversation_id=p_conversation_id and m.deleted_at is null
    ) then
        raise exception 'Reply target unavailable' using errcode = '22023';
    end if;
    if p_forwarded_from_message_id is not null and not exists (
        select 1 from public.messages m
        where m.id=p_forwarded_from_message_id
          and private.is_active_conversation_member(m.conversation_id)
          and m.deleted_at is null
    ) then
        raise exception 'Forward source unavailable' using errcode = '22023';
    end if;

    v_expected_type := upper(p_message_type);
    select count(*) into v_count
    from public.media_uploads u
    where u.attachment_id = any(p_attachment_ids)
      and u.uploader_id = v_user
      and u.conversation_id = p_conversation_id
      and u.message_id = p_message_id
      and u.attachment_type = v_expected_type
      and u.upload_status in ('reserved','finalized')
      and (u.upload_status = 'finalized' or u.expires_at > now());
    if v_count <> cardinality(p_attachment_ids) then
        raise exception 'One or more attachment upload reservations are unavailable' using errcode = 'P0001';
    end if;

    if exists (
        select 1
        from public.media_uploads u
        where u.attachment_id = any(p_attachment_ids)
          and not exists (
              select 1
              from storage.objects o
              where o.bucket_id = 'chat-attachments'
                and o.name = u.storage_path
                and coalesce(nullif(o.metadata->>'size','')::bigint,-1) = u.file_size_bytes
          )
    ) then
        raise exception 'Uploaded object missing or size verification failed' using errcode = 'P0001';
    end if;

    insert into public.messages(
        id,conversation_id,sender_id,client_message_id,body,message_type,
        reply_to_id,forwarded_from_message_id,metadata
    ) values (
        p_message_id,p_conversation_id,v_user,p_client_message_id,p_caption,p_message_type,
        p_reply_to_message_id,p_forwarded_from_message_id,
        jsonb_build_object('attachment_ids',to_jsonb(p_attachment_ids))
    ) on conflict(sender_id,client_message_id) do nothing;

    select * into v_message
    from public.messages m
    where m.sender_id=v_user and m.client_message_id=p_client_message_id;
    if v_message.id is null
       or v_message.id <> p_message_id
       or v_message.conversation_id <> p_conversation_id
       or v_message.body <> p_caption
       or v_message.message_type <> p_message_type
       or v_message.reply_to_id is distinct from p_reply_to_message_id
       or v_message.forwarded_from_message_id is distinct from p_forwarded_from_message_id then
        raise exception 'Message idempotency key reused with different payload' using errcode = 'P0001';
    end if;

    insert into public.message_attachments(
        id,message_id,conversation_id,uploader_id,attachment_type,storage_path,
        original_filename,mime_type,file_size_bytes
    )
    select u.attachment_id,p_message_id,p_conversation_id,v_user,u.attachment_type,u.storage_path,
           u.original_filename,u.mime_type,u.file_size_bytes
    from public.media_uploads u
    where u.attachment_id = any(p_attachment_ids)
    on conflict(id) do nothing;

    if (select count(*) from public.message_attachments a where a.id=any(p_attachment_ids) and a.message_id=p_message_id) <> cardinality(p_attachment_ids) then
        raise exception 'Attachment registration did not complete' using errcode = 'P0001';
    end if;

    update public.media_uploads
    set upload_status='finalized', uploaded_bytes=file_size_bytes, updated_at=now(), expires_at=now()
    where attachment_id=any(p_attachment_ids);

    return next v_message;
end;
$function$;

create or replace function public.cancel_media_upload(p_operation_id uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $function$
begin
    if auth.uid() is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    update public.media_uploads
    set upload_status='cancelled', updated_at=now(), expires_at=now()
    where id=p_operation_id
      and uploader_id=auth.uid()
      and upload_status='reserved';
end;
$function$;

revoke all on function public.create_media_upload(uuid,uuid,uuid,uuid,text,text,text,bigint) from public, anon;
revoke all on function public.finalize_media_message(uuid,uuid,uuid,text,text,uuid,uuid,uuid[]) from public, anon;
revoke all on function public.cancel_media_upload(uuid) from public, anon;
grant execute on function public.create_media_upload(uuid,uuid,uuid,uuid,text,text,text,bigint) to authenticated;
grant execute on function public.finalize_media_message(uuid,uuid,uuid,text,text,uuid,uuid,uuid[]) to authenticated;
grant execute on function public.cancel_media_upload(uuid) to authenticated;

insert into storage.buckets(id,name,public,file_size_limit,allowed_mime_types)
values (
    'chat-attachments','chat-attachments',false,52428800,
    array[
        'image/jpeg','image/png','image/webp','image/gif',
        'video/mp4','video/quicktime','video/webm',
        'audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm',
        'application/pdf','text/plain','application/msword',
        'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
        'application/vnd.ms-excel',
        'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
        'application/vnd.ms-powerpoint',
        'application/vnd.openxmlformats-officedocument.presentationml.presentation',
        'application/zip'
    ]
)
on conflict(id) do nothing;

drop policy if exists "Conversation members upload attachments" on storage.objects;
drop policy if exists "Conversation members read attachments" on storage.objects;
drop policy if exists "TapChat media reservation uploads" on storage.objects;
drop policy if exists "TapChat registered media reads" on storage.objects;

create policy "TapChat media reservation uploads"
on storage.objects for insert to authenticated
with check (
    bucket_id = 'chat-attachments'
    and private.can_upload_chat_attachment_path(name)
);

create policy "TapChat registered media reads"
on storage.objects for select to authenticated
using (
    bucket_id = 'chat-attachments'
    and private.can_read_chat_attachment_path(name)
);

drop policy if exists "TapChat owners delete cancelled uploads" on storage.objects;
create policy "TapChat owners delete cancelled uploads"
on storage.objects for delete to authenticated
using (
    bucket_id = 'chat-attachments'
    and private.can_delete_chat_attachment_path(name)
);

commit;

    )
);

create index if not exists message_attachments_message_created_idx
    on public.message_attachments(message_id, created_at, id);
create index if not exists message_attachments_conversation_created_idx
    on public.message_attachments(conversation_id, created_at desc);
create index if not exists message_attachments_uploader_idx
    on public.message_attachments(uploader_id, created_at desc);

create table if not exists public.media_uploads (
    id uuid primary key,
    uploader_id uuid not null references auth.users(id) on delete cascade,
    conversation_id uuid not null references public.conversations(id) on delete cascade,
    message_id uuid not null,
    attachment_id uuid not null unique,
    attachment_type text not null check (attachment_type in ('IMAGE','VIDEO','AUDIO','VOICE','DOCUMENT')),
    storage_path text not null unique,
    original_filename text not null check (
        length(original_filename) between 1 and 255
        and position('/' in original_filename) = 0
        and position(chr(92) in original_filename) = 0
        and original_filename !~ '[[:cntrl:]]'
    ),
    mime_type text not null,
    file_size_bytes bigint not null check (file_size_bytes between 1 and 52428800),
    uploaded_bytes bigint not null default 0 check (uploaded_bytes between 0 and file_size_bytes),
    upload_status text not null default 'reserved' check (upload_status in ('reserved','finalized','cancelled','expired')),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    expires_at timestamptz not null default (now() + interval '24 hours'),
    constraint media_uploads_path_format check (
        storage_path ~* '^[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}\.(jpg|png|webp|gif|mp4|mov|webm|mp3|m4a|aac|ogg|wav|weba|pdf|txt|doc|docx|xls|xlsx|ppt|pptx|zip)$'
    )
);
create index if not exists media_uploads_expiry_idx
    on public.media_uploads(expires_at) where upload_status = 'reserved';
create index if not exists media_uploads_conversation_idx
    on public.media_uploads(conversation_id, created_at desc);

alter table public.message_attachments enable row level security;
alter table public.media_uploads enable row level security;
revoke all on public.message_attachments from public, anon, authenticated;
revoke all on public.media_uploads from public, anon, authenticated;
grant select on public.message_attachments to authenticated;

drop policy if exists "Active members can read message attachments" on public.message_attachments;
create policy "Active members can read message attachments"
on public.message_attachments for select to authenticated
using (
    private.is_active_conversation_member(conversation_id)
    and exists (
        select 1 from public.messages m
        where m.id = message_id
          and m.conversation_id = message_attachments.conversation_id
          and m.deleted_at is null
    )
    and not exists (
        select 1 from public.message_user_deletions d
        where d.message_id = message_attachments.message_id
          and d.user_id = (select auth.uid())
    )
);

create or replace function private.can_upload_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1
        from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status = 'reserved'
          and u.expires_at > now()
          and private.is_active_conversation_member(u.conversation_id)
    );
$function$;

create or replace function private.can_read_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1
        from public.message_attachments a
        join public.messages m on m.id = a.message_id and m.conversation_id = a.conversation_id
        where (a.storage_path = p_path or a.thumbnail_storage_path = p_path)
          and m.deleted_at is null
          and private.is_active_conversation_member(a.conversation_id)
          and not exists (
              select 1 from public.message_user_deletions d
              where d.message_id = a.message_id and d.user_id = auth.uid()
          )
    ) or exists (
        select 1 from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status in ('reserved','cancelled')
    );
$function$;
revoke all on function private.can_upload_chat_attachment_path(text) from public, anon;
revoke all on function private.can_read_chat_attachment_path(text) from public, anon;
create or replace function private.can_delete_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1 from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status = 'cancelled'
    );
$function$;
revoke all on function private.can_delete_chat_attachment_path(text) from public, anon;
grant execute on function private.can_upload_chat_attachment_path(text) to authenticated;
grant execute on function private.can_read_chat_attachment_path(text) to authenticated;
grant execute on function private.can_delete_chat_attachment_path(text) to authenticated;

create or replace function public.create_media_upload(
    p_operation_id uuid,
    p_conversation_id uuid,
    p_message_id uuid,
    p_attachment_id uuid,
    p_attachment_type text,
    p_original_filename text,
    p_mime_type text,
    p_file_size_bytes bigint
)
returns table(attachment_id uuid, storage_path text, expires_at timestamptz)
language plpgsql
security definer
set search_path = ''
as $function$
declare
    v_user uuid := auth.uid();
    v_path text;
    v_existing public.media_uploads%rowtype;
    v_expires timestamptz;
    v_mime_allowed boolean;
begin
    if v_user is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    if p_operation_id is null or p_conversation_id is null or p_message_id is null or p_attachment_id is null then
        raise exception 'Invalid media upload identifiers' using errcode = '22023';
    end if;
    if not private.is_active_conversation_member(p_conversation_id) then
        raise exception 'Conversation not found' using errcode = 'P0001';
    end if;
    if p_attachment_type not in ('IMAGE','VIDEO','AUDIO','VOICE','DOCUMENT')
       or p_file_size_bytes not between 1 and 52428800
       or p_original_filename is null
       or length(p_original_filename) not between 1 and 255
       or position('/' in p_original_filename) > 0
       or position(chr(92) in p_original_filename) > 0
       or p_original_filename ~ '[[:cntrl:]]' then
        raise exception 'Invalid attachment metadata' using errcode = '22023';
    end if;

    v_mime_allowed := case p_attachment_type
        when 'IMAGE' then p_mime_type in ('image/jpeg','image/png','image/webp','image/gif')
        when 'VIDEO' then p_mime_type in ('video/mp4','video/quicktime','video/webm')
        when 'AUDIO' then p_mime_type in ('audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm')
        when 'VOICE' then p_mime_type in ('audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm')
        when 'DOCUMENT' then p_mime_type in (
            'application/pdf','text/plain','application/msword',
            'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
            'application/vnd.ms-excel',
            'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
            'application/vnd.ms-powerpoint',
            'application/vnd.openxmlformats-officedocument.presentationml.presentation',
            'application/zip'
        )
        else false
    end;
    if not coalesce(v_mime_allowed,false) then
        raise exception 'Unsupported attachment MIME type' using errcode = '22023';
    end if;

    v_path := p_conversation_id::text || '/' || v_user::text || '/' || p_message_id::text || '/' || p_attachment_id::text;
    select * into v_existing from public.media_uploads u where u.id = p_operation_id for update;
    if found then
        if v_existing.uploader_id is distinct from v_user
           or v_existing.conversation_id is distinct from p_conversation_id
           or v_existing.message_id is distinct from p_message_id
           or v_existing.attachment_id is distinct from p_attachment_id
           or v_existing.attachment_type is distinct from p_attachment_type
           or v_existing.original_filename is distinct from p_original_filename
           or v_existing.mime_type is distinct from p_mime_type
           or v_existing.file_size_bytes is distinct from p_file_size_bytes
           or v_existing.storage_path is distinct from v_path
           or v_existing.upload_status not in ('reserved','finalized')
           or (v_existing.upload_status = 'reserved' and v_existing.expires_at <= now()) then
            raise exception 'Upload operation ID is expired or was reused with different metadata' using errcode = 'P0001';
        end if;
        return query select v_existing.attachment_id, v_existing.storage_path, v_existing.expires_at;
        return;
    end if;

    v_expires := now() + interval '24 hours';
    insert into public.media_uploads(
        id,uploader_id,conversation_id,message_id,attachment_id,attachment_type,
        storage_path,original_filename,mime_type,file_size_bytes,expires_at
    ) values (
        p_operation_id,v_user,p_conversation_id,p_message_id,p_attachment_id,p_attachment_type,
        v_path,p_original_filename,p_mime_type,p_file_size_bytes,v_expires
    );
    return query select p_attachment_id, v_path, v_expires;
end;
$function$;

create or replace function public.finalize_media_message(
    p_conversation_id uuid,
    p_message_id uuid,
    p_client_message_id uuid,
    p_caption text,
    p_message_type text,
    p_reply_to_message_id uuid,
    p_forwarded_from_message_id uuid,
    p_attachment_ids uuid[]
)
returns setof public.messages
language plpgsql
security definer
set search_path = ''
as $function$
declare
    v_user uuid := auth.uid();
    v_message public.messages%rowtype;
    v_count integer;
    v_expected_type text;
begin
    if v_user is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    if not private.is_active_conversation_member(p_conversation_id) then
        raise exception 'Conversation not found' using errcode = 'P0001';
    end if;
    if p_message_id is null or p_client_message_id is null
       or p_message_type not in ('image','video','audio','voice','document')
       or p_caption is null or length(p_caption) > 10000
       or p_attachment_ids is null
       or cardinality(p_attachment_ids) not between 1 and 10 then
        raise exception 'Invalid media message payload' using errcode = '22023';
    end if;
    if cardinality(p_attachment_ids) <> (select count(distinct x) from unnest(p_attachment_ids) as x) then
        raise exception 'Duplicate attachment identifiers' using errcode = '22023';
    end if;
    if p_reply_to_message_id is not null and not exists (
        select 1 from public.messages m
        where m.id=p_reply_to_message_id and m.conversation_id=p_conversation_id and m.deleted_at is null
    ) then
        raise exception 'Reply target unavailable' using errcode = '22023';
    end if;
    if p_forwarded_from_message_id is not null and not exists (
        select 1 from public.messages m
        where m.id=p_forwarded_from_message_id
          and private.is_active_conversation_member(m.conversation_id)
          and m.deleted_at is null
    ) then
        raise exception 'Forward source unavailable' using errcode = '22023';
    end if;

    v_expected_type := upper(p_message_type);
    select count(*) into v_count
    from public.media_uploads u
    where u.attachment_id = any(p_attachment_ids)
      and u.uploader_id = v_user
      and u.conversation_id = p_conversation_id
      and u.message_id = p_message_id
      and u.attachment_type = v_expected_type
      and u.upload_status in ('reserved','finalized')
      and (u.upload_status = 'finalized' or u.expires_at > now());
    if v_count <> cardinality(p_attachment_ids) then
        raise exception 'One or more attachment upload reservations are unavailable' using errcode = 'P0001';
    end if;

    if exists (
        select 1
        from public.media_uploads u
        where u.attachment_id = any(p_attachment_ids)
          and not exists (
              select 1
              from storage.objects o
              where o.bucket_id = 'chat-attachments'
                and o.name = u.storage_path
                and coalesce(nullif(o.metadata->>'size','')::bigint,-1) = u.file_size_bytes
          )
    ) then
        raise exception 'Uploaded object missing or size verification failed' using errcode = 'P0001';
    end if;

    insert into public.messages(
        id,conversation_id,sender_id,client_message_id,body,message_type,
        reply_to_id,forwarded_from_message_id,metadata
    ) values (
        p_message_id,p_conversation_id,v_user,p_client_message_id,p_caption,p_message_type,
        p_reply_to_message_id,p_forwarded_from_message_id,
        jsonb_build_object('attachment_ids',to_jsonb(p_attachment_ids))
    ) on conflict(sender_id,client_message_id) do nothing;

    select * into v_message
    from public.messages m
    where m.sender_id=v_user and m.client_message_id=p_client_message_id;
    if v_message.id is null
       or v_message.id <> p_message_id
       or v_message.conversation_id <> p_conversation_id
       or v_message.body <> p_caption
       or v_message.message_type <> p_message_type
       or v_message.reply_to_id is distinct from p_reply_to_message_id
       or v_message.forwarded_from_message_id is distinct from p_forwarded_from_message_id then
        raise exception 'Message idempotency key reused with different payload' using errcode = 'P0001';
    end if;

    insert into public.message_attachments(
        id,message_id,conversation_id,uploader_id,attachment_type,storage_path,
        original_filename,mime_type,file_size_bytes
    )
    select u.attachment_id,p_message_id,p_conversation_id,v_user,u.attachment_type,u.storage_path,
           u.original_filename,u.mime_type,u.file_size_bytes
    from public.media_uploads u
    where u.attachment_id = any(p_attachment_ids)
    on conflict(id) do nothing;

    if (select count(*) from public.message_attachments a where a.id=any(p_attachment_ids) and a.message_id=p_message_id) <> cardinality(p_attachment_ids) then
        raise exception 'Attachment registration did not complete' using errcode = 'P0001';
    end if;

    update public.media_uploads
    set upload_status='finalized', uploaded_bytes=file_size_bytes, updated_at=now(), expires_at=now()
    where attachment_id=any(p_attachment_ids);

    return next v_message;
end;
$function$;

create or replace function public.cancel_media_upload(p_operation_id uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $function$
begin
    if auth.uid() is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    update public.media_uploads
    set upload_status='cancelled', updated_at=now(), expires_at=now()
    where id=p_operation_id
      and uploader_id=auth.uid()
      and upload_status='reserved';
end;
$function$;

revoke all on function public.create_media_upload(uuid,uuid,uuid,uuid,text,text,text,bigint) from public, anon;
revoke all on function public.finalize_media_message(uuid,uuid,uuid,text,text,uuid,uuid,uuid[]) from public, anon;
revoke all on function public.cancel_media_upload(uuid) from public, anon;
grant execute on function public.create_media_upload(uuid,uuid,uuid,uuid,text,text,text,bigint) to authenticated;
grant execute on function public.finalize_media_message(uuid,uuid,uuid,text,text,uuid,uuid,uuid[]) to authenticated;
grant execute on function public.cancel_media_upload(uuid) to authenticated;

insert into storage.buckets(id,name,public,file_size_limit,allowed_mime_types)
values (
    'chat-attachments','chat-attachments',false,52428800,
    array[
        'image/jpeg','image/png','image/webp','image/gif',
        'video/mp4','video/quicktime','video/webm',
        'audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm',
        'application/pdf','text/plain','application/msword',
        'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
        'application/vnd.ms-excel',
        'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
        'application/vnd.ms-powerpoint',
        'application/vnd.openxmlformats-officedocument.presentationml.presentation',
        'application/zip'
    ]
)
on conflict(id) do nothing;

drop policy if exists "Conversation members upload attachments" on storage.objects;
drop policy if exists "Conversation members read attachments" on storage.objects;
drop policy if exists "TapChat media reservation uploads" on storage.objects;
drop policy if exists "TapChat registered media reads" on storage.objects;

create policy "TapChat media reservation uploads"
on storage.objects for insert to authenticated
with check (
    bucket_id = 'chat-attachments'
    and private.can_upload_chat_attachment_path(name)
);

create policy "TapChat registered media reads"
on storage.objects for select to authenticated
using (
    bucket_id = 'chat-attachments'
    and private.can_read_chat_attachment_path(name)
);

drop policy if exists "TapChat owners delete cancelled uploads" on storage.objects;
create policy "TapChat owners delete cancelled uploads"
on storage.objects for delete to authenticated
using (
    bucket_id = 'chat-attachments'
    and private.can_delete_chat_attachment_path(name)
);

commit;

    ),
    constraint message_attachments_thumbnail_path_format check (
        thumbnail_storage_path is null
        or thumbnail_storage_path ~* '^[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}\.(jpg|png|webp|gif)$'
    )
);

create index if not exists message_attachments_message_created_idx
    on public.message_attachments(message_id, created_at, id);
create index if not exists message_attachments_conversation_created_idx
    on public.message_attachments(conversation_id, created_at desc);
create index if not exists message_attachments_uploader_idx
    on public.message_attachments(uploader_id, created_at desc);

create table if not exists public.media_uploads (
    id uuid primary key,
    uploader_id uuid not null references auth.users(id) on delete cascade,
    conversation_id uuid not null references public.conversations(id) on delete cascade,
    message_id uuid not null,
    attachment_id uuid not null unique,
    attachment_type text not null check (attachment_type in ('IMAGE','VIDEO','AUDIO','VOICE','DOCUMENT')),
    storage_path text not null unique,
    original_filename text not null check (
        length(original_filename) between 1 and 255
        and position('/' in original_filename) = 0
        and position(chr(92) in original_filename) = 0
        and original_filename !~ '[[:cntrl:]]'
    ),
    mime_type text not null,
    file_size_bytes bigint not null check (file_size_bytes between 1 and 52428800),
    uploaded_bytes bigint not null default 0 check (uploaded_bytes between 0 and file_size_bytes),
    upload_status text not null default 'reserved' check (upload_status in ('reserved','finalized','cancelled','expired')),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    expires_at timestamptz not null default (now() + interval '24 hours'),
    constraint media_uploads_path_format check (
        storage_path ~* '^[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}\.(jpg|png|webp|gif|mp4|mov|webm|mp3|m4a|aac|ogg|wav|weba|pdf|txt|doc|docx|xls|xlsx|ppt|pptx|zip)$'
    )
);
create index if not exists media_uploads_expiry_idx
    on public.media_uploads(expires_at) where upload_status = 'reserved';
create index if not exists media_uploads_conversation_idx
    on public.media_uploads(conversation_id, created_at desc);

alter table public.message_attachments enable row level security;
alter table public.media_uploads enable row level security;
revoke all on public.message_attachments from public, anon, authenticated;
revoke all on public.media_uploads from public, anon, authenticated;
grant select on public.message_attachments to authenticated;

drop policy if exists "Active members can read message attachments" on public.message_attachments;
create policy "Active members can read message attachments"
on public.message_attachments for select to authenticated
using (
    private.is_active_conversation_member(conversation_id)
    and exists (
        select 1 from public.messages m
        where m.id = message_id
          and m.conversation_id = message_attachments.conversation_id
          and m.deleted_at is null
    )
    and not exists (
        select 1 from public.message_user_deletions d
        where d.message_id = message_attachments.message_id
          and d.user_id = (select auth.uid())
    )
);

create or replace function private.can_upload_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1
        from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status = 'reserved'
          and u.expires_at > now()
          and private.is_active_conversation_member(u.conversation_id)
    );
$function$;

create or replace function private.can_read_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1
        from public.message_attachments a
        join public.messages m on m.id = a.message_id and m.conversation_id = a.conversation_id
        where (a.storage_path = p_path or a.thumbnail_storage_path = p_path)
          and m.deleted_at is null
          and private.is_active_conversation_member(a.conversation_id)
          and not exists (
              select 1 from public.message_user_deletions d
              where d.message_id = a.message_id and d.user_id = auth.uid()
          )
    ) or exists (
        select 1 from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status in ('reserved','cancelled')
    );
$function$;
revoke all on function private.can_upload_chat_attachment_path(text) from public, anon;
revoke all on function private.can_read_chat_attachment_path(text) from public, anon;
create or replace function private.can_delete_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1 from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status = 'cancelled'
    );
$function$;
revoke all on function private.can_delete_chat_attachment_path(text) from public, anon;
grant execute on function private.can_upload_chat_attachment_path(text) to authenticated;
grant execute on function private.can_read_chat_attachment_path(text) to authenticated;
grant execute on function private.can_delete_chat_attachment_path(text) to authenticated;

create or replace function public.create_media_upload(
    p_operation_id uuid,
    p_conversation_id uuid,
    p_message_id uuid,
    p_attachment_id uuid,
    p_attachment_type text,
    p_original_filename text,
    p_mime_type text,
    p_file_size_bytes bigint
)
returns table(attachment_id uuid, storage_path text, expires_at timestamptz)
language plpgsql
security definer
set search_path = ''
as $function$
declare
    v_user uuid := auth.uid();
    v_path text;
    v_existing public.media_uploads%rowtype;
    v_expires timestamptz;
    v_mime_allowed boolean;
begin
    if v_user is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    if p_operation_id is null or p_conversation_id is null or p_message_id is null or p_attachment_id is null then
        raise exception 'Invalid media upload identifiers' using errcode = '22023';
    end if;
    if not private.is_active_conversation_member(p_conversation_id) then
        raise exception 'Conversation not found' using errcode = 'P0001';
    end if;
    if p_attachment_type not in ('IMAGE','VIDEO','AUDIO','VOICE','DOCUMENT')
       or p_file_size_bytes not between 1 and 52428800
       or p_original_filename is null
       or length(p_original_filename) not between 1 and 255
       or position('/' in p_original_filename) > 0
       or position(chr(92) in p_original_filename) > 0
       or p_original_filename ~ '[[:cntrl:]]' then
        raise exception 'Invalid attachment metadata' using errcode = '22023';
    end if;

    v_mime_allowed := case p_attachment_type
        when 'IMAGE' then p_mime_type in ('image/jpeg','image/png','image/webp','image/gif')
        when 'VIDEO' then p_mime_type in ('video/mp4','video/quicktime','video/webm')
        when 'AUDIO' then p_mime_type in ('audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm')
        when 'VOICE' then p_mime_type in ('audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm')
        when 'DOCUMENT' then p_mime_type in (
            'application/pdf','text/plain','application/msword',
            'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
            'application/vnd.ms-excel',
            'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
            'application/vnd.ms-powerpoint',
            'application/vnd.openxmlformats-officedocument.presentationml.presentation',
            'application/zip'
        )
        else false
    end;
    if not coalesce(v_mime_allowed,false) then
        raise exception 'Unsupported attachment MIME type' using errcode = '22023';
    end if;

    v_path := p_conversation_id::text || '/' || v_user::text || '/' || p_message_id::text || '/' || p_attachment_id::text;
    select * into v_existing from public.media_uploads u where u.id = p_operation_id for update;
    if found then
        if v_existing.uploader_id is distinct from v_user
           or v_existing.conversation_id is distinct from p_conversation_id
           or v_existing.message_id is distinct from p_message_id
           or v_existing.attachment_id is distinct from p_attachment_id
           or v_existing.attachment_type is distinct from p_attachment_type
           or v_existing.original_filename is distinct from p_original_filename
           or v_existing.mime_type is distinct from p_mime_type
           or v_existing.file_size_bytes is distinct from p_file_size_bytes
           or v_existing.storage_path is distinct from v_path
           or v_existing.upload_status not in ('reserved','finalized')
           or (v_existing.upload_status = 'reserved' and v_existing.expires_at <= now()) then
            raise exception 'Upload operation ID is expired or was reused with different metadata' using errcode = 'P0001';
        end if;
        return query select v_existing.attachment_id, v_existing.storage_path, v_existing.expires_at;
        return;
    end if;

    v_expires := now() + interval '24 hours';
    insert into public.media_uploads(
        id,uploader_id,conversation_id,message_id,attachment_id,attachment_type,
        storage_path,original_filename,mime_type,file_size_bytes,expires_at
    ) values (
        p_operation_id,v_user,p_conversation_id,p_message_id,p_attachment_id,p_attachment_type,
        v_path,p_original_filename,p_mime_type,p_file_size_bytes,v_expires
    );
    return query select p_attachment_id, v_path, v_expires;
end;
$function$;

create or replace function public.finalize_media_message(
    p_conversation_id uuid,
    p_message_id uuid,
    p_client_message_id uuid,
    p_caption text,
    p_message_type text,
    p_reply_to_message_id uuid,
    p_forwarded_from_message_id uuid,
    p_attachment_ids uuid[]
)
returns setof public.messages
language plpgsql
security definer
set search_path = ''
as $function$
declare
    v_user uuid := auth.uid();
    v_message public.messages%rowtype;
    v_count integer;
    v_expected_type text;
begin
    if v_user is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    if not private.is_active_conversation_member(p_conversation_id) then
        raise exception 'Conversation not found' using errcode = 'P0001';
    end if;
    if p_message_id is null or p_client_message_id is null
       or p_message_type not in ('image','video','audio','voice','document')
       or p_caption is null or length(p_caption) > 10000
       or p_attachment_ids is null
       or cardinality(p_attachment_ids) not between 1 and 10 then
        raise exception 'Invalid media message payload' using errcode = '22023';
    end if;
    if cardinality(p_attachment_ids) <> (select count(distinct x) from unnest(p_attachment_ids) as x) then
        raise exception 'Duplicate attachment identifiers' using errcode = '22023';
    end if;
    if p_reply_to_message_id is not null and not exists (
        select 1 from public.messages m
        where m.id=p_reply_to_message_id and m.conversation_id=p_conversation_id and m.deleted_at is null
    ) then
        raise exception 'Reply target unavailable' using errcode = '22023';
    end if;
    if p_forwarded_from_message_id is not null and not exists (
        select 1 from public.messages m
        where m.id=p_forwarded_from_message_id
          and private.is_active_conversation_member(m.conversation_id)
          and m.deleted_at is null
    ) then
        raise exception 'Forward source unavailable' using errcode = '22023';
    end if;

    v_expected_type := upper(p_message_type);
    select count(*) into v_count
    from public.media_uploads u
    where u.attachment_id = any(p_attachment_ids)
      and u.uploader_id = v_user
      and u.conversation_id = p_conversation_id
      and u.message_id = p_message_id
      and u.attachment_type = v_expected_type
      and u.upload_status in ('reserved','finalized')
      and (u.upload_status = 'finalized' or u.expires_at > now());
    if v_count <> cardinality(p_attachment_ids) then
        raise exception 'One or more attachment upload reservations are unavailable' using errcode = 'P0001';
    end if;

    if exists (
        select 1
        from public.media_uploads u
        where u.attachment_id = any(p_attachment_ids)
          and not exists (
              select 1
              from storage.objects o
              where o.bucket_id = 'chat-attachments'
                and o.name = u.storage_path
                and coalesce(nullif(o.metadata->>'size','')::bigint,-1) = u.file_size_bytes
          )
    ) then
        raise exception 'Uploaded object missing or size verification failed' using errcode = 'P0001';
    end if;

    insert into public.messages(
        id,conversation_id,sender_id,client_message_id,body,message_type,
        reply_to_id,forwarded_from_message_id,metadata
    ) values (
        p_message_id,p_conversation_id,v_user,p_client_message_id,p_caption,p_message_type,
        p_reply_to_message_id,p_forwarded_from_message_id,
        jsonb_build_object('attachment_ids',to_jsonb(p_attachment_ids))
    ) on conflict(sender_id,client_message_id) do nothing;

    select * into v_message
    from public.messages m
    where m.sender_id=v_user and m.client_message_id=p_client_message_id;
    if v_message.id is null
       or v_message.id <> p_message_id
       or v_message.conversation_id <> p_conversation_id
       or v_message.body <> p_caption
       or v_message.message_type <> p_message_type
       or v_message.reply_to_id is distinct from p_reply_to_message_id
       or v_message.forwarded_from_message_id is distinct from p_forwarded_from_message_id then
        raise exception 'Message idempotency key reused with different payload' using errcode = 'P0001';
    end if;

    insert into public.message_attachments(
        id,message_id,conversation_id,uploader_id,attachment_type,storage_path,
        original_filename,mime_type,file_size_bytes
    )
    select u.attachment_id,p_message_id,p_conversation_id,v_user,u.attachment_type,u.storage_path,
           u.original_filename,u.mime_type,u.file_size_bytes
    from public.media_uploads u
    where u.attachment_id = any(p_attachment_ids)
    on conflict(id) do nothing;

    if (select count(*) from public.message_attachments a where a.id=any(p_attachment_ids) and a.message_id=p_message_id) <> cardinality(p_attachment_ids) then
        raise exception 'Attachment registration did not complete' using errcode = 'P0001';
    end if;

    update public.media_uploads
    set upload_status='finalized', uploaded_bytes=file_size_bytes, updated_at=now(), expires_at=now()
    where attachment_id=any(p_attachment_ids);

    return next v_message;
end;
$function$;

create or replace function public.cancel_media_upload(p_operation_id uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $function$
begin
    if auth.uid() is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    update public.media_uploads
    set upload_status='cancelled', updated_at=now(), expires_at=now()
    where id=p_operation_id
      and uploader_id=auth.uid()
      and upload_status='reserved';
end;
$function$;

revoke all on function public.create_media_upload(uuid,uuid,uuid,uuid,text,text,text,bigint) from public, anon;
revoke all on function public.finalize_media_message(uuid,uuid,uuid,text,text,uuid,uuid,uuid[]) from public, anon;
revoke all on function public.cancel_media_upload(uuid) from public, anon;
grant execute on function public.create_media_upload(uuid,uuid,uuid,uuid,text,text,text,bigint) to authenticated;
grant execute on function public.finalize_media_message(uuid,uuid,uuid,text,text,uuid,uuid,uuid[]) to authenticated;
grant execute on function public.cancel_media_upload(uuid) to authenticated;

insert into storage.buckets(id,name,public,file_size_limit,allowed_mime_types)
values (
    'chat-attachments','chat-attachments',false,52428800,
    array[
        'image/jpeg','image/png','image/webp','image/gif',
        'video/mp4','video/quicktime','video/webm',
        'audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm',
        'application/pdf','text/plain','application/msword',
        'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
        'application/vnd.ms-excel',
        'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
        'application/vnd.ms-powerpoint',
        'application/vnd.openxmlformats-officedocument.presentationml.presentation',
        'application/zip'
    ]
)
on conflict(id) do nothing;

drop policy if exists "Conversation members upload attachments" on storage.objects;
drop policy if exists "Conversation members read attachments" on storage.objects;
drop policy if exists "TapChat media reservation uploads" on storage.objects;
drop policy if exists "TapChat registered media reads" on storage.objects;

create policy "TapChat media reservation uploads"
on storage.objects for insert to authenticated
with check (
    bucket_id = 'chat-attachments'
    and private.can_upload_chat_attachment_path(name)
);

create policy "TapChat registered media reads"
on storage.objects for select to authenticated
using (
    bucket_id = 'chat-attachments'
    and private.can_read_chat_attachment_path(name)
);

drop policy if exists "TapChat owners delete cancelled uploads" on storage.objects;
create policy "TapChat owners delete cancelled uploads"
on storage.objects for delete to authenticated
using (
    bucket_id = 'chat-attachments'
    and private.can_delete_chat_attachment_path(name)
);

commit;
),
    uploaded_bytes bigint not null default 0 check (uploaded_bytes between 0 and file_size_bytes),
    upload_status text not null default 'reserved' check (upload_status in ('reserved','finalized','cancelled','expired')),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    expires_at timestamptz not null default (now() + interval '24 hours'),
    constraint media_uploads_path_format check (
        storage_path ~* '^[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}\.(jpg|png|webp|gif|mp4|mov|webm|mp3|m4a|aac|ogg|wav|weba|pdf|txt|doc|docx|xls|xlsx|ppt|pptx|zip)$'
    )
);
create index if not exists media_uploads_expiry_idx
    on public.media_uploads(expires_at) where upload_status = 'reserved';
create index if not exists media_uploads_conversation_idx
    on public.media_uploads(conversation_id, created_at desc);

alter table public.message_attachments enable row level security;
alter table public.media_uploads enable row level security;
revoke all on public.message_attachments from public, anon, authenticated;
revoke all on public.media_uploads from public, anon, authenticated;
grant select on public.message_attachments to authenticated;

drop policy if exists "Active members can read message attachments" on public.message_attachments;
create policy "Active members can read message attachments"
on public.message_attachments for select to authenticated
using (
    private.is_active_conversation_member(conversation_id)
    and exists (
        select 1 from public.messages m
        where m.id = message_id
          and m.conversation_id = message_attachments.conversation_id
          and m.deleted_at is null
    )
    and not exists (
        select 1 from public.message_user_deletions d
        where d.message_id = message_attachments.message_id
          and d.user_id = (select auth.uid())
    )
);

create or replace function private.can_upload_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1
        from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status = 'reserved'
          and u.expires_at > now()
          and private.is_active_conversation_member(u.conversation_id)
    );
$function$;

create or replace function private.can_read_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1
        from public.message_attachments a
        join public.messages m on m.id = a.message_id and m.conversation_id = a.conversation_id
        where (a.storage_path = p_path or a.thumbnail_storage_path = p_path)
          and m.deleted_at is null
          and private.is_active_conversation_member(a.conversation_id)
          and not exists (
              select 1 from public.message_user_deletions d
              where d.message_id = a.message_id and d.user_id = auth.uid()
          )
    ) or exists (
        select 1 from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status in ('reserved','cancelled')
    );
$function$;
revoke all on function private.can_upload_chat_attachment_path(text) from public, anon;
revoke all on function private.can_read_chat_attachment_path(text) from public, anon;
create or replace function private.can_delete_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1 from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status = 'cancelled'
    );
$function$;
revoke all on function private.can_delete_chat_attachment_path(text) from public, anon;
grant execute on function private.can_upload_chat_attachment_path(text) to authenticated;
grant execute on function private.can_read_chat_attachment_path(text) to authenticated;
grant execute on function private.can_delete_chat_attachment_path(text) to authenticated;

create or replace function public.create_media_upload(
    p_operation_id uuid,
    p_conversation_id uuid,
    p_message_id uuid,
    p_attachment_id uuid,
    p_attachment_type text,
    p_original_filename text,
    p_mime_type text,
    p_file_size_bytes bigint
)
returns table(attachment_id uuid, storage_path text, expires_at timestamptz)
language plpgsql
security definer
set search_path = ''
as $function$
declare
    v_user uuid := auth.uid();
    v_path text;
    v_extension text;
    v_existing public.media_uploads%rowtype;
    v_expires timestamptz;
    v_mime_allowed boolean;
begin
    if v_user is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    if p_operation_id is null or p_conversation_id is null or p_message_id is null or p_attachment_id is null then
        raise exception 'Invalid media upload identifiers' using errcode = '22023';
    end if;
    if not private.is_active_conversation_member(p_conversation_id) then
        raise exception 'Conversation not found' using errcode = 'P0001';
    end if;
    if p_attachment_type not in ('IMAGE','VIDEO','AUDIO','VOICE','DOCUMENT')
       or p_file_size_bytes not between 1 and 52428800
       or p_original_filename is null
       or length(p_original_filename) not between 1 and 255
       or position('/' in p_original_filename) > 0
       or position(chr(92) in p_original_filename) > 0
       or p_original_filename ~ '[[:cntrl:]]' then
        raise exception 'Invalid attachment metadata' using errcode = '22023';
    end if;

    v_mime_allowed := case p_attachment_type
        when 'IMAGE' then p_mime_type in ('image/jpeg','image/png','image/webp','image/gif')
        when 'VIDEO' then p_mime_type in ('video/mp4','video/quicktime','video/webm')
        when 'AUDIO' then p_mime_type in ('audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm')
        when 'VOICE' then p_mime_type in ('audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm')
        when 'DOCUMENT' then p_mime_type in (
            'application/pdf','text/plain','application/msword',
            'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
            'application/vnd.ms-excel',
            'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
            'application/vnd.ms-powerpoint',
            'application/vnd.openxmlformats-officedocument.presentationml.presentation',
            'application/zip'
        )
        else false
    end;
    if not coalesce(v_mime_allowed,false) then
        raise exception 'Unsupported attachment MIME type' using errcode = '22023';
    end if;

    v_extension := case p_mime_type
        when 'image/jpeg' then 'jpg' when 'image/png' then 'png' when 'image/webp' then 'webp' when 'image/gif' then 'gif'
        when 'video/mp4' then 'mp4' when 'video/quicktime' then 'mov' when 'video/webm' then 'webm'
        when 'audio/mpeg' then 'mp3' when 'audio/mp4' then 'm4a' when 'audio/aac' then 'aac'
        when 'audio/ogg' then 'ogg' when 'audio/wav' then 'wav' when 'audio/webm' then 'weba'
        when 'application/pdf' then 'pdf' when 'text/plain' then 'txt' when 'application/msword' then 'doc'
        when 'application/vnd.openxmlformats-officedocument.wordprocessingml.document' then 'docx'
        when 'application/vnd.ms-excel' then 'xls'
        when 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet' then 'xlsx'
        when 'application/vnd.ms-powerpoint' then 'ppt'
        when 'application/vnd.openxmlformats-officedocument.presentationml.presentation' then 'pptx'
        when 'application/zip' then 'zip'
        else null end;
    if v_extension is null then raise exception 'Unsupported attachment extension' using errcode = '22023'; end if;
    v_path := p_conversation_id::text || '/' || v_user::text || '/' || p_message_id::text || '/' || p_attachment_id::text || '.' || v_extension;
    select * into v_existing from public.media_uploads u where u.id = p_operation_id for update;
    if found then
        if v_existing.uploader_id is distinct from v_user
           or v_existing.conversation_id is distinct from p_conversation_id
           or v_existing.message_id is distinct from p_message_id
           or v_existing.attachment_id is distinct from p_attachment_id
           or v_existing.attachment_type is distinct from p_attachment_type
           or v_existing.original_filename is distinct from p_original_filename
           or v_existing.mime_type is distinct from p_mime_type
           or v_existing.file_size_bytes is distinct from p_file_size_bytes
           or v_existing.storage_path is distinct from v_path
           or v_existing.upload_status not in ('reserved','finalized')
           or (v_existing.upload_status = 'reserved' and v_existing.expires_at <= now()) then
            raise exception 'Upload operation ID is expired or was reused with different metadata' using errcode = 'P0001';
        end if;
        return query select v_existing.attachment_id, v_existing.storage_path, v_existing.expires_at;
        return;
    end if;

    v_expires := now() + interval '24 hours';
    insert into public.media_uploads(
        id,uploader_id,conversation_id,message_id,attachment_id,attachment_type,
        storage_path,original_filename,mime_type,file_size_bytes,expires_at
    ) values (
        p_operation_id,v_user,p_conversation_id,p_message_id,p_attachment_id,p_attachment_type,
        v_path,p_original_filename,p_mime_type,p_file_size_bytes,v_expires
    );
    return query select p_attachment_id, v_path, v_expires;
end;
$function$;

create or replace function public.finalize_media_message(
    p_conversation_id uuid,
    p_message_id uuid,
    p_client_message_id uuid,
    p_caption text,
    p_message_type text,
    p_reply_to_message_id uuid,
    p_forwarded_from_message_id uuid,
    p_attachment_ids uuid[]
)
returns setof public.messages
language plpgsql
security definer
set search_path = ''
as $function$
declare
    v_user uuid := auth.uid();
    v_message public.messages%rowtype;
    v_count integer;
    v_expected_type text;
begin
    if v_user is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    if not private.is_active_conversation_member(p_conversation_id) then
        raise exception 'Conversation not found' using errcode = 'P0001';
    end if;
    if p_message_id is null or p_client_message_id is null
       or p_message_type not in ('image','video','audio','voice','document')
       or p_caption is null or length(p_caption) > 10000
       or p_attachment_ids is null
       or cardinality(p_attachment_ids) not between 1 and 10 then
        raise exception 'Invalid media message payload' using errcode = '22023';
    end if;
    if cardinality(p_attachment_ids) <> (select count(distinct x) from unnest(p_attachment_ids) as x) then
        raise exception 'Duplicate attachment identifiers' using errcode = '22023';
    end if;
    if p_reply_to_message_id is not null and not exists (
        select 1 from public.messages m
        where m.id=p_reply_to_message_id and m.conversation_id=p_conversation_id and m.deleted_at is null
    ) then
        raise exception 'Reply target unavailable' using errcode = '22023';
    end if;
    if p_forwarded_from_message_id is not null and not exists (
        select 1 from public.messages m
        where m.id=p_forwarded_from_message_id
          and private.is_active_conversation_member(m.conversation_id)
          and m.deleted_at is null
    ) then
        raise exception 'Forward source unavailable' using errcode = '22023';
    end if;

    v_expected_type := upper(p_message_type);
    select count(*) into v_count
    from public.media_uploads u
    where u.attachment_id = any(p_attachment_ids)
      and u.uploader_id = v_user
      and u.conversation_id = p_conversation_id
      and u.message_id = p_message_id
      and u.attachment_type = v_expected_type
      and u.upload_status in ('reserved','finalized')
      and (u.upload_status = 'finalized' or u.expires_at > now());
    if v_count <> cardinality(p_attachment_ids) then
        raise exception 'One or more attachment upload reservations are unavailable' using errcode = 'P0001';
    end if;

    if exists (
        select 1
        from public.media_uploads u
        where u.attachment_id = any(p_attachment_ids)
          and not exists (
              select 1
              from storage.objects o
              where o.bucket_id = 'chat-attachments'
                and o.name = u.storage_path
                and coalesce(nullif(o.metadata->>'size','')::bigint,-1) = u.file_size_bytes
          )
    ) then
        raise exception 'Uploaded object missing or size verification failed' using errcode = 'P0001';
    end if;

    insert into public.messages(
        id,conversation_id,sender_id,client_message_id,body,message_type,
        reply_to_id,forwarded_from_message_id,metadata
    ) values (
        p_message_id,p_conversation_id,v_user,p_client_message_id,p_caption,p_message_type,
        p_reply_to_message_id,p_forwarded_from_message_id,
        jsonb_build_object('attachment_ids',to_jsonb(p_attachment_ids))
    ) on conflict(sender_id,client_message_id) do nothing;

    select * into v_message
    from public.messages m
    where m.sender_id=v_user and m.client_message_id=p_client_message_id;
    if v_message.id is null
       or v_message.id <> p_message_id
       or v_message.conversation_id <> p_conversation_id
       or v_message.body <> p_caption
       or v_message.message_type <> p_message_type
       or v_message.reply_to_id is distinct from p_reply_to_message_id
       or v_message.forwarded_from_message_id is distinct from p_forwarded_from_message_id then
        raise exception 'Message idempotency key reused with different payload' using errcode = 'P0001';
    end if;

    insert into public.message_attachments(
        id,message_id,conversation_id,uploader_id,attachment_type,storage_path,
        original_filename,mime_type,file_size_bytes
    )
    select u.attachment_id,p_message_id,p_conversation_id,v_user,u.attachment_type,u.storage_path,
           u.original_filename,u.mime_type,u.file_size_bytes
    from public.media_uploads u
    where u.attachment_id = any(p_attachment_ids)
    on conflict(id) do nothing;

    if (select count(*) from public.message_attachments a where a.id=any(p_attachment_ids) and a.message_id=p_message_id) <> cardinality(p_attachment_ids) then
        raise exception 'Attachment registration did not complete' using errcode = 'P0001';
    end if;

    update public.media_uploads
    set upload_status='finalized', uploaded_bytes=file_size_bytes, updated_at=now(), expires_at=now()
    where attachment_id=any(p_attachment_ids);

    return next v_message;
end;
$function$;

create or replace function public.cancel_media_upload(p_operation_id uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $function$
begin
    if auth.uid() is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    update public.media_uploads
    set upload_status='cancelled', updated_at=now(), expires_at=now()
    where id=p_operation_id
      and uploader_id=auth.uid()
      and upload_status='reserved';
end;
$function$;

revoke all on function public.create_media_upload(uuid,uuid,uuid,uuid,text,text,text,bigint) from public, anon;
revoke all on function public.finalize_media_message(uuid,uuid,uuid,text,text,uuid,uuid,uuid[]) from public, anon;
revoke all on function public.cancel_media_upload(uuid) from public, anon;
grant execute on function public.create_media_upload(uuid,uuid,uuid,uuid,text,text,text,bigint) to authenticated;
grant execute on function public.finalize_media_message(uuid,uuid,uuid,text,text,uuid,uuid,uuid[]) to authenticated;
grant execute on function public.cancel_media_upload(uuid) to authenticated;

insert into storage.buckets(id,name,public,file_size_limit,allowed_mime_types)
values (
    'chat-attachments','chat-attachments',false,52428800,
    array[
        'image/jpeg','image/png','image/webp','image/gif',
        'video/mp4','video/quicktime','video/webm',
        'audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm',
        'application/pdf','text/plain','application/msword',
        'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
        'application/vnd.ms-excel',
        'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
        'application/vnd.ms-powerpoint',
        'application/vnd.openxmlformats-officedocument.presentationml.presentation',
        'application/zip'
    ]
)
on conflict(id) do nothing;

drop policy if exists "Conversation members upload attachments" on storage.objects;
drop policy if exists "Conversation members read attachments" on storage.objects;
drop policy if exists "TapChat media reservation uploads" on storage.objects;
drop policy if exists "TapChat registered media reads" on storage.objects;

create policy "TapChat media reservation uploads"
on storage.objects for insert to authenticated
with check (
    bucket_id = 'chat-attachments'
    and private.can_upload_chat_attachment_path(name)
);

create policy "TapChat registered media reads"
on storage.objects for select to authenticated
using (
    bucket_id = 'chat-attachments'
    and private.can_read_chat_attachment_path(name)
);

drop policy if exists "TapChat owners delete cancelled uploads" on storage.objects;
create policy "TapChat owners delete cancelled uploads"
on storage.objects for delete to authenticated
using (
    bucket_id = 'chat-attachments'
    and private.can_delete_chat_attachment_path(name)
);

commit;

    ),
    constraint message_attachments_thumbnail_path_format check (
        thumbnail_storage_path is null
        or thumbnail_storage_path ~* '^[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}\.(jpg|png|webp|gif)$'
    )
);

create index if not exists message_attachments_message_created_idx
    on public.message_attachments(message_id, created_at, id);
create index if not exists message_attachments_conversation_created_idx
    on public.message_attachments(conversation_id, created_at desc);
create index if not exists message_attachments_uploader_idx
    on public.message_attachments(uploader_id, created_at desc);

create table if not exists public.media_uploads (
    id uuid primary key,
    uploader_id uuid not null references auth.users(id) on delete cascade,
    conversation_id uuid not null references public.conversations(id) on delete cascade,
    message_id uuid not null,
    attachment_id uuid not null unique,
    attachment_type text not null check (attachment_type in ('IMAGE','VIDEO','AUDIO','VOICE','DOCUMENT')),
    storage_path text not null unique,
    original_filename text not null check (
        length(original_filename) between 1 and 255
        and position('/' in original_filename) = 0
        and position(chr(92) in original_filename) = 0
        and original_filename !~ '[[:cntrl:]]'
    ),
    mime_type text not null,
    file_size_bytes bigint not null check (file_size_bytes between 1 and 52428800),
    uploaded_bytes bigint not null default 0 check (uploaded_bytes between 0 and file_size_bytes),
    upload_status text not null default 'reserved' check (upload_status in ('reserved','finalized','cancelled','expired')),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    expires_at timestamptz not null default (now() + interval '24 hours'),
    constraint media_uploads_path_format check (
        storage_path ~* '^[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}\.(jpg|png|webp|gif|mp4|mov|webm|mp3|m4a|aac|ogg|wav|weba|pdf|txt|doc|docx|xls|xlsx|ppt|pptx|zip)$'
    )
);
create index if not exists media_uploads_expiry_idx
    on public.media_uploads(expires_at) where upload_status = 'reserved';
create index if not exists media_uploads_conversation_idx
    on public.media_uploads(conversation_id, created_at desc);

alter table public.message_attachments enable row level security;
alter table public.media_uploads enable row level security;
revoke all on public.message_attachments from public, anon, authenticated;
revoke all on public.media_uploads from public, anon, authenticated;
grant select on public.message_attachments to authenticated;

drop policy if exists "Active members can read message attachments" on public.message_attachments;
create policy "Active members can read message attachments"
on public.message_attachments for select to authenticated
using (
    private.is_active_conversation_member(conversation_id)
    and exists (
        select 1 from public.messages m
        where m.id = message_id
          and m.conversation_id = message_attachments.conversation_id
          and m.deleted_at is null
    )
    and not exists (
        select 1 from public.message_user_deletions d
        where d.message_id = message_attachments.message_id
          and d.user_id = (select auth.uid())
    )
);

create or replace function private.can_upload_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1
        from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status = 'reserved'
          and u.expires_at > now()
          and private.is_active_conversation_member(u.conversation_id)
    );
$function$;

create or replace function private.can_read_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1
        from public.message_attachments a
        join public.messages m on m.id = a.message_id and m.conversation_id = a.conversation_id
        where (a.storage_path = p_path or a.thumbnail_storage_path = p_path)
          and m.deleted_at is null
          and private.is_active_conversation_member(a.conversation_id)
          and not exists (
              select 1 from public.message_user_deletions d
              where d.message_id = a.message_id and d.user_id = auth.uid()
          )
    ) or exists (
        select 1 from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status in ('reserved','cancelled')
    );
$function$;
revoke all on function private.can_upload_chat_attachment_path(text) from public, anon;
revoke all on function private.can_read_chat_attachment_path(text) from public, anon;
create or replace function private.can_delete_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1 from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status = 'cancelled'
    );
$function$;
revoke all on function private.can_delete_chat_attachment_path(text) from public, anon;
grant execute on function private.can_upload_chat_attachment_path(text) to authenticated;
grant execute on function private.can_read_chat_attachment_path(text) to authenticated;
grant execute on function private.can_delete_chat_attachment_path(text) to authenticated;

create or replace function public.create_media_upload(
    p_operation_id uuid,
    p_conversation_id uuid,
    p_message_id uuid,
    p_attachment_id uuid,
    p_attachment_type text,
    p_original_filename text,
    p_mime_type text,
    p_file_size_bytes bigint
)
returns table(attachment_id uuid, storage_path text, expires_at timestamptz)
language plpgsql
security definer
set search_path = ''
as $function$
declare
    v_user uuid := auth.uid();
    v_path text;
    v_existing public.media_uploads%rowtype;
    v_expires timestamptz;
    v_mime_allowed boolean;
begin
    if v_user is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    if p_operation_id is null or p_conversation_id is null or p_message_id is null or p_attachment_id is null then
        raise exception 'Invalid media upload identifiers' using errcode = '22023';
    end if;
    if not private.is_active_conversation_member(p_conversation_id) then
        raise exception 'Conversation not found' using errcode = 'P0001';
    end if;
    if p_attachment_type not in ('IMAGE','VIDEO','AUDIO','VOICE','DOCUMENT')
       or p_file_size_bytes not between 1 and 52428800
       or p_original_filename is null
       or length(p_original_filename) not between 1 and 255
       or position('/' in p_original_filename) > 0
       or position(chr(92) in p_original_filename) > 0
       or p_original_filename ~ '[[:cntrl:]]' then
        raise exception 'Invalid attachment metadata' using errcode = '22023';
    end if;

    v_mime_allowed := case p_attachment_type
        when 'IMAGE' then p_mime_type in ('image/jpeg','image/png','image/webp','image/gif')
        when 'VIDEO' then p_mime_type in ('video/mp4','video/quicktime','video/webm')
        when 'AUDIO' then p_mime_type in ('audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm')
        when 'VOICE' then p_mime_type in ('audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm')
        when 'DOCUMENT' then p_mime_type in (
            'application/pdf','text/plain','application/msword',
            'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
            'application/vnd.ms-excel',
            'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
            'application/vnd.ms-powerpoint',
            'application/vnd.openxmlformats-officedocument.presentationml.presentation',
            'application/zip'
        )
        else false
    end;
    if not coalesce(v_mime_allowed,false) then
        raise exception 'Unsupported attachment MIME type' using errcode = '22023';
    end if;

    v_path := p_conversation_id::text || '/' || v_user::text || '/' || p_message_id::text || '/' || p_attachment_id::text;
    select * into v_existing from public.media_uploads u where u.id = p_operation_id for update;
    if found then
        if v_existing.uploader_id is distinct from v_user
           or v_existing.conversation_id is distinct from p_conversation_id
           or v_existing.message_id is distinct from p_message_id
           or v_existing.attachment_id is distinct from p_attachment_id
           or v_existing.attachment_type is distinct from p_attachment_type
           or v_existing.original_filename is distinct from p_original_filename
           or v_existing.mime_type is distinct from p_mime_type
           or v_existing.file_size_bytes is distinct from p_file_size_bytes
           or v_existing.storage_path is distinct from v_path
           or v_existing.upload_status not in ('reserved','finalized')
           or (v_existing.upload_status = 'reserved' and v_existing.expires_at <= now()) then
            raise exception 'Upload operation ID is expired or was reused with different metadata' using errcode = 'P0001';
        end if;
        return query select v_existing.attachment_id, v_existing.storage_path, v_existing.expires_at;
        return;
    end if;

    v_expires := now() + interval '24 hours';
    insert into public.media_uploads(
        id,uploader_id,conversation_id,message_id,attachment_id,attachment_type,
        storage_path,original_filename,mime_type,file_size_bytes,expires_at
    ) values (
        p_operation_id,v_user,p_conversation_id,p_message_id,p_attachment_id,p_attachment_type,
        v_path,p_original_filename,p_mime_type,p_file_size_bytes,v_expires
    );
    return query select p_attachment_id, v_path, v_expires;
end;
$function$;

create or replace function public.finalize_media_message(
    p_conversation_id uuid,
    p_message_id uuid,
    p_client_message_id uuid,
    p_caption text,
    p_message_type text,
    p_reply_to_message_id uuid,
    p_forwarded_from_message_id uuid,
    p_attachment_ids uuid[]
)
returns setof public.messages
language plpgsql
security definer
set search_path = ''
as $function$
declare
    v_user uuid := auth.uid();
    v_message public.messages%rowtype;
    v_count integer;
    v_expected_type text;
begin
    if v_user is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    if not private.is_active_conversation_member(p_conversation_id) then
        raise exception 'Conversation not found' using errcode = 'P0001';
    end if;
    if p_message_id is null or p_client_message_id is null
       or p_message_type not in ('image','video','audio','voice','document')
       or p_caption is null or length(p_caption) > 10000
       or p_attachment_ids is null
       or cardinality(p_attachment_ids) not between 1 and 10 then
        raise exception 'Invalid media message payload' using errcode = '22023';
    end if;
    if cardinality(p_attachment_ids) <> (select count(distinct x) from unnest(p_attachment_ids) as x) then
        raise exception 'Duplicate attachment identifiers' using errcode = '22023';
    end if;
    if p_reply_to_message_id is not null and not exists (
        select 1 from public.messages m
        where m.id=p_reply_to_message_id and m.conversation_id=p_conversation_id and m.deleted_at is null
    ) then
        raise exception 'Reply target unavailable' using errcode = '22023';
    end if;
    if p_forwarded_from_message_id is not null and not exists (
        select 1 from public.messages m
        where m.id=p_forwarded_from_message_id
          and private.is_active_conversation_member(m.conversation_id)
          and m.deleted_at is null
    ) then
        raise exception 'Forward source unavailable' using errcode = '22023';
    end if;

    v_expected_type := upper(p_message_type);
    select count(*) into v_count
    from public.media_uploads u
    where u.attachment_id = any(p_attachment_ids)
      and u.uploader_id = v_user
      and u.conversation_id = p_conversation_id
      and u.message_id = p_message_id
      and u.attachment_type = v_expected_type
      and u.upload_status in ('reserved','finalized')
      and (u.upload_status = 'finalized' or u.expires_at > now());
    if v_count <> cardinality(p_attachment_ids) then
        raise exception 'One or more attachment upload reservations are unavailable' using errcode = 'P0001';
    end if;

    if exists (
        select 1
        from public.media_uploads u
        where u.attachment_id = any(p_attachment_ids)
          and not exists (
              select 1
              from storage.objects o
              where o.bucket_id = 'chat-attachments'
                and o.name = u.storage_path
                and coalesce(nullif(o.metadata->>'size','')::bigint,-1) = u.file_size_bytes
          )
    ) then
        raise exception 'Uploaded object missing or size verification failed' using errcode = 'P0001';
    end if;

    insert into public.messages(
        id,conversation_id,sender_id,client_message_id,body,message_type,
        reply_to_id,forwarded_from_message_id,metadata
    ) values (
        p_message_id,p_conversation_id,v_user,p_client_message_id,p_caption,p_message_type,
        p_reply_to_message_id,p_forwarded_from_message_id,
        jsonb_build_object('attachment_ids',to_jsonb(p_attachment_ids))
    ) on conflict(sender_id,client_message_id) do nothing;

    select * into v_message
    from public.messages m
    where m.sender_id=v_user and m.client_message_id=p_client_message_id;
    if v_message.id is null
       or v_message.id <> p_message_id
       or v_message.conversation_id <> p_conversation_id
       or v_message.body <> p_caption
       or v_message.message_type <> p_message_type
       or v_message.reply_to_id is distinct from p_reply_to_message_id
       or v_message.forwarded_from_message_id is distinct from p_forwarded_from_message_id then
        raise exception 'Message idempotency key reused with different payload' using errcode = 'P0001';
    end if;

    insert into public.message_attachments(
        id,message_id,conversation_id,uploader_id,attachment_type,storage_path,
        original_filename,mime_type,file_size_bytes
    )
    select u.attachment_id,p_message_id,p_conversation_id,v_user,u.attachment_type,u.storage_path,
           u.original_filename,u.mime_type,u.file_size_bytes
    from public.media_uploads u
    where u.attachment_id = any(p_attachment_ids)
    on conflict(id) do nothing;

    if (select count(*) from public.message_attachments a where a.id=any(p_attachment_ids) and a.message_id=p_message_id) <> cardinality(p_attachment_ids) then
        raise exception 'Attachment registration did not complete' using errcode = 'P0001';
    end if;

    update public.media_uploads
    set upload_status='finalized', uploaded_bytes=file_size_bytes, updated_at=now(), expires_at=now()
    where attachment_id=any(p_attachment_ids);

    return next v_message;
end;
$function$;

create or replace function public.cancel_media_upload(p_operation_id uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $function$
begin
    if auth.uid() is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    update public.media_uploads
    set upload_status='cancelled', updated_at=now(), expires_at=now()
    where id=p_operation_id
      and uploader_id=auth.uid()
      and upload_status='reserved';
end;
$function$;

revoke all on function public.create_media_upload(uuid,uuid,uuid,uuid,text,text,text,bigint) from public, anon;
revoke all on function public.finalize_media_message(uuid,uuid,uuid,text,text,uuid,uuid,uuid[]) from public, anon;
revoke all on function public.cancel_media_upload(uuid) from public, anon;
grant execute on function public.create_media_upload(uuid,uuid,uuid,uuid,text,text,text,bigint) to authenticated;
grant execute on function public.finalize_media_message(uuid,uuid,uuid,text,text,uuid,uuid,uuid[]) to authenticated;
grant execute on function public.cancel_media_upload(uuid) to authenticated;

insert into storage.buckets(id,name,public,file_size_limit,allowed_mime_types)
values (
    'chat-attachments','chat-attachments',false,52428800,
    array[
        'image/jpeg','image/png','image/webp','image/gif',
        'video/mp4','video/quicktime','video/webm',
        'audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm',
        'application/pdf','text/plain','application/msword',
        'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
        'application/vnd.ms-excel',
        'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
        'application/vnd.ms-powerpoint',
        'application/vnd.openxmlformats-officedocument.presentationml.presentation',
        'application/zip'
    ]
)
on conflict(id) do nothing;

drop policy if exists "Conversation members upload attachments" on storage.objects;
drop policy if exists "Conversation members read attachments" on storage.objects;
drop policy if exists "TapChat media reservation uploads" on storage.objects;
drop policy if exists "TapChat registered media reads" on storage.objects;

create policy "TapChat media reservation uploads"
on storage.objects for insert to authenticated
with check (
    bucket_id = 'chat-attachments'
    and private.can_upload_chat_attachment_path(name)
);

create policy "TapChat registered media reads"
on storage.objects for select to authenticated
using (
    bucket_id = 'chat-attachments'
    and private.can_read_chat_attachment_path(name)
);

drop policy if exists "TapChat owners delete cancelled uploads" on storage.objects;
create policy "TapChat owners delete cancelled uploads"
on storage.objects for delete to authenticated
using (
    bucket_id = 'chat-attachments'
    and private.can_delete_chat_attachment_path(name)
);

commit;

    )
);

create index if not exists message_attachments_message_created_idx
    on public.message_attachments(message_id, created_at, id);
create index if not exists message_attachments_conversation_created_idx
    on public.message_attachments(conversation_id, created_at desc);
create index if not exists message_attachments_uploader_idx
    on public.message_attachments(uploader_id, created_at desc);

create table if not exists public.media_uploads (
    id uuid primary key,
    uploader_id uuid not null references auth.users(id) on delete cascade,
    conversation_id uuid not null references public.conversations(id) on delete cascade,
    message_id uuid not null,
    attachment_id uuid not null unique,
    attachment_type text not null check (attachment_type in ('IMAGE','VIDEO','AUDIO','VOICE','DOCUMENT')),
    storage_path text not null unique,
    original_filename text not null check (
        length(original_filename) between 1 and 255
        and position('/' in original_filename) = 0
        and position(chr(92) in original_filename) = 0
        and original_filename !~ '[[:cntrl:]]'
    ),
    mime_type text not null,
    file_size_bytes bigint not null check (file_size_bytes between 1 and 52428800),
    uploaded_bytes bigint not null default 0 check (uploaded_bytes between 0 and file_size_bytes),
    upload_status text not null default 'reserved' check (upload_status in ('reserved','finalized','cancelled','expired')),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    expires_at timestamptz not null default (now() + interval '24 hours'),
    constraint media_uploads_path_format check (
        storage_path ~* '^[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}\.(jpg|png|webp|gif|mp4|mov|webm|mp3|m4a|aac|ogg|wav|weba|pdf|txt|doc|docx|xls|xlsx|ppt|pptx|zip)$'
    )
);
create index if not exists media_uploads_expiry_idx
    on public.media_uploads(expires_at) where upload_status = 'reserved';
create index if not exists media_uploads_conversation_idx
    on public.media_uploads(conversation_id, created_at desc);

alter table public.message_attachments enable row level security;
alter table public.media_uploads enable row level security;
revoke all on public.message_attachments from public, anon, authenticated;
revoke all on public.media_uploads from public, anon, authenticated;
grant select on public.message_attachments to authenticated;

drop policy if exists "Active members can read message attachments" on public.message_attachments;
create policy "Active members can read message attachments"
on public.message_attachments for select to authenticated
using (
    private.is_active_conversation_member(conversation_id)
    and exists (
        select 1 from public.messages m
        where m.id = message_id
          and m.conversation_id = message_attachments.conversation_id
          and m.deleted_at is null
    )
    and not exists (
        select 1 from public.message_user_deletions d
        where d.message_id = message_attachments.message_id
          and d.user_id = (select auth.uid())
    )
);

create or replace function private.can_upload_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1
        from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status = 'reserved'
          and u.expires_at > now()
          and private.is_active_conversation_member(u.conversation_id)
    );
$function$;

create or replace function private.can_read_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1
        from public.message_attachments a
        join public.messages m on m.id = a.message_id and m.conversation_id = a.conversation_id
        where (a.storage_path = p_path or a.thumbnail_storage_path = p_path)
          and m.deleted_at is null
          and private.is_active_conversation_member(a.conversation_id)
          and not exists (
              select 1 from public.message_user_deletions d
              where d.message_id = a.message_id and d.user_id = auth.uid()
          )
    ) or exists (
        select 1 from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status in ('reserved','cancelled')
    );
$function$;
revoke all on function private.can_upload_chat_attachment_path(text) from public, anon;
revoke all on function private.can_read_chat_attachment_path(text) from public, anon;
create or replace function private.can_delete_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1 from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status = 'cancelled'
    );
$function$;
revoke all on function private.can_delete_chat_attachment_path(text) from public, anon;
grant execute on function private.can_upload_chat_attachment_path(text) to authenticated;
grant execute on function private.can_read_chat_attachment_path(text) to authenticated;
grant execute on function private.can_delete_chat_attachment_path(text) to authenticated;

create or replace function public.create_media_upload(
    p_operation_id uuid,
    p_conversation_id uuid,
    p_message_id uuid,
    p_attachment_id uuid,
    p_attachment_type text,
    p_original_filename text,
    p_mime_type text,
    p_file_size_bytes bigint
)
returns table(attachment_id uuid, storage_path text, expires_at timestamptz)
language plpgsql
security definer
set search_path = ''
as $function$
declare
    v_user uuid := auth.uid();
    v_path text;
    v_existing public.media_uploads%rowtype;
    v_expires timestamptz;
    v_mime_allowed boolean;
begin
    if v_user is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    if p_operation_id is null or p_conversation_id is null or p_message_id is null or p_attachment_id is null then
        raise exception 'Invalid media upload identifiers' using errcode = '22023';
    end if;
    if not private.is_active_conversation_member(p_conversation_id) then
        raise exception 'Conversation not found' using errcode = 'P0001';
    end if;
    if p_attachment_type not in ('IMAGE','VIDEO','AUDIO','VOICE','DOCUMENT')
       or p_file_size_bytes not between 1 and 52428800
       or p_original_filename is null
       or length(p_original_filename) not between 1 and 255
       or position('/' in p_original_filename) > 0
       or position(chr(92) in p_original_filename) > 0
       or p_original_filename ~ '[[:cntrl:]]' then
        raise exception 'Invalid attachment metadata' using errcode = '22023';
    end if;

    v_mime_allowed := case p_attachment_type
        when 'IMAGE' then p_mime_type in ('image/jpeg','image/png','image/webp','image/gif')
        when 'VIDEO' then p_mime_type in ('video/mp4','video/quicktime','video/webm')
        when 'AUDIO' then p_mime_type in ('audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm')
        when 'VOICE' then p_mime_type in ('audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm')
        when 'DOCUMENT' then p_mime_type in (
            'application/pdf','text/plain','application/msword',
            'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
            'application/vnd.ms-excel',
            'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
            'application/vnd.ms-powerpoint',
            'application/vnd.openxmlformats-officedocument.presentationml.presentation',
            'application/zip'
        )
        else false
    end;
    if not coalesce(v_mime_allowed,false) then
        raise exception 'Unsupported attachment MIME type' using errcode = '22023';
    end if;

    v_path := p_conversation_id::text || '/' || v_user::text || '/' || p_message_id::text || '/' || p_attachment_id::text;
    select * into v_existing from public.media_uploads u where u.id = p_operation_id for update;
    if found then
        if v_existing.uploader_id is distinct from v_user
           or v_existing.conversation_id is distinct from p_conversation_id
           or v_existing.message_id is distinct from p_message_id
           or v_existing.attachment_id is distinct from p_attachment_id
           or v_existing.attachment_type is distinct from p_attachment_type
           or v_existing.original_filename is distinct from p_original_filename
           or v_existing.mime_type is distinct from p_mime_type
           or v_existing.file_size_bytes is distinct from p_file_size_bytes
           or v_existing.storage_path is distinct from v_path
           or v_existing.upload_status not in ('reserved','finalized')
           or (v_existing.upload_status = 'reserved' and v_existing.expires_at <= now()) then
            raise exception 'Upload operation ID is expired or was reused with different metadata' using errcode = 'P0001';
        end if;
        return query select v_existing.attachment_id, v_existing.storage_path, v_existing.expires_at;
        return;
    end if;

    v_expires := now() + interval '24 hours';
    insert into public.media_uploads(
        id,uploader_id,conversation_id,message_id,attachment_id,attachment_type,
        storage_path,original_filename,mime_type,file_size_bytes,expires_at
    ) values (
        p_operation_id,v_user,p_conversation_id,p_message_id,p_attachment_id,p_attachment_type,
        v_path,p_original_filename,p_mime_type,p_file_size_bytes,v_expires
    );
    return query select p_attachment_id, v_path, v_expires;
end;
$function$;

create or replace function public.finalize_media_message(
    p_conversation_id uuid,
    p_message_id uuid,
    p_client_message_id uuid,
    p_caption text,
    p_message_type text,
    p_reply_to_message_id uuid,
    p_forwarded_from_message_id uuid,
    p_attachment_ids uuid[]
)
returns setof public.messages
language plpgsql
security definer
set search_path = ''
as $function$
declare
    v_user uuid := auth.uid();
    v_message public.messages%rowtype;
    v_count integer;
    v_expected_type text;
begin
    if v_user is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    if not private.is_active_conversation_member(p_conversation_id) then
        raise exception 'Conversation not found' using errcode = 'P0001';
    end if;
    if p_message_id is null or p_client_message_id is null
       or p_message_type not in ('image','video','audio','voice','document')
       or p_caption is null or length(p_caption) > 10000
       or p_attachment_ids is null
       or cardinality(p_attachment_ids) not between 1 and 10 then
        raise exception 'Invalid media message payload' using errcode = '22023';
    end if;
    if cardinality(p_attachment_ids) <> (select count(distinct x) from unnest(p_attachment_ids) as x) then
        raise exception 'Duplicate attachment identifiers' using errcode = '22023';
    end if;
    if p_reply_to_message_id is not null and not exists (
        select 1 from public.messages m
        where m.id=p_reply_to_message_id and m.conversation_id=p_conversation_id and m.deleted_at is null
    ) then
        raise exception 'Reply target unavailable' using errcode = '22023';
    end if;
    if p_forwarded_from_message_id is not null and not exists (
        select 1 from public.messages m
        where m.id=p_forwarded_from_message_id
          and private.is_active_conversation_member(m.conversation_id)
          and m.deleted_at is null
    ) then
        raise exception 'Forward source unavailable' using errcode = '22023';
    end if;

    v_expected_type := upper(p_message_type);
    select count(*) into v_count
    from public.media_uploads u
    where u.attachment_id = any(p_attachment_ids)
      and u.uploader_id = v_user
      and u.conversation_id = p_conversation_id
      and u.message_id = p_message_id
      and u.attachment_type = v_expected_type
      and u.upload_status in ('reserved','finalized')
      and (u.upload_status = 'finalized' or u.expires_at > now());
    if v_count <> cardinality(p_attachment_ids) then
        raise exception 'One or more attachment upload reservations are unavailable' using errcode = 'P0001';
    end if;

    if exists (
        select 1
        from public.media_uploads u
        where u.attachment_id = any(p_attachment_ids)
          and not exists (
              select 1
              from storage.objects o
              where o.bucket_id = 'chat-attachments'
                and o.name = u.storage_path
                and coalesce(nullif(o.metadata->>'size','')::bigint,-1) = u.file_size_bytes
          )
    ) then
        raise exception 'Uploaded object missing or size verification failed' using errcode = 'P0001';
    end if;

    insert into public.messages(
        id,conversation_id,sender_id,client_message_id,body,message_type,
        reply_to_id,forwarded_from_message_id,metadata
    ) values (
        p_message_id,p_conversation_id,v_user,p_client_message_id,p_caption,p_message_type,
        p_reply_to_message_id,p_forwarded_from_message_id,
        jsonb_build_object('attachment_ids',to_jsonb(p_attachment_ids))
    ) on conflict(sender_id,client_message_id) do nothing;

    select * into v_message
    from public.messages m
    where m.sender_id=v_user and m.client_message_id=p_client_message_id;
    if v_message.id is null
       or v_message.id <> p_message_id
       or v_message.conversation_id <> p_conversation_id
       or v_message.body <> p_caption
       or v_message.message_type <> p_message_type
       or v_message.reply_to_id is distinct from p_reply_to_message_id
       or v_message.forwarded_from_message_id is distinct from p_forwarded_from_message_id then
        raise exception 'Message idempotency key reused with different payload' using errcode = 'P0001';
    end if;

    insert into public.message_attachments(
        id,message_id,conversation_id,uploader_id,attachment_type,storage_path,
        original_filename,mime_type,file_size_bytes
    )
    select u.attachment_id,p_message_id,p_conversation_id,v_user,u.attachment_type,u.storage_path,
           u.original_filename,u.mime_type,u.file_size_bytes
    from public.media_uploads u
    where u.attachment_id = any(p_attachment_ids)
    on conflict(id) do nothing;

    if (select count(*) from public.message_attachments a where a.id=any(p_attachment_ids) and a.message_id=p_message_id) <> cardinality(p_attachment_ids) then
        raise exception 'Attachment registration did not complete' using errcode = 'P0001';
    end if;

    update public.media_uploads
    set upload_status='finalized', uploaded_bytes=file_size_bytes, updated_at=now(), expires_at=now()
    where attachment_id=any(p_attachment_ids);

    return next v_message;
end;
$function$;

create or replace function public.cancel_media_upload(p_operation_id uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $function$
begin
    if auth.uid() is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    update public.media_uploads
    set upload_status='cancelled', updated_at=now(), expires_at=now()
    where id=p_operation_id
      and uploader_id=auth.uid()
      and upload_status='reserved';
end;
$function$;

revoke all on function public.create_media_upload(uuid,uuid,uuid,uuid,text,text,text,bigint) from public, anon;
revoke all on function public.finalize_media_message(uuid,uuid,uuid,text,text,uuid,uuid,uuid[]) from public, anon;
revoke all on function public.cancel_media_upload(uuid) from public, anon;
grant execute on function public.create_media_upload(uuid,uuid,uuid,uuid,text,text,text,bigint) to authenticated;
grant execute on function public.finalize_media_message(uuid,uuid,uuid,text,text,uuid,uuid,uuid[]) to authenticated;
grant execute on function public.cancel_media_upload(uuid) to authenticated;

insert into storage.buckets(id,name,public,file_size_limit,allowed_mime_types)
values (
    'chat-attachments','chat-attachments',false,52428800,
    array[
        'image/jpeg','image/png','image/webp','image/gif',
        'video/mp4','video/quicktime','video/webm',
        'audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm',
        'application/pdf','text/plain','application/msword',
        'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
        'application/vnd.ms-excel',
        'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
        'application/vnd.ms-powerpoint',
        'application/vnd.openxmlformats-officedocument.presentationml.presentation',
        'application/zip'
    ]
)
on conflict(id) do nothing;

drop policy if exists "Conversation members upload attachments" on storage.objects;
drop policy if exists "Conversation members read attachments" on storage.objects;
drop policy if exists "TapChat media reservation uploads" on storage.objects;
drop policy if exists "TapChat registered media reads" on storage.objects;

create policy "TapChat media reservation uploads"
on storage.objects for insert to authenticated
with check (
    bucket_id = 'chat-attachments'
    and private.can_upload_chat_attachment_path(name)
);

create policy "TapChat registered media reads"
on storage.objects for select to authenticated
using (
    bucket_id = 'chat-attachments'
    and private.can_read_chat_attachment_path(name)
);

drop policy if exists "TapChat owners delete cancelled uploads" on storage.objects;
create policy "TapChat owners delete cancelled uploads"
on storage.objects for delete to authenticated
using (
    bucket_id = 'chat-attachments'
    and private.can_delete_chat_attachment_path(name)
);

commit;

    ),
    constraint message_attachments_thumbnail_path_format check (
        thumbnail_storage_path is null
        or thumbnail_storage_path ~* '^[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}\.(jpg|png|webp|gif)$'
    )
);

create index if not exists message_attachments_message_created_idx
    on public.message_attachments(message_id, created_at, id);
create index if not exists message_attachments_conversation_created_idx
    on public.message_attachments(conversation_id, created_at desc);
create index if not exists message_attachments_uploader_idx
    on public.message_attachments(uploader_id, created_at desc);

create table if not exists public.media_uploads (
    id uuid primary key,
    uploader_id uuid not null references auth.users(id) on delete cascade,
    conversation_id uuid not null references public.conversations(id) on delete cascade,
    message_id uuid not null,
    attachment_id uuid not null unique,
    attachment_type text not null check (attachment_type in ('IMAGE','VIDEO','AUDIO','VOICE','DOCUMENT')),
    storage_path text not null unique,
    original_filename text not null check (
        length(original_filename) between 1 and 255
        and position('/' in original_filename) = 0
        and position(chr(92) in original_filename) = 0
        and original_filename !~ '[[:cntrl:]]'
    ),
    mime_type text not null,
    file_size_bytes bigint not null check (file_size_bytes between 1 and 52428800),
    uploaded_bytes bigint not null default 0 check (uploaded_bytes between 0 and file_size_bytes),
    upload_status text not null default 'reserved' check (upload_status in ('reserved','finalized','cancelled','expired')),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    expires_at timestamptz not null default (now() + interval '24 hours'),
    constraint media_uploads_path_format check (
        storage_path ~* '^[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}\.(jpg|png|webp|gif|mp4|mov|webm|mp3|m4a|aac|ogg|wav|weba|pdf|txt|doc|docx|xls|xlsx|ppt|pptx|zip)$'
    )
);
create index if not exists media_uploads_expiry_idx
    on public.media_uploads(expires_at) where upload_status = 'reserved';
create index if not exists media_uploads_conversation_idx
    on public.media_uploads(conversation_id, created_at desc);

alter table public.message_attachments enable row level security;
alter table public.media_uploads enable row level security;
revoke all on public.message_attachments from public, anon, authenticated;
revoke all on public.media_uploads from public, anon, authenticated;
grant select on public.message_attachments to authenticated;

drop policy if exists "Active members can read message attachments" on public.message_attachments;
create policy "Active members can read message attachments"
on public.message_attachments for select to authenticated
using (
    private.is_active_conversation_member(conversation_id)
    and exists (
        select 1 from public.messages m
        where m.id = message_id
          and m.conversation_id = message_attachments.conversation_id
          and m.deleted_at is null
    )
    and not exists (
        select 1 from public.message_user_deletions d
        where d.message_id = message_attachments.message_id
          and d.user_id = (select auth.uid())
    )
);

create or replace function private.can_upload_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1
        from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status = 'reserved'
          and u.expires_at > now()
          and private.is_active_conversation_member(u.conversation_id)
    );
$function$;

create or replace function private.can_read_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1
        from public.message_attachments a
        join public.messages m on m.id = a.message_id and m.conversation_id = a.conversation_id
        where (a.storage_path = p_path or a.thumbnail_storage_path = p_path)
          and m.deleted_at is null
          and private.is_active_conversation_member(a.conversation_id)
          and not exists (
              select 1 from public.message_user_deletions d
              where d.message_id = a.message_id and d.user_id = auth.uid()
          )
    ) or exists (
        select 1 from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status in ('reserved','cancelled')
    );
$function$;
revoke all on function private.can_upload_chat_attachment_path(text) from public, anon;
revoke all on function private.can_read_chat_attachment_path(text) from public, anon;
create or replace function private.can_delete_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1 from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status = 'cancelled'
    );
$function$;
revoke all on function private.can_delete_chat_attachment_path(text) from public, anon;
grant execute on function private.can_upload_chat_attachment_path(text) to authenticated;
grant execute on function private.can_read_chat_attachment_path(text) to authenticated;
grant execute on function private.can_delete_chat_attachment_path(text) to authenticated;

create or replace function public.create_media_upload(
    p_operation_id uuid,
    p_conversation_id uuid,
    p_message_id uuid,
    p_attachment_id uuid,
    p_attachment_type text,
    p_original_filename text,
    p_mime_type text,
    p_file_size_bytes bigint
)
returns table(attachment_id uuid, storage_path text, expires_at timestamptz)
language plpgsql
security definer
set search_path = ''
as $function$
declare
    v_user uuid := auth.uid();
    v_path text;
    v_existing public.media_uploads%rowtype;
    v_expires timestamptz;
    v_mime_allowed boolean;
begin
    if v_user is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    if p_operation_id is null or p_conversation_id is null or p_message_id is null or p_attachment_id is null then
        raise exception 'Invalid media upload identifiers' using errcode = '22023';
    end if;
    if not private.is_active_conversation_member(p_conversation_id) then
        raise exception 'Conversation not found' using errcode = 'P0001';
    end if;
    if p_attachment_type not in ('IMAGE','VIDEO','AUDIO','VOICE','DOCUMENT')
       or p_file_size_bytes not between 1 and 52428800
       or p_original_filename is null
       or length(p_original_filename) not between 1 and 255
       or position('/' in p_original_filename) > 0
       or position(chr(92) in p_original_filename) > 0
       or p_original_filename ~ '[[:cntrl:]]' then
        raise exception 'Invalid attachment metadata' using errcode = '22023';
    end if;

    v_mime_allowed := case p_attachment_type
        when 'IMAGE' then p_mime_type in ('image/jpeg','image/png','image/webp','image/gif')
        when 'VIDEO' then p_mime_type in ('video/mp4','video/quicktime','video/webm')
        when 'AUDIO' then p_mime_type in ('audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm')
        when 'VOICE' then p_mime_type in ('audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm')
        when 'DOCUMENT' then p_mime_type in (
            'application/pdf','text/plain','application/msword',
            'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
            'application/vnd.ms-excel',
            'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
            'application/vnd.ms-powerpoint',
            'application/vnd.openxmlformats-officedocument.presentationml.presentation',
            'application/zip'
        )
        else false
    end;
    if not coalesce(v_mime_allowed,false) then
        raise exception 'Unsupported attachment MIME type' using errcode = '22023';
    end if;

    v_path := p_conversation_id::text || '/' || v_user::text || '/' || p_message_id::text || '/' || p_attachment_id::text;
    select * into v_existing from public.media_uploads u where u.id = p_operation_id for update;
    if found then
        if v_existing.uploader_id is distinct from v_user
           or v_existing.conversation_id is distinct from p_conversation_id
           or v_existing.message_id is distinct from p_message_id
           or v_existing.attachment_id is distinct from p_attachment_id
           or v_existing.attachment_type is distinct from p_attachment_type
           or v_existing.original_filename is distinct from p_original_filename
           or v_existing.mime_type is distinct from p_mime_type
           or v_existing.file_size_bytes is distinct from p_file_size_bytes
           or v_existing.storage_path is distinct from v_path
           or v_existing.upload_status not in ('reserved','finalized')
           or (v_existing.upload_status = 'reserved' and v_existing.expires_at <= now()) then
            raise exception 'Upload operation ID is expired or was reused with different metadata' using errcode = 'P0001';
        end if;
        return query select v_existing.attachment_id, v_existing.storage_path, v_existing.expires_at;
        return;
    end if;

    v_expires := now() + interval '24 hours';
    insert into public.media_uploads(
        id,uploader_id,conversation_id,message_id,attachment_id,attachment_type,
        storage_path,original_filename,mime_type,file_size_bytes,expires_at
    ) values (
        p_operation_id,v_user,p_conversation_id,p_message_id,p_attachment_id,p_attachment_type,
        v_path,p_original_filename,p_mime_type,p_file_size_bytes,v_expires
    );
    return query select p_attachment_id, v_path, v_expires;
end;
$function$;

create or replace function public.finalize_media_message(
    p_conversation_id uuid,
    p_message_id uuid,
    p_client_message_id uuid,
    p_caption text,
    p_message_type text,
    p_reply_to_message_id uuid,
    p_forwarded_from_message_id uuid,
    p_attachment_ids uuid[]
)
returns setof public.messages
language plpgsql
security definer
set search_path = ''
as $function$
declare
    v_user uuid := auth.uid();
    v_message public.messages%rowtype;
    v_count integer;
    v_expected_type text;
begin
    if v_user is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    if not private.is_active_conversation_member(p_conversation_id) then
        raise exception 'Conversation not found' using errcode = 'P0001';
    end if;
    if p_message_id is null or p_client_message_id is null
       or p_message_type not in ('image','video','audio','voice','document')
       or p_caption is null or length(p_caption) > 10000
       or p_attachment_ids is null
       or cardinality(p_attachment_ids) not between 1 and 10 then
        raise exception 'Invalid media message payload' using errcode = '22023';
    end if;
    if cardinality(p_attachment_ids) <> (select count(distinct x) from unnest(p_attachment_ids) as x) then
        raise exception 'Duplicate attachment identifiers' using errcode = '22023';
    end if;
    if p_reply_to_message_id is not null and not exists (
        select 1 from public.messages m
        where m.id=p_reply_to_message_id and m.conversation_id=p_conversation_id and m.deleted_at is null
    ) then
        raise exception 'Reply target unavailable' using errcode = '22023';
    end if;
    if p_forwarded_from_message_id is not null and not exists (
        select 1 from public.messages m
        where m.id=p_forwarded_from_message_id
          and private.is_active_conversation_member(m.conversation_id)
          and m.deleted_at is null
    ) then
        raise exception 'Forward source unavailable' using errcode = '22023';
    end if;

    v_expected_type := upper(p_message_type);
    select count(*) into v_count
    from public.media_uploads u
    where u.attachment_id = any(p_attachment_ids)
      and u.uploader_id = v_user
      and u.conversation_id = p_conversation_id
      and u.message_id = p_message_id
      and u.attachment_type = v_expected_type
      and u.upload_status in ('reserved','finalized')
      and (u.upload_status = 'finalized' or u.expires_at > now());
    if v_count <> cardinality(p_attachment_ids) then
        raise exception 'One or more attachment upload reservations are unavailable' using errcode = 'P0001';
    end if;

    if exists (
        select 1
        from public.media_uploads u
        where u.attachment_id = any(p_attachment_ids)
          and not exists (
              select 1
              from storage.objects o
              where o.bucket_id = 'chat-attachments'
                and o.name = u.storage_path
                and coalesce(nullif(o.metadata->>'size','')::bigint,-1) = u.file_size_bytes
          )
    ) then
        raise exception 'Uploaded object missing or size verification failed' using errcode = 'P0001';
    end if;

    insert into public.messages(
        id,conversation_id,sender_id,client_message_id,body,message_type,
        reply_to_id,forwarded_from_message_id,metadata
    ) values (
        p_message_id,p_conversation_id,v_user,p_client_message_id,p_caption,p_message_type,
        p_reply_to_message_id,p_forwarded_from_message_id,
        jsonb_build_object('attachment_ids',to_jsonb(p_attachment_ids))
    ) on conflict(sender_id,client_message_id) do nothing;

    select * into v_message
    from public.messages m
    where m.sender_id=v_user and m.client_message_id=p_client_message_id;
    if v_message.id is null
       or v_message.id <> p_message_id
       or v_message.conversation_id <> p_conversation_id
       or v_message.body <> p_caption
       or v_message.message_type <> p_message_type
       or v_message.reply_to_id is distinct from p_reply_to_message_id
       or v_message.forwarded_from_message_id is distinct from p_forwarded_from_message_id then
        raise exception 'Message idempotency key reused with different payload' using errcode = 'P0001';
    end if;

    insert into public.message_attachments(
        id,message_id,conversation_id,uploader_id,attachment_type,storage_path,
        original_filename,mime_type,file_size_bytes
    )
    select u.attachment_id,p_message_id,p_conversation_id,v_user,u.attachment_type,u.storage_path,
           u.original_filename,u.mime_type,u.file_size_bytes
    from public.media_uploads u
    where u.attachment_id = any(p_attachment_ids)
    on conflict(id) do nothing;

    if (select count(*) from public.message_attachments a where a.id=any(p_attachment_ids) and a.message_id=p_message_id) <> cardinality(p_attachment_ids) then
        raise exception 'Attachment registration did not complete' using errcode = 'P0001';
    end if;

    update public.media_uploads
    set upload_status='finalized', uploaded_bytes=file_size_bytes, updated_at=now(), expires_at=now()
    where attachment_id=any(p_attachment_ids);

    return next v_message;
end;
$function$;

create or replace function public.cancel_media_upload(p_operation_id uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $function$
begin
    if auth.uid() is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    update public.media_uploads
    set upload_status='cancelled', updated_at=now(), expires_at=now()
    where id=p_operation_id
      and uploader_id=auth.uid()
      and upload_status='reserved';
end;
$function$;

revoke all on function public.create_media_upload(uuid,uuid,uuid,uuid,text,text,text,bigint) from public, anon;
revoke all on function public.finalize_media_message(uuid,uuid,uuid,text,text,uuid,uuid,uuid[]) from public, anon;
revoke all on function public.cancel_media_upload(uuid) from public, anon;
grant execute on function public.create_media_upload(uuid,uuid,uuid,uuid,text,text,text,bigint) to authenticated;
grant execute on function public.finalize_media_message(uuid,uuid,uuid,text,text,uuid,uuid,uuid[]) to authenticated;
grant execute on function public.cancel_media_upload(uuid) to authenticated;

insert into storage.buckets(id,name,public,file_size_limit,allowed_mime_types)
values (
    'chat-attachments','chat-attachments',false,52428800,
    array[
        'image/jpeg','image/png','image/webp','image/gif',
        'video/mp4','video/quicktime','video/webm',
        'audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm',
        'application/pdf','text/plain','application/msword',
        'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
        'application/vnd.ms-excel',
        'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
        'application/vnd.ms-powerpoint',
        'application/vnd.openxmlformats-officedocument.presentationml.presentation',
        'application/zip'
    ]
)
on conflict(id) do nothing;

drop policy if exists "Conversation members upload attachments" on storage.objects;
drop policy if exists "Conversation members read attachments" on storage.objects;
drop policy if exists "TapChat media reservation uploads" on storage.objects;
drop policy if exists "TapChat registered media reads" on storage.objects;

create policy "TapChat media reservation uploads"
on storage.objects for insert to authenticated
with check (
    bucket_id = 'chat-attachments'
    and private.can_upload_chat_attachment_path(name)
);

create policy "TapChat registered media reads"
on storage.objects for select to authenticated
using (
    bucket_id = 'chat-attachments'
    and private.can_read_chat_attachment_path(name)
);

drop policy if exists "TapChat owners delete cancelled uploads" on storage.objects;
create policy "TapChat owners delete cancelled uploads"
on storage.objects for delete to authenticated
using (
    bucket_id = 'chat-attachments'
    and private.can_delete_chat_attachment_path(name)
);

commit;
),
    uploaded_bytes bigint not null default 0 check (uploaded_bytes between 0 and file_size_bytes),
    upload_status text not null default 'reserved' check (upload_status in ('reserved','finalized','cancelled','expired')),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    expires_at timestamptz not null default (now() + interval '24 hours'),
    constraint media_uploads_dimensions_pair check ((width is null) = (height is null)),
    constraint media_uploads_path_format check (
        storage_path ~* '^[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}\.(jpg|png|webp|gif|mp4|mov|webm|mp3|m4a|aac|ogg|wav|weba|pdf|txt|doc|docx|xls|xlsx|ppt|pptx|zip)$'
    )
);
create index if not exists media_uploads_expiry_idx
    on public.media_uploads(expires_at) where upload_status = 'reserved';
create index if not exists media_uploads_conversation_idx
    on public.media_uploads(conversation_id, created_at desc);

alter table public.message_attachments enable row level security;
alter table public.media_uploads enable row level security;
revoke all on public.message_attachments from public, anon, authenticated;
revoke all on public.media_uploads from public, anon, authenticated;
grant select on public.message_attachments to authenticated;

drop policy if exists "Active members can read message attachments" on public.message_attachments;
create policy "Active members can read message attachments"
on public.message_attachments for select to authenticated
using (
    private.is_active_conversation_member(conversation_id)
    and exists (
        select 1 from public.messages m
        where m.id = message_id
          and m.conversation_id = message_attachments.conversation_id
          and m.deleted_at is null
    )
    and not exists (
        select 1 from public.message_user_deletions d
        where d.message_id = message_attachments.message_id
          and d.user_id = (select auth.uid())
    )
);

create or replace function private.can_upload_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1
        from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status = 'reserved'
          and u.expires_at > now()
          and private.is_active_conversation_member(u.conversation_id)
    );
$function$;

create or replace function private.can_read_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1
        from public.message_attachments a
        join public.messages m on m.id = a.message_id and m.conversation_id = a.conversation_id
        where (a.storage_path = p_path or a.thumbnail_storage_path = p_path)
          and m.deleted_at is null
          and private.is_active_conversation_member(a.conversation_id)
          and not exists (
              select 1 from public.message_user_deletions d
              where d.message_id = a.message_id and d.user_id = auth.uid()
          )
    ) or exists (
        select 1 from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status in ('reserved','cancelled')
    );
$function$;
revoke all on function private.can_upload_chat_attachment_path(text) from public, anon;
revoke all on function private.can_read_chat_attachment_path(text) from public, anon;
create or replace function private.can_delete_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1 from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status = 'cancelled'
    );
$function$;
revoke all on function private.can_delete_chat_attachment_path(text) from public, anon;
grant execute on function private.can_upload_chat_attachment_path(text) to authenticated;
grant execute on function private.can_read_chat_attachment_path(text) to authenticated;
grant execute on function private.can_delete_chat_attachment_path(text) to authenticated;

create or replace function public.create_media_upload(
    p_operation_id uuid,
    p_conversation_id uuid,
    p_message_id uuid,
    p_attachment_id uuid,
    p_attachment_type text,
    p_original_filename text,
    p_mime_type text,
    p_file_size_bytes bigint,
    p_width integer,
    p_height integer,
    p_duration_ms bigint,
    p_checksum_sha256 text
)
returns table(attachment_id uuid, storage_path text, expires_at timestamptz)
language plpgsql
security definer
set search_path = ''
as $function$
declare
    v_user uuid := auth.uid();
    v_path text;
    v_extension text;
    v_existing public.media_uploads%rowtype;
    v_expires timestamptz;
    v_mime_allowed boolean;
begin
    if v_user is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    if p_operation_id is null or p_conversation_id is null or p_message_id is null or p_attachment_id is null then
        raise exception 'Invalid media upload identifiers' using errcode = '22023';
    end if;
    if not private.is_active_conversation_member(p_conversation_id) then
        raise exception 'Conversation not found' using errcode = 'P0001';
    end if;
    if p_attachment_type not in ('IMAGE','VIDEO','AUDIO','VOICE','DOCUMENT')
       or p_file_size_bytes not between 1 and 52428800
       or p_original_filename is null
       or length(p_original_filename) not between 1 and 255
       or position('/' in p_original_filename) > 0
       or position(chr(92) in p_original_filename) > 0
       or p_original_filename ~ '[[:cntrl:]]'
       or (p_width is null) <> (p_height is null)
       or (p_width is not null and p_width not between 1 and 50000)
       or (p_height is not null and p_height not between 1 and 50000)
       or (p_duration_ms is not null and p_duration_ms not between 0 and 86400000)
       or (p_checksum_sha256 is not null and p_checksum_sha256 !~ '^[0-9a-f]{64}$') then
        raise exception 'Invalid attachment metadata' using errcode = '22023';
    end if;

    v_mime_allowed := case p_attachment_type
        when 'IMAGE' then p_mime_type in ('image/jpeg','image/png','image/webp','image/gif')
        when 'VIDEO' then p_mime_type in ('video/mp4','video/quicktime','video/webm')
        when 'AUDIO' then p_mime_type in ('audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm')
        when 'VOICE' then p_mime_type in ('audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm')
        when 'DOCUMENT' then p_mime_type in (
            'application/pdf','text/plain','application/msword',
            'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
            'application/vnd.ms-excel',
            'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
            'application/vnd.ms-powerpoint',
            'application/vnd.openxmlformats-officedocument.presentationml.presentation',
            'application/zip'
        )
        else false
    end;
    if not coalesce(v_mime_allowed,false) then
        raise exception 'Unsupported attachment MIME type' using errcode = '22023';
    end if;

    v_extension := case p_mime_type
        when 'image/jpeg' then 'jpg' when 'image/png' then 'png' when 'image/webp' then 'webp' when 'image/gif' then 'gif'
        when 'video/mp4' then 'mp4' when 'video/quicktime' then 'mov' when 'video/webm' then 'webm'
        when 'audio/mpeg' then 'mp3' when 'audio/mp4' then 'm4a' when 'audio/aac' then 'aac'
        when 'audio/ogg' then 'ogg' when 'audio/wav' then 'wav' when 'audio/webm' then 'weba'
        when 'application/pdf' then 'pdf' when 'text/plain' then 'txt' when 'application/msword' then 'doc'
        when 'application/vnd.openxmlformats-officedocument.wordprocessingml.document' then 'docx'
        when 'application/vnd.ms-excel' then 'xls'
        when 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet' then 'xlsx'
        when 'application/vnd.ms-powerpoint' then 'ppt'
        when 'application/vnd.openxmlformats-officedocument.presentationml.presentation' then 'pptx'
        when 'application/zip' then 'zip'
        else null end;
    if v_extension is null then raise exception 'Unsupported attachment extension' using errcode = '22023'; end if;
    v_path := p_conversation_id::text || '/' || v_user::text || '/' || p_message_id::text || '/' || p_attachment_id::text || '.' || v_extension;
    select * into v_existing from public.media_uploads u where u.id = p_operation_id for update;
    if found then
        if v_existing.uploader_id is distinct from v_user
           or v_existing.conversation_id is distinct from p_conversation_id
           or v_existing.message_id is distinct from p_message_id
           or v_existing.attachment_id is distinct from p_attachment_id
           or v_existing.attachment_type is distinct from p_attachment_type
           or v_existing.original_filename is distinct from p_original_filename
           or v_existing.mime_type is distinct from p_mime_type
           or v_existing.file_size_bytes is distinct from p_file_size_bytes
           or v_existing.width is distinct from p_width
           or v_existing.height is distinct from p_height
           or v_existing.duration_ms is distinct from p_duration_ms
           or v_existing.checksum_sha256 is distinct from p_checksum_sha256
           or v_existing.storage_path is distinct from v_path
           or v_existing.upload_status not in ('reserved','finalized')
           or (v_existing.upload_status = 'reserved' and v_existing.expires_at <= now()) then
            raise exception 'Upload operation ID is expired or was reused with different metadata' using errcode = 'P0001';
        end if;
        return query select v_existing.attachment_id, v_existing.storage_path, v_existing.expires_at;
        return;
    end if;

    v_expires := now() + interval '24 hours';
    insert into public.media_uploads(
        id,uploader_id,conversation_id,message_id,attachment_id,attachment_type,
        storage_path,original_filename,mime_type,file_size_bytes,width,height,duration_ms,checksum_sha256,expires_at
    ) values (
        p_operation_id,v_user,p_conversation_id,p_message_id,p_attachment_id,p_attachment_type,
        v_path,p_original_filename,p_mime_type,p_file_size_bytes,p_width,p_height,p_duration_ms,p_checksum_sha256,v_expires
    );
    return query select p_attachment_id, v_path, v_expires;
end;
$function$;

create or replace function public.finalize_media_message(
    p_conversation_id uuid,
    p_message_id uuid,
    p_client_message_id uuid,
    p_caption text,
    p_message_type text,
    p_reply_to_message_id uuid,
    p_forwarded_from_message_id uuid,
    p_attachment_ids uuid[]
)
returns setof public.messages
language plpgsql
security definer
set search_path = ''
as $function$
declare
    v_user uuid := auth.uid();
    v_message public.messages%rowtype;
    v_count integer;
    v_expected_type text;
begin
    if v_user is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    if not private.is_active_conversation_member(p_conversation_id) then
        raise exception 'Conversation not found' using errcode = 'P0001';
    end if;
    if p_message_id is null or p_client_message_id is null
       or p_message_type not in ('image','video','audio','voice','document')
       or p_caption is null or length(p_caption) > 10000
       or p_attachment_ids is null
       or cardinality(p_attachment_ids) not between 1 and 10 then
        raise exception 'Invalid media message payload' using errcode = '22023';
    end if;
    if cardinality(p_attachment_ids) <> (select count(distinct x) from unnest(p_attachment_ids) as x) then
        raise exception 'Duplicate attachment identifiers' using errcode = '22023';
    end if;
    if p_reply_to_message_id is not null and not exists (
        select 1 from public.messages m
        where m.id=p_reply_to_message_id and m.conversation_id=p_conversation_id and m.deleted_at is null
    ) then
        raise exception 'Reply target unavailable' using errcode = '22023';
    end if;
    if p_forwarded_from_message_id is not null and not exists (
        select 1 from public.messages m
        where m.id=p_forwarded_from_message_id
          and private.is_active_conversation_member(m.conversation_id)
          and m.deleted_at is null
    ) then
        raise exception 'Forward source unavailable' using errcode = '22023';
    end if;

    v_expected_type := upper(p_message_type);
    select count(*) into v_count
    from public.media_uploads u
    where u.attachment_id = any(p_attachment_ids)
      and u.uploader_id = v_user
      and u.conversation_id = p_conversation_id
      and u.message_id = p_message_id
      and u.attachment_type = v_expected_type
      and u.upload_status in ('reserved','finalized')
      and (u.upload_status = 'finalized' or u.expires_at > now());
    if v_count <> cardinality(p_attachment_ids) then
        raise exception 'One or more attachment upload reservations are unavailable' using errcode = 'P0001';
    end if;

    if exists (
        select 1
        from public.media_uploads u
        where u.attachment_id = any(p_attachment_ids)
          and not exists (
              select 1
              from storage.objects o
              where o.bucket_id = 'chat-attachments'
                and o.name = u.storage_path
                and coalesce(nullif(o.metadata->>'size','')::bigint,-1) = u.file_size_bytes
          )
    ) then
        raise exception 'Uploaded object missing or size verification failed' using errcode = 'P0001';
    end if;

    insert into public.messages(
        id,conversation_id,sender_id,client_message_id,body,message_type,
        reply_to_id,forwarded_from_message_id,metadata
    ) values (
        p_message_id,p_conversation_id,v_user,p_client_message_id,p_caption,p_message_type,
        p_reply_to_message_id,p_forwarded_from_message_id,
        jsonb_build_object('attachment_ids',to_jsonb(p_attachment_ids))
    ) on conflict(sender_id,client_message_id) do nothing;

    select * into v_message
    from public.messages m
    where m.sender_id=v_user and m.client_message_id=p_client_message_id;
    if v_message.id is null
       or v_message.id <> p_message_id
       or v_message.conversation_id <> p_conversation_id
       or v_message.body <> p_caption
       or v_message.message_type <> p_message_type
       or v_message.reply_to_id is distinct from p_reply_to_message_id
       or v_message.forwarded_from_message_id is distinct from p_forwarded_from_message_id then
        raise exception 'Message idempotency key reused with different payload' using errcode = 'P0001';
    end if;

    insert into public.message_attachments(
        id,message_id,conversation_id,uploader_id,attachment_type,storage_path,
        original_filename,mime_type,file_size_bytes,width,height,duration_ms,checksum_sha256
    )
    select u.attachment_id,p_message_id,p_conversation_id,v_user,u.attachment_type,u.storage_path,
           u.original_filename,u.mime_type,u.file_size_bytes,u.width,u.height,u.duration_ms,u.checksum_sha256
    from public.media_uploads u
    where u.attachment_id = any(p_attachment_ids)
    on conflict(id) do nothing;

    if (select count(*) from public.message_attachments a where a.id=any(p_attachment_ids) and a.message_id=p_message_id) <> cardinality(p_attachment_ids) then
        raise exception 'Attachment registration did not complete' using errcode = 'P0001';
    end if;

    update public.media_uploads
    set upload_status='finalized', uploaded_bytes=file_size_bytes, updated_at=now(), expires_at=now()
    where attachment_id=any(p_attachment_ids);

    return next v_message;
end;
$function$;

create or replace function public.cancel_media_upload(p_operation_id uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $function$
begin
    if auth.uid() is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    update public.media_uploads
    set upload_status='cancelled', updated_at=now(), expires_at=now()
    where id=p_operation_id
      and uploader_id=auth.uid()
      and upload_status='reserved';
end;
$function$;

revoke all on function public.create_media_upload(uuid,uuid,uuid,uuid,text,text,text,bigint,integer,integer,bigint,text) from public, anon;
revoke all on function public.finalize_media_message(uuid,uuid,uuid,text,text,uuid,uuid,uuid[]) from public, anon;
revoke all on function public.cancel_media_upload(uuid) from public, anon;
grant execute on function public.create_media_upload(uuid,uuid,uuid,uuid,text,text,text,bigint,integer,integer,bigint,text) to authenticated;
grant execute on function public.finalize_media_message(uuid,uuid,uuid,text,text,uuid,uuid,uuid[]) to authenticated;
grant execute on function public.cancel_media_upload(uuid) to authenticated;

insert into storage.buckets(id,name,public,file_size_limit,allowed_mime_types)
values (
    'chat-attachments','chat-attachments',false,52428800,
    array[
        'image/jpeg','image/png','image/webp','image/gif',
        'video/mp4','video/quicktime','video/webm',
        'audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm',
        'application/pdf','text/plain','application/msword',
        'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
        'application/vnd.ms-excel',
        'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
        'application/vnd.ms-powerpoint',
        'application/vnd.openxmlformats-officedocument.presentationml.presentation',
        'application/zip'
    ]
)
on conflict(id) do nothing;

drop policy if exists "Conversation members upload attachments" on storage.objects;
drop policy if exists "Conversation members read attachments" on storage.objects;
drop policy if exists "TapChat media reservation uploads" on storage.objects;
drop policy if exists "TapChat registered media reads" on storage.objects;

create policy "TapChat media reservation uploads"
on storage.objects for insert to authenticated
with check (
    bucket_id = 'chat-attachments'
    and private.can_upload_chat_attachment_path(name)
);

create policy "TapChat registered media reads"
on storage.objects for select to authenticated
using (
    bucket_id = 'chat-attachments'
    and private.can_read_chat_attachment_path(name)
);

drop policy if exists "TapChat owners delete cancelled uploads" on storage.objects;
create policy "TapChat owners delete cancelled uploads"
on storage.objects for delete to authenticated
using (
    bucket_id = 'chat-attachments'
    and private.can_delete_chat_attachment_path(name)
);

commit;

    ),
    constraint message_attachments_thumbnail_path_format check (
        thumbnail_storage_path is null
        or thumbnail_storage_path ~* '^[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}\.(jpg|png|webp|gif)$'
    )
);

create index if not exists message_attachments_message_created_idx
    on public.message_attachments(message_id, created_at, id);
create index if not exists message_attachments_conversation_created_idx
    on public.message_attachments(conversation_id, created_at desc);
create index if not exists message_attachments_uploader_idx
    on public.message_attachments(uploader_id, created_at desc);

create table if not exists public.media_uploads (
    id uuid primary key,
    uploader_id uuid not null references auth.users(id) on delete cascade,
    conversation_id uuid not null references public.conversations(id) on delete cascade,
    message_id uuid not null,
    attachment_id uuid not null unique,
    attachment_type text not null check (attachment_type in ('IMAGE','VIDEO','AUDIO','VOICE','DOCUMENT')),
    storage_path text not null unique,
    original_filename text not null check (
        length(original_filename) between 1 and 255
        and position('/' in original_filename) = 0
        and position(chr(92) in original_filename) = 0
        and original_filename !~ '[[:cntrl:]]'
    ),
    mime_type text not null,
    file_size_bytes bigint not null check (file_size_bytes between 1 and 52428800),
    uploaded_bytes bigint not null default 0 check (uploaded_bytes between 0 and file_size_bytes),
    upload_status text not null default 'reserved' check (upload_status in ('reserved','finalized','cancelled','expired')),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    expires_at timestamptz not null default (now() + interval '24 hours'),
    constraint media_uploads_path_format check (
        storage_path ~* '^[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}\.(jpg|png|webp|gif|mp4|mov|webm|mp3|m4a|aac|ogg|wav|weba|pdf|txt|doc|docx|xls|xlsx|ppt|pptx|zip)$'
    )
);
create index if not exists media_uploads_expiry_idx
    on public.media_uploads(expires_at) where upload_status = 'reserved';
create index if not exists media_uploads_conversation_idx
    on public.media_uploads(conversation_id, created_at desc);

alter table public.message_attachments enable row level security;
alter table public.media_uploads enable row level security;
revoke all on public.message_attachments from public, anon, authenticated;
revoke all on public.media_uploads from public, anon, authenticated;
grant select on public.message_attachments to authenticated;

drop policy if exists "Active members can read message attachments" on public.message_attachments;
create policy "Active members can read message attachments"
on public.message_attachments for select to authenticated
using (
    private.is_active_conversation_member(conversation_id)
    and exists (
        select 1 from public.messages m
        where m.id = message_id
          and m.conversation_id = message_attachments.conversation_id
          and m.deleted_at is null
    )
    and not exists (
        select 1 from public.message_user_deletions d
        where d.message_id = message_attachments.message_id
          and d.user_id = (select auth.uid())
    )
);

create or replace function private.can_upload_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1
        from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status = 'reserved'
          and u.expires_at > now()
          and private.is_active_conversation_member(u.conversation_id)
    );
$function$;

create or replace function private.can_read_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1
        from public.message_attachments a
        join public.messages m on m.id = a.message_id and m.conversation_id = a.conversation_id
        where (a.storage_path = p_path or a.thumbnail_storage_path = p_path)
          and m.deleted_at is null
          and private.is_active_conversation_member(a.conversation_id)
          and not exists (
              select 1 from public.message_user_deletions d
              where d.message_id = a.message_id and d.user_id = auth.uid()
          )
    ) or exists (
        select 1 from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status in ('reserved','cancelled')
    );
$function$;
revoke all on function private.can_upload_chat_attachment_path(text) from public, anon;
revoke all on function private.can_read_chat_attachment_path(text) from public, anon;
create or replace function private.can_delete_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1 from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status = 'cancelled'
    );
$function$;
revoke all on function private.can_delete_chat_attachment_path(text) from public, anon;
grant execute on function private.can_upload_chat_attachment_path(text) to authenticated;
grant execute on function private.can_read_chat_attachment_path(text) to authenticated;
grant execute on function private.can_delete_chat_attachment_path(text) to authenticated;

create or replace function public.create_media_upload(
    p_operation_id uuid,
    p_conversation_id uuid,
    p_message_id uuid,
    p_attachment_id uuid,
    p_attachment_type text,
    p_original_filename text,
    p_mime_type text,
    p_file_size_bytes bigint
)
returns table(attachment_id uuid, storage_path text, expires_at timestamptz)
language plpgsql
security definer
set search_path = ''
as $function$
declare
    v_user uuid := auth.uid();
    v_path text;
    v_existing public.media_uploads%rowtype;
    v_expires timestamptz;
    v_mime_allowed boolean;
begin
    if v_user is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    if p_operation_id is null or p_conversation_id is null or p_message_id is null or p_attachment_id is null then
        raise exception 'Invalid media upload identifiers' using errcode = '22023';
    end if;
    if not private.is_active_conversation_member(p_conversation_id) then
        raise exception 'Conversation not found' using errcode = 'P0001';
    end if;
    if p_attachment_type not in ('IMAGE','VIDEO','AUDIO','VOICE','DOCUMENT')
       or p_file_size_bytes not between 1 and 52428800
       or p_original_filename is null
       or length(p_original_filename) not between 1 and 255
       or position('/' in p_original_filename) > 0
       or position(chr(92) in p_original_filename) > 0
       or p_original_filename ~ '[[:cntrl:]]' then
        raise exception 'Invalid attachment metadata' using errcode = '22023';
    end if;

    v_mime_allowed := case p_attachment_type
        when 'IMAGE' then p_mime_type in ('image/jpeg','image/png','image/webp','image/gif')
        when 'VIDEO' then p_mime_type in ('video/mp4','video/quicktime','video/webm')
        when 'AUDIO' then p_mime_type in ('audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm')
        when 'VOICE' then p_mime_type in ('audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm')
        when 'DOCUMENT' then p_mime_type in (
            'application/pdf','text/plain','application/msword',
            'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
            'application/vnd.ms-excel',
            'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
            'application/vnd.ms-powerpoint',
            'application/vnd.openxmlformats-officedocument.presentationml.presentation',
            'application/zip'
        )
        else false
    end;
    if not coalesce(v_mime_allowed,false) then
        raise exception 'Unsupported attachment MIME type' using errcode = '22023';
    end if;

    v_path := p_conversation_id::text || '/' || v_user::text || '/' || p_message_id::text || '/' || p_attachment_id::text;
    select * into v_existing from public.media_uploads u where u.id = p_operation_id for update;
    if found then
        if v_existing.uploader_id is distinct from v_user
           or v_existing.conversation_id is distinct from p_conversation_id
           or v_existing.message_id is distinct from p_message_id
           or v_existing.attachment_id is distinct from p_attachment_id
           or v_existing.attachment_type is distinct from p_attachment_type
           or v_existing.original_filename is distinct from p_original_filename
           or v_existing.mime_type is distinct from p_mime_type
           or v_existing.file_size_bytes is distinct from p_file_size_bytes
           or v_existing.storage_path is distinct from v_path
           or v_existing.upload_status not in ('reserved','finalized')
           or (v_existing.upload_status = 'reserved' and v_existing.expires_at <= now()) then
            raise exception 'Upload operation ID is expired or was reused with different metadata' using errcode = 'P0001';
        end if;
        return query select v_existing.attachment_id, v_existing.storage_path, v_existing.expires_at;
        return;
    end if;

    v_expires := now() + interval '24 hours';
    insert into public.media_uploads(
        id,uploader_id,conversation_id,message_id,attachment_id,attachment_type,
        storage_path,original_filename,mime_type,file_size_bytes,expires_at
    ) values (
        p_operation_id,v_user,p_conversation_id,p_message_id,p_attachment_id,p_attachment_type,
        v_path,p_original_filename,p_mime_type,p_file_size_bytes,v_expires
    );
    return query select p_attachment_id, v_path, v_expires;
end;
$function$;

create or replace function public.finalize_media_message(
    p_conversation_id uuid,
    p_message_id uuid,
    p_client_message_id uuid,
    p_caption text,
    p_message_type text,
    p_reply_to_message_id uuid,
    p_forwarded_from_message_id uuid,
    p_attachment_ids uuid[]
)
returns setof public.messages
language plpgsql
security definer
set search_path = ''
as $function$
declare
    v_user uuid := auth.uid();
    v_message public.messages%rowtype;
    v_count integer;
    v_expected_type text;
begin
    if v_user is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    if not private.is_active_conversation_member(p_conversation_id) then
        raise exception 'Conversation not found' using errcode = 'P0001';
    end if;
    if p_message_id is null or p_client_message_id is null
       or p_message_type not in ('image','video','audio','voice','document')
       or p_caption is null or length(p_caption) > 10000
       or p_attachment_ids is null
       or cardinality(p_attachment_ids) not between 1 and 10 then
        raise exception 'Invalid media message payload' using errcode = '22023';
    end if;
    if cardinality(p_attachment_ids) <> (select count(distinct x) from unnest(p_attachment_ids) as x) then
        raise exception 'Duplicate attachment identifiers' using errcode = '22023';
    end if;
    if p_reply_to_message_id is not null and not exists (
        select 1 from public.messages m
        where m.id=p_reply_to_message_id and m.conversation_id=p_conversation_id and m.deleted_at is null
    ) then
        raise exception 'Reply target unavailable' using errcode = '22023';
    end if;
    if p_forwarded_from_message_id is not null and not exists (
        select 1 from public.messages m
        where m.id=p_forwarded_from_message_id
          and private.is_active_conversation_member(m.conversation_id)
          and m.deleted_at is null
    ) then
        raise exception 'Forward source unavailable' using errcode = '22023';
    end if;

    v_expected_type := upper(p_message_type);
    select count(*) into v_count
    from public.media_uploads u
    where u.attachment_id = any(p_attachment_ids)
      and u.uploader_id = v_user
      and u.conversation_id = p_conversation_id
      and u.message_id = p_message_id
      and u.attachment_type = v_expected_type
      and u.upload_status in ('reserved','finalized')
      and (u.upload_status = 'finalized' or u.expires_at > now());
    if v_count <> cardinality(p_attachment_ids) then
        raise exception 'One or more attachment upload reservations are unavailable' using errcode = 'P0001';
    end if;

    if exists (
        select 1
        from public.media_uploads u
        where u.attachment_id = any(p_attachment_ids)
          and not exists (
              select 1
              from storage.objects o
              where o.bucket_id = 'chat-attachments'
                and o.name = u.storage_path
                and coalesce(nullif(o.metadata->>'size','')::bigint,-1) = u.file_size_bytes
          )
    ) then
        raise exception 'Uploaded object missing or size verification failed' using errcode = 'P0001';
    end if;

    insert into public.messages(
        id,conversation_id,sender_id,client_message_id,body,message_type,
        reply_to_id,forwarded_from_message_id,metadata
    ) values (
        p_message_id,p_conversation_id,v_user,p_client_message_id,p_caption,p_message_type,
        p_reply_to_message_id,p_forwarded_from_message_id,
        jsonb_build_object('attachment_ids',to_jsonb(p_attachment_ids))
    ) on conflict(sender_id,client_message_id) do nothing;

    select * into v_message
    from public.messages m
    where m.sender_id=v_user and m.client_message_id=p_client_message_id;
    if v_message.id is null
       or v_message.id <> p_message_id
       or v_message.conversation_id <> p_conversation_id
       or v_message.body <> p_caption
       or v_message.message_type <> p_message_type
       or v_message.reply_to_id is distinct from p_reply_to_message_id
       or v_message.forwarded_from_message_id is distinct from p_forwarded_from_message_id then
        raise exception 'Message idempotency key reused with different payload' using errcode = 'P0001';
    end if;

    insert into public.message_attachments(
        id,message_id,conversation_id,uploader_id,attachment_type,storage_path,
        original_filename,mime_type,file_size_bytes
    )
    select u.attachment_id,p_message_id,p_conversation_id,v_user,u.attachment_type,u.storage_path,
           u.original_filename,u.mime_type,u.file_size_bytes
    from public.media_uploads u
    where u.attachment_id = any(p_attachment_ids)
    on conflict(id) do nothing;

    if (select count(*) from public.message_attachments a where a.id=any(p_attachment_ids) and a.message_id=p_message_id) <> cardinality(p_attachment_ids) then
        raise exception 'Attachment registration did not complete' using errcode = 'P0001';
    end if;

    update public.media_uploads
    set upload_status='finalized', uploaded_bytes=file_size_bytes, updated_at=now(), expires_at=now()
    where attachment_id=any(p_attachment_ids);

    return next v_message;
end;
$function$;

create or replace function public.cancel_media_upload(p_operation_id uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $function$
begin
    if auth.uid() is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    update public.media_uploads
    set upload_status='cancelled', updated_at=now(), expires_at=now()
    where id=p_operation_id
      and uploader_id=auth.uid()
      and upload_status='reserved';
end;
$function$;

revoke all on function public.create_media_upload(uuid,uuid,uuid,uuid,text,text,text,bigint) from public, anon;
revoke all on function public.finalize_media_message(uuid,uuid,uuid,text,text,uuid,uuid,uuid[]) from public, anon;
revoke all on function public.cancel_media_upload(uuid) from public, anon;
grant execute on function public.create_media_upload(uuid,uuid,uuid,uuid,text,text,text,bigint) to authenticated;
grant execute on function public.finalize_media_message(uuid,uuid,uuid,text,text,uuid,uuid,uuid[]) to authenticated;
grant execute on function public.cancel_media_upload(uuid) to authenticated;

insert into storage.buckets(id,name,public,file_size_limit,allowed_mime_types)
values (
    'chat-attachments','chat-attachments',false,52428800,
    array[
        'image/jpeg','image/png','image/webp','image/gif',
        'video/mp4','video/quicktime','video/webm',
        'audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm',
        'application/pdf','text/plain','application/msword',
        'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
        'application/vnd.ms-excel',
        'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
        'application/vnd.ms-powerpoint',
        'application/vnd.openxmlformats-officedocument.presentationml.presentation',
        'application/zip'
    ]
)
on conflict(id) do nothing;

drop policy if exists "Conversation members upload attachments" on storage.objects;
drop policy if exists "Conversation members read attachments" on storage.objects;
drop policy if exists "TapChat media reservation uploads" on storage.objects;
drop policy if exists "TapChat registered media reads" on storage.objects;

create policy "TapChat media reservation uploads"
on storage.objects for insert to authenticated
with check (
    bucket_id = 'chat-attachments'
    and private.can_upload_chat_attachment_path(name)
);

create policy "TapChat registered media reads"
on storage.objects for select to authenticated
using (
    bucket_id = 'chat-attachments'
    and private.can_read_chat_attachment_path(name)
);

drop policy if exists "TapChat owners delete cancelled uploads" on storage.objects;
create policy "TapChat owners delete cancelled uploads"
on storage.objects for delete to authenticated
using (
    bucket_id = 'chat-attachments'
    and private.can_delete_chat_attachment_path(name)
);

commit;

    )
);

create index if not exists message_attachments_message_created_idx
    on public.message_attachments(message_id, created_at, id);
create index if not exists message_attachments_conversation_created_idx
    on public.message_attachments(conversation_id, created_at desc);
create index if not exists message_attachments_uploader_idx
    on public.message_attachments(uploader_id, created_at desc);

create table if not exists public.media_uploads (
    id uuid primary key,
    uploader_id uuid not null references auth.users(id) on delete cascade,
    conversation_id uuid not null references public.conversations(id) on delete cascade,
    message_id uuid not null,
    attachment_id uuid not null unique,
    attachment_type text not null check (attachment_type in ('IMAGE','VIDEO','AUDIO','VOICE','DOCUMENT')),
    storage_path text not null unique,
    original_filename text not null check (
        length(original_filename) between 1 and 255
        and position('/' in original_filename) = 0
        and position(chr(92) in original_filename) = 0
        and original_filename !~ '[[:cntrl:]]'
    ),
    mime_type text not null,
    file_size_bytes bigint not null check (file_size_bytes between 1 and 52428800),
    uploaded_bytes bigint not null default 0 check (uploaded_bytes between 0 and file_size_bytes),
    upload_status text not null default 'reserved' check (upload_status in ('reserved','finalized','cancelled','expired')),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    expires_at timestamptz not null default (now() + interval '24 hours'),
    constraint media_uploads_path_format check (
        storage_path ~* '^[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}\.(jpg|png|webp|gif|mp4|mov|webm|mp3|m4a|aac|ogg|wav|weba|pdf|txt|doc|docx|xls|xlsx|ppt|pptx|zip)$'
    )
);
create index if not exists media_uploads_expiry_idx
    on public.media_uploads(expires_at) where upload_status = 'reserved';
create index if not exists media_uploads_conversation_idx
    on public.media_uploads(conversation_id, created_at desc);

alter table public.message_attachments enable row level security;
alter table public.media_uploads enable row level security;
revoke all on public.message_attachments from public, anon, authenticated;
revoke all on public.media_uploads from public, anon, authenticated;
grant select on public.message_attachments to authenticated;

drop policy if exists "Active members can read message attachments" on public.message_attachments;
create policy "Active members can read message attachments"
on public.message_attachments for select to authenticated
using (
    private.is_active_conversation_member(conversation_id)
    and exists (
        select 1 from public.messages m
        where m.id = message_id
          and m.conversation_id = message_attachments.conversation_id
          and m.deleted_at is null
    )
    and not exists (
        select 1 from public.message_user_deletions d
        where d.message_id = message_attachments.message_id
          and d.user_id = (select auth.uid())
    )
);

create or replace function private.can_upload_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1
        from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status = 'reserved'
          and u.expires_at > now()
          and private.is_active_conversation_member(u.conversation_id)
    );
$function$;

create or replace function private.can_read_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1
        from public.message_attachments a
        join public.messages m on m.id = a.message_id and m.conversation_id = a.conversation_id
        where (a.storage_path = p_path or a.thumbnail_storage_path = p_path)
          and m.deleted_at is null
          and private.is_active_conversation_member(a.conversation_id)
          and not exists (
              select 1 from public.message_user_deletions d
              where d.message_id = a.message_id and d.user_id = auth.uid()
          )
    ) or exists (
        select 1 from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status in ('reserved','cancelled')
    );
$function$;
revoke all on function private.can_upload_chat_attachment_path(text) from public, anon;
revoke all on function private.can_read_chat_attachment_path(text) from public, anon;
create or replace function private.can_delete_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1 from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status = 'cancelled'
    );
$function$;
revoke all on function private.can_delete_chat_attachment_path(text) from public, anon;
grant execute on function private.can_upload_chat_attachment_path(text) to authenticated;
grant execute on function private.can_read_chat_attachment_path(text) to authenticated;
grant execute on function private.can_delete_chat_attachment_path(text) to authenticated;

create or replace function public.create_media_upload(
    p_operation_id uuid,
    p_conversation_id uuid,
    p_message_id uuid,
    p_attachment_id uuid,
    p_attachment_type text,
    p_original_filename text,
    p_mime_type text,
    p_file_size_bytes bigint
)
returns table(attachment_id uuid, storage_path text, expires_at timestamptz)
language plpgsql
security definer
set search_path = ''
as $function$
declare
    v_user uuid := auth.uid();
    v_path text;
    v_existing public.media_uploads%rowtype;
    v_expires timestamptz;
    v_mime_allowed boolean;
begin
    if v_user is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    if p_operation_id is null or p_conversation_id is null or p_message_id is null or p_attachment_id is null then
        raise exception 'Invalid media upload identifiers' using errcode = '22023';
    end if;
    if not private.is_active_conversation_member(p_conversation_id) then
        raise exception 'Conversation not found' using errcode = 'P0001';
    end if;
    if p_attachment_type not in ('IMAGE','VIDEO','AUDIO','VOICE','DOCUMENT')
       or p_file_size_bytes not between 1 and 52428800
       or p_original_filename is null
       or length(p_original_filename) not between 1 and 255
       or position('/' in p_original_filename) > 0
       or position(chr(92) in p_original_filename) > 0
       or p_original_filename ~ '[[:cntrl:]]' then
        raise exception 'Invalid attachment metadata' using errcode = '22023';
    end if;

    v_mime_allowed := case p_attachment_type
        when 'IMAGE' then p_mime_type in ('image/jpeg','image/png','image/webp','image/gif')
        when 'VIDEO' then p_mime_type in ('video/mp4','video/quicktime','video/webm')
        when 'AUDIO' then p_mime_type in ('audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm')
        when 'VOICE' then p_mime_type in ('audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm')
        when 'DOCUMENT' then p_mime_type in (
            'application/pdf','text/plain','application/msword',
            'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
            'application/vnd.ms-excel',
            'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
            'application/vnd.ms-powerpoint',
            'application/vnd.openxmlformats-officedocument.presentationml.presentation',
            'application/zip'
        )
        else false
    end;
    if not coalesce(v_mime_allowed,false) then
        raise exception 'Unsupported attachment MIME type' using errcode = '22023';
    end if;

    v_path := p_conversation_id::text || '/' || v_user::text || '/' || p_message_id::text || '/' || p_attachment_id::text;
    select * into v_existing from public.media_uploads u where u.id = p_operation_id for update;
    if found then
        if v_existing.uploader_id is distinct from v_user
           or v_existing.conversation_id is distinct from p_conversation_id
           or v_existing.message_id is distinct from p_message_id
           or v_existing.attachment_id is distinct from p_attachment_id
           or v_existing.attachment_type is distinct from p_attachment_type
           or v_existing.original_filename is distinct from p_original_filename
           or v_existing.mime_type is distinct from p_mime_type
           or v_existing.file_size_bytes is distinct from p_file_size_bytes
           or v_existing.storage_path is distinct from v_path
           or v_existing.upload_status not in ('reserved','finalized')
           or (v_existing.upload_status = 'reserved' and v_existing.expires_at <= now()) then
            raise exception 'Upload operation ID is expired or was reused with different metadata' using errcode = 'P0001';
        end if;
        return query select v_existing.attachment_id, v_existing.storage_path, v_existing.expires_at;
        return;
    end if;

    v_expires := now() + interval '24 hours';
    insert into public.media_uploads(
        id,uploader_id,conversation_id,message_id,attachment_id,attachment_type,
        storage_path,original_filename,mime_type,file_size_bytes,expires_at
    ) values (
        p_operation_id,v_user,p_conversation_id,p_message_id,p_attachment_id,p_attachment_type,
        v_path,p_original_filename,p_mime_type,p_file_size_bytes,v_expires
    );
    return query select p_attachment_id, v_path, v_expires;
end;
$function$;

create or replace function public.finalize_media_message(
    p_conversation_id uuid,
    p_message_id uuid,
    p_client_message_id uuid,
    p_caption text,
    p_message_type text,
    p_reply_to_message_id uuid,
    p_forwarded_from_message_id uuid,
    p_attachment_ids uuid[]
)
returns setof public.messages
language plpgsql
security definer
set search_path = ''
as $function$
declare
    v_user uuid := auth.uid();
    v_message public.messages%rowtype;
    v_count integer;
    v_expected_type text;
begin
    if v_user is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    if not private.is_active_conversation_member(p_conversation_id) then
        raise exception 'Conversation not found' using errcode = 'P0001';
    end if;
    if p_message_id is null or p_client_message_id is null
       or p_message_type not in ('image','video','audio','voice','document')
       or p_caption is null or length(p_caption) > 10000
       or p_attachment_ids is null
       or cardinality(p_attachment_ids) not between 1 and 10 then
        raise exception 'Invalid media message payload' using errcode = '22023';
    end if;
    if cardinality(p_attachment_ids) <> (select count(distinct x) from unnest(p_attachment_ids) as x) then
        raise exception 'Duplicate attachment identifiers' using errcode = '22023';
    end if;
    if p_reply_to_message_id is not null and not exists (
        select 1 from public.messages m
        where m.id=p_reply_to_message_id and m.conversation_id=p_conversation_id and m.deleted_at is null
    ) then
        raise exception 'Reply target unavailable' using errcode = '22023';
    end if;
    if p_forwarded_from_message_id is not null and not exists (
        select 1 from public.messages m
        where m.id=p_forwarded_from_message_id
          and private.is_active_conversation_member(m.conversation_id)
          and m.deleted_at is null
    ) then
        raise exception 'Forward source unavailable' using errcode = '22023';
    end if;

    v_expected_type := upper(p_message_type);
    select count(*) into v_count
    from public.media_uploads u
    where u.attachment_id = any(p_attachment_ids)
      and u.uploader_id = v_user
      and u.conversation_id = p_conversation_id
      and u.message_id = p_message_id
      and u.attachment_type = v_expected_type
      and u.upload_status in ('reserved','finalized')
      and (u.upload_status = 'finalized' or u.expires_at > now());
    if v_count <> cardinality(p_attachment_ids) then
        raise exception 'One or more attachment upload reservations are unavailable' using errcode = 'P0001';
    end if;

    if exists (
        select 1
        from public.media_uploads u
        where u.attachment_id = any(p_attachment_ids)
          and not exists (
              select 1
              from storage.objects o
              where o.bucket_id = 'chat-attachments'
                and o.name = u.storage_path
                and coalesce(nullif(o.metadata->>'size','')::bigint,-1) = u.file_size_bytes
          )
    ) then
        raise exception 'Uploaded object missing or size verification failed' using errcode = 'P0001';
    end if;

    insert into public.messages(
        id,conversation_id,sender_id,client_message_id,body,message_type,
        reply_to_id,forwarded_from_message_id,metadata
    ) values (
        p_message_id,p_conversation_id,v_user,p_client_message_id,p_caption,p_message_type,
        p_reply_to_message_id,p_forwarded_from_message_id,
        jsonb_build_object('attachment_ids',to_jsonb(p_attachment_ids))
    ) on conflict(sender_id,client_message_id) do nothing;

    select * into v_message
    from public.messages m
    where m.sender_id=v_user and m.client_message_id=p_client_message_id;
    if v_message.id is null
       or v_message.id <> p_message_id
       or v_message.conversation_id <> p_conversation_id
       or v_message.body <> p_caption
       or v_message.message_type <> p_message_type
       or v_message.reply_to_id is distinct from p_reply_to_message_id
       or v_message.forwarded_from_message_id is distinct from p_forwarded_from_message_id then
        raise exception 'Message idempotency key reused with different payload' using errcode = 'P0001';
    end if;

    insert into public.message_attachments(
        id,message_id,conversation_id,uploader_id,attachment_type,storage_path,
        original_filename,mime_type,file_size_bytes
    )
    select u.attachment_id,p_message_id,p_conversation_id,v_user,u.attachment_type,u.storage_path,
           u.original_filename,u.mime_type,u.file_size_bytes
    from public.media_uploads u
    where u.attachment_id = any(p_attachment_ids)
    on conflict(id) do nothing;

    if (select count(*) from public.message_attachments a where a.id=any(p_attachment_ids) and a.message_id=p_message_id) <> cardinality(p_attachment_ids) then
        raise exception 'Attachment registration did not complete' using errcode = 'P0001';
    end if;

    update public.media_uploads
    set upload_status='finalized', uploaded_bytes=file_size_bytes, updated_at=now(), expires_at=now()
    where attachment_id=any(p_attachment_ids);

    return next v_message;
end;
$function$;

create or replace function public.cancel_media_upload(p_operation_id uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $function$
begin
    if auth.uid() is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    update public.media_uploads
    set upload_status='cancelled', updated_at=now(), expires_at=now()
    where id=p_operation_id
      and uploader_id=auth.uid()
      and upload_status='reserved';
end;
$function$;

revoke all on function public.create_media_upload(uuid,uuid,uuid,uuid,text,text,text,bigint) from public, anon;
revoke all on function public.finalize_media_message(uuid,uuid,uuid,text,text,uuid,uuid,uuid[]) from public, anon;
revoke all on function public.cancel_media_upload(uuid) from public, anon;
grant execute on function public.create_media_upload(uuid,uuid,uuid,uuid,text,text,text,bigint) to authenticated;
grant execute on function public.finalize_media_message(uuid,uuid,uuid,text,text,uuid,uuid,uuid[]) to authenticated;
grant execute on function public.cancel_media_upload(uuid) to authenticated;

insert into storage.buckets(id,name,public,file_size_limit,allowed_mime_types)
values (
    'chat-attachments','chat-attachments',false,52428800,
    array[
        'image/jpeg','image/png','image/webp','image/gif',
        'video/mp4','video/quicktime','video/webm',
        'audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm',
        'application/pdf','text/plain','application/msword',
        'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
        'application/vnd.ms-excel',
        'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
        'application/vnd.ms-powerpoint',
        'application/vnd.openxmlformats-officedocument.presentationml.presentation',
        'application/zip'
    ]
)
on conflict(id) do nothing;

drop policy if exists "Conversation members upload attachments" on storage.objects;
drop policy if exists "Conversation members read attachments" on storage.objects;
drop policy if exists "TapChat media reservation uploads" on storage.objects;
drop policy if exists "TapChat registered media reads" on storage.objects;

create policy "TapChat media reservation uploads"
on storage.objects for insert to authenticated
with check (
    bucket_id = 'chat-attachments'
    and private.can_upload_chat_attachment_path(name)
);

create policy "TapChat registered media reads"
on storage.objects for select to authenticated
using (
    bucket_id = 'chat-attachments'
    and private.can_read_chat_attachment_path(name)
);

drop policy if exists "TapChat owners delete cancelled uploads" on storage.objects;
create policy "TapChat owners delete cancelled uploads"
on storage.objects for delete to authenticated
using (
    bucket_id = 'chat-attachments'
    and private.can_delete_chat_attachment_path(name)
);

commit;

    ),
    constraint message_attachments_thumbnail_path_format check (
        thumbnail_storage_path is null
        or thumbnail_storage_path ~* '^[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}\.(jpg|png|webp|gif)$'
    )
);

create index if not exists message_attachments_message_created_idx
    on public.message_attachments(message_id, created_at, id);
create index if not exists message_attachments_conversation_created_idx
    on public.message_attachments(conversation_id, created_at desc);
create index if not exists message_attachments_uploader_idx
    on public.message_attachments(uploader_id, created_at desc);

create table if not exists public.media_uploads (
    id uuid primary key,
    uploader_id uuid not null references auth.users(id) on delete cascade,
    conversation_id uuid not null references public.conversations(id) on delete cascade,
    message_id uuid not null,
    attachment_id uuid not null unique,
    attachment_type text not null check (attachment_type in ('IMAGE','VIDEO','AUDIO','VOICE','DOCUMENT')),
    storage_path text not null unique,
    original_filename text not null check (
        length(original_filename) between 1 and 255
        and position('/' in original_filename) = 0
        and position(chr(92) in original_filename) = 0
        and original_filename !~ '[[:cntrl:]]'
    ),
    mime_type text not null,
    file_size_bytes bigint not null check (file_size_bytes between 1 and 52428800),
    uploaded_bytes bigint not null default 0 check (uploaded_bytes between 0 and file_size_bytes),
    upload_status text not null default 'reserved' check (upload_status in ('reserved','finalized','cancelled','expired')),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    expires_at timestamptz not null default (now() + interval '24 hours'),
    constraint media_uploads_path_format check (
        storage_path ~* '^[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}\.(jpg|png|webp|gif|mp4|mov|webm|mp3|m4a|aac|ogg|wav|weba|pdf|txt|doc|docx|xls|xlsx|ppt|pptx|zip)$'
    )
);
create index if not exists media_uploads_expiry_idx
    on public.media_uploads(expires_at) where upload_status = 'reserved';
create index if not exists media_uploads_conversation_idx
    on public.media_uploads(conversation_id, created_at desc);

alter table public.message_attachments enable row level security;
alter table public.media_uploads enable row level security;
revoke all on public.message_attachments from public, anon, authenticated;
revoke all on public.media_uploads from public, anon, authenticated;
grant select on public.message_attachments to authenticated;

drop policy if exists "Active members can read message attachments" on public.message_attachments;
create policy "Active members can read message attachments"
on public.message_attachments for select to authenticated
using (
    private.is_active_conversation_member(conversation_id)
    and exists (
        select 1 from public.messages m
        where m.id = message_id
          and m.conversation_id = message_attachments.conversation_id
          and m.deleted_at is null
    )
    and not exists (
        select 1 from public.message_user_deletions d
        where d.message_id = message_attachments.message_id
          and d.user_id = (select auth.uid())
    )
);

create or replace function private.can_upload_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1
        from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status = 'reserved'
          and u.expires_at > now()
          and private.is_active_conversation_member(u.conversation_id)
    );
$function$;

create or replace function private.can_read_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1
        from public.message_attachments a
        join public.messages m on m.id = a.message_id and m.conversation_id = a.conversation_id
        where (a.storage_path = p_path or a.thumbnail_storage_path = p_path)
          and m.deleted_at is null
          and private.is_active_conversation_member(a.conversation_id)
          and not exists (
              select 1 from public.message_user_deletions d
              where d.message_id = a.message_id and d.user_id = auth.uid()
          )
    ) or exists (
        select 1 from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status in ('reserved','cancelled')
    );
$function$;
revoke all on function private.can_upload_chat_attachment_path(text) from public, anon;
revoke all on function private.can_read_chat_attachment_path(text) from public, anon;
create or replace function private.can_delete_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1 from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status = 'cancelled'
    );
$function$;
revoke all on function private.can_delete_chat_attachment_path(text) from public, anon;
grant execute on function private.can_upload_chat_attachment_path(text) to authenticated;
grant execute on function private.can_read_chat_attachment_path(text) to authenticated;
grant execute on function private.can_delete_chat_attachment_path(text) to authenticated;

create or replace function public.create_media_upload(
    p_operation_id uuid,
    p_conversation_id uuid,
    p_message_id uuid,
    p_attachment_id uuid,
    p_attachment_type text,
    p_original_filename text,
    p_mime_type text,
    p_file_size_bytes bigint
)
returns table(attachment_id uuid, storage_path text, expires_at timestamptz)
language plpgsql
security definer
set search_path = ''
as $function$
declare
    v_user uuid := auth.uid();
    v_path text;
    v_existing public.media_uploads%rowtype;
    v_expires timestamptz;
    v_mime_allowed boolean;
begin
    if v_user is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    if p_operation_id is null or p_conversation_id is null or p_message_id is null or p_attachment_id is null then
        raise exception 'Invalid media upload identifiers' using errcode = '22023';
    end if;
    if not private.is_active_conversation_member(p_conversation_id) then
        raise exception 'Conversation not found' using errcode = 'P0001';
    end if;
    if p_attachment_type not in ('IMAGE','VIDEO','AUDIO','VOICE','DOCUMENT')
       or p_file_size_bytes not between 1 and 52428800
       or p_original_filename is null
       or length(p_original_filename) not between 1 and 255
       or position('/' in p_original_filename) > 0
       or position(chr(92) in p_original_filename) > 0
       or p_original_filename ~ '[[:cntrl:]]' then
        raise exception 'Invalid attachment metadata' using errcode = '22023';
    end if;

    v_mime_allowed := case p_attachment_type
        when 'IMAGE' then p_mime_type in ('image/jpeg','image/png','image/webp','image/gif')
        when 'VIDEO' then p_mime_type in ('video/mp4','video/quicktime','video/webm')
        when 'AUDIO' then p_mime_type in ('audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm')
        when 'VOICE' then p_mime_type in ('audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm')
        when 'DOCUMENT' then p_mime_type in (
            'application/pdf','text/plain','application/msword',
            'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
            'application/vnd.ms-excel',
            'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
            'application/vnd.ms-powerpoint',
            'application/vnd.openxmlformats-officedocument.presentationml.presentation',
            'application/zip'
        )
        else false
    end;
    if not coalesce(v_mime_allowed,false) then
        raise exception 'Unsupported attachment MIME type' using errcode = '22023';
    end if;

    v_path := p_conversation_id::text || '/' || v_user::text || '/' || p_message_id::text || '/' || p_attachment_id::text;
    select * into v_existing from public.media_uploads u where u.id = p_operation_id for update;
    if found then
        if v_existing.uploader_id is distinct from v_user
           or v_existing.conversation_id is distinct from p_conversation_id
           or v_existing.message_id is distinct from p_message_id
           or v_existing.attachment_id is distinct from p_attachment_id
           or v_existing.attachment_type is distinct from p_attachment_type
           or v_existing.original_filename is distinct from p_original_filename
           or v_existing.mime_type is distinct from p_mime_type
           or v_existing.file_size_bytes is distinct from p_file_size_bytes
           or v_existing.storage_path is distinct from v_path
           or v_existing.upload_status not in ('reserved','finalized')
           or (v_existing.upload_status = 'reserved' and v_existing.expires_at <= now()) then
            raise exception 'Upload operation ID is expired or was reused with different metadata' using errcode = 'P0001';
        end if;
        return query select v_existing.attachment_id, v_existing.storage_path, v_existing.expires_at;
        return;
    end if;

    v_expires := now() + interval '24 hours';
    insert into public.media_uploads(
        id,uploader_id,conversation_id,message_id,attachment_id,attachment_type,
        storage_path,original_filename,mime_type,file_size_bytes,expires_at
    ) values (
        p_operation_id,v_user,p_conversation_id,p_message_id,p_attachment_id,p_attachment_type,
        v_path,p_original_filename,p_mime_type,p_file_size_bytes,v_expires
    );
    return query select p_attachment_id, v_path, v_expires;
end;
$function$;

create or replace function public.finalize_media_message(
    p_conversation_id uuid,
    p_message_id uuid,
    p_client_message_id uuid,
    p_caption text,
    p_message_type text,
    p_reply_to_message_id uuid,
    p_forwarded_from_message_id uuid,
    p_attachment_ids uuid[]
)
returns setof public.messages
language plpgsql
security definer
set search_path = ''
as $function$
declare
    v_user uuid := auth.uid();
    v_message public.messages%rowtype;
    v_count integer;
    v_expected_type text;
begin
    if v_user is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    if not private.is_active_conversation_member(p_conversation_id) then
        raise exception 'Conversation not found' using errcode = 'P0001';
    end if;
    if p_message_id is null or p_client_message_id is null
       or p_message_type not in ('image','video','audio','voice','document')
       or p_caption is null or length(p_caption) > 10000
       or p_attachment_ids is null
       or cardinality(p_attachment_ids) not between 1 and 10 then
        raise exception 'Invalid media message payload' using errcode = '22023';
    end if;
    if cardinality(p_attachment_ids) <> (select count(distinct x) from unnest(p_attachment_ids) as x) then
        raise exception 'Duplicate attachment identifiers' using errcode = '22023';
    end if;
    if p_reply_to_message_id is not null and not exists (
        select 1 from public.messages m
        where m.id=p_reply_to_message_id and m.conversation_id=p_conversation_id and m.deleted_at is null
    ) then
        raise exception 'Reply target unavailable' using errcode = '22023';
    end if;
    if p_forwarded_from_message_id is not null and not exists (
        select 1 from public.messages m
        where m.id=p_forwarded_from_message_id
          and private.is_active_conversation_member(m.conversation_id)
          and m.deleted_at is null
    ) then
        raise exception 'Forward source unavailable' using errcode = '22023';
    end if;

    v_expected_type := upper(p_message_type);
    select count(*) into v_count
    from public.media_uploads u
    where u.attachment_id = any(p_attachment_ids)
      and u.uploader_id = v_user
      and u.conversation_id = p_conversation_id
      and u.message_id = p_message_id
      and u.attachment_type = v_expected_type
      and u.upload_status in ('reserved','finalized')
      and (u.upload_status = 'finalized' or u.expires_at > now());
    if v_count <> cardinality(p_attachment_ids) then
        raise exception 'One or more attachment upload reservations are unavailable' using errcode = 'P0001';
    end if;

    if exists (
        select 1
        from public.media_uploads u
        where u.attachment_id = any(p_attachment_ids)
          and not exists (
              select 1
              from storage.objects o
              where o.bucket_id = 'chat-attachments'
                and o.name = u.storage_path
                and coalesce(nullif(o.metadata->>'size','')::bigint,-1) = u.file_size_bytes
          )
    ) then
        raise exception 'Uploaded object missing or size verification failed' using errcode = 'P0001';
    end if;

    insert into public.messages(
        id,conversation_id,sender_id,client_message_id,body,message_type,
        reply_to_id,forwarded_from_message_id,metadata
    ) values (
        p_message_id,p_conversation_id,v_user,p_client_message_id,p_caption,p_message_type,
        p_reply_to_message_id,p_forwarded_from_message_id,
        jsonb_build_object('attachment_ids',to_jsonb(p_attachment_ids))
    ) on conflict(sender_id,client_message_id) do nothing;

    select * into v_message
    from public.messages m
    where m.sender_id=v_user and m.client_message_id=p_client_message_id;
    if v_message.id is null
       or v_message.id <> p_message_id
       or v_message.conversation_id <> p_conversation_id
       or v_message.body <> p_caption
       or v_message.message_type <> p_message_type
       or v_message.reply_to_id is distinct from p_reply_to_message_id
       or v_message.forwarded_from_message_id is distinct from p_forwarded_from_message_id then
        raise exception 'Message idempotency key reused with different payload' using errcode = 'P0001';
    end if;

    insert into public.message_attachments(
        id,message_id,conversation_id,uploader_id,attachment_type,storage_path,
        original_filename,mime_type,file_size_bytes
    )
    select u.attachment_id,p_message_id,p_conversation_id,v_user,u.attachment_type,u.storage_path,
           u.original_filename,u.mime_type,u.file_size_bytes
    from public.media_uploads u
    where u.attachment_id = any(p_attachment_ids)
    on conflict(id) do nothing;

    if (select count(*) from public.message_attachments a where a.id=any(p_attachment_ids) and a.message_id=p_message_id) <> cardinality(p_attachment_ids) then
        raise exception 'Attachment registration did not complete' using errcode = 'P0001';
    end if;

    update public.media_uploads
    set upload_status='finalized', uploaded_bytes=file_size_bytes, updated_at=now(), expires_at=now()
    where attachment_id=any(p_attachment_ids);

    return next v_message;
end;
$function$;

create or replace function public.cancel_media_upload(p_operation_id uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $function$
begin
    if auth.uid() is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    update public.media_uploads
    set upload_status='cancelled', updated_at=now(), expires_at=now()
    where id=p_operation_id
      and uploader_id=auth.uid()
      and upload_status='reserved';
end;
$function$;

revoke all on function public.create_media_upload(uuid,uuid,uuid,uuid,text,text,text,bigint) from public, anon;
revoke all on function public.finalize_media_message(uuid,uuid,uuid,text,text,uuid,uuid,uuid[]) from public, anon;
revoke all on function public.cancel_media_upload(uuid) from public, anon;
grant execute on function public.create_media_upload(uuid,uuid,uuid,uuid,text,text,text,bigint) to authenticated;
grant execute on function public.finalize_media_message(uuid,uuid,uuid,text,text,uuid,uuid,uuid[]) to authenticated;
grant execute on function public.cancel_media_upload(uuid) to authenticated;

insert into storage.buckets(id,name,public,file_size_limit,allowed_mime_types)
values (
    'chat-attachments','chat-attachments',false,52428800,
    array[
        'image/jpeg','image/png','image/webp','image/gif',
        'video/mp4','video/quicktime','video/webm',
        'audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm',
        'application/pdf','text/plain','application/msword',
        'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
        'application/vnd.ms-excel',
        'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
        'application/vnd.ms-powerpoint',
        'application/vnd.openxmlformats-officedocument.presentationml.presentation',
        'application/zip'
    ]
)
on conflict(id) do nothing;

drop policy if exists "Conversation members upload attachments" on storage.objects;
drop policy if exists "Conversation members read attachments" on storage.objects;
drop policy if exists "TapChat media reservation uploads" on storage.objects;
drop policy if exists "TapChat registered media reads" on storage.objects;

create policy "TapChat media reservation uploads"
on storage.objects for insert to authenticated
with check (
    bucket_id = 'chat-attachments'
    and private.can_upload_chat_attachment_path(name)
);

create policy "TapChat registered media reads"
on storage.objects for select to authenticated
using (
    bucket_id = 'chat-attachments'
    and private.can_read_chat_attachment_path(name)
);

drop policy if exists "TapChat owners delete cancelled uploads" on storage.objects;
create policy "TapChat owners delete cancelled uploads"
on storage.objects for delete to authenticated
using (
    bucket_id = 'chat-attachments'
    and private.can_delete_chat_attachment_path(name)
);

commit;
),
    uploaded_bytes bigint not null default 0 check (uploaded_bytes between 0 and file_size_bytes),
    upload_status text not null default 'reserved' check (upload_status in ('reserved','finalized','cancelled','expired')),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    expires_at timestamptz not null default (now() + interval '24 hours'),
    constraint media_uploads_path_format check (
        storage_path ~* '^[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}\.(jpg|png|webp|gif|mp4|mov|webm|mp3|m4a|aac|ogg|wav|weba|pdf|txt|doc|docx|xls|xlsx|ppt|pptx|zip)$'
    )
);
create index if not exists media_uploads_expiry_idx
    on public.media_uploads(expires_at) where upload_status = 'reserved';
create index if not exists media_uploads_conversation_idx
    on public.media_uploads(conversation_id, created_at desc);

alter table public.message_attachments enable row level security;
alter table public.media_uploads enable row level security;
revoke all on public.message_attachments from public, anon, authenticated;
revoke all on public.media_uploads from public, anon, authenticated;
grant select on public.message_attachments to authenticated;

drop policy if exists "Active members can read message attachments" on public.message_attachments;
create policy "Active members can read message attachments"
on public.message_attachments for select to authenticated
using (
    private.is_active_conversation_member(conversation_id)
    and exists (
        select 1 from public.messages m
        where m.id = message_id
          and m.conversation_id = message_attachments.conversation_id
          and m.deleted_at is null
    )
    and not exists (
        select 1 from public.message_user_deletions d
        where d.message_id = message_attachments.message_id
          and d.user_id = (select auth.uid())
    )
);

create or replace function private.can_upload_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1
        from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status = 'reserved'
          and u.expires_at > now()
          and private.is_active_conversation_member(u.conversation_id)
    );
$function$;

create or replace function private.can_read_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1
        from public.message_attachments a
        join public.messages m on m.id = a.message_id and m.conversation_id = a.conversation_id
        where (a.storage_path = p_path or a.thumbnail_storage_path = p_path)
          and m.deleted_at is null
          and private.is_active_conversation_member(a.conversation_id)
          and not exists (
              select 1 from public.message_user_deletions d
              where d.message_id = a.message_id and d.user_id = auth.uid()
          )
    ) or exists (
        select 1 from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status in ('reserved','cancelled')
    );
$function$;
revoke all on function private.can_upload_chat_attachment_path(text) from public, anon;
revoke all on function private.can_read_chat_attachment_path(text) from public, anon;
create or replace function private.can_delete_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1 from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status = 'cancelled'
    );
$function$;
revoke all on function private.can_delete_chat_attachment_path(text) from public, anon;
grant execute on function private.can_upload_chat_attachment_path(text) to authenticated;
grant execute on function private.can_read_chat_attachment_path(text) to authenticated;
grant execute on function private.can_delete_chat_attachment_path(text) to authenticated;

create or replace function public.create_media_upload(
    p_operation_id uuid,
    p_conversation_id uuid,
    p_message_id uuid,
    p_attachment_id uuid,
    p_attachment_type text,
    p_original_filename text,
    p_mime_type text,
    p_file_size_bytes bigint
)
returns table(attachment_id uuid, storage_path text, expires_at timestamptz)
language plpgsql
security definer
set search_path = ''
as $function$
declare
    v_user uuid := auth.uid();
    v_path text;
    v_extension text;
    v_existing public.media_uploads%rowtype;
    v_expires timestamptz;
    v_mime_allowed boolean;
begin
    if v_user is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    if p_operation_id is null or p_conversation_id is null or p_message_id is null or p_attachment_id is null then
        raise exception 'Invalid media upload identifiers' using errcode = '22023';
    end if;
    if not private.is_active_conversation_member(p_conversation_id) then
        raise exception 'Conversation not found' using errcode = 'P0001';
    end if;
    if p_attachment_type not in ('IMAGE','VIDEO','AUDIO','VOICE','DOCUMENT')
       or p_file_size_bytes not between 1 and 52428800
       or p_original_filename is null
       or length(p_original_filename) not between 1 and 255
       or position('/' in p_original_filename) > 0
       or position(chr(92) in p_original_filename) > 0
       or p_original_filename ~ '[[:cntrl:]]' then
        raise exception 'Invalid attachment metadata' using errcode = '22023';
    end if;

    v_mime_allowed := case p_attachment_type
        when 'IMAGE' then p_mime_type in ('image/jpeg','image/png','image/webp','image/gif')
        when 'VIDEO' then p_mime_type in ('video/mp4','video/quicktime','video/webm')
        when 'AUDIO' then p_mime_type in ('audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm')
        when 'VOICE' then p_mime_type in ('audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm')
        when 'DOCUMENT' then p_mime_type in (
            'application/pdf','text/plain','application/msword',
            'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
            'application/vnd.ms-excel',
            'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
            'application/vnd.ms-powerpoint',
            'application/vnd.openxmlformats-officedocument.presentationml.presentation',
            'application/zip'
        )
        else false
    end;
    if not coalesce(v_mime_allowed,false) then
        raise exception 'Unsupported attachment MIME type' using errcode = '22023';
    end if;

    v_extension := case p_mime_type
        when 'image/jpeg' then 'jpg' when 'image/png' then 'png' when 'image/webp' then 'webp' when 'image/gif' then 'gif'
        when 'video/mp4' then 'mp4' when 'video/quicktime' then 'mov' when 'video/webm' then 'webm'
        when 'audio/mpeg' then 'mp3' when 'audio/mp4' then 'm4a' when 'audio/aac' then 'aac'
        when 'audio/ogg' then 'ogg' when 'audio/wav' then 'wav' when 'audio/webm' then 'weba'
        when 'application/pdf' then 'pdf' when 'text/plain' then 'txt' when 'application/msword' then 'doc'
        when 'application/vnd.openxmlformats-officedocument.wordprocessingml.document' then 'docx'
        when 'application/vnd.ms-excel' then 'xls'
        when 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet' then 'xlsx'
        when 'application/vnd.ms-powerpoint' then 'ppt'
        when 'application/vnd.openxmlformats-officedocument.presentationml.presentation' then 'pptx'
        when 'application/zip' then 'zip'
        else null end;
    if v_extension is null then raise exception 'Unsupported attachment extension' using errcode = '22023'; end if;
    v_path := p_conversation_id::text || '/' || v_user::text || '/' || p_message_id::text || '/' || p_attachment_id::text || '.' || v_extension;
    select * into v_existing from public.media_uploads u where u.id = p_operation_id for update;
    if found then
        if v_existing.uploader_id is distinct from v_user
           or v_existing.conversation_id is distinct from p_conversation_id
           or v_existing.message_id is distinct from p_message_id
           or v_existing.attachment_id is distinct from p_attachment_id
           or v_existing.attachment_type is distinct from p_attachment_type
           or v_existing.original_filename is distinct from p_original_filename
           or v_existing.mime_type is distinct from p_mime_type
           or v_existing.file_size_bytes is distinct from p_file_size_bytes
           or v_existing.storage_path is distinct from v_path
           or v_existing.upload_status not in ('reserved','finalized')
           or (v_existing.upload_status = 'reserved' and v_existing.expires_at <= now()) then
            raise exception 'Upload operation ID is expired or was reused with different metadata' using errcode = 'P0001';
        end if;
        return query select v_existing.attachment_id, v_existing.storage_path, v_existing.expires_at;
        return;
    end if;

    v_expires := now() + interval '24 hours';
    insert into public.media_uploads(
        id,uploader_id,conversation_id,message_id,attachment_id,attachment_type,
        storage_path,original_filename,mime_type,file_size_bytes,expires_at
    ) values (
        p_operation_id,v_user,p_conversation_id,p_message_id,p_attachment_id,p_attachment_type,
        v_path,p_original_filename,p_mime_type,p_file_size_bytes,v_expires
    );
    return query select p_attachment_id, v_path, v_expires;
end;
$function$;

create or replace function public.finalize_media_message(
    p_conversation_id uuid,
    p_message_id uuid,
    p_client_message_id uuid,
    p_caption text,
    p_message_type text,
    p_reply_to_message_id uuid,
    p_forwarded_from_message_id uuid,
    p_attachment_ids uuid[]
)
returns setof public.messages
language plpgsql
security definer
set search_path = ''
as $function$
declare
    v_user uuid := auth.uid();
    v_message public.messages%rowtype;
    v_count integer;
    v_expected_type text;
begin
    if v_user is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    if not private.is_active_conversation_member(p_conversation_id) then
        raise exception 'Conversation not found' using errcode = 'P0001';
    end if;
    if p_message_id is null or p_client_message_id is null
       or p_message_type not in ('image','video','audio','voice','document')
       or p_caption is null or length(p_caption) > 10000
       or p_attachment_ids is null
       or cardinality(p_attachment_ids) not between 1 and 10 then
        raise exception 'Invalid media message payload' using errcode = '22023';
    end if;
    if cardinality(p_attachment_ids) <> (select count(distinct x) from unnest(p_attachment_ids) as x) then
        raise exception 'Duplicate attachment identifiers' using errcode = '22023';
    end if;
    if p_reply_to_message_id is not null and not exists (
        select 1 from public.messages m
        where m.id=p_reply_to_message_id and m.conversation_id=p_conversation_id and m.deleted_at is null
    ) then
        raise exception 'Reply target unavailable' using errcode = '22023';
    end if;
    if p_forwarded_from_message_id is not null and not exists (
        select 1 from public.messages m
        where m.id=p_forwarded_from_message_id
          and private.is_active_conversation_member(m.conversation_id)
          and m.deleted_at is null
    ) then
        raise exception 'Forward source unavailable' using errcode = '22023';
    end if;

    v_expected_type := upper(p_message_type);
    select count(*) into v_count
    from public.media_uploads u
    where u.attachment_id = any(p_attachment_ids)
      and u.uploader_id = v_user
      and u.conversation_id = p_conversation_id
      and u.message_id = p_message_id
      and u.attachment_type = v_expected_type
      and u.upload_status in ('reserved','finalized')
      and (u.upload_status = 'finalized' or u.expires_at > now());
    if v_count <> cardinality(p_attachment_ids) then
        raise exception 'One or more attachment upload reservations are unavailable' using errcode = 'P0001';
    end if;

    if exists (
        select 1
        from public.media_uploads u
        where u.attachment_id = any(p_attachment_ids)
          and not exists (
              select 1
              from storage.objects o
              where o.bucket_id = 'chat-attachments'
                and o.name = u.storage_path
                and coalesce(nullif(o.metadata->>'size','')::bigint,-1) = u.file_size_bytes
          )
    ) then
        raise exception 'Uploaded object missing or size verification failed' using errcode = 'P0001';
    end if;

    insert into public.messages(
        id,conversation_id,sender_id,client_message_id,body,message_type,
        reply_to_id,forwarded_from_message_id,metadata
    ) values (
        p_message_id,p_conversation_id,v_user,p_client_message_id,p_caption,p_message_type,
        p_reply_to_message_id,p_forwarded_from_message_id,
        jsonb_build_object('attachment_ids',to_jsonb(p_attachment_ids))
    ) on conflict(sender_id,client_message_id) do nothing;

    select * into v_message
    from public.messages m
    where m.sender_id=v_user and m.client_message_id=p_client_message_id;
    if v_message.id is null
       or v_message.id <> p_message_id
       or v_message.conversation_id <> p_conversation_id
       or v_message.body <> p_caption
       or v_message.message_type <> p_message_type
       or v_message.reply_to_id is distinct from p_reply_to_message_id
       or v_message.forwarded_from_message_id is distinct from p_forwarded_from_message_id then
        raise exception 'Message idempotency key reused with different payload' using errcode = 'P0001';
    end if;

    insert into public.message_attachments(
        id,message_id,conversation_id,uploader_id,attachment_type,storage_path,
        original_filename,mime_type,file_size_bytes
    )
    select u.attachment_id,p_message_id,p_conversation_id,v_user,u.attachment_type,u.storage_path,
           u.original_filename,u.mime_type,u.file_size_bytes
    from public.media_uploads u
    where u.attachment_id = any(p_attachment_ids)
    on conflict(id) do nothing;

    if (select count(*) from public.message_attachments a where a.id=any(p_attachment_ids) and a.message_id=p_message_id) <> cardinality(p_attachment_ids) then
        raise exception 'Attachment registration did not complete' using errcode = 'P0001';
    end if;

    update public.media_uploads
    set upload_status='finalized', uploaded_bytes=file_size_bytes, updated_at=now(), expires_at=now()
    where attachment_id=any(p_attachment_ids);

    return next v_message;
end;
$function$;

create or replace function public.cancel_media_upload(p_operation_id uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $function$
begin
    if auth.uid() is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    update public.media_uploads
    set upload_status='cancelled', updated_at=now(), expires_at=now()
    where id=p_operation_id
      and uploader_id=auth.uid()
      and upload_status='reserved';
end;
$function$;

revoke all on function public.create_media_upload(uuid,uuid,uuid,uuid,text,text,text,bigint) from public, anon;
revoke all on function public.finalize_media_message(uuid,uuid,uuid,text,text,uuid,uuid,uuid[]) from public, anon;
revoke all on function public.cancel_media_upload(uuid) from public, anon;
grant execute on function public.create_media_upload(uuid,uuid,uuid,uuid,text,text,text,bigint) to authenticated;
grant execute on function public.finalize_media_message(uuid,uuid,uuid,text,text,uuid,uuid,uuid[]) to authenticated;
grant execute on function public.cancel_media_upload(uuid) to authenticated;

insert into storage.buckets(id,name,public,file_size_limit,allowed_mime_types)
values (
    'chat-attachments','chat-attachments',false,52428800,
    array[
        'image/jpeg','image/png','image/webp','image/gif',
        'video/mp4','video/quicktime','video/webm',
        'audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm',
        'application/pdf','text/plain','application/msword',
        'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
        'application/vnd.ms-excel',
        'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
        'application/vnd.ms-powerpoint',
        'application/vnd.openxmlformats-officedocument.presentationml.presentation',
        'application/zip'
    ]
)
on conflict(id) do nothing;

drop policy if exists "Conversation members upload attachments" on storage.objects;
drop policy if exists "Conversation members read attachments" on storage.objects;
drop policy if exists "TapChat media reservation uploads" on storage.objects;
drop policy if exists "TapChat registered media reads" on storage.objects;

create policy "TapChat media reservation uploads"
on storage.objects for insert to authenticated
with check (
    bucket_id = 'chat-attachments'
    and private.can_upload_chat_attachment_path(name)
);

create policy "TapChat registered media reads"
on storage.objects for select to authenticated
using (
    bucket_id = 'chat-attachments'
    and private.can_read_chat_attachment_path(name)
);

drop policy if exists "TapChat owners delete cancelled uploads" on storage.objects;
create policy "TapChat owners delete cancelled uploads"
on storage.objects for delete to authenticated
using (
    bucket_id = 'chat-attachments'
    and private.can_delete_chat_attachment_path(name)
);

commit;

    ),
    constraint message_attachments_thumbnail_path_format check (
        thumbnail_storage_path is null
        or thumbnail_storage_path ~* '^[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}\.(jpg|png|webp|gif)$'
    )
);

create index if not exists message_attachments_message_created_idx
    on public.message_attachments(message_id, created_at, id);
create index if not exists message_attachments_conversation_created_idx
    on public.message_attachments(conversation_id, created_at desc);
create index if not exists message_attachments_uploader_idx
    on public.message_attachments(uploader_id, created_at desc);

create table if not exists public.media_uploads (
    id uuid primary key,
    uploader_id uuid not null references auth.users(id) on delete cascade,
    conversation_id uuid not null references public.conversations(id) on delete cascade,
    message_id uuid not null,
    attachment_id uuid not null unique,
    attachment_type text not null check (attachment_type in ('IMAGE','VIDEO','AUDIO','VOICE','DOCUMENT')),
    storage_path text not null unique,
    original_filename text not null check (
        length(original_filename) between 1 and 255
        and position('/' in original_filename) = 0
        and position(chr(92) in original_filename) = 0
        and original_filename !~ '[[:cntrl:]]'
    ),
    mime_type text not null,
    file_size_bytes bigint not null check (file_size_bytes between 1 and 52428800),
    uploaded_bytes bigint not null default 0 check (uploaded_bytes between 0 and file_size_bytes),
    upload_status text not null default 'reserved' check (upload_status in ('reserved','finalized','cancelled','expired')),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    expires_at timestamptz not null default (now() + interval '24 hours'),
    constraint media_uploads_path_format check (
        storage_path ~* '^[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}\.(jpg|png|webp|gif|mp4|mov|webm|mp3|m4a|aac|ogg|wav|weba|pdf|txt|doc|docx|xls|xlsx|ppt|pptx|zip)$'
    )
);
create index if not exists media_uploads_expiry_idx
    on public.media_uploads(expires_at) where upload_status = 'reserved';
create index if not exists media_uploads_conversation_idx
    on public.media_uploads(conversation_id, created_at desc);

alter table public.message_attachments enable row level security;
alter table public.media_uploads enable row level security;
revoke all on public.message_attachments from public, anon, authenticated;
revoke all on public.media_uploads from public, anon, authenticated;
grant select on public.message_attachments to authenticated;

drop policy if exists "Active members can read message attachments" on public.message_attachments;
create policy "Active members can read message attachments"
on public.message_attachments for select to authenticated
using (
    private.is_active_conversation_member(conversation_id)
    and exists (
        select 1 from public.messages m
        where m.id = message_id
          and m.conversation_id = message_attachments.conversation_id
          and m.deleted_at is null
    )
    and not exists (
        select 1 from public.message_user_deletions d
        where d.message_id = message_attachments.message_id
          and d.user_id = (select auth.uid())
    )
);

create or replace function private.can_upload_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1
        from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status = 'reserved'
          and u.expires_at > now()
          and private.is_active_conversation_member(u.conversation_id)
    );
$function$;

create or replace function private.can_read_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1
        from public.message_attachments a
        join public.messages m on m.id = a.message_id and m.conversation_id = a.conversation_id
        where (a.storage_path = p_path or a.thumbnail_storage_path = p_path)
          and m.deleted_at is null
          and private.is_active_conversation_member(a.conversation_id)
          and not exists (
              select 1 from public.message_user_deletions d
              where d.message_id = a.message_id and d.user_id = auth.uid()
          )
    ) or exists (
        select 1 from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status in ('reserved','cancelled')
    );
$function$;
revoke all on function private.can_upload_chat_attachment_path(text) from public, anon;
revoke all on function private.can_read_chat_attachment_path(text) from public, anon;
create or replace function private.can_delete_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1 from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status = 'cancelled'
    );
$function$;
revoke all on function private.can_delete_chat_attachment_path(text) from public, anon;
grant execute on function private.can_upload_chat_attachment_path(text) to authenticated;
grant execute on function private.can_read_chat_attachment_path(text) to authenticated;
grant execute on function private.can_delete_chat_attachment_path(text) to authenticated;

create or replace function public.create_media_upload(
    p_operation_id uuid,
    p_conversation_id uuid,
    p_message_id uuid,
    p_attachment_id uuid,
    p_attachment_type text,
    p_original_filename text,
    p_mime_type text,
    p_file_size_bytes bigint
)
returns table(attachment_id uuid, storage_path text, expires_at timestamptz)
language plpgsql
security definer
set search_path = ''
as $function$
declare
    v_user uuid := auth.uid();
    v_path text;
    v_existing public.media_uploads%rowtype;
    v_expires timestamptz;
    v_mime_allowed boolean;
begin
    if v_user is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    if p_operation_id is null or p_conversation_id is null or p_message_id is null or p_attachment_id is null then
        raise exception 'Invalid media upload identifiers' using errcode = '22023';
    end if;
    if not private.is_active_conversation_member(p_conversation_id) then
        raise exception 'Conversation not found' using errcode = 'P0001';
    end if;
    if p_attachment_type not in ('IMAGE','VIDEO','AUDIO','VOICE','DOCUMENT')
       or p_file_size_bytes not between 1 and 52428800
       or p_original_filename is null
       or length(p_original_filename) not between 1 and 255
       or position('/' in p_original_filename) > 0
       or position(chr(92) in p_original_filename) > 0
       or p_original_filename ~ '[[:cntrl:]]' then
        raise exception 'Invalid attachment metadata' using errcode = '22023';
    end if;

    v_mime_allowed := case p_attachment_type
        when 'IMAGE' then p_mime_type in ('image/jpeg','image/png','image/webp','image/gif')
        when 'VIDEO' then p_mime_type in ('video/mp4','video/quicktime','video/webm')
        when 'AUDIO' then p_mime_type in ('audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm')
        when 'VOICE' then p_mime_type in ('audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm')
        when 'DOCUMENT' then p_mime_type in (
            'application/pdf','text/plain','application/msword',
            'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
            'application/vnd.ms-excel',
            'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
            'application/vnd.ms-powerpoint',
            'application/vnd.openxmlformats-officedocument.presentationml.presentation',
            'application/zip'
        )
        else false
    end;
    if not coalesce(v_mime_allowed,false) then
        raise exception 'Unsupported attachment MIME type' using errcode = '22023';
    end if;

    v_path := p_conversation_id::text || '/' || v_user::text || '/' || p_message_id::text || '/' || p_attachment_id::text;
    select * into v_existing from public.media_uploads u where u.id = p_operation_id for update;
    if found then
        if v_existing.uploader_id is distinct from v_user
           or v_existing.conversation_id is distinct from p_conversation_id
           or v_existing.message_id is distinct from p_message_id
           or v_existing.attachment_id is distinct from p_attachment_id
           or v_existing.attachment_type is distinct from p_attachment_type
           or v_existing.original_filename is distinct from p_original_filename
           or v_existing.mime_type is distinct from p_mime_type
           or v_existing.file_size_bytes is distinct from p_file_size_bytes
           or v_existing.storage_path is distinct from v_path
           or v_existing.upload_status not in ('reserved','finalized')
           or (v_existing.upload_status = 'reserved' and v_existing.expires_at <= now()) then
            raise exception 'Upload operation ID is expired or was reused with different metadata' using errcode = 'P0001';
        end if;
        return query select v_existing.attachment_id, v_existing.storage_path, v_existing.expires_at;
        return;
    end if;

    v_expires := now() + interval '24 hours';
    insert into public.media_uploads(
        id,uploader_id,conversation_id,message_id,attachment_id,attachment_type,
        storage_path,original_filename,mime_type,file_size_bytes,expires_at
    ) values (
        p_operation_id,v_user,p_conversation_id,p_message_id,p_attachment_id,p_attachment_type,
        v_path,p_original_filename,p_mime_type,p_file_size_bytes,v_expires
    );
    return query select p_attachment_id, v_path, v_expires;
end;
$function$;

create or replace function public.finalize_media_message(
    p_conversation_id uuid,
    p_message_id uuid,
    p_client_message_id uuid,
    p_caption text,
    p_message_type text,
    p_reply_to_message_id uuid,
    p_forwarded_from_message_id uuid,
    p_attachment_ids uuid[]
)
returns setof public.messages
language plpgsql
security definer
set search_path = ''
as $function$
declare
    v_user uuid := auth.uid();
    v_message public.messages%rowtype;
    v_count integer;
    v_expected_type text;
begin
    if v_user is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    if not private.is_active_conversation_member(p_conversation_id) then
        raise exception 'Conversation not found' using errcode = 'P0001';
    end if;
    if p_message_id is null or p_client_message_id is null
       or p_message_type not in ('image','video','audio','voice','document')
       or p_caption is null or length(p_caption) > 10000
       or p_attachment_ids is null
       or cardinality(p_attachment_ids) not between 1 and 10 then
        raise exception 'Invalid media message payload' using errcode = '22023';
    end if;
    if cardinality(p_attachment_ids) <> (select count(distinct x) from unnest(p_attachment_ids) as x) then
        raise exception 'Duplicate attachment identifiers' using errcode = '22023';
    end if;
    if p_reply_to_message_id is not null and not exists (
        select 1 from public.messages m
        where m.id=p_reply_to_message_id and m.conversation_id=p_conversation_id and m.deleted_at is null
    ) then
        raise exception 'Reply target unavailable' using errcode = '22023';
    end if;
    if p_forwarded_from_message_id is not null and not exists (
        select 1 from public.messages m
        where m.id=p_forwarded_from_message_id
          and private.is_active_conversation_member(m.conversation_id)
          and m.deleted_at is null
    ) then
        raise exception 'Forward source unavailable' using errcode = '22023';
    end if;

    v_expected_type := upper(p_message_type);
    select count(*) into v_count
    from public.media_uploads u
    where u.attachment_id = any(p_attachment_ids)
      and u.uploader_id = v_user
      and u.conversation_id = p_conversation_id
      and u.message_id = p_message_id
      and u.attachment_type = v_expected_type
      and u.upload_status in ('reserved','finalized')
      and (u.upload_status = 'finalized' or u.expires_at > now());
    if v_count <> cardinality(p_attachment_ids) then
        raise exception 'One or more attachment upload reservations are unavailable' using errcode = 'P0001';
    end if;

    if exists (
        select 1
        from public.media_uploads u
        where u.attachment_id = any(p_attachment_ids)
          and not exists (
              select 1
              from storage.objects o
              where o.bucket_id = 'chat-attachments'
                and o.name = u.storage_path
                and coalesce(nullif(o.metadata->>'size','')::bigint,-1) = u.file_size_bytes
          )
    ) then
        raise exception 'Uploaded object missing or size verification failed' using errcode = 'P0001';
    end if;

    insert into public.messages(
        id,conversation_id,sender_id,client_message_id,body,message_type,
        reply_to_id,forwarded_from_message_id,metadata
    ) values (
        p_message_id,p_conversation_id,v_user,p_client_message_id,p_caption,p_message_type,
        p_reply_to_message_id,p_forwarded_from_message_id,
        jsonb_build_object('attachment_ids',to_jsonb(p_attachment_ids))
    ) on conflict(sender_id,client_message_id) do nothing;

    select * into v_message
    from public.messages m
    where m.sender_id=v_user and m.client_message_id=p_client_message_id;
    if v_message.id is null
       or v_message.id <> p_message_id
       or v_message.conversation_id <> p_conversation_id
       or v_message.body <> p_caption
       or v_message.message_type <> p_message_type
       or v_message.reply_to_id is distinct from p_reply_to_message_id
       or v_message.forwarded_from_message_id is distinct from p_forwarded_from_message_id then
        raise exception 'Message idempotency key reused with different payload' using errcode = 'P0001';
    end if;

    insert into public.message_attachments(
        id,message_id,conversation_id,uploader_id,attachment_type,storage_path,
        original_filename,mime_type,file_size_bytes
    )
    select u.attachment_id,p_message_id,p_conversation_id,v_user,u.attachment_type,u.storage_path,
           u.original_filename,u.mime_type,u.file_size_bytes
    from public.media_uploads u
    where u.attachment_id = any(p_attachment_ids)
    on conflict(id) do nothing;

    if (select count(*) from public.message_attachments a where a.id=any(p_attachment_ids) and a.message_id=p_message_id) <> cardinality(p_attachment_ids) then
        raise exception 'Attachment registration did not complete' using errcode = 'P0001';
    end if;

    update public.media_uploads
    set upload_status='finalized', uploaded_bytes=file_size_bytes, updated_at=now(), expires_at=now()
    where attachment_id=any(p_attachment_ids);

    return next v_message;
end;
$function$;

create or replace function public.cancel_media_upload(p_operation_id uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $function$
begin
    if auth.uid() is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    update public.media_uploads
    set upload_status='cancelled', updated_at=now(), expires_at=now()
    where id=p_operation_id
      and uploader_id=auth.uid()
      and upload_status='reserved';
end;
$function$;

revoke all on function public.create_media_upload(uuid,uuid,uuid,uuid,text,text,text,bigint) from public, anon;
revoke all on function public.finalize_media_message(uuid,uuid,uuid,text,text,uuid,uuid,uuid[]) from public, anon;
revoke all on function public.cancel_media_upload(uuid) from public, anon;
grant execute on function public.create_media_upload(uuid,uuid,uuid,uuid,text,text,text,bigint) to authenticated;
grant execute on function public.finalize_media_message(uuid,uuid,uuid,text,text,uuid,uuid,uuid[]) to authenticated;
grant execute on function public.cancel_media_upload(uuid) to authenticated;

insert into storage.buckets(id,name,public,file_size_limit,allowed_mime_types)
values (
    'chat-attachments','chat-attachments',false,52428800,
    array[
        'image/jpeg','image/png','image/webp','image/gif',
        'video/mp4','video/quicktime','video/webm',
        'audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm',
        'application/pdf','text/plain','application/msword',
        'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
        'application/vnd.ms-excel',
        'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
        'application/vnd.ms-powerpoint',
        'application/vnd.openxmlformats-officedocument.presentationml.presentation',
        'application/zip'
    ]
)
on conflict(id) do nothing;

drop policy if exists "Conversation members upload attachments" on storage.objects;
drop policy if exists "Conversation members read attachments" on storage.objects;
drop policy if exists "TapChat media reservation uploads" on storage.objects;
drop policy if exists "TapChat registered media reads" on storage.objects;

create policy "TapChat media reservation uploads"
on storage.objects for insert to authenticated
with check (
    bucket_id = 'chat-attachments'
    and private.can_upload_chat_attachment_path(name)
);

create policy "TapChat registered media reads"
on storage.objects for select to authenticated
using (
    bucket_id = 'chat-attachments'
    and private.can_read_chat_attachment_path(name)
);

drop policy if exists "TapChat owners delete cancelled uploads" on storage.objects;
create policy "TapChat owners delete cancelled uploads"
on storage.objects for delete to authenticated
using (
    bucket_id = 'chat-attachments'
    and private.can_delete_chat_attachment_path(name)
);

commit;

    )
);

create index if not exists message_attachments_message_created_idx
    on public.message_attachments(message_id, created_at, id);
create index if not exists message_attachments_conversation_created_idx
    on public.message_attachments(conversation_id, created_at desc);
create index if not exists message_attachments_uploader_idx
    on public.message_attachments(uploader_id, created_at desc);

create table if not exists public.media_uploads (
    id uuid primary key,
    uploader_id uuid not null references auth.users(id) on delete cascade,
    conversation_id uuid not null references public.conversations(id) on delete cascade,
    message_id uuid not null,
    attachment_id uuid not null unique,
    attachment_type text not null check (attachment_type in ('IMAGE','VIDEO','AUDIO','VOICE','DOCUMENT')),
    storage_path text not null unique,
    original_filename text not null check (
        length(original_filename) between 1 and 255
        and position('/' in original_filename) = 0
        and position(chr(92) in original_filename) = 0
        and original_filename !~ '[[:cntrl:]]'
    ),
    mime_type text not null,
    file_size_bytes bigint not null check (file_size_bytes between 1 and 52428800),
    uploaded_bytes bigint not null default 0 check (uploaded_bytes between 0 and file_size_bytes),
    upload_status text not null default 'reserved' check (upload_status in ('reserved','finalized','cancelled','expired')),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    expires_at timestamptz not null default (now() + interval '24 hours'),
    constraint media_uploads_path_format check (
        storage_path ~* '^[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}\.(jpg|png|webp|gif|mp4|mov|webm|mp3|m4a|aac|ogg|wav|weba|pdf|txt|doc|docx|xls|xlsx|ppt|pptx|zip)$'
    )
);
create index if not exists media_uploads_expiry_idx
    on public.media_uploads(expires_at) where upload_status = 'reserved';
create index if not exists media_uploads_conversation_idx
    on public.media_uploads(conversation_id, created_at desc);

alter table public.message_attachments enable row level security;
alter table public.media_uploads enable row level security;
revoke all on public.message_attachments from public, anon, authenticated;
revoke all on public.media_uploads from public, anon, authenticated;
grant select on public.message_attachments to authenticated;

drop policy if exists "Active members can read message attachments" on public.message_attachments;
create policy "Active members can read message attachments"
on public.message_attachments for select to authenticated
using (
    private.is_active_conversation_member(conversation_id)
    and exists (
        select 1 from public.messages m
        where m.id = message_id
          and m.conversation_id = message_attachments.conversation_id
          and m.deleted_at is null
    )
    and not exists (
        select 1 from public.message_user_deletions d
        where d.message_id = message_attachments.message_id
          and d.user_id = (select auth.uid())
    )
);

create or replace function private.can_upload_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1
        from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status = 'reserved'
          and u.expires_at > now()
          and private.is_active_conversation_member(u.conversation_id)
    );
$function$;

create or replace function private.can_read_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1
        from public.message_attachments a
        join public.messages m on m.id = a.message_id and m.conversation_id = a.conversation_id
        where (a.storage_path = p_path or a.thumbnail_storage_path = p_path)
          and m.deleted_at is null
          and private.is_active_conversation_member(a.conversation_id)
          and not exists (
              select 1 from public.message_user_deletions d
              where d.message_id = a.message_id and d.user_id = auth.uid()
          )
    ) or exists (
        select 1 from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status in ('reserved','cancelled')
    );
$function$;
revoke all on function private.can_upload_chat_attachment_path(text) from public, anon;
revoke all on function private.can_read_chat_attachment_path(text) from public, anon;
create or replace function private.can_delete_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1 from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status = 'cancelled'
    );
$function$;
revoke all on function private.can_delete_chat_attachment_path(text) from public, anon;
grant execute on function private.can_upload_chat_attachment_path(text) to authenticated;
grant execute on function private.can_read_chat_attachment_path(text) to authenticated;
grant execute on function private.can_delete_chat_attachment_path(text) to authenticated;

create or replace function public.create_media_upload(
    p_operation_id uuid,
    p_conversation_id uuid,
    p_message_id uuid,
    p_attachment_id uuid,
    p_attachment_type text,
    p_original_filename text,
    p_mime_type text,
    p_file_size_bytes bigint
)
returns table(attachment_id uuid, storage_path text, expires_at timestamptz)
language plpgsql
security definer
set search_path = ''
as $function$
declare
    v_user uuid := auth.uid();
    v_path text;
    v_existing public.media_uploads%rowtype;
    v_expires timestamptz;
    v_mime_allowed boolean;
begin
    if v_user is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    if p_operation_id is null or p_conversation_id is null or p_message_id is null or p_attachment_id is null then
        raise exception 'Invalid media upload identifiers' using errcode = '22023';
    end if;
    if not private.is_active_conversation_member(p_conversation_id) then
        raise exception 'Conversation not found' using errcode = 'P0001';
    end if;
    if p_attachment_type not in ('IMAGE','VIDEO','AUDIO','VOICE','DOCUMENT')
       or p_file_size_bytes not between 1 and 52428800
       or p_original_filename is null
       or length(p_original_filename) not between 1 and 255
       or position('/' in p_original_filename) > 0
       or position(chr(92) in p_original_filename) > 0
       or p_original_filename ~ '[[:cntrl:]]' then
        raise exception 'Invalid attachment metadata' using errcode = '22023';
    end if;

    v_mime_allowed := case p_attachment_type
        when 'IMAGE' then p_mime_type in ('image/jpeg','image/png','image/webp','image/gif')
        when 'VIDEO' then p_mime_type in ('video/mp4','video/quicktime','video/webm')
        when 'AUDIO' then p_mime_type in ('audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm')
        when 'VOICE' then p_mime_type in ('audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm')
        when 'DOCUMENT' then p_mime_type in (
            'application/pdf','text/plain','application/msword',
            'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
            'application/vnd.ms-excel',
            'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
            'application/vnd.ms-powerpoint',
            'application/vnd.openxmlformats-officedocument.presentationml.presentation',
            'application/zip'
        )
        else false
    end;
    if not coalesce(v_mime_allowed,false) then
        raise exception 'Unsupported attachment MIME type' using errcode = '22023';
    end if;

    v_path := p_conversation_id::text || '/' || v_user::text || '/' || p_message_id::text || '/' || p_attachment_id::text;
    select * into v_existing from public.media_uploads u where u.id = p_operation_id for update;
    if found then
        if v_existing.uploader_id is distinct from v_user
           or v_existing.conversation_id is distinct from p_conversation_id
           or v_existing.message_id is distinct from p_message_id
           or v_existing.attachment_id is distinct from p_attachment_id
           or v_existing.attachment_type is distinct from p_attachment_type
           or v_existing.original_filename is distinct from p_original_filename
           or v_existing.mime_type is distinct from p_mime_type
           or v_existing.file_size_bytes is distinct from p_file_size_bytes
           or v_existing.storage_path is distinct from v_path
           or v_existing.upload_status not in ('reserved','finalized')
           or (v_existing.upload_status = 'reserved' and v_existing.expires_at <= now()) then
            raise exception 'Upload operation ID is expired or was reused with different metadata' using errcode = 'P0001';
        end if;
        return query select v_existing.attachment_id, v_existing.storage_path, v_existing.expires_at;
        return;
    end if;

    v_expires := now() + interval '24 hours';
    insert into public.media_uploads(
        id,uploader_id,conversation_id,message_id,attachment_id,attachment_type,
        storage_path,original_filename,mime_type,file_size_bytes,expires_at
    ) values (
        p_operation_id,v_user,p_conversation_id,p_message_id,p_attachment_id,p_attachment_type,
        v_path,p_original_filename,p_mime_type,p_file_size_bytes,v_expires
    );
    return query select p_attachment_id, v_path, v_expires;
end;
$function$;

create or replace function public.finalize_media_message(
    p_conversation_id uuid,
    p_message_id uuid,
    p_client_message_id uuid,
    p_caption text,
    p_message_type text,
    p_reply_to_message_id uuid,
    p_forwarded_from_message_id uuid,
    p_attachment_ids uuid[]
)
returns setof public.messages
language plpgsql
security definer
set search_path = ''
as $function$
declare
    v_user uuid := auth.uid();
    v_message public.messages%rowtype;
    v_count integer;
    v_expected_type text;
begin
    if v_user is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    if not private.is_active_conversation_member(p_conversation_id) then
        raise exception 'Conversation not found' using errcode = 'P0001';
    end if;
    if p_message_id is null or p_client_message_id is null
       or p_message_type not in ('image','video','audio','voice','document')
       or p_caption is null or length(p_caption) > 10000
       or p_attachment_ids is null
       or cardinality(p_attachment_ids) not between 1 and 10 then
        raise exception 'Invalid media message payload' using errcode = '22023';
    end if;
    if cardinality(p_attachment_ids) <> (select count(distinct x) from unnest(p_attachment_ids) as x) then
        raise exception 'Duplicate attachment identifiers' using errcode = '22023';
    end if;
    if p_reply_to_message_id is not null and not exists (
        select 1 from public.messages m
        where m.id=p_reply_to_message_id and m.conversation_id=p_conversation_id and m.deleted_at is null
    ) then
        raise exception 'Reply target unavailable' using errcode = '22023';
    end if;
    if p_forwarded_from_message_id is not null and not exists (
        select 1 from public.messages m
        where m.id=p_forwarded_from_message_id
          and private.is_active_conversation_member(m.conversation_id)
          and m.deleted_at is null
    ) then
        raise exception 'Forward source unavailable' using errcode = '22023';
    end if;

    v_expected_type := upper(p_message_type);
    select count(*) into v_count
    from public.media_uploads u
    where u.attachment_id = any(p_attachment_ids)
      and u.uploader_id = v_user
      and u.conversation_id = p_conversation_id
      and u.message_id = p_message_id
      and u.attachment_type = v_expected_type
      and u.upload_status in ('reserved','finalized')
      and (u.upload_status = 'finalized' or u.expires_at > now());
    if v_count <> cardinality(p_attachment_ids) then
        raise exception 'One or more attachment upload reservations are unavailable' using errcode = 'P0001';
    end if;

    if exists (
        select 1
        from public.media_uploads u
        where u.attachment_id = any(p_attachment_ids)
          and not exists (
              select 1
              from storage.objects o
              where o.bucket_id = 'chat-attachments'
                and o.name = u.storage_path
                and coalesce(nullif(o.metadata->>'size','')::bigint,-1) = u.file_size_bytes
          )
    ) then
        raise exception 'Uploaded object missing or size verification failed' using errcode = 'P0001';
    end if;

    insert into public.messages(
        id,conversation_id,sender_id,client_message_id,body,message_type,
        reply_to_id,forwarded_from_message_id,metadata
    ) values (
        p_message_id,p_conversation_id,v_user,p_client_message_id,p_caption,p_message_type,
        p_reply_to_message_id,p_forwarded_from_message_id,
        jsonb_build_object('attachment_ids',to_jsonb(p_attachment_ids))
    ) on conflict(sender_id,client_message_id) do nothing;

    select * into v_message
    from public.messages m
    where m.sender_id=v_user and m.client_message_id=p_client_message_id;
    if v_message.id is null
       or v_message.id <> p_message_id
       or v_message.conversation_id <> p_conversation_id
       or v_message.body <> p_caption
       or v_message.message_type <> p_message_type
       or v_message.reply_to_id is distinct from p_reply_to_message_id
       or v_message.forwarded_from_message_id is distinct from p_forwarded_from_message_id then
        raise exception 'Message idempotency key reused with different payload' using errcode = 'P0001';
    end if;

    insert into public.message_attachments(
        id,message_id,conversation_id,uploader_id,attachment_type,storage_path,
        original_filename,mime_type,file_size_bytes
    )
    select u.attachment_id,p_message_id,p_conversation_id,v_user,u.attachment_type,u.storage_path,
           u.original_filename,u.mime_type,u.file_size_bytes
    from public.media_uploads u
    where u.attachment_id = any(p_attachment_ids)
    on conflict(id) do nothing;

    if (select count(*) from public.message_attachments a where a.id=any(p_attachment_ids) and a.message_id=p_message_id) <> cardinality(p_attachment_ids) then
        raise exception 'Attachment registration did not complete' using errcode = 'P0001';
    end if;

    update public.media_uploads
    set upload_status='finalized', uploaded_bytes=file_size_bytes, updated_at=now(), expires_at=now()
    where attachment_id=any(p_attachment_ids);

    return next v_message;
end;
$function$;

create or replace function public.cancel_media_upload(p_operation_id uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $function$
begin
    if auth.uid() is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    update public.media_uploads
    set upload_status='cancelled', updated_at=now(), expires_at=now()
    where id=p_operation_id
      and uploader_id=auth.uid()
      and upload_status='reserved';
end;
$function$;

revoke all on function public.create_media_upload(uuid,uuid,uuid,uuid,text,text,text,bigint) from public, anon;
revoke all on function public.finalize_media_message(uuid,uuid,uuid,text,text,uuid,uuid,uuid[]) from public, anon;
revoke all on function public.cancel_media_upload(uuid) from public, anon;
grant execute on function public.create_media_upload(uuid,uuid,uuid,uuid,text,text,text,bigint) to authenticated;
grant execute on function public.finalize_media_message(uuid,uuid,uuid,text,text,uuid,uuid,uuid[]) to authenticated;
grant execute on function public.cancel_media_upload(uuid) to authenticated;

insert into storage.buckets(id,name,public,file_size_limit,allowed_mime_types)
values (
    'chat-attachments','chat-attachments',false,52428800,
    array[
        'image/jpeg','image/png','image/webp','image/gif',
        'video/mp4','video/quicktime','video/webm',
        'audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm',
        'application/pdf','text/plain','application/msword',
        'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
        'application/vnd.ms-excel',
        'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
        'application/vnd.ms-powerpoint',
        'application/vnd.openxmlformats-officedocument.presentationml.presentation',
        'application/zip'
    ]
)
on conflict(id) do nothing;

drop policy if exists "Conversation members upload attachments" on storage.objects;
drop policy if exists "Conversation members read attachments" on storage.objects;
drop policy if exists "TapChat media reservation uploads" on storage.objects;
drop policy if exists "TapChat registered media reads" on storage.objects;

create policy "TapChat media reservation uploads"
on storage.objects for insert to authenticated
with check (
    bucket_id = 'chat-attachments'
    and private.can_upload_chat_attachment_path(name)
);

create policy "TapChat registered media reads"
on storage.objects for select to authenticated
using (
    bucket_id = 'chat-attachments'
    and private.can_read_chat_attachment_path(name)
);

drop policy if exists "TapChat owners delete cancelled uploads" on storage.objects;
create policy "TapChat owners delete cancelled uploads"
on storage.objects for delete to authenticated
using (
    bucket_id = 'chat-attachments'
    and private.can_delete_chat_attachment_path(name)
);

commit;

    ),
    constraint message_attachments_thumbnail_path_format check (
        thumbnail_storage_path is null
        or thumbnail_storage_path ~* '^[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}\.(jpg|png|webp|gif)$'
    )
);

create index if not exists message_attachments_message_created_idx
    on public.message_attachments(message_id, created_at, id);
create index if not exists message_attachments_conversation_created_idx
    on public.message_attachments(conversation_id, created_at desc);
create index if not exists message_attachments_uploader_idx
    on public.message_attachments(uploader_id, created_at desc);

create table if not exists public.media_uploads (
    id uuid primary key,
    uploader_id uuid not null references auth.users(id) on delete cascade,
    conversation_id uuid not null references public.conversations(id) on delete cascade,
    message_id uuid not null,
    attachment_id uuid not null unique,
    attachment_type text not null check (attachment_type in ('IMAGE','VIDEO','AUDIO','VOICE','DOCUMENT')),
    storage_path text not null unique,
    original_filename text not null check (
        length(original_filename) between 1 and 255
        and position('/' in original_filename) = 0
        and position(chr(92) in original_filename) = 0
        and original_filename !~ '[[:cntrl:]]'
    ),
    mime_type text not null,
    file_size_bytes bigint not null check (file_size_bytes between 1 and 52428800),
    uploaded_bytes bigint not null default 0 check (uploaded_bytes between 0 and file_size_bytes),
    upload_status text not null default 'reserved' check (upload_status in ('reserved','finalized','cancelled','expired')),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    expires_at timestamptz not null default (now() + interval '24 hours'),
    constraint media_uploads_path_format check (
        storage_path ~* '^[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}\.(jpg|png|webp|gif|mp4|mov|webm|mp3|m4a|aac|ogg|wav|weba|pdf|txt|doc|docx|xls|xlsx|ppt|pptx|zip)$'
    )
);
create index if not exists media_uploads_expiry_idx
    on public.media_uploads(expires_at) where upload_status = 'reserved';
create index if not exists media_uploads_conversation_idx
    on public.media_uploads(conversation_id, created_at desc);

alter table public.message_attachments enable row level security;
alter table public.media_uploads enable row level security;
revoke all on public.message_attachments from public, anon, authenticated;
revoke all on public.media_uploads from public, anon, authenticated;
grant select on public.message_attachments to authenticated;

drop policy if exists "Active members can read message attachments" on public.message_attachments;
create policy "Active members can read message attachments"
on public.message_attachments for select to authenticated
using (
    private.is_active_conversation_member(conversation_id)
    and exists (
        select 1 from public.messages m
        where m.id = message_id
          and m.conversation_id = message_attachments.conversation_id
          and m.deleted_at is null
    )
    and not exists (
        select 1 from public.message_user_deletions d
        where d.message_id = message_attachments.message_id
          and d.user_id = (select auth.uid())
    )
);

create or replace function private.can_upload_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1
        from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status = 'reserved'
          and u.expires_at > now()
          and private.is_active_conversation_member(u.conversation_id)
    );
$function$;

create or replace function private.can_read_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1
        from public.message_attachments a
        join public.messages m on m.id = a.message_id and m.conversation_id = a.conversation_id
        where (a.storage_path = p_path or a.thumbnail_storage_path = p_path)
          and m.deleted_at is null
          and private.is_active_conversation_member(a.conversation_id)
          and not exists (
              select 1 from public.message_user_deletions d
              where d.message_id = a.message_id and d.user_id = auth.uid()
          )
    ) or exists (
        select 1 from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status in ('reserved','cancelled')
    );
$function$;
revoke all on function private.can_upload_chat_attachment_path(text) from public, anon;
revoke all on function private.can_read_chat_attachment_path(text) from public, anon;
create or replace function private.can_delete_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1 from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status = 'cancelled'
    );
$function$;
revoke all on function private.can_delete_chat_attachment_path(text) from public, anon;
grant execute on function private.can_upload_chat_attachment_path(text) to authenticated;
grant execute on function private.can_read_chat_attachment_path(text) to authenticated;
grant execute on function private.can_delete_chat_attachment_path(text) to authenticated;

create or replace function public.create_media_upload(
    p_operation_id uuid,
    p_conversation_id uuid,
    p_message_id uuid,
    p_attachment_id uuid,
    p_attachment_type text,
    p_original_filename text,
    p_mime_type text,
    p_file_size_bytes bigint
)
returns table(attachment_id uuid, storage_path text, expires_at timestamptz)
language plpgsql
security definer
set search_path = ''
as $function$
declare
    v_user uuid := auth.uid();
    v_path text;
    v_existing public.media_uploads%rowtype;
    v_expires timestamptz;
    v_mime_allowed boolean;
begin
    if v_user is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    if p_operation_id is null or p_conversation_id is null or p_message_id is null or p_attachment_id is null then
        raise exception 'Invalid media upload identifiers' using errcode = '22023';
    end if;
    if not private.is_active_conversation_member(p_conversation_id) then
        raise exception 'Conversation not found' using errcode = 'P0001';
    end if;
    if p_attachment_type not in ('IMAGE','VIDEO','AUDIO','VOICE','DOCUMENT')
       or p_file_size_bytes not between 1 and 52428800
       or p_original_filename is null
       or length(p_original_filename) not between 1 and 255
       or position('/' in p_original_filename) > 0
       or position(chr(92) in p_original_filename) > 0
       or p_original_filename ~ '[[:cntrl:]]' then
        raise exception 'Invalid attachment metadata' using errcode = '22023';
    end if;

    v_mime_allowed := case p_attachment_type
        when 'IMAGE' then p_mime_type in ('image/jpeg','image/png','image/webp','image/gif')
        when 'VIDEO' then p_mime_type in ('video/mp4','video/quicktime','video/webm')
        when 'AUDIO' then p_mime_type in ('audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm')
        when 'VOICE' then p_mime_type in ('audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm')
        when 'DOCUMENT' then p_mime_type in (
            'application/pdf','text/plain','application/msword',
            'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
            'application/vnd.ms-excel',
            'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
            'application/vnd.ms-powerpoint',
            'application/vnd.openxmlformats-officedocument.presentationml.presentation',
            'application/zip'
        )
        else false
    end;
    if not coalesce(v_mime_allowed,false) then
        raise exception 'Unsupported attachment MIME type' using errcode = '22023';
    end if;

    v_path := p_conversation_id::text || '/' || v_user::text || '/' || p_message_id::text || '/' || p_attachment_id::text;
    select * into v_existing from public.media_uploads u where u.id = p_operation_id for update;
    if found then
        if v_existing.uploader_id is distinct from v_user
           or v_existing.conversation_id is distinct from p_conversation_id
           or v_existing.message_id is distinct from p_message_id
           or v_existing.attachment_id is distinct from p_attachment_id
           or v_existing.attachment_type is distinct from p_attachment_type
           or v_existing.original_filename is distinct from p_original_filename
           or v_existing.mime_type is distinct from p_mime_type
           or v_existing.file_size_bytes is distinct from p_file_size_bytes
           or v_existing.storage_path is distinct from v_path
           or v_existing.upload_status not in ('reserved','finalized')
           or (v_existing.upload_status = 'reserved' and v_existing.expires_at <= now()) then
            raise exception 'Upload operation ID is expired or was reused with different metadata' using errcode = 'P0001';
        end if;
        return query select v_existing.attachment_id, v_existing.storage_path, v_existing.expires_at;
        return;
    end if;

    v_expires := now() + interval '24 hours';
    insert into public.media_uploads(
        id,uploader_id,conversation_id,message_id,attachment_id,attachment_type,
        storage_path,original_filename,mime_type,file_size_bytes,expires_at
    ) values (
        p_operation_id,v_user,p_conversation_id,p_message_id,p_attachment_id,p_attachment_type,
        v_path,p_original_filename,p_mime_type,p_file_size_bytes,v_expires
    );
    return query select p_attachment_id, v_path, v_expires;
end;
$function$;

create or replace function public.finalize_media_message(
    p_conversation_id uuid,
    p_message_id uuid,
    p_client_message_id uuid,
    p_caption text,
    p_message_type text,
    p_reply_to_message_id uuid,
    p_forwarded_from_message_id uuid,
    p_attachment_ids uuid[]
)
returns setof public.messages
language plpgsql
security definer
set search_path = ''
as $function$
declare
    v_user uuid := auth.uid();
    v_message public.messages%rowtype;
    v_count integer;
    v_expected_type text;
begin
    if v_user is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    if not private.is_active_conversation_member(p_conversation_id) then
        raise exception 'Conversation not found' using errcode = 'P0001';
    end if;
    if p_message_id is null or p_client_message_id is null
       or p_message_type not in ('image','video','audio','voice','document')
       or p_caption is null or length(p_caption) > 10000
       or p_attachment_ids is null
       or cardinality(p_attachment_ids) not between 1 and 10 then
        raise exception 'Invalid media message payload' using errcode = '22023';
    end if;
    if cardinality(p_attachment_ids) <> (select count(distinct x) from unnest(p_attachment_ids) as x) then
        raise exception 'Duplicate attachment identifiers' using errcode = '22023';
    end if;
    if p_reply_to_message_id is not null and not exists (
        select 1 from public.messages m
        where m.id=p_reply_to_message_id and m.conversation_id=p_conversation_id and m.deleted_at is null
    ) then
        raise exception 'Reply target unavailable' using errcode = '22023';
    end if;
    if p_forwarded_from_message_id is not null and not exists (
        select 1 from public.messages m
        where m.id=p_forwarded_from_message_id
          and private.is_active_conversation_member(m.conversation_id)
          and m.deleted_at is null
    ) then
        raise exception 'Forward source unavailable' using errcode = '22023';
    end if;

    v_expected_type := upper(p_message_type);
    select count(*) into v_count
    from public.media_uploads u
    where u.attachment_id = any(p_attachment_ids)
      and u.uploader_id = v_user
      and u.conversation_id = p_conversation_id
      and u.message_id = p_message_id
      and u.attachment_type = v_expected_type
      and u.upload_status in ('reserved','finalized')
      and (u.upload_status = 'finalized' or u.expires_at > now());
    if v_count <> cardinality(p_attachment_ids) then
        raise exception 'One or more attachment upload reservations are unavailable' using errcode = 'P0001';
    end if;

    if exists (
        select 1
        from public.media_uploads u
        where u.attachment_id = any(p_attachment_ids)
          and not exists (
              select 1
              from storage.objects o
              where o.bucket_id = 'chat-attachments'
                and o.name = u.storage_path
                and coalesce(nullif(o.metadata->>'size','')::bigint,-1) = u.file_size_bytes
          )
    ) then
        raise exception 'Uploaded object missing or size verification failed' using errcode = 'P0001';
    end if;

    insert into public.messages(
        id,conversation_id,sender_id,client_message_id,body,message_type,
        reply_to_id,forwarded_from_message_id,metadata
    ) values (
        p_message_id,p_conversation_id,v_user,p_client_message_id,p_caption,p_message_type,
        p_reply_to_message_id,p_forwarded_from_message_id,
        jsonb_build_object('attachment_ids',to_jsonb(p_attachment_ids))
    ) on conflict(sender_id,client_message_id) do nothing;

    select * into v_message
    from public.messages m
    where m.sender_id=v_user and m.client_message_id=p_client_message_id;
    if v_message.id is null
       or v_message.id <> p_message_id
       or v_message.conversation_id <> p_conversation_id
       or v_message.body <> p_caption
       or v_message.message_type <> p_message_type
       or v_message.reply_to_id is distinct from p_reply_to_message_id
       or v_message.forwarded_from_message_id is distinct from p_forwarded_from_message_id then
        raise exception 'Message idempotency key reused with different payload' using errcode = 'P0001';
    end if;

    insert into public.message_attachments(
        id,message_id,conversation_id,uploader_id,attachment_type,storage_path,
        original_filename,mime_type,file_size_bytes
    )
    select u.attachment_id,p_message_id,p_conversation_id,v_user,u.attachment_type,u.storage_path,
           u.original_filename,u.mime_type,u.file_size_bytes
    from public.media_uploads u
    where u.attachment_id = any(p_attachment_ids)
    on conflict(id) do nothing;

    if (select count(*) from public.message_attachments a where a.id=any(p_attachment_ids) and a.message_id=p_message_id) <> cardinality(p_attachment_ids) then
        raise exception 'Attachment registration did not complete' using errcode = 'P0001';
    end if;

    update public.media_uploads
    set upload_status='finalized', uploaded_bytes=file_size_bytes, updated_at=now(), expires_at=now()
    where attachment_id=any(p_attachment_ids);

    return next v_message;
end;
$function$;

create or replace function public.cancel_media_upload(p_operation_id uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $function$
begin
    if auth.uid() is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    update public.media_uploads
    set upload_status='cancelled', updated_at=now(), expires_at=now()
    where id=p_operation_id
      and uploader_id=auth.uid()
      and upload_status='reserved';
end;
$function$;

revoke all on function public.create_media_upload(uuid,uuid,uuid,uuid,text,text,text,bigint) from public, anon;
revoke all on function public.finalize_media_message(uuid,uuid,uuid,text,text,uuid,uuid,uuid[]) from public, anon;
revoke all on function public.cancel_media_upload(uuid) from public, anon;
grant execute on function public.create_media_upload(uuid,uuid,uuid,uuid,text,text,text,bigint) to authenticated;
grant execute on function public.finalize_media_message(uuid,uuid,uuid,text,text,uuid,uuid,uuid[]) to authenticated;
grant execute on function public.cancel_media_upload(uuid) to authenticated;

insert into storage.buckets(id,name,public,file_size_limit,allowed_mime_types)
values (
    'chat-attachments','chat-attachments',false,52428800,
    array[
        'image/jpeg','image/png','image/webp','image/gif',
        'video/mp4','video/quicktime','video/webm',
        'audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm',
        'application/pdf','text/plain','application/msword',
        'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
        'application/vnd.ms-excel',
        'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
        'application/vnd.ms-powerpoint',
        'application/vnd.openxmlformats-officedocument.presentationml.presentation',
        'application/zip'
    ]
)
on conflict(id) do nothing;

drop policy if exists "Conversation members upload attachments" on storage.objects;
drop policy if exists "Conversation members read attachments" on storage.objects;
drop policy if exists "TapChat media reservation uploads" on storage.objects;
drop policy if exists "TapChat registered media reads" on storage.objects;

create policy "TapChat media reservation uploads"
on storage.objects for insert to authenticated
with check (
    bucket_id = 'chat-attachments'
    and private.can_upload_chat_attachment_path(name)
);

create policy "TapChat registered media reads"
on storage.objects for select to authenticated
using (
    bucket_id = 'chat-attachments'
    and private.can_read_chat_attachment_path(name)
);

drop policy if exists "TapChat owners delete cancelled uploads" on storage.objects;
create policy "TapChat owners delete cancelled uploads"
on storage.objects for delete to authenticated
using (
    bucket_id = 'chat-attachments'
    and private.can_delete_chat_attachment_path(name)
);

commit;
) then
        raise exception 'Invalid attachment metadata' using errcode = '22023';
    end if;

    v_mime_allowed := case p_attachment_type
        when 'IMAGE' then p_mime_type in ('image/jpeg','image/png','image/webp','image/gif')
        when 'VIDEO' then p_mime_type in ('video/mp4','video/quicktime','video/webm')
        when 'AUDIO' then p_mime_type in ('audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm')
        when 'VOICE' then p_mime_type in ('audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm')
        when 'DOCUMENT' then p_mime_type in (
            'application/pdf','text/plain','application/msword',
            'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
            'application/vnd.ms-excel',
            'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
            'application/vnd.ms-powerpoint',
            'application/vnd.openxmlformats-officedocument.presentationml.presentation',
            'application/zip'
        )
        else false
    end;
    if not coalesce(v_mime_allowed,false) then
        raise exception 'Unsupported attachment MIME type' using errcode = '22023';
    end if;

    v_extension := case p_mime_type
        when 'image/jpeg' then 'jpg' when 'image/png' then 'png' when 'image/webp' then 'webp' when 'image/gif' then 'gif'
        when 'video/mp4' then 'mp4' when 'video/quicktime' then 'mov' when 'video/webm' then 'webm'
        when 'audio/mpeg' then 'mp3' when 'audio/mp4' then 'm4a' when 'audio/aac' then 'aac'
        when 'audio/ogg' then 'ogg' when 'audio/wav' then 'wav' when 'audio/webm' then 'weba'
        when 'application/pdf' then 'pdf' when 'text/plain' then 'txt' when 'application/msword' then 'doc'
        when 'application/vnd.openxmlformats-officedocument.wordprocessingml.document' then 'docx'
        when 'application/vnd.ms-excel' then 'xls'
        when 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet' then 'xlsx'
        when 'application/vnd.ms-powerpoint' then 'ppt'
        when 'application/vnd.openxmlformats-officedocument.presentationml.presentation' then 'pptx'
        when 'application/zip' then 'zip'
        else null end;
    if v_extension is null then raise exception 'Unsupported attachment extension' using errcode = '22023'; end if;
    v_path := p_conversation_id::text || '/' || v_user::text || '/' || p_message_id::text || '/' || p_attachment_id::text || '.' || v_extension;
    select * into v_existing from public.media_uploads u where u.id = p_operation_id for update;
    if found then
        if v_existing.uploader_id is distinct from v_user
           or v_existing.conversation_id is distinct from p_conversation_id
           or v_existing.message_id is distinct from p_message_id
           or v_existing.attachment_id is distinct from p_attachment_id
           or v_existing.attachment_type is distinct from p_attachment_type
           or v_existing.original_filename is distinct from p_original_filename
           or v_existing.mime_type is distinct from p_mime_type
           or v_existing.file_size_bytes is distinct from p_file_size_bytes
           or v_existing.storage_path is distinct from v_path
           or v_existing.upload_status not in ('reserved','finalized')
           or (v_existing.upload_status = 'reserved' and v_existing.expires_at <= now()) then
            raise exception 'Upload operation ID is expired or was reused with different metadata' using errcode = 'P0001';
        end if;
        return query select v_existing.attachment_id, v_existing.storage_path, v_existing.expires_at;
        return;
    end if;

    v_expires := now() + interval '24 hours';
    insert into public.media_uploads(
        id,uploader_id,conversation_id,message_id,attachment_id,attachment_type,
        storage_path,original_filename,mime_type,file_size_bytes,expires_at
    ) values (
        p_operation_id,v_user,p_conversation_id,p_message_id,p_attachment_id,p_attachment_type,
        v_path,p_original_filename,p_mime_type,p_file_size_bytes,v_expires
    );
    return query select p_attachment_id, v_path, v_expires;
end;
$function$;

create or replace function public.finalize_media_message(
    p_conversation_id uuid,
    p_message_id uuid,
    p_client_message_id uuid,
    p_caption text,
    p_message_type text,
    p_reply_to_message_id uuid,
    p_forwarded_from_message_id uuid,
    p_attachment_ids uuid[]
)
returns setof public.messages
language plpgsql
security definer
set search_path = ''
as $function$
declare
    v_user uuid := auth.uid();
    v_message public.messages%rowtype;
    v_count integer;
    v_expected_type text;
begin
    if v_user is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    if not private.is_active_conversation_member(p_conversation_id) then
        raise exception 'Conversation not found' using errcode = 'P0001';
    end if;
    if p_message_id is null or p_client_message_id is null
       or p_message_type not in ('image','video','audio','voice','document')
       or p_caption is null or length(p_caption) > 10000
       or p_attachment_ids is null
       or cardinality(p_attachment_ids) not between 1 and 10 then
        raise exception 'Invalid media message payload' using errcode = '22023';
    end if;
    if cardinality(p_attachment_ids) <> (select count(distinct x) from unnest(p_attachment_ids) as x) then
        raise exception 'Duplicate attachment identifiers' using errcode = '22023';
    end if;
    if p_reply_to_message_id is not null and not exists (
        select 1 from public.messages m
        where m.id=p_reply_to_message_id and m.conversation_id=p_conversation_id and m.deleted_at is null
    ) then
        raise exception 'Reply target unavailable' using errcode = '22023';
    end if;
    if p_forwarded_from_message_id is not null and not exists (
        select 1 from public.messages m
        where m.id=p_forwarded_from_message_id
          and private.is_active_conversation_member(m.conversation_id)
          and m.deleted_at is null
    ) then
        raise exception 'Forward source unavailable' using errcode = '22023';
    end if;

    v_expected_type := upper(p_message_type);
    select count(*) into v_count
    from public.media_uploads u
    where u.attachment_id = any(p_attachment_ids)
      and u.uploader_id = v_user
      and u.conversation_id = p_conversation_id
      and u.message_id = p_message_id
      and u.attachment_type = v_expected_type
      and u.upload_status in ('reserved','finalized')
      and (u.upload_status = 'finalized' or u.expires_at > now());
    if v_count <> cardinality(p_attachment_ids) then
        raise exception 'One or more attachment upload reservations are unavailable' using errcode = 'P0001';
    end if;

    if exists (
        select 1
        from public.media_uploads u
        where u.attachment_id = any(p_attachment_ids)
          and not exists (
              select 1
              from storage.objects o
              where o.bucket_id = 'chat-attachments'
                and o.name = u.storage_path
                and coalesce(nullif(o.metadata->>'size','')::bigint,-1) = u.file_size_bytes
          )
    ) then
        raise exception 'Uploaded object missing or size verification failed' using errcode = 'P0001';
    end if;

    insert into public.messages(
        id,conversation_id,sender_id,client_message_id,body,message_type,
        reply_to_id,forwarded_from_message_id,metadata
    ) values (
        p_message_id,p_conversation_id,v_user,p_client_message_id,p_caption,p_message_type,
        p_reply_to_message_id,p_forwarded_from_message_id,
        jsonb_build_object('attachment_ids',to_jsonb(p_attachment_ids))
    ) on conflict(sender_id,client_message_id) do nothing;

    select * into v_message
    from public.messages m
    where m.sender_id=v_user and m.client_message_id=p_client_message_id;
    if v_message.id is null
       or v_message.id <> p_message_id
       or v_message.conversation_id <> p_conversation_id
       or v_message.body <> p_caption
       or v_message.message_type <> p_message_type
       or v_message.reply_to_id is distinct from p_reply_to_message_id
       or v_message.forwarded_from_message_id is distinct from p_forwarded_from_message_id then
        raise exception 'Message idempotency key reused with different payload' using errcode = 'P0001';
    end if;

    insert into public.message_attachments(
        id,message_id,conversation_id,uploader_id,attachment_type,storage_path,
        original_filename,mime_type,file_size_bytes
    )
    select u.attachment_id,p_message_id,p_conversation_id,v_user,u.attachment_type,u.storage_path,
           u.original_filename,u.mime_type,u.file_size_bytes
    from public.media_uploads u
    where u.attachment_id = any(p_attachment_ids)
    on conflict(id) do nothing;

    if (select count(*) from public.message_attachments a where a.id=any(p_attachment_ids) and a.message_id=p_message_id) <> cardinality(p_attachment_ids) then
        raise exception 'Attachment registration did not complete' using errcode = 'P0001';
    end if;

    update public.media_uploads
    set upload_status='finalized', uploaded_bytes=file_size_bytes, updated_at=now(), expires_at=now()
    where attachment_id=any(p_attachment_ids);

    return next v_message;
end;
$function$;

create or replace function public.cancel_media_upload(p_operation_id uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $function$
begin
    if auth.uid() is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    update public.media_uploads
    set upload_status='cancelled', updated_at=now(), expires_at=now()
    where id=p_operation_id
      and uploader_id=auth.uid()
      and upload_status='reserved';
end;
$function$;

revoke all on function public.create_media_upload(uuid,uuid,uuid,uuid,text,text,text,bigint) from public, anon;
revoke all on function public.finalize_media_message(uuid,uuid,uuid,text,text,uuid,uuid,uuid[]) from public, anon;
revoke all on function public.cancel_media_upload(uuid) from public, anon;
grant execute on function public.create_media_upload(uuid,uuid,uuid,uuid,text,text,text,bigint) to authenticated;
grant execute on function public.finalize_media_message(uuid,uuid,uuid,text,text,uuid,uuid,uuid[]) to authenticated;
grant execute on function public.cancel_media_upload(uuid) to authenticated;

insert into storage.buckets(id,name,public,file_size_limit,allowed_mime_types)
values (
    'chat-attachments','chat-attachments',false,52428800,
    array[
        'image/jpeg','image/png','image/webp','image/gif',
        'video/mp4','video/quicktime','video/webm',
        'audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm',
        'application/pdf','text/plain','application/msword',
        'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
        'application/vnd.ms-excel',
        'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
        'application/vnd.ms-powerpoint',
        'application/vnd.openxmlformats-officedocument.presentationml.presentation',
        'application/zip'
    ]
)
on conflict(id) do nothing;

drop policy if exists "Conversation members upload attachments" on storage.objects;
drop policy if exists "Conversation members read attachments" on storage.objects;
drop policy if exists "TapChat media reservation uploads" on storage.objects;
drop policy if exists "TapChat registered media reads" on storage.objects;

create policy "TapChat media reservation uploads"
on storage.objects for insert to authenticated
with check (
    bucket_id = 'chat-attachments'
    and private.can_upload_chat_attachment_path(name)
);

create policy "TapChat registered media reads"
on storage.objects for select to authenticated
using (
    bucket_id = 'chat-attachments'
    and private.can_read_chat_attachment_path(name)
);

drop policy if exists "TapChat owners delete cancelled uploads" on storage.objects;
create policy "TapChat owners delete cancelled uploads"
on storage.objects for delete to authenticated
using (
    bucket_id = 'chat-attachments'
    and private.can_delete_chat_attachment_path(name)
);

commit;

    ),
    constraint message_attachments_thumbnail_path_format check (
        thumbnail_storage_path is null
        or thumbnail_storage_path ~* '^[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}\.(jpg|png|webp|gif)$'
    )
);

create index if not exists message_attachments_message_created_idx
    on public.message_attachments(message_id, created_at, id);
create index if not exists message_attachments_conversation_created_idx
    on public.message_attachments(conversation_id, created_at desc);
create index if not exists message_attachments_uploader_idx
    on public.message_attachments(uploader_id, created_at desc);

create table if not exists public.media_uploads (
    id uuid primary key,
    uploader_id uuid not null references auth.users(id) on delete cascade,
    conversation_id uuid not null references public.conversations(id) on delete cascade,
    message_id uuid not null,
    attachment_id uuid not null unique,
    attachment_type text not null check (attachment_type in ('IMAGE','VIDEO','AUDIO','VOICE','DOCUMENT')),
    storage_path text not null unique,
    original_filename text not null check (
        length(original_filename) between 1 and 255
        and position('/' in original_filename) = 0
        and position(chr(92) in original_filename) = 0
        and original_filename !~ '[[:cntrl:]]'
    ),
    mime_type text not null,
    file_size_bytes bigint not null check (file_size_bytes between 1 and 52428800),
    uploaded_bytes bigint not null default 0 check (uploaded_bytes between 0 and file_size_bytes),
    upload_status text not null default 'reserved' check (upload_status in ('reserved','finalized','cancelled','expired')),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    expires_at timestamptz not null default (now() + interval '24 hours'),
    constraint media_uploads_path_format check (
        storage_path ~* '^[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}\.(jpg|png|webp|gif|mp4|mov|webm|mp3|m4a|aac|ogg|wav|weba|pdf|txt|doc|docx|xls|xlsx|ppt|pptx|zip)$'
    )
);
create index if not exists media_uploads_expiry_idx
    on public.media_uploads(expires_at) where upload_status = 'reserved';
create index if not exists media_uploads_conversation_idx
    on public.media_uploads(conversation_id, created_at desc);

alter table public.message_attachments enable row level security;
alter table public.media_uploads enable row level security;
revoke all on public.message_attachments from public, anon, authenticated;
revoke all on public.media_uploads from public, anon, authenticated;
grant select on public.message_attachments to authenticated;

drop policy if exists "Active members can read message attachments" on public.message_attachments;
create policy "Active members can read message attachments"
on public.message_attachments for select to authenticated
using (
    private.is_active_conversation_member(conversation_id)
    and exists (
        select 1 from public.messages m
        where m.id = message_id
          and m.conversation_id = message_attachments.conversation_id
          and m.deleted_at is null
    )
    and not exists (
        select 1 from public.message_user_deletions d
        where d.message_id = message_attachments.message_id
          and d.user_id = (select auth.uid())
    )
);

create or replace function private.can_upload_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1
        from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status = 'reserved'
          and u.expires_at > now()
          and private.is_active_conversation_member(u.conversation_id)
    );
$function$;

create or replace function private.can_read_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1
        from public.message_attachments a
        join public.messages m on m.id = a.message_id and m.conversation_id = a.conversation_id
        where (a.storage_path = p_path or a.thumbnail_storage_path = p_path)
          and m.deleted_at is null
          and private.is_active_conversation_member(a.conversation_id)
          and not exists (
              select 1 from public.message_user_deletions d
              where d.message_id = a.message_id and d.user_id = auth.uid()
          )
    ) or exists (
        select 1 from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status in ('reserved','cancelled')
    );
$function$;
revoke all on function private.can_upload_chat_attachment_path(text) from public, anon;
revoke all on function private.can_read_chat_attachment_path(text) from public, anon;
create or replace function private.can_delete_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1 from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status = 'cancelled'
    );
$function$;
revoke all on function private.can_delete_chat_attachment_path(text) from public, anon;
grant execute on function private.can_upload_chat_attachment_path(text) to authenticated;
grant execute on function private.can_read_chat_attachment_path(text) to authenticated;
grant execute on function private.can_delete_chat_attachment_path(text) to authenticated;

create or replace function public.create_media_upload(
    p_operation_id uuid,
    p_conversation_id uuid,
    p_message_id uuid,
    p_attachment_id uuid,
    p_attachment_type text,
    p_original_filename text,
    p_mime_type text,
    p_file_size_bytes bigint
)
returns table(attachment_id uuid, storage_path text, expires_at timestamptz)
language plpgsql
security definer
set search_path = ''
as $function$
declare
    v_user uuid := auth.uid();
    v_path text;
    v_existing public.media_uploads%rowtype;
    v_expires timestamptz;
    v_mime_allowed boolean;
begin
    if v_user is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    if p_operation_id is null or p_conversation_id is null or p_message_id is null or p_attachment_id is null then
        raise exception 'Invalid media upload identifiers' using errcode = '22023';
    end if;
    if not private.is_active_conversation_member(p_conversation_id) then
        raise exception 'Conversation not found' using errcode = 'P0001';
    end if;
    if p_attachment_type not in ('IMAGE','VIDEO','AUDIO','VOICE','DOCUMENT')
       or p_file_size_bytes not between 1 and 52428800
       or p_original_filename is null
       or length(p_original_filename) not between 1 and 255
       or position('/' in p_original_filename) > 0
       or position(chr(92) in p_original_filename) > 0
       or p_original_filename ~ '[[:cntrl:]]' then
        raise exception 'Invalid attachment metadata' using errcode = '22023';
    end if;

    v_mime_allowed := case p_attachment_type
        when 'IMAGE' then p_mime_type in ('image/jpeg','image/png','image/webp','image/gif')
        when 'VIDEO' then p_mime_type in ('video/mp4','video/quicktime','video/webm')
        when 'AUDIO' then p_mime_type in ('audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm')
        when 'VOICE' then p_mime_type in ('audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm')
        when 'DOCUMENT' then p_mime_type in (
            'application/pdf','text/plain','application/msword',
            'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
            'application/vnd.ms-excel',
            'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
            'application/vnd.ms-powerpoint',
            'application/vnd.openxmlformats-officedocument.presentationml.presentation',
            'application/zip'
        )
        else false
    end;
    if not coalesce(v_mime_allowed,false) then
        raise exception 'Unsupported attachment MIME type' using errcode = '22023';
    end if;

    v_path := p_conversation_id::text || '/' || v_user::text || '/' || p_message_id::text || '/' || p_attachment_id::text;
    select * into v_existing from public.media_uploads u where u.id = p_operation_id for update;
    if found then
        if v_existing.uploader_id is distinct from v_user
           or v_existing.conversation_id is distinct from p_conversation_id
           or v_existing.message_id is distinct from p_message_id
           or v_existing.attachment_id is distinct from p_attachment_id
           or v_existing.attachment_type is distinct from p_attachment_type
           or v_existing.original_filename is distinct from p_original_filename
           or v_existing.mime_type is distinct from p_mime_type
           or v_existing.file_size_bytes is distinct from p_file_size_bytes
           or v_existing.storage_path is distinct from v_path
           or v_existing.upload_status not in ('reserved','finalized')
           or (v_existing.upload_status = 'reserved' and v_existing.expires_at <= now()) then
            raise exception 'Upload operation ID is expired or was reused with different metadata' using errcode = 'P0001';
        end if;
        return query select v_existing.attachment_id, v_existing.storage_path, v_existing.expires_at;
        return;
    end if;

    v_expires := now() + interval '24 hours';
    insert into public.media_uploads(
        id,uploader_id,conversation_id,message_id,attachment_id,attachment_type,
        storage_path,original_filename,mime_type,file_size_bytes,expires_at
    ) values (
        p_operation_id,v_user,p_conversation_id,p_message_id,p_attachment_id,p_attachment_type,
        v_path,p_original_filename,p_mime_type,p_file_size_bytes,v_expires
    );
    return query select p_attachment_id, v_path, v_expires;
end;
$function$;

create or replace function public.finalize_media_message(
    p_conversation_id uuid,
    p_message_id uuid,
    p_client_message_id uuid,
    p_caption text,
    p_message_type text,
    p_reply_to_message_id uuid,
    p_forwarded_from_message_id uuid,
    p_attachment_ids uuid[]
)
returns setof public.messages
language plpgsql
security definer
set search_path = ''
as $function$
declare
    v_user uuid := auth.uid();
    v_message public.messages%rowtype;
    v_count integer;
    v_expected_type text;
begin
    if v_user is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    if not private.is_active_conversation_member(p_conversation_id) then
        raise exception 'Conversation not found' using errcode = 'P0001';
    end if;
    if p_message_id is null or p_client_message_id is null
       or p_message_type not in ('image','video','audio','voice','document')
       or p_caption is null or length(p_caption) > 10000
       or p_attachment_ids is null
       or cardinality(p_attachment_ids) not between 1 and 10 then
        raise exception 'Invalid media message payload' using errcode = '22023';
    end if;
    if cardinality(p_attachment_ids) <> (select count(distinct x) from unnest(p_attachment_ids) as x) then
        raise exception 'Duplicate attachment identifiers' using errcode = '22023';
    end if;
    if p_reply_to_message_id is not null and not exists (
        select 1 from public.messages m
        where m.id=p_reply_to_message_id and m.conversation_id=p_conversation_id and m.deleted_at is null
    ) then
        raise exception 'Reply target unavailable' using errcode = '22023';
    end if;
    if p_forwarded_from_message_id is not null and not exists (
        select 1 from public.messages m
        where m.id=p_forwarded_from_message_id
          and private.is_active_conversation_member(m.conversation_id)
          and m.deleted_at is null
    ) then
        raise exception 'Forward source unavailable' using errcode = '22023';
    end if;

    v_expected_type := upper(p_message_type);
    select count(*) into v_count
    from public.media_uploads u
    where u.attachment_id = any(p_attachment_ids)
      and u.uploader_id = v_user
      and u.conversation_id = p_conversation_id
      and u.message_id = p_message_id
      and u.attachment_type = v_expected_type
      and u.upload_status in ('reserved','finalized')
      and (u.upload_status = 'finalized' or u.expires_at > now());
    if v_count <> cardinality(p_attachment_ids) then
        raise exception 'One or more attachment upload reservations are unavailable' using errcode = 'P0001';
    end if;

    if exists (
        select 1
        from public.media_uploads u
        where u.attachment_id = any(p_attachment_ids)
          and not exists (
              select 1
              from storage.objects o
              where o.bucket_id = 'chat-attachments'
                and o.name = u.storage_path
                and coalesce(nullif(o.metadata->>'size','')::bigint,-1) = u.file_size_bytes
          )
    ) then
        raise exception 'Uploaded object missing or size verification failed' using errcode = 'P0001';
    end if;

    insert into public.messages(
        id,conversation_id,sender_id,client_message_id,body,message_type,
        reply_to_id,forwarded_from_message_id,metadata
    ) values (
        p_message_id,p_conversation_id,v_user,p_client_message_id,p_caption,p_message_type,
        p_reply_to_message_id,p_forwarded_from_message_id,
        jsonb_build_object('attachment_ids',to_jsonb(p_attachment_ids))
    ) on conflict(sender_id,client_message_id) do nothing;

    select * into v_message
    from public.messages m
    where m.sender_id=v_user and m.client_message_id=p_client_message_id;
    if v_message.id is null
       or v_message.id <> p_message_id
       or v_message.conversation_id <> p_conversation_id
       or v_message.body <> p_caption
       or v_message.message_type <> p_message_type
       or v_message.reply_to_id is distinct from p_reply_to_message_id
       or v_message.forwarded_from_message_id is distinct from p_forwarded_from_message_id then
        raise exception 'Message idempotency key reused with different payload' using errcode = 'P0001';
    end if;

    insert into public.message_attachments(
        id,message_id,conversation_id,uploader_id,attachment_type,storage_path,
        original_filename,mime_type,file_size_bytes
    )
    select u.attachment_id,p_message_id,p_conversation_id,v_user,u.attachment_type,u.storage_path,
           u.original_filename,u.mime_type,u.file_size_bytes
    from public.media_uploads u
    where u.attachment_id = any(p_attachment_ids)
    on conflict(id) do nothing;

    if (select count(*) from public.message_attachments a where a.id=any(p_attachment_ids) and a.message_id=p_message_id) <> cardinality(p_attachment_ids) then
        raise exception 'Attachment registration did not complete' using errcode = 'P0001';
    end if;

    update public.media_uploads
    set upload_status='finalized', uploaded_bytes=file_size_bytes, updated_at=now(), expires_at=now()
    where attachment_id=any(p_attachment_ids);

    return next v_message;
end;
$function$;

create or replace function public.cancel_media_upload(p_operation_id uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $function$
begin
    if auth.uid() is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    update public.media_uploads
    set upload_status='cancelled', updated_at=now(), expires_at=now()
    where id=p_operation_id
      and uploader_id=auth.uid()
      and upload_status='reserved';
end;
$function$;

revoke all on function public.create_media_upload(uuid,uuid,uuid,uuid,text,text,text,bigint) from public, anon;
revoke all on function public.finalize_media_message(uuid,uuid,uuid,text,text,uuid,uuid,uuid[]) from public, anon;
revoke all on function public.cancel_media_upload(uuid) from public, anon;
grant execute on function public.create_media_upload(uuid,uuid,uuid,uuid,text,text,text,bigint) to authenticated;
grant execute on function public.finalize_media_message(uuid,uuid,uuid,text,text,uuid,uuid,uuid[]) to authenticated;
grant execute on function public.cancel_media_upload(uuid) to authenticated;

insert into storage.buckets(id,name,public,file_size_limit,allowed_mime_types)
values (
    'chat-attachments','chat-attachments',false,52428800,
    array[
        'image/jpeg','image/png','image/webp','image/gif',
        'video/mp4','video/quicktime','video/webm',
        'audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm',
        'application/pdf','text/plain','application/msword',
        'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
        'application/vnd.ms-excel',
        'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
        'application/vnd.ms-powerpoint',
        'application/vnd.openxmlformats-officedocument.presentationml.presentation',
        'application/zip'
    ]
)
on conflict(id) do nothing;

drop policy if exists "Conversation members upload attachments" on storage.objects;
drop policy if exists "Conversation members read attachments" on storage.objects;
drop policy if exists "TapChat media reservation uploads" on storage.objects;
drop policy if exists "TapChat registered media reads" on storage.objects;

create policy "TapChat media reservation uploads"
on storage.objects for insert to authenticated
with check (
    bucket_id = 'chat-attachments'
    and private.can_upload_chat_attachment_path(name)
);

create policy "TapChat registered media reads"
on storage.objects for select to authenticated
using (
    bucket_id = 'chat-attachments'
    and private.can_read_chat_attachment_path(name)
);

drop policy if exists "TapChat owners delete cancelled uploads" on storage.objects;
create policy "TapChat owners delete cancelled uploads"
on storage.objects for delete to authenticated
using (
    bucket_id = 'chat-attachments'
    and private.can_delete_chat_attachment_path(name)
);

commit;

    )
);

create index if not exists message_attachments_message_created_idx
    on public.message_attachments(message_id, created_at, id);
create index if not exists message_attachments_conversation_created_idx
    on public.message_attachments(conversation_id, created_at desc);
create index if not exists message_attachments_uploader_idx
    on public.message_attachments(uploader_id, created_at desc);

create table if not exists public.media_uploads (
    id uuid primary key,
    uploader_id uuid not null references auth.users(id) on delete cascade,
    conversation_id uuid not null references public.conversations(id) on delete cascade,
    message_id uuid not null,
    attachment_id uuid not null unique,
    attachment_type text not null check (attachment_type in ('IMAGE','VIDEO','AUDIO','VOICE','DOCUMENT')),
    storage_path text not null unique,
    original_filename text not null check (
        length(original_filename) between 1 and 255
        and position('/' in original_filename) = 0
        and position(chr(92) in original_filename) = 0
        and original_filename !~ '[[:cntrl:]]'
    ),
    mime_type text not null,
    file_size_bytes bigint not null check (file_size_bytes between 1 and 52428800),
    uploaded_bytes bigint not null default 0 check (uploaded_bytes between 0 and file_size_bytes),
    upload_status text not null default 'reserved' check (upload_status in ('reserved','finalized','cancelled','expired')),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    expires_at timestamptz not null default (now() + interval '24 hours'),
    constraint media_uploads_path_format check (
        storage_path ~* '^[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}\.(jpg|png|webp|gif|mp4|mov|webm|mp3|m4a|aac|ogg|wav|weba|pdf|txt|doc|docx|xls|xlsx|ppt|pptx|zip)$'
    )
);
create index if not exists media_uploads_expiry_idx
    on public.media_uploads(expires_at) where upload_status = 'reserved';
create index if not exists media_uploads_conversation_idx
    on public.media_uploads(conversation_id, created_at desc);

alter table public.message_attachments enable row level security;
alter table public.media_uploads enable row level security;
revoke all on public.message_attachments from public, anon, authenticated;
revoke all on public.media_uploads from public, anon, authenticated;
grant select on public.message_attachments to authenticated;

drop policy if exists "Active members can read message attachments" on public.message_attachments;
create policy "Active members can read message attachments"
on public.message_attachments for select to authenticated
using (
    private.is_active_conversation_member(conversation_id)
    and exists (
        select 1 from public.messages m
        where m.id = message_id
          and m.conversation_id = message_attachments.conversation_id
          and m.deleted_at is null
    )
    and not exists (
        select 1 from public.message_user_deletions d
        where d.message_id = message_attachments.message_id
          and d.user_id = (select auth.uid())
    )
);

create or replace function private.can_upload_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1
        from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status = 'reserved'
          and u.expires_at > now()
          and private.is_active_conversation_member(u.conversation_id)
    );
$function$;

create or replace function private.can_read_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1
        from public.message_attachments a
        join public.messages m on m.id = a.message_id and m.conversation_id = a.conversation_id
        where (a.storage_path = p_path or a.thumbnail_storage_path = p_path)
          and m.deleted_at is null
          and private.is_active_conversation_member(a.conversation_id)
          and not exists (
              select 1 from public.message_user_deletions d
              where d.message_id = a.message_id and d.user_id = auth.uid()
          )
    ) or exists (
        select 1 from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status in ('reserved','cancelled')
    );
$function$;
revoke all on function private.can_upload_chat_attachment_path(text) from public, anon;
revoke all on function private.can_read_chat_attachment_path(text) from public, anon;
create or replace function private.can_delete_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1 from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status = 'cancelled'
    );
$function$;
revoke all on function private.can_delete_chat_attachment_path(text) from public, anon;
grant execute on function private.can_upload_chat_attachment_path(text) to authenticated;
grant execute on function private.can_read_chat_attachment_path(text) to authenticated;
grant execute on function private.can_delete_chat_attachment_path(text) to authenticated;

create or replace function public.create_media_upload(
    p_operation_id uuid,
    p_conversation_id uuid,
    p_message_id uuid,
    p_attachment_id uuid,
    p_attachment_type text,
    p_original_filename text,
    p_mime_type text,
    p_file_size_bytes bigint
)
returns table(attachment_id uuid, storage_path text, expires_at timestamptz)
language plpgsql
security definer
set search_path = ''
as $function$
declare
    v_user uuid := auth.uid();
    v_path text;
    v_existing public.media_uploads%rowtype;
    v_expires timestamptz;
    v_mime_allowed boolean;
begin
    if v_user is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    if p_operation_id is null or p_conversation_id is null or p_message_id is null or p_attachment_id is null then
        raise exception 'Invalid media upload identifiers' using errcode = '22023';
    end if;
    if not private.is_active_conversation_member(p_conversation_id) then
        raise exception 'Conversation not found' using errcode = 'P0001';
    end if;
    if p_attachment_type not in ('IMAGE','VIDEO','AUDIO','VOICE','DOCUMENT')
       or p_file_size_bytes not between 1 and 52428800
       or p_original_filename is null
       or length(p_original_filename) not between 1 and 255
       or position('/' in p_original_filename) > 0
       or position(chr(92) in p_original_filename) > 0
       or p_original_filename ~ '[[:cntrl:]]' then
        raise exception 'Invalid attachment metadata' using errcode = '22023';
    end if;

    v_mime_allowed := case p_attachment_type
        when 'IMAGE' then p_mime_type in ('image/jpeg','image/png','image/webp','image/gif')
        when 'VIDEO' then p_mime_type in ('video/mp4','video/quicktime','video/webm')
        when 'AUDIO' then p_mime_type in ('audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm')
        when 'VOICE' then p_mime_type in ('audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm')
        when 'DOCUMENT' then p_mime_type in (
            'application/pdf','text/plain','application/msword',
            'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
            'application/vnd.ms-excel',
            'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
            'application/vnd.ms-powerpoint',
            'application/vnd.openxmlformats-officedocument.presentationml.presentation',
            'application/zip'
        )
        else false
    end;
    if not coalesce(v_mime_allowed,false) then
        raise exception 'Unsupported attachment MIME type' using errcode = '22023';
    end if;

    v_path := p_conversation_id::text || '/' || v_user::text || '/' || p_message_id::text || '/' || p_attachment_id::text;
    select * into v_existing from public.media_uploads u where u.id = p_operation_id for update;
    if found then
        if v_existing.uploader_id is distinct from v_user
           or v_existing.conversation_id is distinct from p_conversation_id
           or v_existing.message_id is distinct from p_message_id
           or v_existing.attachment_id is distinct from p_attachment_id
           or v_existing.attachment_type is distinct from p_attachment_type
           or v_existing.original_filename is distinct from p_original_filename
           or v_existing.mime_type is distinct from p_mime_type
           or v_existing.file_size_bytes is distinct from p_file_size_bytes
           or v_existing.storage_path is distinct from v_path
           or v_existing.upload_status not in ('reserved','finalized')
           or (v_existing.upload_status = 'reserved' and v_existing.expires_at <= now()) then
            raise exception 'Upload operation ID is expired or was reused with different metadata' using errcode = 'P0001';
        end if;
        return query select v_existing.attachment_id, v_existing.storage_path, v_existing.expires_at;
        return;
    end if;

    v_expires := now() + interval '24 hours';
    insert into public.media_uploads(
        id,uploader_id,conversation_id,message_id,attachment_id,attachment_type,
        storage_path,original_filename,mime_type,file_size_bytes,expires_at
    ) values (
        p_operation_id,v_user,p_conversation_id,p_message_id,p_attachment_id,p_attachment_type,
        v_path,p_original_filename,p_mime_type,p_file_size_bytes,v_expires
    );
    return query select p_attachment_id, v_path, v_expires;
end;
$function$;

create or replace function public.finalize_media_message(
    p_conversation_id uuid,
    p_message_id uuid,
    p_client_message_id uuid,
    p_caption text,
    p_message_type text,
    p_reply_to_message_id uuid,
    p_forwarded_from_message_id uuid,
    p_attachment_ids uuid[]
)
returns setof public.messages
language plpgsql
security definer
set search_path = ''
as $function$
declare
    v_user uuid := auth.uid();
    v_message public.messages%rowtype;
    v_count integer;
    v_expected_type text;
begin
    if v_user is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    if not private.is_active_conversation_member(p_conversation_id) then
        raise exception 'Conversation not found' using errcode = 'P0001';
    end if;
    if p_message_id is null or p_client_message_id is null
       or p_message_type not in ('image','video','audio','voice','document')
       or p_caption is null or length(p_caption) > 10000
       or p_attachment_ids is null
       or cardinality(p_attachment_ids) not between 1 and 10 then
        raise exception 'Invalid media message payload' using errcode = '22023';
    end if;
    if cardinality(p_attachment_ids) <> (select count(distinct x) from unnest(p_attachment_ids) as x) then
        raise exception 'Duplicate attachment identifiers' using errcode = '22023';
    end if;
    if p_reply_to_message_id is not null and not exists (
        select 1 from public.messages m
        where m.id=p_reply_to_message_id and m.conversation_id=p_conversation_id and m.deleted_at is null
    ) then
        raise exception 'Reply target unavailable' using errcode = '22023';
    end if;
    if p_forwarded_from_message_id is not null and not exists (
        select 1 from public.messages m
        where m.id=p_forwarded_from_message_id
          and private.is_active_conversation_member(m.conversation_id)
          and m.deleted_at is null
    ) then
        raise exception 'Forward source unavailable' using errcode = '22023';
    end if;

    v_expected_type := upper(p_message_type);
    select count(*) into v_count
    from public.media_uploads u
    where u.attachment_id = any(p_attachment_ids)
      and u.uploader_id = v_user
      and u.conversation_id = p_conversation_id
      and u.message_id = p_message_id
      and u.attachment_type = v_expected_type
      and u.upload_status in ('reserved','finalized')
      and (u.upload_status = 'finalized' or u.expires_at > now());
    if v_count <> cardinality(p_attachment_ids) then
        raise exception 'One or more attachment upload reservations are unavailable' using errcode = 'P0001';
    end if;

    if exists (
        select 1
        from public.media_uploads u
        where u.attachment_id = any(p_attachment_ids)
          and not exists (
              select 1
              from storage.objects o
              where o.bucket_id = 'chat-attachments'
                and o.name = u.storage_path
                and coalesce(nullif(o.metadata->>'size','')::bigint,-1) = u.file_size_bytes
          )
    ) then
        raise exception 'Uploaded object missing or size verification failed' using errcode = 'P0001';
    end if;

    insert into public.messages(
        id,conversation_id,sender_id,client_message_id,body,message_type,
        reply_to_id,forwarded_from_message_id,metadata
    ) values (
        p_message_id,p_conversation_id,v_user,p_client_message_id,p_caption,p_message_type,
        p_reply_to_message_id,p_forwarded_from_message_id,
        jsonb_build_object('attachment_ids',to_jsonb(p_attachment_ids))
    ) on conflict(sender_id,client_message_id) do nothing;

    select * into v_message
    from public.messages m
    where m.sender_id=v_user and m.client_message_id=p_client_message_id;
    if v_message.id is null
       or v_message.id <> p_message_id
       or v_message.conversation_id <> p_conversation_id
       or v_message.body <> p_caption
       or v_message.message_type <> p_message_type
       or v_message.reply_to_id is distinct from p_reply_to_message_id
       or v_message.forwarded_from_message_id is distinct from p_forwarded_from_message_id then
        raise exception 'Message idempotency key reused with different payload' using errcode = 'P0001';
    end if;

    insert into public.message_attachments(
        id,message_id,conversation_id,uploader_id,attachment_type,storage_path,
        original_filename,mime_type,file_size_bytes
    )
    select u.attachment_id,p_message_id,p_conversation_id,v_user,u.attachment_type,u.storage_path,
           u.original_filename,u.mime_type,u.file_size_bytes
    from public.media_uploads u
    where u.attachment_id = any(p_attachment_ids)
    on conflict(id) do nothing;

    if (select count(*) from public.message_attachments a where a.id=any(p_attachment_ids) and a.message_id=p_message_id) <> cardinality(p_attachment_ids) then
        raise exception 'Attachment registration did not complete' using errcode = 'P0001';
    end if;

    update public.media_uploads
    set upload_status='finalized', uploaded_bytes=file_size_bytes, updated_at=now(), expires_at=now()
    where attachment_id=any(p_attachment_ids);

    return next v_message;
end;
$function$;

create or replace function public.cancel_media_upload(p_operation_id uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $function$
begin
    if auth.uid() is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    update public.media_uploads
    set upload_status='cancelled', updated_at=now(), expires_at=now()
    where id=p_operation_id
      and uploader_id=auth.uid()
      and upload_status='reserved';
end;
$function$;

revoke all on function public.create_media_upload(uuid,uuid,uuid,uuid,text,text,text,bigint) from public, anon;
revoke all on function public.finalize_media_message(uuid,uuid,uuid,text,text,uuid,uuid,uuid[]) from public, anon;
revoke all on function public.cancel_media_upload(uuid) from public, anon;
grant execute on function public.create_media_upload(uuid,uuid,uuid,uuid,text,text,text,bigint) to authenticated;
grant execute on function public.finalize_media_message(uuid,uuid,uuid,text,text,uuid,uuid,uuid[]) to authenticated;
grant execute on function public.cancel_media_upload(uuid) to authenticated;

insert into storage.buckets(id,name,public,file_size_limit,allowed_mime_types)
values (
    'chat-attachments','chat-attachments',false,52428800,
    array[
        'image/jpeg','image/png','image/webp','image/gif',
        'video/mp4','video/quicktime','video/webm',
        'audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm',
        'application/pdf','text/plain','application/msword',
        'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
        'application/vnd.ms-excel',
        'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
        'application/vnd.ms-powerpoint',
        'application/vnd.openxmlformats-officedocument.presentationml.presentation',
        'application/zip'
    ]
)
on conflict(id) do nothing;

drop policy if exists "Conversation members upload attachments" on storage.objects;
drop policy if exists "Conversation members read attachments" on storage.objects;
drop policy if exists "TapChat media reservation uploads" on storage.objects;
drop policy if exists "TapChat registered media reads" on storage.objects;

create policy "TapChat media reservation uploads"
on storage.objects for insert to authenticated
with check (
    bucket_id = 'chat-attachments'
    and private.can_upload_chat_attachment_path(name)
);

create policy "TapChat registered media reads"
on storage.objects for select to authenticated
using (
    bucket_id = 'chat-attachments'
    and private.can_read_chat_attachment_path(name)
);

drop policy if exists "TapChat owners delete cancelled uploads" on storage.objects;
create policy "TapChat owners delete cancelled uploads"
on storage.objects for delete to authenticated
using (
    bucket_id = 'chat-attachments'
    and private.can_delete_chat_attachment_path(name)
);

commit;

    ),
    constraint message_attachments_thumbnail_path_format check (
        thumbnail_storage_path is null
        or thumbnail_storage_path ~* '^[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}\.(jpg|png|webp|gif)$'
    )
);

create index if not exists message_attachments_message_created_idx
    on public.message_attachments(message_id, created_at, id);
create index if not exists message_attachments_conversation_created_idx
    on public.message_attachments(conversation_id, created_at desc);
create index if not exists message_attachments_uploader_idx
    on public.message_attachments(uploader_id, created_at desc);

create table if not exists public.media_uploads (
    id uuid primary key,
    uploader_id uuid not null references auth.users(id) on delete cascade,
    conversation_id uuid not null references public.conversations(id) on delete cascade,
    message_id uuid not null,
    attachment_id uuid not null unique,
    attachment_type text not null check (attachment_type in ('IMAGE','VIDEO','AUDIO','VOICE','DOCUMENT')),
    storage_path text not null unique,
    original_filename text not null check (
        length(original_filename) between 1 and 255
        and position('/' in original_filename) = 0
        and position(chr(92) in original_filename) = 0
        and original_filename !~ '[[:cntrl:]]'
    ),
    mime_type text not null,
    file_size_bytes bigint not null check (file_size_bytes between 1 and 52428800),
    uploaded_bytes bigint not null default 0 check (uploaded_bytes between 0 and file_size_bytes),
    upload_status text not null default 'reserved' check (upload_status in ('reserved','finalized','cancelled','expired')),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    expires_at timestamptz not null default (now() + interval '24 hours'),
    constraint media_uploads_path_format check (
        storage_path ~* '^[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}\.(jpg|png|webp|gif|mp4|mov|webm|mp3|m4a|aac|ogg|wav|weba|pdf|txt|doc|docx|xls|xlsx|ppt|pptx|zip)$'
    )
);
create index if not exists media_uploads_expiry_idx
    on public.media_uploads(expires_at) where upload_status = 'reserved';
create index if not exists media_uploads_conversation_idx
    on public.media_uploads(conversation_id, created_at desc);

alter table public.message_attachments enable row level security;
alter table public.media_uploads enable row level security;
revoke all on public.message_attachments from public, anon, authenticated;
revoke all on public.media_uploads from public, anon, authenticated;
grant select on public.message_attachments to authenticated;

drop policy if exists "Active members can read message attachments" on public.message_attachments;
create policy "Active members can read message attachments"
on public.message_attachments for select to authenticated
using (
    private.is_active_conversation_member(conversation_id)
    and exists (
        select 1 from public.messages m
        where m.id = message_id
          and m.conversation_id = message_attachments.conversation_id
          and m.deleted_at is null
    )
    and not exists (
        select 1 from public.message_user_deletions d
        where d.message_id = message_attachments.message_id
          and d.user_id = (select auth.uid())
    )
);

create or replace function private.can_upload_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1
        from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status = 'reserved'
          and u.expires_at > now()
          and private.is_active_conversation_member(u.conversation_id)
    );
$function$;

create or replace function private.can_read_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1
        from public.message_attachments a
        join public.messages m on m.id = a.message_id and m.conversation_id = a.conversation_id
        where (a.storage_path = p_path or a.thumbnail_storage_path = p_path)
          and m.deleted_at is null
          and private.is_active_conversation_member(a.conversation_id)
          and not exists (
              select 1 from public.message_user_deletions d
              where d.message_id = a.message_id and d.user_id = auth.uid()
          )
    ) or exists (
        select 1 from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status in ('reserved','cancelled')
    );
$function$;
revoke all on function private.can_upload_chat_attachment_path(text) from public, anon;
revoke all on function private.can_read_chat_attachment_path(text) from public, anon;
create or replace function private.can_delete_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1 from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status = 'cancelled'
    );
$function$;
revoke all on function private.can_delete_chat_attachment_path(text) from public, anon;
grant execute on function private.can_upload_chat_attachment_path(text) to authenticated;
grant execute on function private.can_read_chat_attachment_path(text) to authenticated;
grant execute on function private.can_delete_chat_attachment_path(text) to authenticated;

create or replace function public.create_media_upload(
    p_operation_id uuid,
    p_conversation_id uuid,
    p_message_id uuid,
    p_attachment_id uuid,
    p_attachment_type text,
    p_original_filename text,
    p_mime_type text,
    p_file_size_bytes bigint
)
returns table(attachment_id uuid, storage_path text, expires_at timestamptz)
language plpgsql
security definer
set search_path = ''
as $function$
declare
    v_user uuid := auth.uid();
    v_path text;
    v_existing public.media_uploads%rowtype;
    v_expires timestamptz;
    v_mime_allowed boolean;
begin
    if v_user is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    if p_operation_id is null or p_conversation_id is null or p_message_id is null or p_attachment_id is null then
        raise exception 'Invalid media upload identifiers' using errcode = '22023';
    end if;
    if not private.is_active_conversation_member(p_conversation_id) then
        raise exception 'Conversation not found' using errcode = 'P0001';
    end if;
    if p_attachment_type not in ('IMAGE','VIDEO','AUDIO','VOICE','DOCUMENT')
       or p_file_size_bytes not between 1 and 52428800
       or p_original_filename is null
       or length(p_original_filename) not between 1 and 255
       or position('/' in p_original_filename) > 0
       or position(chr(92) in p_original_filename) > 0
       or p_original_filename ~ '[[:cntrl:]]' then
        raise exception 'Invalid attachment metadata' using errcode = '22023';
    end if;

    v_mime_allowed := case p_attachment_type
        when 'IMAGE' then p_mime_type in ('image/jpeg','image/png','image/webp','image/gif')
        when 'VIDEO' then p_mime_type in ('video/mp4','video/quicktime','video/webm')
        when 'AUDIO' then p_mime_type in ('audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm')
        when 'VOICE' then p_mime_type in ('audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm')
        when 'DOCUMENT' then p_mime_type in (
            'application/pdf','text/plain','application/msword',
            'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
            'application/vnd.ms-excel',
            'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
            'application/vnd.ms-powerpoint',
            'application/vnd.openxmlformats-officedocument.presentationml.presentation',
            'application/zip'
        )
        else false
    end;
    if not coalesce(v_mime_allowed,false) then
        raise exception 'Unsupported attachment MIME type' using errcode = '22023';
    end if;

    v_path := p_conversation_id::text || '/' || v_user::text || '/' || p_message_id::text || '/' || p_attachment_id::text;
    select * into v_existing from public.media_uploads u where u.id = p_operation_id for update;
    if found then
        if v_existing.uploader_id is distinct from v_user
           or v_existing.conversation_id is distinct from p_conversation_id
           or v_existing.message_id is distinct from p_message_id
           or v_existing.attachment_id is distinct from p_attachment_id
           or v_existing.attachment_type is distinct from p_attachment_type
           or v_existing.original_filename is distinct from p_original_filename
           or v_existing.mime_type is distinct from p_mime_type
           or v_existing.file_size_bytes is distinct from p_file_size_bytes
           or v_existing.storage_path is distinct from v_path
           or v_existing.upload_status not in ('reserved','finalized')
           or (v_existing.upload_status = 'reserved' and v_existing.expires_at <= now()) then
            raise exception 'Upload operation ID is expired or was reused with different metadata' using errcode = 'P0001';
        end if;
        return query select v_existing.attachment_id, v_existing.storage_path, v_existing.expires_at;
        return;
    end if;

    v_expires := now() + interval '24 hours';
    insert into public.media_uploads(
        id,uploader_id,conversation_id,message_id,attachment_id,attachment_type,
        storage_path,original_filename,mime_type,file_size_bytes,expires_at
    ) values (
        p_operation_id,v_user,p_conversation_id,p_message_id,p_attachment_id,p_attachment_type,
        v_path,p_original_filename,p_mime_type,p_file_size_bytes,v_expires
    );
    return query select p_attachment_id, v_path, v_expires;
end;
$function$;

create or replace function public.finalize_media_message(
    p_conversation_id uuid,
    p_message_id uuid,
    p_client_message_id uuid,
    p_caption text,
    p_message_type text,
    p_reply_to_message_id uuid,
    p_forwarded_from_message_id uuid,
    p_attachment_ids uuid[]
)
returns setof public.messages
language plpgsql
security definer
set search_path = ''
as $function$
declare
    v_user uuid := auth.uid();
    v_message public.messages%rowtype;
    v_count integer;
    v_expected_type text;
begin
    if v_user is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    if not private.is_active_conversation_member(p_conversation_id) then
        raise exception 'Conversation not found' using errcode = 'P0001';
    end if;
    if p_message_id is null or p_client_message_id is null
       or p_message_type not in ('image','video','audio','voice','document')
       or p_caption is null or length(p_caption) > 10000
       or p_attachment_ids is null
       or cardinality(p_attachment_ids) not between 1 and 10 then
        raise exception 'Invalid media message payload' using errcode = '22023';
    end if;
    if cardinality(p_attachment_ids) <> (select count(distinct x) from unnest(p_attachment_ids) as x) then
        raise exception 'Duplicate attachment identifiers' using errcode = '22023';
    end if;
    if p_reply_to_message_id is not null and not exists (
        select 1 from public.messages m
        where m.id=p_reply_to_message_id and m.conversation_id=p_conversation_id and m.deleted_at is null
    ) then
        raise exception 'Reply target unavailable' using errcode = '22023';
    end if;
    if p_forwarded_from_message_id is not null and not exists (
        select 1 from public.messages m
        where m.id=p_forwarded_from_message_id
          and private.is_active_conversation_member(m.conversation_id)
          and m.deleted_at is null
    ) then
        raise exception 'Forward source unavailable' using errcode = '22023';
    end if;

    v_expected_type := upper(p_message_type);
    select count(*) into v_count
    from public.media_uploads u
    where u.attachment_id = any(p_attachment_ids)
      and u.uploader_id = v_user
      and u.conversation_id = p_conversation_id
      and u.message_id = p_message_id
      and u.attachment_type = v_expected_type
      and u.upload_status in ('reserved','finalized')
      and (u.upload_status = 'finalized' or u.expires_at > now());
    if v_count <> cardinality(p_attachment_ids) then
        raise exception 'One or more attachment upload reservations are unavailable' using errcode = 'P0001';
    end if;

    if exists (
        select 1
        from public.media_uploads u
        where u.attachment_id = any(p_attachment_ids)
          and not exists (
              select 1
              from storage.objects o
              where o.bucket_id = 'chat-attachments'
                and o.name = u.storage_path
                and coalesce(nullif(o.metadata->>'size','')::bigint,-1) = u.file_size_bytes
          )
    ) then
        raise exception 'Uploaded object missing or size verification failed' using errcode = 'P0001';
    end if;

    insert into public.messages(
        id,conversation_id,sender_id,client_message_id,body,message_type,
        reply_to_id,forwarded_from_message_id,metadata
    ) values (
        p_message_id,p_conversation_id,v_user,p_client_message_id,p_caption,p_message_type,
        p_reply_to_message_id,p_forwarded_from_message_id,
        jsonb_build_object('attachment_ids',to_jsonb(p_attachment_ids))
    ) on conflict(sender_id,client_message_id) do nothing;

    select * into v_message
    from public.messages m
    where m.sender_id=v_user and m.client_message_id=p_client_message_id;
    if v_message.id is null
       or v_message.id <> p_message_id
       or v_message.conversation_id <> p_conversation_id
       or v_message.body <> p_caption
       or v_message.message_type <> p_message_type
       or v_message.reply_to_id is distinct from p_reply_to_message_id
       or v_message.forwarded_from_message_id is distinct from p_forwarded_from_message_id then
        raise exception 'Message idempotency key reused with different payload' using errcode = 'P0001';
    end if;

    insert into public.message_attachments(
        id,message_id,conversation_id,uploader_id,attachment_type,storage_path,
        original_filename,mime_type,file_size_bytes
    )
    select u.attachment_id,p_message_id,p_conversation_id,v_user,u.attachment_type,u.storage_path,
           u.original_filename,u.mime_type,u.file_size_bytes
    from public.media_uploads u
    where u.attachment_id = any(p_attachment_ids)
    on conflict(id) do nothing;

    if (select count(*) from public.message_attachments a where a.id=any(p_attachment_ids) and a.message_id=p_message_id) <> cardinality(p_attachment_ids) then
        raise exception 'Attachment registration did not complete' using errcode = 'P0001';
    end if;

    update public.media_uploads
    set upload_status='finalized', uploaded_bytes=file_size_bytes, updated_at=now(), expires_at=now()
    where attachment_id=any(p_attachment_ids);

    return next v_message;
end;
$function$;

create or replace function public.cancel_media_upload(p_operation_id uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $function$
begin
    if auth.uid() is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    update public.media_uploads
    set upload_status='cancelled', updated_at=now(), expires_at=now()
    where id=p_operation_id
      and uploader_id=auth.uid()
      and upload_status='reserved';
end;
$function$;

revoke all on function public.create_media_upload(uuid,uuid,uuid,uuid,text,text,text,bigint) from public, anon;
revoke all on function public.finalize_media_message(uuid,uuid,uuid,text,text,uuid,uuid,uuid[]) from public, anon;
revoke all on function public.cancel_media_upload(uuid) from public, anon;
grant execute on function public.create_media_upload(uuid,uuid,uuid,uuid,text,text,text,bigint) to authenticated;
grant execute on function public.finalize_media_message(uuid,uuid,uuid,text,text,uuid,uuid,uuid[]) to authenticated;
grant execute on function public.cancel_media_upload(uuid) to authenticated;

insert into storage.buckets(id,name,public,file_size_limit,allowed_mime_types)
values (
    'chat-attachments','chat-attachments',false,52428800,
    array[
        'image/jpeg','image/png','image/webp','image/gif',
        'video/mp4','video/quicktime','video/webm',
        'audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm',
        'application/pdf','text/plain','application/msword',
        'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
        'application/vnd.ms-excel',
        'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
        'application/vnd.ms-powerpoint',
        'application/vnd.openxmlformats-officedocument.presentationml.presentation',
        'application/zip'
    ]
)
on conflict(id) do nothing;

drop policy if exists "Conversation members upload attachments" on storage.objects;
drop policy if exists "Conversation members read attachments" on storage.objects;
drop policy if exists "TapChat media reservation uploads" on storage.objects;
drop policy if exists "TapChat registered media reads" on storage.objects;

create policy "TapChat media reservation uploads"
on storage.objects for insert to authenticated
with check (
    bucket_id = 'chat-attachments'
    and private.can_upload_chat_attachment_path(name)
);

create policy "TapChat registered media reads"
on storage.objects for select to authenticated
using (
    bucket_id = 'chat-attachments'
    and private.can_read_chat_attachment_path(name)
);

drop policy if exists "TapChat owners delete cancelled uploads" on storage.objects;
create policy "TapChat owners delete cancelled uploads"
on storage.objects for delete to authenticated
using (
    bucket_id = 'chat-attachments'
    and private.can_delete_chat_attachment_path(name)
);

commit;
),
    uploaded_bytes bigint not null default 0 check (uploaded_bytes between 0 and file_size_bytes),
    upload_status text not null default 'reserved' check (upload_status in ('reserved','finalized','cancelled','expired')),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    expires_at timestamptz not null default (now() + interval '24 hours'),
    constraint media_uploads_path_format check (
        storage_path ~* '^[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}\.(jpg|png|webp|gif|mp4|mov|webm|mp3|m4a|aac|ogg|wav|weba|pdf|txt|doc|docx|xls|xlsx|ppt|pptx|zip)$'
    )
);
create index if not exists media_uploads_expiry_idx
    on public.media_uploads(expires_at) where upload_status = 'reserved';
create index if not exists media_uploads_conversation_idx
    on public.media_uploads(conversation_id, created_at desc);

alter table public.message_attachments enable row level security;
alter table public.media_uploads enable row level security;
revoke all on public.message_attachments from public, anon, authenticated;
revoke all on public.media_uploads from public, anon, authenticated;
grant select on public.message_attachments to authenticated;

drop policy if exists "Active members can read message attachments" on public.message_attachments;
create policy "Active members can read message attachments"
on public.message_attachments for select to authenticated
using (
    private.is_active_conversation_member(conversation_id)
    and exists (
        select 1 from public.messages m
        where m.id = message_id
          and m.conversation_id = message_attachments.conversation_id
          and m.deleted_at is null
    )
    and not exists (
        select 1 from public.message_user_deletions d
        where d.message_id = message_attachments.message_id
          and d.user_id = (select auth.uid())
    )
);

create or replace function private.can_upload_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1
        from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status = 'reserved'
          and u.expires_at > now()
          and private.is_active_conversation_member(u.conversation_id)
    );
$function$;

create or replace function private.can_read_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1
        from public.message_attachments a
        join public.messages m on m.id = a.message_id and m.conversation_id = a.conversation_id
        where (a.storage_path = p_path or a.thumbnail_storage_path = p_path)
          and m.deleted_at is null
          and private.is_active_conversation_member(a.conversation_id)
          and not exists (
              select 1 from public.message_user_deletions d
              where d.message_id = a.message_id and d.user_id = auth.uid()
          )
    ) or exists (
        select 1 from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status in ('reserved','cancelled')
    );
$function$;
revoke all on function private.can_upload_chat_attachment_path(text) from public, anon;
revoke all on function private.can_read_chat_attachment_path(text) from public, anon;
create or replace function private.can_delete_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1 from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status = 'cancelled'
    );
$function$;
revoke all on function private.can_delete_chat_attachment_path(text) from public, anon;
grant execute on function private.can_upload_chat_attachment_path(text) to authenticated;
grant execute on function private.can_read_chat_attachment_path(text) to authenticated;
grant execute on function private.can_delete_chat_attachment_path(text) to authenticated;

create or replace function public.create_media_upload(
    p_operation_id uuid,
    p_conversation_id uuid,
    p_message_id uuid,
    p_attachment_id uuid,
    p_attachment_type text,
    p_original_filename text,
    p_mime_type text,
    p_file_size_bytes bigint
)
returns table(attachment_id uuid, storage_path text, expires_at timestamptz)
language plpgsql
security definer
set search_path = ''
as $function$
declare
    v_user uuid := auth.uid();
    v_path text;
    v_extension text;
    v_existing public.media_uploads%rowtype;
    v_expires timestamptz;
    v_mime_allowed boolean;
begin
    if v_user is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    if p_operation_id is null or p_conversation_id is null or p_message_id is null or p_attachment_id is null then
        raise exception 'Invalid media upload identifiers' using errcode = '22023';
    end if;
    if not private.is_active_conversation_member(p_conversation_id) then
        raise exception 'Conversation not found' using errcode = 'P0001';
    end if;
    if p_attachment_type not in ('IMAGE','VIDEO','AUDIO','VOICE','DOCUMENT')
       or p_file_size_bytes not between 1 and 52428800
       or p_original_filename is null
       or length(p_original_filename) not between 1 and 255
       or position('/' in p_original_filename) > 0
       or position(chr(92) in p_original_filename) > 0
       or p_original_filename ~ '[[:cntrl:]]' then
        raise exception 'Invalid attachment metadata' using errcode = '22023';
    end if;

    v_mime_allowed := case p_attachment_type
        when 'IMAGE' then p_mime_type in ('image/jpeg','image/png','image/webp','image/gif')
        when 'VIDEO' then p_mime_type in ('video/mp4','video/quicktime','video/webm')
        when 'AUDIO' then p_mime_type in ('audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm')
        when 'VOICE' then p_mime_type in ('audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm')
        when 'DOCUMENT' then p_mime_type in (
            'application/pdf','text/plain','application/msword',
            'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
            'application/vnd.ms-excel',
            'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
            'application/vnd.ms-powerpoint',
            'application/vnd.openxmlformats-officedocument.presentationml.presentation',
            'application/zip'
        )
        else false
    end;
    if not coalesce(v_mime_allowed,false) then
        raise exception 'Unsupported attachment MIME type' using errcode = '22023';
    end if;

    v_extension := case p_mime_type
        when 'image/jpeg' then 'jpg' when 'image/png' then 'png' when 'image/webp' then 'webp' when 'image/gif' then 'gif'
        when 'video/mp4' then 'mp4' when 'video/quicktime' then 'mov' when 'video/webm' then 'webm'
        when 'audio/mpeg' then 'mp3' when 'audio/mp4' then 'm4a' when 'audio/aac' then 'aac'
        when 'audio/ogg' then 'ogg' when 'audio/wav' then 'wav' when 'audio/webm' then 'weba'
        when 'application/pdf' then 'pdf' when 'text/plain' then 'txt' when 'application/msword' then 'doc'
        when 'application/vnd.openxmlformats-officedocument.wordprocessingml.document' then 'docx'
        when 'application/vnd.ms-excel' then 'xls'
        when 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet' then 'xlsx'
        when 'application/vnd.ms-powerpoint' then 'ppt'
        when 'application/vnd.openxmlformats-officedocument.presentationml.presentation' then 'pptx'
        when 'application/zip' then 'zip'
        else null end;
    if v_extension is null then raise exception 'Unsupported attachment extension' using errcode = '22023'; end if;
    v_path := p_conversation_id::text || '/' || v_user::text || '/' || p_message_id::text || '/' || p_attachment_id::text || '.' || v_extension;
    select * into v_existing from public.media_uploads u where u.id = p_operation_id for update;
    if found then
        if v_existing.uploader_id is distinct from v_user
           or v_existing.conversation_id is distinct from p_conversation_id
           or v_existing.message_id is distinct from p_message_id
           or v_existing.attachment_id is distinct from p_attachment_id
           or v_existing.attachment_type is distinct from p_attachment_type
           or v_existing.original_filename is distinct from p_original_filename
           or v_existing.mime_type is distinct from p_mime_type
           or v_existing.file_size_bytes is distinct from p_file_size_bytes
           or v_existing.storage_path is distinct from v_path
           or v_existing.upload_status not in ('reserved','finalized')
           or (v_existing.upload_status = 'reserved' and v_existing.expires_at <= now()) then
            raise exception 'Upload operation ID is expired or was reused with different metadata' using errcode = 'P0001';
        end if;
        return query select v_existing.attachment_id, v_existing.storage_path, v_existing.expires_at;
        return;
    end if;

    v_expires := now() + interval '24 hours';
    insert into public.media_uploads(
        id,uploader_id,conversation_id,message_id,attachment_id,attachment_type,
        storage_path,original_filename,mime_type,file_size_bytes,expires_at
    ) values (
        p_operation_id,v_user,p_conversation_id,p_message_id,p_attachment_id,p_attachment_type,
        v_path,p_original_filename,p_mime_type,p_file_size_bytes,v_expires
    );
    return query select p_attachment_id, v_path, v_expires;
end;
$function$;

create or replace function public.finalize_media_message(
    p_conversation_id uuid,
    p_message_id uuid,
    p_client_message_id uuid,
    p_caption text,
    p_message_type text,
    p_reply_to_message_id uuid,
    p_forwarded_from_message_id uuid,
    p_attachment_ids uuid[]
)
returns setof public.messages
language plpgsql
security definer
set search_path = ''
as $function$
declare
    v_user uuid := auth.uid();
    v_message public.messages%rowtype;
    v_count integer;
    v_expected_type text;
begin
    if v_user is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    if not private.is_active_conversation_member(p_conversation_id) then
        raise exception 'Conversation not found' using errcode = 'P0001';
    end if;
    if p_message_id is null or p_client_message_id is null
       or p_message_type not in ('image','video','audio','voice','document')
       or p_caption is null or length(p_caption) > 10000
       or p_attachment_ids is null
       or cardinality(p_attachment_ids) not between 1 and 10 then
        raise exception 'Invalid media message payload' using errcode = '22023';
    end if;
    if cardinality(p_attachment_ids) <> (select count(distinct x) from unnest(p_attachment_ids) as x) then
        raise exception 'Duplicate attachment identifiers' using errcode = '22023';
    end if;
    if p_reply_to_message_id is not null and not exists (
        select 1 from public.messages m
        where m.id=p_reply_to_message_id and m.conversation_id=p_conversation_id and m.deleted_at is null
    ) then
        raise exception 'Reply target unavailable' using errcode = '22023';
    end if;
    if p_forwarded_from_message_id is not null and not exists (
        select 1 from public.messages m
        where m.id=p_forwarded_from_message_id
          and private.is_active_conversation_member(m.conversation_id)
          and m.deleted_at is null
    ) then
        raise exception 'Forward source unavailable' using errcode = '22023';
    end if;

    v_expected_type := upper(p_message_type);
    select count(*) into v_count
    from public.media_uploads u
    where u.attachment_id = any(p_attachment_ids)
      and u.uploader_id = v_user
      and u.conversation_id = p_conversation_id
      and u.message_id = p_message_id
      and u.attachment_type = v_expected_type
      and u.upload_status in ('reserved','finalized')
      and (u.upload_status = 'finalized' or u.expires_at > now());
    if v_count <> cardinality(p_attachment_ids) then
        raise exception 'One or more attachment upload reservations are unavailable' using errcode = 'P0001';
    end if;

    if exists (
        select 1
        from public.media_uploads u
        where u.attachment_id = any(p_attachment_ids)
          and not exists (
              select 1
              from storage.objects o
              where o.bucket_id = 'chat-attachments'
                and o.name = u.storage_path
                and coalesce(nullif(o.metadata->>'size','')::bigint,-1) = u.file_size_bytes
          )
    ) then
        raise exception 'Uploaded object missing or size verification failed' using errcode = 'P0001';
    end if;

    insert into public.messages(
        id,conversation_id,sender_id,client_message_id,body,message_type,
        reply_to_id,forwarded_from_message_id,metadata
    ) values (
        p_message_id,p_conversation_id,v_user,p_client_message_id,p_caption,p_message_type,
        p_reply_to_message_id,p_forwarded_from_message_id,
        jsonb_build_object('attachment_ids',to_jsonb(p_attachment_ids))
    ) on conflict(sender_id,client_message_id) do nothing;

    select * into v_message
    from public.messages m
    where m.sender_id=v_user and m.client_message_id=p_client_message_id;
    if v_message.id is null
       or v_message.id <> p_message_id
       or v_message.conversation_id <> p_conversation_id
       or v_message.body <> p_caption
       or v_message.message_type <> p_message_type
       or v_message.reply_to_id is distinct from p_reply_to_message_id
       or v_message.forwarded_from_message_id is distinct from p_forwarded_from_message_id then
        raise exception 'Message idempotency key reused with different payload' using errcode = 'P0001';
    end if;

    insert into public.message_attachments(
        id,message_id,conversation_id,uploader_id,attachment_type,storage_path,
        original_filename,mime_type,file_size_bytes
    )
    select u.attachment_id,p_message_id,p_conversation_id,v_user,u.attachment_type,u.storage_path,
           u.original_filename,u.mime_type,u.file_size_bytes
    from public.media_uploads u
    where u.attachment_id = any(p_attachment_ids)
    on conflict(id) do nothing;

    if (select count(*) from public.message_attachments a where a.id=any(p_attachment_ids) and a.message_id=p_message_id) <> cardinality(p_attachment_ids) then
        raise exception 'Attachment registration did not complete' using errcode = 'P0001';
    end if;

    update public.media_uploads
    set upload_status='finalized', uploaded_bytes=file_size_bytes, updated_at=now(), expires_at=now()
    where attachment_id=any(p_attachment_ids);

    return next v_message;
end;
$function$;

create or replace function public.cancel_media_upload(p_operation_id uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $function$
begin
    if auth.uid() is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    update public.media_uploads
    set upload_status='cancelled', updated_at=now(), expires_at=now()
    where id=p_operation_id
      and uploader_id=auth.uid()
      and upload_status='reserved';
end;
$function$;

revoke all on function public.create_media_upload(uuid,uuid,uuid,uuid,text,text,text,bigint) from public, anon;
revoke all on function public.finalize_media_message(uuid,uuid,uuid,text,text,uuid,uuid,uuid[]) from public, anon;
revoke all on function public.cancel_media_upload(uuid) from public, anon;
grant execute on function public.create_media_upload(uuid,uuid,uuid,uuid,text,text,text,bigint) to authenticated;
grant execute on function public.finalize_media_message(uuid,uuid,uuid,text,text,uuid,uuid,uuid[]) to authenticated;
grant execute on function public.cancel_media_upload(uuid) to authenticated;

insert into storage.buckets(id,name,public,file_size_limit,allowed_mime_types)
values (
    'chat-attachments','chat-attachments',false,52428800,
    array[
        'image/jpeg','image/png','image/webp','image/gif',
        'video/mp4','video/quicktime','video/webm',
        'audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm',
        'application/pdf','text/plain','application/msword',
        'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
        'application/vnd.ms-excel',
        'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
        'application/vnd.ms-powerpoint',
        'application/vnd.openxmlformats-officedocument.presentationml.presentation',
        'application/zip'
    ]
)
on conflict(id) do nothing;

drop policy if exists "Conversation members upload attachments" on storage.objects;
drop policy if exists "Conversation members read attachments" on storage.objects;
drop policy if exists "TapChat media reservation uploads" on storage.objects;
drop policy if exists "TapChat registered media reads" on storage.objects;

create policy "TapChat media reservation uploads"
on storage.objects for insert to authenticated
with check (
    bucket_id = 'chat-attachments'
    and private.can_upload_chat_attachment_path(name)
);

create policy "TapChat registered media reads"
on storage.objects for select to authenticated
using (
    bucket_id = 'chat-attachments'
    and private.can_read_chat_attachment_path(name)
);

drop policy if exists "TapChat owners delete cancelled uploads" on storage.objects;
create policy "TapChat owners delete cancelled uploads"
on storage.objects for delete to authenticated
using (
    bucket_id = 'chat-attachments'
    and private.can_delete_chat_attachment_path(name)
);

commit;

    ),
    constraint message_attachments_thumbnail_path_format check (
        thumbnail_storage_path is null
        or thumbnail_storage_path ~* '^[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}\.(jpg|png|webp|gif)$'
    )
);

create index if not exists message_attachments_message_created_idx
    on public.message_attachments(message_id, created_at, id);
create index if not exists message_attachments_conversation_created_idx
    on public.message_attachments(conversation_id, created_at desc);
create index if not exists message_attachments_uploader_idx
    on public.message_attachments(uploader_id, created_at desc);

create table if not exists public.media_uploads (
    id uuid primary key,
    uploader_id uuid not null references auth.users(id) on delete cascade,
    conversation_id uuid not null references public.conversations(id) on delete cascade,
    message_id uuid not null,
    attachment_id uuid not null unique,
    attachment_type text not null check (attachment_type in ('IMAGE','VIDEO','AUDIO','VOICE','DOCUMENT')),
    storage_path text not null unique,
    original_filename text not null check (
        length(original_filename) between 1 and 255
        and position('/' in original_filename) = 0
        and position(chr(92) in original_filename) = 0
        and original_filename !~ '[[:cntrl:]]'
    ),
    mime_type text not null,
    file_size_bytes bigint not null check (file_size_bytes between 1 and 52428800),
    uploaded_bytes bigint not null default 0 check (uploaded_bytes between 0 and file_size_bytes),
    upload_status text not null default 'reserved' check (upload_status in ('reserved','finalized','cancelled','expired')),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    expires_at timestamptz not null default (now() + interval '24 hours'),
    constraint media_uploads_path_format check (
        storage_path ~* '^[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}\.(jpg|png|webp|gif|mp4|mov|webm|mp3|m4a|aac|ogg|wav|weba|pdf|txt|doc|docx|xls|xlsx|ppt|pptx|zip)$'
    )
);
create index if not exists media_uploads_expiry_idx
    on public.media_uploads(expires_at) where upload_status = 'reserved';
create index if not exists media_uploads_conversation_idx
    on public.media_uploads(conversation_id, created_at desc);

alter table public.message_attachments enable row level security;
alter table public.media_uploads enable row level security;
revoke all on public.message_attachments from public, anon, authenticated;
revoke all on public.media_uploads from public, anon, authenticated;
grant select on public.message_attachments to authenticated;

drop policy if exists "Active members can read message attachments" on public.message_attachments;
create policy "Active members can read message attachments"
on public.message_attachments for select to authenticated
using (
    private.is_active_conversation_member(conversation_id)
    and exists (
        select 1 from public.messages m
        where m.id = message_id
          and m.conversation_id = message_attachments.conversation_id
          and m.deleted_at is null
    )
    and not exists (
        select 1 from public.message_user_deletions d
        where d.message_id = message_attachments.message_id
          and d.user_id = (select auth.uid())
    )
);

create or replace function private.can_upload_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1
        from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status = 'reserved'
          and u.expires_at > now()
          and private.is_active_conversation_member(u.conversation_id)
    );
$function$;

create or replace function private.can_read_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1
        from public.message_attachments a
        join public.messages m on m.id = a.message_id and m.conversation_id = a.conversation_id
        where (a.storage_path = p_path or a.thumbnail_storage_path = p_path)
          and m.deleted_at is null
          and private.is_active_conversation_member(a.conversation_id)
          and not exists (
              select 1 from public.message_user_deletions d
              where d.message_id = a.message_id and d.user_id = auth.uid()
          )
    ) or exists (
        select 1 from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status in ('reserved','cancelled')
    );
$function$;
revoke all on function private.can_upload_chat_attachment_path(text) from public, anon;
revoke all on function private.can_read_chat_attachment_path(text) from public, anon;
create or replace function private.can_delete_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1 from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status = 'cancelled'
    );
$function$;
revoke all on function private.can_delete_chat_attachment_path(text) from public, anon;
grant execute on function private.can_upload_chat_attachment_path(text) to authenticated;
grant execute on function private.can_read_chat_attachment_path(text) to authenticated;
grant execute on function private.can_delete_chat_attachment_path(text) to authenticated;

create or replace function public.create_media_upload(
    p_operation_id uuid,
    p_conversation_id uuid,
    p_message_id uuid,
    p_attachment_id uuid,
    p_attachment_type text,
    p_original_filename text,
    p_mime_type text,
    p_file_size_bytes bigint
)
returns table(attachment_id uuid, storage_path text, expires_at timestamptz)
language plpgsql
security definer
set search_path = ''
as $function$
declare
    v_user uuid := auth.uid();
    v_path text;
    v_existing public.media_uploads%rowtype;
    v_expires timestamptz;
    v_mime_allowed boolean;
begin
    if v_user is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    if p_operation_id is null or p_conversation_id is null or p_message_id is null or p_attachment_id is null then
        raise exception 'Invalid media upload identifiers' using errcode = '22023';
    end if;
    if not private.is_active_conversation_member(p_conversation_id) then
        raise exception 'Conversation not found' using errcode = 'P0001';
    end if;
    if p_attachment_type not in ('IMAGE','VIDEO','AUDIO','VOICE','DOCUMENT')
       or p_file_size_bytes not between 1 and 52428800
       or p_original_filename is null
       or length(p_original_filename) not between 1 and 255
       or position('/' in p_original_filename) > 0
       or position(chr(92) in p_original_filename) > 0
       or p_original_filename ~ '[[:cntrl:]]' then
        raise exception 'Invalid attachment metadata' using errcode = '22023';
    end if;

    v_mime_allowed := case p_attachment_type
        when 'IMAGE' then p_mime_type in ('image/jpeg','image/png','image/webp','image/gif')
        when 'VIDEO' then p_mime_type in ('video/mp4','video/quicktime','video/webm')
        when 'AUDIO' then p_mime_type in ('audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm')
        when 'VOICE' then p_mime_type in ('audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm')
        when 'DOCUMENT' then p_mime_type in (
            'application/pdf','text/plain','application/msword',
            'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
            'application/vnd.ms-excel',
            'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
            'application/vnd.ms-powerpoint',
            'application/vnd.openxmlformats-officedocument.presentationml.presentation',
            'application/zip'
        )
        else false
    end;
    if not coalesce(v_mime_allowed,false) then
        raise exception 'Unsupported attachment MIME type' using errcode = '22023';
    end if;

    v_path := p_conversation_id::text || '/' || v_user::text || '/' || p_message_id::text || '/' || p_attachment_id::text;
    select * into v_existing from public.media_uploads u where u.id = p_operation_id for update;
    if found then
        if v_existing.uploader_id is distinct from v_user
           or v_existing.conversation_id is distinct from p_conversation_id
           or v_existing.message_id is distinct from p_message_id
           or v_existing.attachment_id is distinct from p_attachment_id
           or v_existing.attachment_type is distinct from p_attachment_type
           or v_existing.original_filename is distinct from p_original_filename
           or v_existing.mime_type is distinct from p_mime_type
           or v_existing.file_size_bytes is distinct from p_file_size_bytes
           or v_existing.storage_path is distinct from v_path
           or v_existing.upload_status not in ('reserved','finalized')
           or (v_existing.upload_status = 'reserved' and v_existing.expires_at <= now()) then
            raise exception 'Upload operation ID is expired or was reused with different metadata' using errcode = 'P0001';
        end if;
        return query select v_existing.attachment_id, v_existing.storage_path, v_existing.expires_at;
        return;
    end if;

    v_expires := now() + interval '24 hours';
    insert into public.media_uploads(
        id,uploader_id,conversation_id,message_id,attachment_id,attachment_type,
        storage_path,original_filename,mime_type,file_size_bytes,expires_at
    ) values (
        p_operation_id,v_user,p_conversation_id,p_message_id,p_attachment_id,p_attachment_type,
        v_path,p_original_filename,p_mime_type,p_file_size_bytes,v_expires
    );
    return query select p_attachment_id, v_path, v_expires;
end;
$function$;

create or replace function public.finalize_media_message(
    p_conversation_id uuid,
    p_message_id uuid,
    p_client_message_id uuid,
    p_caption text,
    p_message_type text,
    p_reply_to_message_id uuid,
    p_forwarded_from_message_id uuid,
    p_attachment_ids uuid[]
)
returns setof public.messages
language plpgsql
security definer
set search_path = ''
as $function$
declare
    v_user uuid := auth.uid();
    v_message public.messages%rowtype;
    v_count integer;
    v_expected_type text;
begin
    if v_user is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    if not private.is_active_conversation_member(p_conversation_id) then
        raise exception 'Conversation not found' using errcode = 'P0001';
    end if;
    if p_message_id is null or p_client_message_id is null
       or p_message_type not in ('image','video','audio','voice','document')
       or p_caption is null or length(p_caption) > 10000
       or p_attachment_ids is null
       or cardinality(p_attachment_ids) not between 1 and 10 then
        raise exception 'Invalid media message payload' using errcode = '22023';
    end if;
    if cardinality(p_attachment_ids) <> (select count(distinct x) from unnest(p_attachment_ids) as x) then
        raise exception 'Duplicate attachment identifiers' using errcode = '22023';
    end if;
    if p_reply_to_message_id is not null and not exists (
        select 1 from public.messages m
        where m.id=p_reply_to_message_id and m.conversation_id=p_conversation_id and m.deleted_at is null
    ) then
        raise exception 'Reply target unavailable' using errcode = '22023';
    end if;
    if p_forwarded_from_message_id is not null and not exists (
        select 1 from public.messages m
        where m.id=p_forwarded_from_message_id
          and private.is_active_conversation_member(m.conversation_id)
          and m.deleted_at is null
    ) then
        raise exception 'Forward source unavailable' using errcode = '22023';
    end if;

    v_expected_type := upper(p_message_type);
    select count(*) into v_count
    from public.media_uploads u
    where u.attachment_id = any(p_attachment_ids)
      and u.uploader_id = v_user
      and u.conversation_id = p_conversation_id
      and u.message_id = p_message_id
      and u.attachment_type = v_expected_type
      and u.upload_status in ('reserved','finalized')
      and (u.upload_status = 'finalized' or u.expires_at > now());
    if v_count <> cardinality(p_attachment_ids) then
        raise exception 'One or more attachment upload reservations are unavailable' using errcode = 'P0001';
    end if;

    if exists (
        select 1
        from public.media_uploads u
        where u.attachment_id = any(p_attachment_ids)
          and not exists (
              select 1
              from storage.objects o
              where o.bucket_id = 'chat-attachments'
                and o.name = u.storage_path
                and coalesce(nullif(o.metadata->>'size','')::bigint,-1) = u.file_size_bytes
          )
    ) then
        raise exception 'Uploaded object missing or size verification failed' using errcode = 'P0001';
    end if;

    insert into public.messages(
        id,conversation_id,sender_id,client_message_id,body,message_type,
        reply_to_id,forwarded_from_message_id,metadata
    ) values (
        p_message_id,p_conversation_id,v_user,p_client_message_id,p_caption,p_message_type,
        p_reply_to_message_id,p_forwarded_from_message_id,
        jsonb_build_object('attachment_ids',to_jsonb(p_attachment_ids))
    ) on conflict(sender_id,client_message_id) do nothing;

    select * into v_message
    from public.messages m
    where m.sender_id=v_user and m.client_message_id=p_client_message_id;
    if v_message.id is null
       or v_message.id <> p_message_id
       or v_message.conversation_id <> p_conversation_id
       or v_message.body <> p_caption
       or v_message.message_type <> p_message_type
       or v_message.reply_to_id is distinct from p_reply_to_message_id
       or v_message.forwarded_from_message_id is distinct from p_forwarded_from_message_id then
        raise exception 'Message idempotency key reused with different payload' using errcode = 'P0001';
    end if;

    insert into public.message_attachments(
        id,message_id,conversation_id,uploader_id,attachment_type,storage_path,
        original_filename,mime_type,file_size_bytes
    )
    select u.attachment_id,p_message_id,p_conversation_id,v_user,u.attachment_type,u.storage_path,
           u.original_filename,u.mime_type,u.file_size_bytes
    from public.media_uploads u
    where u.attachment_id = any(p_attachment_ids)
    on conflict(id) do nothing;

    if (select count(*) from public.message_attachments a where a.id=any(p_attachment_ids) and a.message_id=p_message_id) <> cardinality(p_attachment_ids) then
        raise exception 'Attachment registration did not complete' using errcode = 'P0001';
    end if;

    update public.media_uploads
    set upload_status='finalized', uploaded_bytes=file_size_bytes, updated_at=now(), expires_at=now()
    where attachment_id=any(p_attachment_ids);

    return next v_message;
end;
$function$;

create or replace function public.cancel_media_upload(p_operation_id uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $function$
begin
    if auth.uid() is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    update public.media_uploads
    set upload_status='cancelled', updated_at=now(), expires_at=now()
    where id=p_operation_id
      and uploader_id=auth.uid()
      and upload_status='reserved';
end;
$function$;

revoke all on function public.create_media_upload(uuid,uuid,uuid,uuid,text,text,text,bigint) from public, anon;
revoke all on function public.finalize_media_message(uuid,uuid,uuid,text,text,uuid,uuid,uuid[]) from public, anon;
revoke all on function public.cancel_media_upload(uuid) from public, anon;
grant execute on function public.create_media_upload(uuid,uuid,uuid,uuid,text,text,text,bigint) to authenticated;
grant execute on function public.finalize_media_message(uuid,uuid,uuid,text,text,uuid,uuid,uuid[]) to authenticated;
grant execute on function public.cancel_media_upload(uuid) to authenticated;

insert into storage.buckets(id,name,public,file_size_limit,allowed_mime_types)
values (
    'chat-attachments','chat-attachments',false,52428800,
    array[
        'image/jpeg','image/png','image/webp','image/gif',
        'video/mp4','video/quicktime','video/webm',
        'audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm',
        'application/pdf','text/plain','application/msword',
        'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
        'application/vnd.ms-excel',
        'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
        'application/vnd.ms-powerpoint',
        'application/vnd.openxmlformats-officedocument.presentationml.presentation',
        'application/zip'
    ]
)
on conflict(id) do nothing;

drop policy if exists "Conversation members upload attachments" on storage.objects;
drop policy if exists "Conversation members read attachments" on storage.objects;
drop policy if exists "TapChat media reservation uploads" on storage.objects;
drop policy if exists "TapChat registered media reads" on storage.objects;

create policy "TapChat media reservation uploads"
on storage.objects for insert to authenticated
with check (
    bucket_id = 'chat-attachments'
    and private.can_upload_chat_attachment_path(name)
);

create policy "TapChat registered media reads"
on storage.objects for select to authenticated
using (
    bucket_id = 'chat-attachments'
    and private.can_read_chat_attachment_path(name)
);

drop policy if exists "TapChat owners delete cancelled uploads" on storage.objects;
create policy "TapChat owners delete cancelled uploads"
on storage.objects for delete to authenticated
using (
    bucket_id = 'chat-attachments'
    and private.can_delete_chat_attachment_path(name)
);

commit;

    )
);

create index if not exists message_attachments_message_created_idx
    on public.message_attachments(message_id, created_at, id);
create index if not exists message_attachments_conversation_created_idx
    on public.message_attachments(conversation_id, created_at desc);
create index if not exists message_attachments_uploader_idx
    on public.message_attachments(uploader_id, created_at desc);

create table if not exists public.media_uploads (
    id uuid primary key,
    uploader_id uuid not null references auth.users(id) on delete cascade,
    conversation_id uuid not null references public.conversations(id) on delete cascade,
    message_id uuid not null,
    attachment_id uuid not null unique,
    attachment_type text not null check (attachment_type in ('IMAGE','VIDEO','AUDIO','VOICE','DOCUMENT')),
    storage_path text not null unique,
    original_filename text not null check (
        length(original_filename) between 1 and 255
        and position('/' in original_filename) = 0
        and position(chr(92) in original_filename) = 0
        and original_filename !~ '[[:cntrl:]]'
    ),
    mime_type text not null,
    file_size_bytes bigint not null check (file_size_bytes between 1 and 52428800),
    uploaded_bytes bigint not null default 0 check (uploaded_bytes between 0 and file_size_bytes),
    upload_status text not null default 'reserved' check (upload_status in ('reserved','finalized','cancelled','expired')),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    expires_at timestamptz not null default (now() + interval '24 hours'),
    constraint media_uploads_path_format check (
        storage_path ~* '^[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}\.(jpg|png|webp|gif|mp4|mov|webm|mp3|m4a|aac|ogg|wav|weba|pdf|txt|doc|docx|xls|xlsx|ppt|pptx|zip)$'
    )
);
create index if not exists media_uploads_expiry_idx
    on public.media_uploads(expires_at) where upload_status = 'reserved';
create index if not exists media_uploads_conversation_idx
    on public.media_uploads(conversation_id, created_at desc);

alter table public.message_attachments enable row level security;
alter table public.media_uploads enable row level security;
revoke all on public.message_attachments from public, anon, authenticated;
revoke all on public.media_uploads from public, anon, authenticated;
grant select on public.message_attachments to authenticated;

drop policy if exists "Active members can read message attachments" on public.message_attachments;
create policy "Active members can read message attachments"
on public.message_attachments for select to authenticated
using (
    private.is_active_conversation_member(conversation_id)
    and exists (
        select 1 from public.messages m
        where m.id = message_id
          and m.conversation_id = message_attachments.conversation_id
          and m.deleted_at is null
    )
    and not exists (
        select 1 from public.message_user_deletions d
        where d.message_id = message_attachments.message_id
          and d.user_id = (select auth.uid())
    )
);

create or replace function private.can_upload_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1
        from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status = 'reserved'
          and u.expires_at > now()
          and private.is_active_conversation_member(u.conversation_id)
    );
$function$;

create or replace function private.can_read_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1
        from public.message_attachments a
        join public.messages m on m.id = a.message_id and m.conversation_id = a.conversation_id
        where (a.storage_path = p_path or a.thumbnail_storage_path = p_path)
          and m.deleted_at is null
          and private.is_active_conversation_member(a.conversation_id)
          and not exists (
              select 1 from public.message_user_deletions d
              where d.message_id = a.message_id and d.user_id = auth.uid()
          )
    ) or exists (
        select 1 from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status in ('reserved','cancelled')
    );
$function$;
revoke all on function private.can_upload_chat_attachment_path(text) from public, anon;
revoke all on function private.can_read_chat_attachment_path(text) from public, anon;
create or replace function private.can_delete_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1 from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status = 'cancelled'
    );
$function$;
revoke all on function private.can_delete_chat_attachment_path(text) from public, anon;
grant execute on function private.can_upload_chat_attachment_path(text) to authenticated;
grant execute on function private.can_read_chat_attachment_path(text) to authenticated;
grant execute on function private.can_delete_chat_attachment_path(text) to authenticated;

create or replace function public.create_media_upload(
    p_operation_id uuid,
    p_conversation_id uuid,
    p_message_id uuid,
    p_attachment_id uuid,
    p_attachment_type text,
    p_original_filename text,
    p_mime_type text,
    p_file_size_bytes bigint
)
returns table(attachment_id uuid, storage_path text, expires_at timestamptz)
language plpgsql
security definer
set search_path = ''
as $function$
declare
    v_user uuid := auth.uid();
    v_path text;
    v_existing public.media_uploads%rowtype;
    v_expires timestamptz;
    v_mime_allowed boolean;
begin
    if v_user is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    if p_operation_id is null or p_conversation_id is null or p_message_id is null or p_attachment_id is null then
        raise exception 'Invalid media upload identifiers' using errcode = '22023';
    end if;
    if not private.is_active_conversation_member(p_conversation_id) then
        raise exception 'Conversation not found' using errcode = 'P0001';
    end if;
    if p_attachment_type not in ('IMAGE','VIDEO','AUDIO','VOICE','DOCUMENT')
       or p_file_size_bytes not between 1 and 52428800
       or p_original_filename is null
       or length(p_original_filename) not between 1 and 255
       or position('/' in p_original_filename) > 0
       or position(chr(92) in p_original_filename) > 0
       or p_original_filename ~ '[[:cntrl:]]' then
        raise exception 'Invalid attachment metadata' using errcode = '22023';
    end if;

    v_mime_allowed := case p_attachment_type
        when 'IMAGE' then p_mime_type in ('image/jpeg','image/png','image/webp','image/gif')
        when 'VIDEO' then p_mime_type in ('video/mp4','video/quicktime','video/webm')
        when 'AUDIO' then p_mime_type in ('audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm')
        when 'VOICE' then p_mime_type in ('audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm')
        when 'DOCUMENT' then p_mime_type in (
            'application/pdf','text/plain','application/msword',
            'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
            'application/vnd.ms-excel',
            'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
            'application/vnd.ms-powerpoint',
            'application/vnd.openxmlformats-officedocument.presentationml.presentation',
            'application/zip'
        )
        else false
    end;
    if not coalesce(v_mime_allowed,false) then
        raise exception 'Unsupported attachment MIME type' using errcode = '22023';
    end if;

    v_path := p_conversation_id::text || '/' || v_user::text || '/' || p_message_id::text || '/' || p_attachment_id::text;
    select * into v_existing from public.media_uploads u where u.id = p_operation_id for update;
    if found then
        if v_existing.uploader_id is distinct from v_user
           or v_existing.conversation_id is distinct from p_conversation_id
           or v_existing.message_id is distinct from p_message_id
           or v_existing.attachment_id is distinct from p_attachment_id
           or v_existing.attachment_type is distinct from p_attachment_type
           or v_existing.original_filename is distinct from p_original_filename
           or v_existing.mime_type is distinct from p_mime_type
           or v_existing.file_size_bytes is distinct from p_file_size_bytes
           or v_existing.storage_path is distinct from v_path
           or v_existing.upload_status not in ('reserved','finalized')
           or (v_existing.upload_status = 'reserved' and v_existing.expires_at <= now()) then
            raise exception 'Upload operation ID is expired or was reused with different metadata' using errcode = 'P0001';
        end if;
        return query select v_existing.attachment_id, v_existing.storage_path, v_existing.expires_at;
        return;
    end if;

    v_expires := now() + interval '24 hours';
    insert into public.media_uploads(
        id,uploader_id,conversation_id,message_id,attachment_id,attachment_type,
        storage_path,original_filename,mime_type,file_size_bytes,expires_at
    ) values (
        p_operation_id,v_user,p_conversation_id,p_message_id,p_attachment_id,p_attachment_type,
        v_path,p_original_filename,p_mime_type,p_file_size_bytes,v_expires
    );
    return query select p_attachment_id, v_path, v_expires;
end;
$function$;

create or replace function public.finalize_media_message(
    p_conversation_id uuid,
    p_message_id uuid,
    p_client_message_id uuid,
    p_caption text,
    p_message_type text,
    p_reply_to_message_id uuid,
    p_forwarded_from_message_id uuid,
    p_attachment_ids uuid[]
)
returns setof public.messages
language plpgsql
security definer
set search_path = ''
as $function$
declare
    v_user uuid := auth.uid();
    v_message public.messages%rowtype;
    v_count integer;
    v_expected_type text;
begin
    if v_user is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    if not private.is_active_conversation_member(p_conversation_id) then
        raise exception 'Conversation not found' using errcode = 'P0001';
    end if;
    if p_message_id is null or p_client_message_id is null
       or p_message_type not in ('image','video','audio','voice','document')
       or p_caption is null or length(p_caption) > 10000
       or p_attachment_ids is null
       or cardinality(p_attachment_ids) not between 1 and 10 then
        raise exception 'Invalid media message payload' using errcode = '22023';
    end if;
    if cardinality(p_attachment_ids) <> (select count(distinct x) from unnest(p_attachment_ids) as x) then
        raise exception 'Duplicate attachment identifiers' using errcode = '22023';
    end if;
    if p_reply_to_message_id is not null and not exists (
        select 1 from public.messages m
        where m.id=p_reply_to_message_id and m.conversation_id=p_conversation_id and m.deleted_at is null
    ) then
        raise exception 'Reply target unavailable' using errcode = '22023';
    end if;
    if p_forwarded_from_message_id is not null and not exists (
        select 1 from public.messages m
        where m.id=p_forwarded_from_message_id
          and private.is_active_conversation_member(m.conversation_id)
          and m.deleted_at is null
    ) then
        raise exception 'Forward source unavailable' using errcode = '22023';
    end if;

    v_expected_type := upper(p_message_type);
    select count(*) into v_count
    from public.media_uploads u
    where u.attachment_id = any(p_attachment_ids)
      and u.uploader_id = v_user
      and u.conversation_id = p_conversation_id
      and u.message_id = p_message_id
      and u.attachment_type = v_expected_type
      and u.upload_status in ('reserved','finalized')
      and (u.upload_status = 'finalized' or u.expires_at > now());
    if v_count <> cardinality(p_attachment_ids) then
        raise exception 'One or more attachment upload reservations are unavailable' using errcode = 'P0001';
    end if;

    if exists (
        select 1
        from public.media_uploads u
        where u.attachment_id = any(p_attachment_ids)
          and not exists (
              select 1
              from storage.objects o
              where o.bucket_id = 'chat-attachments'
                and o.name = u.storage_path
                and coalesce(nullif(o.metadata->>'size','')::bigint,-1) = u.file_size_bytes
          )
    ) then
        raise exception 'Uploaded object missing or size verification failed' using errcode = 'P0001';
    end if;

    insert into public.messages(
        id,conversation_id,sender_id,client_message_id,body,message_type,
        reply_to_id,forwarded_from_message_id,metadata
    ) values (
        p_message_id,p_conversation_id,v_user,p_client_message_id,p_caption,p_message_type,
        p_reply_to_message_id,p_forwarded_from_message_id,
        jsonb_build_object('attachment_ids',to_jsonb(p_attachment_ids))
    ) on conflict(sender_id,client_message_id) do nothing;

    select * into v_message
    from public.messages m
    where m.sender_id=v_user and m.client_message_id=p_client_message_id;
    if v_message.id is null
       or v_message.id <> p_message_id
       or v_message.conversation_id <> p_conversation_id
       or v_message.body <> p_caption
       or v_message.message_type <> p_message_type
       or v_message.reply_to_id is distinct from p_reply_to_message_id
       or v_message.forwarded_from_message_id is distinct from p_forwarded_from_message_id then
        raise exception 'Message idempotency key reused with different payload' using errcode = 'P0001';
    end if;

    insert into public.message_attachments(
        id,message_id,conversation_id,uploader_id,attachment_type,storage_path,
        original_filename,mime_type,file_size_bytes
    )
    select u.attachment_id,p_message_id,p_conversation_id,v_user,u.attachment_type,u.storage_path,
           u.original_filename,u.mime_type,u.file_size_bytes
    from public.media_uploads u
    where u.attachment_id = any(p_attachment_ids)
    on conflict(id) do nothing;

    if (select count(*) from public.message_attachments a where a.id=any(p_attachment_ids) and a.message_id=p_message_id) <> cardinality(p_attachment_ids) then
        raise exception 'Attachment registration did not complete' using errcode = 'P0001';
    end if;

    update public.media_uploads
    set upload_status='finalized', uploaded_bytes=file_size_bytes, updated_at=now(), expires_at=now()
    where attachment_id=any(p_attachment_ids);

    return next v_message;
end;
$function$;

create or replace function public.cancel_media_upload(p_operation_id uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $function$
begin
    if auth.uid() is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    update public.media_uploads
    set upload_status='cancelled', updated_at=now(), expires_at=now()
    where id=p_operation_id
      and uploader_id=auth.uid()
      and upload_status='reserved';
end;
$function$;

revoke all on function public.create_media_upload(uuid,uuid,uuid,uuid,text,text,text,bigint) from public, anon;
revoke all on function public.finalize_media_message(uuid,uuid,uuid,text,text,uuid,uuid,uuid[]) from public, anon;
revoke all on function public.cancel_media_upload(uuid) from public, anon;
grant execute on function public.create_media_upload(uuid,uuid,uuid,uuid,text,text,text,bigint) to authenticated;
grant execute on function public.finalize_media_message(uuid,uuid,uuid,text,text,uuid,uuid,uuid[]) to authenticated;
grant execute on function public.cancel_media_upload(uuid) to authenticated;

insert into storage.buckets(id,name,public,file_size_limit,allowed_mime_types)
values (
    'chat-attachments','chat-attachments',false,52428800,
    array[
        'image/jpeg','image/png','image/webp','image/gif',
        'video/mp4','video/quicktime','video/webm',
        'audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm',
        'application/pdf','text/plain','application/msword',
        'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
        'application/vnd.ms-excel',
        'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
        'application/vnd.ms-powerpoint',
        'application/vnd.openxmlformats-officedocument.presentationml.presentation',
        'application/zip'
    ]
)
on conflict(id) do nothing;

drop policy if exists "Conversation members upload attachments" on storage.objects;
drop policy if exists "Conversation members read attachments" on storage.objects;
drop policy if exists "TapChat media reservation uploads" on storage.objects;
drop policy if exists "TapChat registered media reads" on storage.objects;

create policy "TapChat media reservation uploads"
on storage.objects for insert to authenticated
with check (
    bucket_id = 'chat-attachments'
    and private.can_upload_chat_attachment_path(name)
);

create policy "TapChat registered media reads"
on storage.objects for select to authenticated
using (
    bucket_id = 'chat-attachments'
    and private.can_read_chat_attachment_path(name)
);

drop policy if exists "TapChat owners delete cancelled uploads" on storage.objects;
create policy "TapChat owners delete cancelled uploads"
on storage.objects for delete to authenticated
using (
    bucket_id = 'chat-attachments'
    and private.can_delete_chat_attachment_path(name)
);

commit;

    ),
    constraint message_attachments_thumbnail_path_format check (
        thumbnail_storage_path is null
        or thumbnail_storage_path ~* '^[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}\.(jpg|png|webp|gif)$'
    )
);

create index if not exists message_attachments_message_created_idx
    on public.message_attachments(message_id, created_at, id);
create index if not exists message_attachments_conversation_created_idx
    on public.message_attachments(conversation_id, created_at desc);
create index if not exists message_attachments_uploader_idx
    on public.message_attachments(uploader_id, created_at desc);

create table if not exists public.media_uploads (
    id uuid primary key,
    uploader_id uuid not null references auth.users(id) on delete cascade,
    conversation_id uuid not null references public.conversations(id) on delete cascade,
    message_id uuid not null,
    attachment_id uuid not null unique,
    attachment_type text not null check (attachment_type in ('IMAGE','VIDEO','AUDIO','VOICE','DOCUMENT')),
    storage_path text not null unique,
    original_filename text not null check (
        length(original_filename) between 1 and 255
        and position('/' in original_filename) = 0
        and position(chr(92) in original_filename) = 0
        and original_filename !~ '[[:cntrl:]]'
    ),
    mime_type text not null,
    file_size_bytes bigint not null check (file_size_bytes between 1 and 52428800),
    uploaded_bytes bigint not null default 0 check (uploaded_bytes between 0 and file_size_bytes),
    upload_status text not null default 'reserved' check (upload_status in ('reserved','finalized','cancelled','expired')),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    expires_at timestamptz not null default (now() + interval '24 hours'),
    constraint media_uploads_path_format check (
        storage_path ~* '^[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}/[0-9a-f-]{36}\.(jpg|png|webp|gif|mp4|mov|webm|mp3|m4a|aac|ogg|wav|weba|pdf|txt|doc|docx|xls|xlsx|ppt|pptx|zip)$'
    )
);
create index if not exists media_uploads_expiry_idx
    on public.media_uploads(expires_at) where upload_status = 'reserved';
create index if not exists media_uploads_conversation_idx
    on public.media_uploads(conversation_id, created_at desc);

alter table public.message_attachments enable row level security;
alter table public.media_uploads enable row level security;
revoke all on public.message_attachments from public, anon, authenticated;
revoke all on public.media_uploads from public, anon, authenticated;
grant select on public.message_attachments to authenticated;

drop policy if exists "Active members can read message attachments" on public.message_attachments;
create policy "Active members can read message attachments"
on public.message_attachments for select to authenticated
using (
    private.is_active_conversation_member(conversation_id)
    and exists (
        select 1 from public.messages m
        where m.id = message_id
          and m.conversation_id = message_attachments.conversation_id
          and m.deleted_at is null
    )
    and not exists (
        select 1 from public.message_user_deletions d
        where d.message_id = message_attachments.message_id
          and d.user_id = (select auth.uid())
    )
);

create or replace function private.can_upload_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1
        from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status = 'reserved'
          and u.expires_at > now()
          and private.is_active_conversation_member(u.conversation_id)
    );
$function$;

create or replace function private.can_read_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1
        from public.message_attachments a
        join public.messages m on m.id = a.message_id and m.conversation_id = a.conversation_id
        where (a.storage_path = p_path or a.thumbnail_storage_path = p_path)
          and m.deleted_at is null
          and private.is_active_conversation_member(a.conversation_id)
          and not exists (
              select 1 from public.message_user_deletions d
              where d.message_id = a.message_id and d.user_id = auth.uid()
          )
    ) or exists (
        select 1 from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status in ('reserved','cancelled')
    );
$function$;
revoke all on function private.can_upload_chat_attachment_path(text) from public, anon;
revoke all on function private.can_read_chat_attachment_path(text) from public, anon;
create or replace function private.can_delete_chat_attachment_path(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $function$
    select auth.uid() is not null and exists (
        select 1 from public.media_uploads u
        where u.storage_path = p_path
          and u.uploader_id = auth.uid()
          and u.upload_status = 'cancelled'
    );
$function$;
revoke all on function private.can_delete_chat_attachment_path(text) from public, anon;
grant execute on function private.can_upload_chat_attachment_path(text) to authenticated;
grant execute on function private.can_read_chat_attachment_path(text) to authenticated;
grant execute on function private.can_delete_chat_attachment_path(text) to authenticated;

create or replace function public.create_media_upload(
    p_operation_id uuid,
    p_conversation_id uuid,
    p_message_id uuid,
    p_attachment_id uuid,
    p_attachment_type text,
    p_original_filename text,
    p_mime_type text,
    p_file_size_bytes bigint
)
returns table(attachment_id uuid, storage_path text, expires_at timestamptz)
language plpgsql
security definer
set search_path = ''
as $function$
declare
    v_user uuid := auth.uid();
    v_path text;
    v_existing public.media_uploads%rowtype;
    v_expires timestamptz;
    v_mime_allowed boolean;
begin
    if v_user is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    if p_operation_id is null or p_conversation_id is null or p_message_id is null or p_attachment_id is null then
        raise exception 'Invalid media upload identifiers' using errcode = '22023';
    end if;
    if not private.is_active_conversation_member(p_conversation_id) then
        raise exception 'Conversation not found' using errcode = 'P0001';
    end if;
    if p_attachment_type not in ('IMAGE','VIDEO','AUDIO','VOICE','DOCUMENT')
       or p_file_size_bytes not between 1 and 52428800
       or p_original_filename is null
       or length(p_original_filename) not between 1 and 255
       or position('/' in p_original_filename) > 0
       or position(chr(92) in p_original_filename) > 0
       or p_original_filename ~ '[[:cntrl:]]' then
        raise exception 'Invalid attachment metadata' using errcode = '22023';
    end if;

    v_mime_allowed := case p_attachment_type
        when 'IMAGE' then p_mime_type in ('image/jpeg','image/png','image/webp','image/gif')
        when 'VIDEO' then p_mime_type in ('video/mp4','video/quicktime','video/webm')
        when 'AUDIO' then p_mime_type in ('audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm')
        when 'VOICE' then p_mime_type in ('audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm')
        when 'DOCUMENT' then p_mime_type in (
            'application/pdf','text/plain','application/msword',
            'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
            'application/vnd.ms-excel',
            'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
            'application/vnd.ms-powerpoint',
            'application/vnd.openxmlformats-officedocument.presentationml.presentation',
            'application/zip'
        )
        else false
    end;
    if not coalesce(v_mime_allowed,false) then
        raise exception 'Unsupported attachment MIME type' using errcode = '22023';
    end if;

    v_path := p_conversation_id::text || '/' || v_user::text || '/' || p_message_id::text || '/' || p_attachment_id::text;
    select * into v_existing from public.media_uploads u where u.id = p_operation_id for update;
    if found then
        if v_existing.uploader_id is distinct from v_user
           or v_existing.conversation_id is distinct from p_conversation_id
           or v_existing.message_id is distinct from p_message_id
           or v_existing.attachment_id is distinct from p_attachment_id
           or v_existing.attachment_type is distinct from p_attachment_type
           or v_existing.original_filename is distinct from p_original_filename
           or v_existing.mime_type is distinct from p_mime_type
           or v_existing.file_size_bytes is distinct from p_file_size_bytes
           or v_existing.storage_path is distinct from v_path
           or v_existing.upload_status not in ('reserved','finalized')
           or (v_existing.upload_status = 'reserved' and v_existing.expires_at <= now()) then
            raise exception 'Upload operation ID is expired or was reused with different metadata' using errcode = 'P0001';
        end if;
        return query select v_existing.attachment_id, v_existing.storage_path, v_existing.expires_at;
        return;
    end if;

    v_expires := now() + interval '24 hours';
    insert into public.media_uploads(
        id,uploader_id,conversation_id,message_id,attachment_id,attachment_type,
        storage_path,original_filename,mime_type,file_size_bytes,expires_at
    ) values (
        p_operation_id,v_user,p_conversation_id,p_message_id,p_attachment_id,p_attachment_type,
        v_path,p_original_filename,p_mime_type,p_file_size_bytes,v_expires
    );
    return query select p_attachment_id, v_path, v_expires;
end;
$function$;

create or replace function public.finalize_media_message(
    p_conversation_id uuid,
    p_message_id uuid,
    p_client_message_id uuid,
    p_caption text,
    p_message_type text,
    p_reply_to_message_id uuid,
    p_forwarded_from_message_id uuid,
    p_attachment_ids uuid[]
)
returns setof public.messages
language plpgsql
security definer
set search_path = ''
as $function$
declare
    v_user uuid := auth.uid();
    v_message public.messages%rowtype;
    v_count integer;
    v_expected_type text;
begin
    if v_user is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    if not private.is_active_conversation_member(p_conversation_id) then
        raise exception 'Conversation not found' using errcode = 'P0001';
    end if;
    if p_message_id is null or p_client_message_id is null
       or p_message_type not in ('image','video','audio','voice','document')
       or p_caption is null or length(p_caption) > 10000
       or p_attachment_ids is null
       or cardinality(p_attachment_ids) not between 1 and 10 then
        raise exception 'Invalid media message payload' using errcode = '22023';
    end if;
    if cardinality(p_attachment_ids) <> (select count(distinct x) from unnest(p_attachment_ids) as x) then
        raise exception 'Duplicate attachment identifiers' using errcode = '22023';
    end if;
    if p_reply_to_message_id is not null and not exists (
        select 1 from public.messages m
        where m.id=p_reply_to_message_id and m.conversation_id=p_conversation_id and m.deleted_at is null
    ) then
        raise exception 'Reply target unavailable' using errcode = '22023';
    end if;
    if p_forwarded_from_message_id is not null and not exists (
        select 1 from public.messages m
        where m.id=p_forwarded_from_message_id
          and private.is_active_conversation_member(m.conversation_id)
          and m.deleted_at is null
    ) then
        raise exception 'Forward source unavailable' using errcode = '22023';
    end if;

    v_expected_type := upper(p_message_type);
    select count(*) into v_count
    from public.media_uploads u
    where u.attachment_id = any(p_attachment_ids)
      and u.uploader_id = v_user
      and u.conversation_id = p_conversation_id
      and u.message_id = p_message_id
      and u.attachment_type = v_expected_type
      and u.upload_status in ('reserved','finalized')
      and (u.upload_status = 'finalized' or u.expires_at > now());
    if v_count <> cardinality(p_attachment_ids) then
        raise exception 'One or more attachment upload reservations are unavailable' using errcode = 'P0001';
    end if;

    if exists (
        select 1
        from public.media_uploads u
        where u.attachment_id = any(p_attachment_ids)
          and not exists (
              select 1
              from storage.objects o
              where o.bucket_id = 'chat-attachments'
                and o.name = u.storage_path
                and coalesce(nullif(o.metadata->>'size','')::bigint,-1) = u.file_size_bytes
          )
    ) then
        raise exception 'Uploaded object missing or size verification failed' using errcode = 'P0001';
    end if;

    insert into public.messages(
        id,conversation_id,sender_id,client_message_id,body,message_type,
        reply_to_id,forwarded_from_message_id,metadata
    ) values (
        p_message_id,p_conversation_id,v_user,p_client_message_id,p_caption,p_message_type,
        p_reply_to_message_id,p_forwarded_from_message_id,
        jsonb_build_object('attachment_ids',to_jsonb(p_attachment_ids))
    ) on conflict(sender_id,client_message_id) do nothing;

    select * into v_message
    from public.messages m
    where m.sender_id=v_user and m.client_message_id=p_client_message_id;
    if v_message.id is null
       or v_message.id <> p_message_id
       or v_message.conversation_id <> p_conversation_id
       or v_message.body <> p_caption
       or v_message.message_type <> p_message_type
       or v_message.reply_to_id is distinct from p_reply_to_message_id
       or v_message.forwarded_from_message_id is distinct from p_forwarded_from_message_id then
        raise exception 'Message idempotency key reused with different payload' using errcode = 'P0001';
    end if;

    insert into public.message_attachments(
        id,message_id,conversation_id,uploader_id,attachment_type,storage_path,
        original_filename,mime_type,file_size_bytes
    )
    select u.attachment_id,p_message_id,p_conversation_id,v_user,u.attachment_type,u.storage_path,
           u.original_filename,u.mime_type,u.file_size_bytes
    from public.media_uploads u
    where u.attachment_id = any(p_attachment_ids)
    on conflict(id) do nothing;

    if (select count(*) from public.message_attachments a where a.id=any(p_attachment_ids) and a.message_id=p_message_id) <> cardinality(p_attachment_ids) then
        raise exception 'Attachment registration did not complete' using errcode = 'P0001';
    end if;

    update public.media_uploads
    set upload_status='finalized', uploaded_bytes=file_size_bytes, updated_at=now(), expires_at=now()
    where attachment_id=any(p_attachment_ids);

    return next v_message;
end;
$function$;

create or replace function public.cancel_media_upload(p_operation_id uuid)
returns void
language plpgsql
security definer
set search_path = ''
as $function$
begin
    if auth.uid() is null then
        raise exception 'Authentication required' using errcode = '28000';
    end if;
    update public.media_uploads
    set upload_status='cancelled', updated_at=now(), expires_at=now()
    where id=p_operation_id
      and uploader_id=auth.uid()
      and upload_status='reserved';
end;
$function$;

revoke all on function public.create_media_upload(uuid,uuid,uuid,uuid,text,text,text,bigint) from public, anon;
revoke all on function public.finalize_media_message(uuid,uuid,uuid,text,text,uuid,uuid,uuid[]) from public, anon;
revoke all on function public.cancel_media_upload(uuid) from public, anon;
grant execute on function public.create_media_upload(uuid,uuid,uuid,uuid,text,text,text,bigint) to authenticated;
grant execute on function public.finalize_media_message(uuid,uuid,uuid,text,text,uuid,uuid,uuid[]) to authenticated;
grant execute on function public.cancel_media_upload(uuid) to authenticated;

insert into storage.buckets(id,name,public,file_size_limit,allowed_mime_types)
values (
    'chat-attachments','chat-attachments',false,52428800,
    array[
        'image/jpeg','image/png','image/webp','image/gif',
        'video/mp4','video/quicktime','video/webm',
        'audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm',
        'application/pdf','text/plain','application/msword',
        'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
        'application/vnd.ms-excel',
        'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
        'application/vnd.ms-powerpoint',
        'application/vnd.openxmlformats-officedocument.presentationml.presentation',
        'application/zip'
    ]
)
on conflict(id) do nothing;

drop policy if exists "Conversation members upload attachments" on storage.objects;
drop policy if exists "Conversation members read attachments" on storage.objects;
drop policy if exists "TapChat media reservation uploads" on storage.objects;
drop policy if exists "TapChat registered media reads" on storage.objects;

create policy "TapChat media reservation uploads"
on storage.objects for insert to authenticated
with check (
    bucket_id = 'chat-attachments'
    and private.can_upload_chat_attachment_path(name)
);

create policy "TapChat registered media reads"
on storage.objects for select to authenticated
using (
    bucket_id = 'chat-attachments'
    and private.can_read_chat_attachment_path(name)
);

drop policy if exists "TapChat owners delete cancelled uploads" on storage.objects;
create policy "TapChat owners delete cancelled uploads"
on storage.objects for delete to authenticated
using (
    bucket_id = 'chat-attachments'
    and private.can_delete_chat_attachment_path(name)
);

commit;
