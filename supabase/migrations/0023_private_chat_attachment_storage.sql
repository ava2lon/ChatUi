-- Private attachment storage: conversation-scoped paths and membership-gated access.
insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
values (
  'chat-attachments', 'chat-attachments', false, 52428800,
  array['image/jpeg','image/png','image/webp','image/gif','video/mp4','video/quicktime','video/webm',
    'audio/mpeg','audio/mp4','audio/aac','audio/ogg','audio/wav','audio/webm','application/pdf','text/plain',
    'application/msword','application/vnd.openxmlformats-officedocument.wordprocessingml.document',
    'application/vnd.ms-excel','application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
    'application/vnd.ms-powerpoint','application/vnd.openxmlformats-officedocument.presentationml.presentation','application/zip']
)
on conflict (id) do update set public=false, file_size_limit=excluded.file_size_limit, allowed_mime_types=excluded.allowed_mime_types;

drop policy if exists "Conversation members upload attachments" on storage.objects;
create policy "Conversation members upload attachments" on storage.objects for insert to authenticated
with check (
 bucket_id='chat-attachments'
 and (storage.foldername(name))[1] ~* '^[0-9a-f-]{36}$'
 and (storage.foldername(name))[2]=auth.uid()::text
 and private.is_conversation_member(((storage.foldername(name))[1])::uuid)
);
drop policy if exists "Conversation members read attachments" on storage.objects;
create policy "Conversation members read attachments" on storage.objects for select to authenticated
using (
 bucket_id='chat-attachments'
 and (storage.foldername(name))[1] ~* '^[0-9a-f-]{36}$'
 and private.is_conversation_member(((storage.foldername(name))[1])::uuid)
);

create or replace function private.send_attachment_message(
 p_conversation_id uuid,p_client_message_id uuid,p_body text,p_attachment_path text,
 p_file_name text,p_mime_type text,p_size_bytes bigint,p_message_type text
) returns setof public.messages language plpgsql security definer set search_path=''
as $$
declare v_user_id uuid:=auth.uid(); v_object_name text;
begin
 if v_user_id is null then raise exception 'Authentication required' using errcode='28000'; end if;
 if not private.is_conversation_member(p_conversation_id) then raise exception 'Conversation membership required' using errcode='42501'; end if;
 if p_message_type not in ('image','video','audio','document') then raise exception 'Unsupported attachment type'; end if;
 if p_size_bytes<1 or p_size_bytes>52428800 then raise exception 'Attachment must be between 1 byte and 50 MB'; end if;
 if p_file_name is null or length(p_file_name)<1 or length(p_file_name)>255 then raise exception 'Invalid attachment filename'; end if;
 if p_mime_type is null or length(p_mime_type)>127 then raise exception 'Invalid attachment MIME type'; end if;
 if p_attachment_path is null or split_part(p_attachment_path,'/',1)<>p_conversation_id::text
   or split_part(p_attachment_path,'/',2)<>v_user_id::text or split_part(p_attachment_path,'/',3)='' then
   raise exception 'Attachment path does not belong to this sender and conversation';
 end if;
 select name into v_object_name from storage.objects
 where bucket_id='chat-attachments' and name=p_attachment_path and owner_id=v_user_id::text
   and coalesce((metadata->>'size')::bigint,0)=p_size_bytes and metadata->>'mimetype'=p_mime_type;
 if v_object_name is null then raise exception 'Uploaded attachment was not found or its metadata does not match'; end if;
 return query insert into public.messages(id,conversation_id,sender_id,client_message_id,body,message_type,metadata,created_at)
 values(p_client_message_id,p_conversation_id,v_user_id,p_client_message_id,coalesce(nullif(p_body,''),p_file_name),
   p_message_type,jsonb_build_object('storage_bucket','chat-attachments','storage_path',p_attachment_path,
   'file_name',p_file_name,'mime_type',p_mime_type,'size_bytes',p_size_bytes),now())
 on conflict(sender_id,client_message_id) do update set client_message_id=excluded.client_message_id returning *;
end;
$$;
revoke all on function private.send_attachment_message(uuid,uuid,text,text,text,text,bigint,text) from public,anon,authenticated;
grant execute on function private.send_attachment_message(uuid,uuid,text,text,text,text,bigint,text) to authenticated;
create or replace function public.send_attachment_message(
 p_conversation_id uuid,p_client_message_id uuid,p_body text,p_attachment_path text,
 p_file_name text,p_mime_type text,p_size_bytes bigint,p_message_type text
) returns setof public.messages language sql security invoker set search_path=''
as $$ select * from private.send_attachment_message(p_conversation_id,p_client_message_id,p_body,p_attachment_path,p_file_name,p_mime_type,p_size_bytes,p_message_type); $$;
revoke all on function public.send_attachment_message(uuid,uuid,text,text,text,text,bigint,text) from public,anon;
grant execute on function public.send_attachment_message(uuid,uuid,text,text,text,text,bigint,text) to authenticated;
