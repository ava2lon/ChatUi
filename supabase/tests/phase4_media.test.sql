create extension if not exists pgtap with schema extensions;
set search_path=public,extensions;
begin;
select plan(31);

select has_table('public','message_attachments','attachment metadata table exists');
select has_table('public','media_uploads','upload reservation table exists');
select ok((select relrowsecurity from pg_class where oid='public.message_attachments'::regclass),'attachment metadata RLS is enabled');
select ok((select relrowsecurity from pg_class where oid='public.media_uploads'::regclass),'upload reservation RLS is enabled');
select ok(not has_table_privilege('authenticated','public.message_attachments','INSERT'),'clients cannot directly register attachments');
select ok(not has_table_privilege('authenticated','public.message_attachments','UPDATE'),'clients cannot directly alter attachment metadata');
select ok(not has_table_privilege('authenticated','public.media_uploads','SELECT'),'clients cannot inspect upload reservations directly');
select ok(not has_table_privilege('authenticated','public.media_uploads','INSERT'),'clients cannot create upload reservations directly');
select ok(position('voice' in pg_get_constraintdef((select oid from pg_constraint where conname='messages_message_type_check'))) > 0,'voice is an allowed message type');
select has_function('public','create_media_upload',array['uuid','uuid','uuid','uuid','text','text','text','bigint','integer','integer','bigint','text','bigint','jsonb'],'upload reservation RPC exists');
select has_function('public','finalize_media_message',array['uuid','uuid','uuid','text','text','uuid','uuid','uuid[]'],'media message finalization RPC exists');
select has_function('public','cancel_media_upload',array['uuid'],'upload cancellation RPC exists');
select ok(has_function_privilege('authenticated','public.create_media_upload(uuid,uuid,uuid,uuid,text,text,text,bigint,integer,integer,bigint,text,bigint,jsonb)','EXECUTE'),'authenticated can reserve uploads');
select ok(not has_function_privilege('anon','public.create_media_upload(uuid,uuid,uuid,uuid,text,text,text,bigint,integer,integer,bigint,text,bigint,jsonb)','EXECUTE'),'anonymous users cannot reserve uploads');
select ok(has_function_privilege('authenticated','public.finalize_media_message(uuid,uuid,uuid,text,text,uuid,uuid,uuid[])','EXECUTE'),'authenticated can finalize media messages');
select ok(not has_function_privilege('anon','public.finalize_media_message(uuid,uuid,uuid,text,text,uuid,uuid,uuid[])','EXECUTE'),'anonymous users cannot finalize media messages');
select ok(position('media_uploads' in pg_get_functiondef('private.can_upload_chat_attachment_path(text)'::regprocedure))>0,'Storage upload helper requires a matching reservation');
select ok(position('message_attachments' in pg_get_functiondef('private.can_read_chat_attachment_path(text)'::regprocedure))>0,'Storage read helper requires a registered attachment');
select has_function('private','can_delete_chat_attachment_path',array['text'],'abandoned object deletion helper exists');
select ok(exists(select 1 from pg_policies where schemaname='storage' and tablename='objects' and policyname='TapChat media reservation uploads' and cmd='INSERT'),'Storage upload policy is reservation-scoped');
select ok(exists(select 1 from pg_policies where schemaname='storage' and tablename='objects' and policyname='TapChat registered media reads' and cmd='SELECT'),'Storage download policy is registration-scoped');
select has_function('private','can_delete_queued_chat_attachment_path',array['text'],'queued object deletion helper exists');
select ok(exists(select 1 from pg_policies where schemaname='storage' and tablename='objects' and policyname='TapChat owners delete cancelled or queued media' and cmd='DELETE' and qual like '%can_delete_chat_attachment_path%' and qual like '%can_delete_queued_chat_attachment_path%'),'pending object deletion is uploader-scoped');
select is((select public from storage.buckets where id='chat-attachments'),false,'chat attachment bucket remains private');
select is((select file_size_limit from storage.buckets where id='chat-attachments'),52428800::bigint,'chat attachment bucket retains 50 MiB cap');

insert into auth.users(id,aud,role,email,encrypted_password,email_confirmed_at,created_at,updated_at)
values
('60000000-0000-4000-8000-000000000001','authenticated','authenticated','media-one@example.invalid','test-only-hash',now(),now(),now()),
('60000000-0000-4000-8000-000000000002','authenticated','authenticated','media-outsider@example.invalid','test-only-hash',now(),now(),now());
insert into public.conversations(id,kind,created_by)
values('70000000-0000-4000-8000-000000000001','direct','60000000-0000-4000-8000-000000000001');
insert into public.conversation_members(conversation_id,user_id,role)
values('70000000-0000-4000-8000-000000000001','60000000-0000-4000-8000-000000000001','admin');

select set_config('request.jwt.claim.sub','60000000-0000-4000-8000-000000000001',true);
set local role authenticated;
select is(
    (select storage_path from public.create_media_upload(
        '80000000-0000-4000-8000-000000000001',
        '70000000-0000-4000-8000-000000000001',
        '90000000-0000-4000-8000-000000000001',
        'a0000000-0000-4000-8000-000000000001',
        'IMAGE','photo.jpg','image/jpeg',1024,null,null,null,null,null,'[]'::jsonb
    )),
    '70000000-0000-4000-8000-000000000001/60000000-0000-4000-8000-000000000001/90000000-0000-4000-8000-000000000001/a0000000-0000-4000-8000-000000000001.jpg',
    'server constructs the collision-resistant path from authorized IDs'
);
select ok(private.can_upload_chat_attachment_path(
    '70000000-0000-4000-8000-000000000001/60000000-0000-4000-8000-000000000001/90000000-0000-4000-8000-000000000001/a0000000-0000-4000-8000-000000000001.jpg'
),'active uploader can upload only its reserved object path');
select is(
    (select storage_path from public.create_media_upload(
        '80000000-0000-4000-8000-000000000001',
        '70000000-0000-4000-8000-000000000001',
        '90000000-0000-4000-8000-000000000001',
        'a0000000-0000-4000-8000-000000000001',
        'IMAGE','photo.jpg','image/jpeg',1024,null,null,null,null,null,'[]'::jsonb
    )),
    '70000000-0000-4000-8000-000000000001/60000000-0000-4000-8000-000000000001/90000000-0000-4000-8000-000000000001/a0000000-0000-4000-8000-000000000001.jpg',
    'repeated upload reservation is idempotent'
);
select throws_ok(
    $$select * from public.create_media_upload(
        '80000000-0000-4000-8000-000000000002',
        '70000000-0000-4000-8000-000000000001',
        '90000000-0000-4000-8000-000000000002',
        'a0000000-0000-4000-8000-000000000002',
        'IMAGE','bad.exe','application/octet-stream',1024,null,null,null,null,null,'[]'::jsonb
    )$$,
    '22023',null,'unsupported MIME types are rejected by the reservation RPC'
);
reset role;

select set_config('request.jwt.claim.sub','60000000-0000-4000-8000-000000000002',true);
set local role authenticated;
select ok(not private.can_upload_chat_attachment_path(
    '70000000-0000-4000-8000-000000000001/60000000-0000-4000-8000-000000000001/90000000-0000-4000-8000-000000000001/a0000000-0000-4000-8000-000000000001.jpg'
),'another account cannot use the uploader reservation');
select throws_ok(
    $$select * from public.create_media_upload(
        '80000000-0000-4000-8000-000000000003',
        '70000000-0000-4000-8000-000000000001',
        '90000000-0000-4000-8000-000000000003',
        'a0000000-0000-4000-8000-000000000003',
        'IMAGE','photo.jpg','image/jpeg',1024,null,null,null,null,null,'[]'::jsonb
    )$$,
    'P0001',null,'non-members cannot reserve uploads for a conversation'
);
reset role;

select * from finish();
rollback;
