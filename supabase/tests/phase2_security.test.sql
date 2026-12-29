begin;
select plan(23);

select has_table('public','user_settings','settings table exists');
select has_table('public','user_devices','device table exists');
select has_table('public','user_blocks','blocks table exists');
select has_table('public','user_reports','reports table exists');
select has_table('private','profile_contacts','private phone table exists');
select has_column('public','profiles','about','about field exists');
select has_column('public','profiles','last_seen_at','presence timestamp exists');
select has_column('public','profiles','is_online','online field exists');
select ok(not exists(select 1 from information_schema.columns where table_schema='public' and table_name='profiles' and column_name='phone_number'),'phone is not in public profiles');
select ok(not has_table_privilege('authenticated','private.profile_contacts','SELECT'),'authenticated cannot read private phone table');
select ok(not has_column_privilege('authenticated','public.profiles','last_seen_at','SELECT'),'last seen is not directly readable');
select ok(not has_column_privilege('authenticated','public.profiles','is_online','SELECT'),'online state is not directly readable');
select ok(has_column_privilege('authenticated','public.profiles','about','SELECT'),'public about is readable');
select ok(not has_table_privilege('authenticated','public.profiles','INSERT'),'profiles are created by auth trigger');
select ok(has_table_privilege('authenticated','public.user_settings','SELECT'),'settings select grant exists with RLS');
select ok(has_table_privilege('authenticated','public.user_devices','SELECT'),'device select grant exists with RLS');
select ok(has_column_privilege('authenticated','public.user_blocks','blocked_id','INSERT'),'block insert limited to target column');
select ok(not has_table_privilege('authenticated','public.user_reports','UPDATE'),'report status cannot be updated by reporter');
select ok(has_function_privilege('authenticated','public.set_my_username(text)','EXECUTE'),'user can set own username');
select ok(not has_function_privilege('authenticated','public.lookup_phone_discovery(uuid,text)','EXECUTE'),'client cannot call phone lookup');
select ok(has_function_privilege('service_role','public.lookup_phone_discovery(uuid,text)','EXECUTE'),'trusted server can call phone lookup');
select ok(exists(select 1 from storage.buckets where id='profile-images' and public=false and file_size_limit=5242880),'profile image bucket is private and size limited');
select ok(exists(select 1 from pg_publication_tables where pubname='supabase_realtime' and schemaname='public' and tablename='user_settings'),'user settings is in Realtime publication');

select * from finish();
rollback;
