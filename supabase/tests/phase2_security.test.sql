create extension if not exists pgtap with schema extensions;
set search_path=public,extensions;
begin;
select plan(62);

-- Schema, grants and RLS capability checks.
select has_table('public','user_settings','settings table exists');
select has_table('public','user_devices','device table exists');
select has_table('public','user_blocks','blocks table exists');
select has_table('public','user_reports','reports table exists');
select has_table('private','profile_contacts','private phone table exists');
select has_table('private','profile_search_limits','private search rate limit table exists');
select has_column('public','profiles','about','about field exists');
select has_column('public','profiles','last_seen_at','presence timestamp exists');
select has_column('public','profiles','is_online','online field exists');
select ok(not exists(select 1 from information_schema.columns where table_schema='public' and table_name='profiles' and column_name='phone_number'),'phone is not in public profiles');
select ok(not has_table_privilege('authenticated','private.profile_contacts','SELECT'),'authenticated cannot read private phone table');
select ok(not has_table_privilege('authenticated','private.profile_search_limits','SELECT'),'authenticated cannot read search counters');
select ok(not has_column_privilege('authenticated','public.profiles','last_seen_at','SELECT'),'last seen is not directly readable');
select ok(not has_column_privilege('authenticated','public.profiles','is_online','SELECT'),'online state is not directly readable');
select ok(has_column_privilege('authenticated','public.profiles','about','SELECT'),'public about is readable');
select ok(not has_table_privilege('authenticated','public.profiles','INSERT'),'profiles are created by auth trigger');
select ok(has_table_privilege('authenticated','public.user_settings','SELECT'),'settings select grant exists with RLS');
select ok(has_table_privilege('authenticated','public.user_devices','SELECT'),'device select grant exists with RLS');
select ok(has_column_privilege('authenticated','public.user_blocks','blocked_id','INSERT'),'block insert limited to target column');
select ok(not has_table_privilege('authenticated','public.user_reports','UPDATE'),'report status cannot be updated by reporter');
select ok(not has_column_privilege('authenticated','public.user_reports','status','UPDATE'),'report status has no direct column UPDATE grant');
select ok(has_function_privilege('authenticated','public.set_my_username(text)','EXECUTE'),'user can set own username');
select ok(has_function_privilege('authenticated','public.search_profiles(text,integer)','EXECUTE'),'legacy search RPC remains privacy-aware');
select ok(has_function_privilege('authenticated','public.get_my_phone_discoverable()','EXECUTE'),'user can read own phone discovery preference');
select ok(not has_function_privilege('authenticated','public.lookup_phone_discovery(uuid,text)','EXECUTE'),'client cannot call trusted phone lookup');
select ok(has_function_privilege('service_role','public.lookup_phone_discovery(uuid,text)','EXECUTE'),'trusted server can call phone lookup');
select ok(exists(select 1 from storage.buckets where id='profile-images' and public=false and file_size_limit=5242880),'profile image bucket is private and size limited');
select ok(exists(select 1 from pg_publication_tables where pubname='supabase_realtime' and schemaname='public' and tablename='user_settings'),'user settings is in Realtime publication');

-- Disposable Auth fixtures. The Auth trigger must create profiles and settings.
insert into auth.users(id,aud,role,email,encrypted_password,email_confirmed_at,created_at,updated_at)
values
('10000000-0000-4000-8000-000000000001','authenticated','authenticated','phase2-user-one@example.invalid','test-only-hash',now(),now(),now()),
('10000000-0000-4000-8000-000000000002','authenticated','authenticated','phase2-user-two@example.invalid','test-only-hash',now(),now(),now());
select is((select count(*) from public.user_settings where user_id in
  ('10000000-0000-4000-8000-000000000001','10000000-0000-4000-8000-000000000002')),2::bigint,'Auth trigger creates settings for new users');

-- User one: self-service username, device, block and report operations.
select set_config('request.jwt.claim.sub','10000000-0000-4000-8000-000000000001',true);
set local role authenticated;
select public.set_my_username('phase2userone');
select is((select count(*) from public.user_settings),1::bigint,'user one sees only own settings');
select public.register_user_device('20000000-0000-4000-8000-000000000001','Test Android','android',null);
select is((select count(*) from public.user_devices),1::bigint,'user one can register own device');
select public.register_user_device('20000000-0000-4000-8000-000000000001','Renamed Android','android',null);
select is((select count(*) from public.user_devices),1::bigint,'device registration is idempotent');
insert into public.user_blocks(blocked_id) values('10000000-0000-4000-8000-000000000002');
select is((select count(*) from public.user_blocks),1::bigint,'user one can create own block');
select is((select count(*) from public.search_profiles_page('phase2usertwo',20,0)),0::bigint,'new search hides blocked profile');
select is((select count(*) from public.search_profiles('phase2usertwo',20)),0::bigint,'legacy search also hides blocked profile');
DO $search_limit$ BEGIN FOR i IN 1..58 LOOP PERFORM 1 FROM public.search_profiles_page('phase2usertwo',20,0); END LOOP; END $search_limit$;
select throws_ok($q$select * from public.search_profiles_page('phase2usertwo',20,0)$q$,'P0001',null,'username search is rate-limited per user');
insert into public.user_reports(reported_user_id,reason,description)
values('10000000-0000-4000-8000-000000000002','spam','isolated policy test');
select is((select count(*) from public.user_reports),1::bigint,'user one can submit own report');
select throws_ok(
  $$update public.user_reports set status='resolved' where reporter_id='10000000-0000-4000-8000-000000000001'$$,
  '42501',null,'reporter cannot change moderation status'
);
select is(public.get_my_phone_discoverable(),false,'phone discovery defaults to disabled');
select throws_ok(
  $$select public.set_my_phone_discoverable(true)$$,
  '22023',null,'phone discovery cannot be enabled without a verified phone'
);
select public.update_my_presence(false);
select is((select count(*) from public.get_profile_presence('10000000-0000-4000-8000-000000000002')),0::bigint,'presence RPC hides a blocked profile');
reset role;

-- Seed one private object as database owner to test Storage RLS visibility.
insert into storage.objects(bucket_id,name,owner,owner_id,metadata)
values(
  'profile-images',
  '10000000-0000-4000-8000-000000000001/20000000-0000-4000-8000-000000000002.jpg',
  '10000000-0000-4000-8000-000000000001',
  '10000000-0000-4000-8000-000000000001',
  '{"mimetype":"image/jpeg","size":4}'::jsonb
);

-- User two cannot read or mutate user one's private rows or bypass phone discovery.
select set_config('request.jwt.claim.sub','10000000-0000-4000-8000-000000000002',true);
set local role authenticated;
select public.set_my_username('phase2usertwo');
reset role;
update auth.users set phone='+15555550124',phone_confirmed_at=now()
where id='10000000-0000-4000-8000-000000000002';
set local role authenticated;
select public.set_my_phone_discoverable(true);
select is(public.get_my_phone_discoverable(),true,'target can explicitly opt in after phone verification');
reset role;
delete from public.user_blocks
where blocker_id='10000000-0000-4000-8000-000000000001'
  and blocked_id='10000000-0000-4000-8000-000000000002';
set local role service_role;
select is((select count(*) from public.lookup_phone_discovery(
  '10000000-0000-4000-8000-000000000001','+15555550124')),1::bigint,'trusted exact phone lookup returns an opted-in target');
reset role;
insert into public.user_blocks(blocker_id,blocked_id)
values('10000000-0000-4000-8000-000000000001','10000000-0000-4000-8000-000000000002');
set local role service_role;
select is((select count(*) from public.lookup_phone_discovery(
  '10000000-0000-4000-8000-000000000001','+15555550124')),0::bigint,'trusted phone lookup hides blocked targets');
reset role;

-- Phone discovery must fail closed with an explicit rate-limit error.
set local role service_role;
DO $phone_rate_limit$
BEGIN
  FOR i IN 1..30 LOOP
    PERFORM * FROM public.lookup_phone_discovery('10000000-0000-4000-8000-000000000002','+15555550124');
  END LOOP;
END;
$phone_rate_limit$;
select throws_ok(
  $q$select * from public.lookup_phone_discovery('10000000-0000-4000-8000-000000000002','+15555550124')$q$,
  'P0001',null,'phone discovery is rate-limited per user'
);
reset role;
set local role authenticated;
select is((select count(*) from public.user_settings),1::bigint,'user two sees only own settings');
select is((select count(*) from public.user_devices),0::bigint,'user two cannot read user one devices');
select is((select count(*) from public.user_blocks),0::bigint,'user two cannot read user one blocks');
select is((select count(*) from public.user_reports),0::bigint,'user two cannot read user one reports');
select throws_ok($q$select * from private.profile_contacts$q$,'42501',null,'authenticated cannot read private phone records');
select throws_ok($q$select * from private.profile_search_limits$q$,'42501',null,'authenticated cannot read private search counters');
select throws_ok(
  $$select * from public.lookup_phone_discovery('10000000-0000-4000-8000-000000000002','+15555550123')$$,
  '42501',null,'authenticated cannot call trusted phone lookup'
);
update public.user_settings set notifications_enabled=false
where user_id='10000000-0000-4000-8000-000000000001';
reset role;
select is((select notifications_enabled from public.user_settings
  where user_id='10000000-0000-4000-8000-000000000001'),true,'user two cannot update user one settings');
set local role authenticated;
update public.profiles set display_name='Impersonated'
where id='10000000-0000-4000-8000-000000000001';
reset role;
select ok((select display_name<>'Impersonated' from public.profiles
  where id='10000000-0000-4000-8000-000000000001'),'user two cannot update user one profile');
set local role authenticated;
select throws_ok(
  $$insert into public.user_blocks(blocker_id,blocked_id) values('10000000-0000-4000-8000-000000000001','10000000-0000-4000-8000-000000000002')$$,
  '42501',null,'user two cannot create a block for user one'
);
select throws_ok(
  $$insert into public.user_reports(reporter_id,reported_user_id,reason) values('10000000-0000-4000-8000-000000000001','10000000-0000-4000-8000-000000000002','spam')$$,
  '42501',null,'user two cannot submit a report as user one'
);
select throws_ok(
  $$select public.set_my_username('PHASE2USERONE')$$,
  '23505',null,'username uniqueness is case-insensitive'
);
select is((select count(*) from public.search_profiles_page('phase2userone',20,0)),0::bigint,'user two cannot discover a user who blocked them');
select is((select count(*) from public.get_profile_presence('10000000-0000-4000-8000-000000000001')),0::bigint,'user two cannot read presence of a user who blocked them');
select is((select count(*) from storage.objects where bucket_id='profile-images' and name like '10000000-0000-4000-8000-000000000001/%'),0::bigint,'blocked user cannot read another profile image');
select is(public.can_view_profile_image('10000000-0000-4000-8000-000000000001'),false,'Storage visibility helper respects blocks');
select throws_ok(
  $$insert into storage.objects(bucket_id,name,owner,owner_id,metadata)
    values('profile-images','10000000-0000-4000-8000-000000000001/30000000-0000-4000-8000-000000000003.jpg',
      '10000000-0000-4000-8000-000000000002','10000000-0000-4000-8000-000000000002','{"mimetype":"image/jpeg","size":4}'::jsonb)$$,
  '42501',null,'user two cannot upload into another user folder'
);
select * from finish();
rollback;
