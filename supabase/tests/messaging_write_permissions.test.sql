create extension if not exists pgtap with schema extensions;
set search_path=public,extensions;
begin;
select plan(13);

insert into auth.users(id,aud,role,email,encrypted_password,email_confirmed_at,created_at,updated_at)
values
('30000000-0000-4000-8000-000000000001','authenticated','authenticated','msg-one@example.invalid','test-only-hash',now(),now(),now()),
('30000000-0000-4000-8000-000000000002','authenticated','authenticated','msg-two@example.invalid','test-only-hash',now(),now(),now()),
('30000000-0000-4000-8000-000000000003','authenticated','authenticated','msg-outsider@example.invalid','test-only-hash',now(),now(),now());

insert into public.conversations(id,kind,created_by)
values('40000000-0000-4000-8000-000000000001','direct','30000000-0000-4000-8000-000000000001');
insert into public.conversation_members(conversation_id,user_id,role) values
('40000000-0000-4000-8000-000000000001','30000000-0000-4000-8000-000000000001','admin'),
('40000000-0000-4000-8000-000000000001','30000000-0000-4000-8000-000000000002','member');

select ok(not exists(select 1 from information_schema.column_privileges
  where grantee='authenticated' and table_schema='public' and table_name='messages' and privilege_type='INSERT'),
  'authenticated has no direct message INSERT privilege');
select ok(not exists(select 1 from information_schema.column_privileges
  where grantee='authenticated' and table_schema='public' and table_name='messages' and privilege_type='UPDATE'),
  'authenticated has no direct message UPDATE privilege');
select ok(has_function_privilege('authenticated','public.send_message(uuid,uuid,text)','EXECUTE'),'authenticated can use send_message RPC');
select ok(not has_function_privilege('anon','public.send_message(uuid,uuid,text)','EXECUTE'),'anon cannot use send_message RPC');

select set_config('request.jwt.claim.sub','30000000-0000-4000-8000-000000000001',true);
set local role authenticated;
select is((select count(*) from public.send_message(
  '40000000-0000-4000-8000-000000000001','50000000-0000-4000-8000-000000000001','hello'
)),1::bigint,'member can send through the validated RPC');
select is((select count(*) from public.send_message(
  '40000000-0000-4000-8000-000000000001','50000000-0000-4000-8000-000000000001','hello'
)),1::bigint,'same idempotency key and payload returns the original message');
select throws_ok(
  $$select * from public.send_message('40000000-0000-4000-8000-000000000001','50000000-0000-4000-8000-000000000001','changed')$$,
  'P0001',null,'reused idempotency key with different payload is rejected'
);
select throws_ok(
  $$insert into public.messages(conversation_id,sender_id,client_message_id,body) values('40000000-0000-4000-8000-000000000001','30000000-0000-4000-8000-000000000001','50000000-0000-4000-8000-000000000002','bypass')$$,
  '42501',null,'direct message insert is denied'
);
select throws_ok(
  $$update public.messages set created_at=now()+interval '1 day' where id='50000000-0000-4000-8000-000000000001'$$,
  '42501',null,'direct message update and timestamp manipulation are denied'
);
reset role;

select set_config('request.jwt.claim.sub','30000000-0000-4000-8000-000000000003',true);
set local role authenticated;
select throws_ok(
  $$select * from public.send_message('40000000-0000-4000-8000-000000000001','50000000-0000-4000-8000-000000000003','outsider')$$,
  'P0001',null,'non-member cannot send to a conversation'
);
select throws_ok(
  $$select * from public.send_message('40000000-0000-4000-8000-000000000001','50000000-0000-4000-8000-000000000004','   ')$$,
  '22023',null,'blank message is rejected'
);
reset role;

select ok(not has_column_privilege('authenticated','public.messages','sender_id','UPDATE'),'sender identity cannot be directly changed');
select ok(not has_column_privilege('authenticated','public.messages','conversation_id','UPDATE'),'conversation ownership cannot be directly changed');
select * from finish();
rollback;
