-- Applied to the TapChat production project after a transaction-scoped rehearsal against its live schema.
-- Additive account foundation. Existing conversations/messages/status/push/media remain intact.
begin;

alter table public.profiles
  add column if not exists about text,
  add column if not exists last_seen_at timestamptz,
  add column if not exists is_online boolean not null default false;

do $$
begin
  if not exists(select 1 from pg_constraint where conrelid='public.profiles'::regclass and conname='profiles_username_format_check') then
    alter table public.profiles add constraint profiles_username_format_check
      check(username is null or (username=lower(username) and username ~ '^[a-z0-9_]{3,24}$')) not valid;
  end if;
  if not exists(select 1 from pg_constraint where conrelid='public.profiles'::regclass and conname='profiles_about_length_check') then
    alter table public.profiles add constraint profiles_about_length_check
      check(about is null or char_length(about)<=160) not valid;
  end if;
end $$;
alter table public.profiles validate constraint profiles_username_format_check;
alter table public.profiles validate constraint profiles_about_length_check;
create unique index if not exists profiles_username_ci_unique_idx on public.profiles(lower(username)) where username is not null;

-- The existing private schema is already used by deployed RPCs. Preserve its grants.
create schema if not exists private;

create table if not exists public.user_settings(
  user_id uuid primary key references auth.users(id) on delete cascade,
  read_receipts_enabled boolean not null default true,
  last_seen_visibility text not null default 'everyone' check(last_seen_visibility in ('everyone','nobody')),
  profile_photo_visibility text not null default 'everyone' check(profile_photo_visibility in ('everyone','nobody')),
  online_visibility text not null default 'everyone' check(online_visibility in ('everyone','nobody')),
  notifications_enabled boolean not null default true,
  notification_preferences jsonb not null default '{"messages":true,"groups":true,"calls":true,"status":true}'::jsonb
    check(jsonb_typeof(notification_preferences)='object'),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create table if not exists public.user_devices(
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  device_id uuid not null,
  device_name text not null check(char_length(trim(device_name)) between 1 and 80),
  platform text not null default 'android' check(platform='android'),
  push_token text check(push_token is null or char_length(push_token)<=4096),
  last_active_at timestamptz not null default now(),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  unique(user_id,device_id)
);
create index if not exists user_devices_user_last_active_idx on public.user_devices(user_id,last_active_at desc);

create table if not exists public.user_blocks(
  blocker_id uuid not null default auth.uid() references auth.users(id) on delete cascade,
  blocked_id uuid not null references auth.users(id) on delete cascade,
  created_at timestamptz not null default now(),
  primary key(blocker_id,blocked_id),
  check(blocker_id<>blocked_id)
);
create index if not exists user_blocks_blocked_idx on public.user_blocks(blocked_id,blocker_id);

create table if not exists public.user_reports(
  id uuid primary key default gen_random_uuid(),
  reporter_id uuid not null default auth.uid() references auth.users(id) on delete cascade,
  reported_user_id uuid not null references auth.users(id) on delete cascade,
  reason text not null check(reason in ('spam','harassment','impersonation','inappropriate_content','other')),
  description text check(description is null or char_length(description)<=2000),
  created_at timestamptz not null default now(),
  status text not null default 'open' check(status in ('open','reviewing','resolved','dismissed')),
  check(reporter_id<>reported_user_id)
);
create index if not exists user_reports_reporter_created_idx on public.user_reports(reporter_id,created_at desc);
create index if not exists user_reports_reported_created_idx on public.user_reports(reported_user_id,created_at desc);

-- Verified phone data and lookup counters are never exposed through the public API schema.
create table if not exists private.profile_contacts(
  user_id uuid primary key references auth.users(id) on delete cascade,
  phone_number text,
  phone_discoverable boolean not null default false,
  updated_at timestamptz not null default now(),
  check(phone_number is null or phone_number ~ '^\+[1-9][0-9]{7,14}$')
);
create index if not exists profile_contacts_discoverable_phone_idx on private.profile_contacts(phone_number)
  where phone_number is not null and phone_discoverable=true;

create table if not exists private.phone_discovery_limits(
  user_id uuid primary key references auth.users(id) on delete cascade,
  window_started_at timestamptz not null default now(),
  request_count integer not null default 0 check(request_count>=0)
);
create table if not exists private.profile_search_limits(
  user_id uuid primary key references auth.users(id) on delete cascade,
  window_started_at timestamptz not null default now(),
  request_count integer not null default 0 check(request_count>=0),
  updated_at timestamptz not null default now()
);

alter table public.user_settings enable row level security;
alter table public.user_devices enable row level security;
alter table public.user_blocks enable row level security;
alter table public.user_reports enable row level security;
alter table private.profile_contacts enable row level security;
alter table private.phone_discovery_limits enable row level security;
alter table private.profile_search_limits enable row level security;
revoke all on table private.profile_search_limits from public,anon,authenticated;

-- The current profiles SELECT policy is broad. Column grants prevent future presence
-- fields from becoming readable through SELECT * while preserving existing RPC columns.
revoke select,insert,update on public.profiles from authenticated;
revoke insert(id,username,display_name,avatar_path,created_at,updated_at,about,last_seen_at,is_online) on public.profiles from authenticated;
revoke select(id,username,display_name,avatar_path,created_at,updated_at) on public.profiles from authenticated;
revoke update(id,username,display_name,avatar_path,created_at,updated_at) on public.profiles from authenticated;
grant select(id,username,display_name,avatar_path,created_at,updated_at,about) on public.profiles to authenticated;
grant update(username,display_name,avatar_path,about) on public.profiles to authenticated;

grant select on public.user_settings to authenticated;
grant update(read_receipts_enabled,last_seen_visibility,profile_photo_visibility,online_visibility,notifications_enabled,notification_preferences)
  on public.user_settings to authenticated;
grant select on public.user_devices to authenticated;
grant select on public.user_blocks to authenticated;
grant insert(blocked_id) on public.user_blocks to authenticated;
grant delete on public.user_blocks to authenticated;
grant select on public.user_reports to authenticated;
grant insert(reported_user_id,reason,description) on public.user_reports to authenticated;
revoke all on private.profile_contacts from public,anon,authenticated;
revoke all on private.phone_discovery_limits from public,anon,authenticated;

do $$
begin
  if not exists(select 1 from pg_policies where schemaname='public' and tablename='user_settings' and policyname='user_settings_select_own') then
    create policy user_settings_select_own on public.user_settings for select to authenticated using(user_id=(select auth.uid()));
  end if;
  if not exists(select 1 from pg_policies where schemaname='public' and tablename='user_settings' and policyname='user_settings_update_own') then
    create policy user_settings_update_own on public.user_settings for update to authenticated
      using(user_id=(select auth.uid())) with check(user_id=(select auth.uid()));
  end if;
  if not exists(select 1 from pg_policies where schemaname='public' and tablename='user_devices' and policyname='user_devices_select_own') then
    create policy user_devices_select_own on public.user_devices for select to authenticated using(user_id=(select auth.uid()));
  end if;
  if not exists(select 1 from pg_policies where schemaname='public' and tablename='user_blocks' and policyname='user_blocks_select_own') then
    create policy user_blocks_select_own on public.user_blocks for select to authenticated using(blocker_id=(select auth.uid()));
  end if;
  if not exists(select 1 from pg_policies where schemaname='public' and tablename='user_blocks' and policyname='user_blocks_insert_own') then
    create policy user_blocks_insert_own on public.user_blocks for insert to authenticated
      with check(blocker_id=(select auth.uid()) and blocked_id<>(select auth.uid()));
  end if;
  if not exists(select 1 from pg_policies where schemaname='public' and tablename='user_blocks' and policyname='user_blocks_delete_own') then
    create policy user_blocks_delete_own on public.user_blocks for delete to authenticated using(blocker_id=(select auth.uid()));
  end if;
  if not exists(select 1 from pg_policies where schemaname='public' and tablename='user_reports' and policyname='user_reports_select_own') then
    create policy user_reports_select_own on public.user_reports for select to authenticated using(reporter_id=(select auth.uid()));
  end if;
  if not exists(select 1 from pg_policies where schemaname='public' and tablename='user_reports' and policyname='user_reports_insert_own') then
    create policy user_reports_insert_own on public.user_reports for insert to authenticated
      with check(reporter_id=(select auth.uid()) and reported_user_id<>(select auth.uid()));
  end if;
end $$;

create or replace function private.tapchat_touch_updated_at()
returns trigger language plpgsql set search_path=''
as $function$ begin new.updated_at:=now(); return new; end; $function$;

drop trigger if exists tapchat_profiles_touch_updated_at on public.profiles;
create trigger tapchat_profiles_touch_updated_at before update on public.profiles
  for each row execute function private.tapchat_touch_updated_at();
drop trigger if exists tapchat_user_settings_touch_updated_at on public.user_settings;
create trigger tapchat_user_settings_touch_updated_at before update on public.user_settings
  for each row execute function private.tapchat_touch_updated_at();
drop trigger if exists tapchat_user_devices_touch_updated_at on public.user_devices;
create trigger tapchat_user_devices_touch_updated_at before update on public.user_devices
  for each row execute function private.tapchat_touch_updated_at();
drop trigger if exists tapchat_profile_contacts_touch_updated_at on private.profile_contacts;
create trigger tapchat_profile_contacts_touch_updated_at before update on private.profile_contacts
  for each row execute function private.tapchat_touch_updated_at();

-- Add defaults for existing Auth users; leave their usernames unset for user choice.
insert into public.user_settings(user_id) select id from auth.users on conflict do nothing;
insert into private.profile_contacts(user_id,phone_number)
select id,case when phone_confirmed_at is not null and phone ~ '^\+[1-9][0-9]{7,14}$' then phone else null end
from auth.users on conflict do nothing;

-- Preserve tapchat-push's existing token source and keep both device registries in sync.
insert into public.user_devices(user_id,device_id,device_name,platform,push_token,last_active_at,created_at,updated_at)
select user_id,device_id,'Android device',platform,fcm_token,updated_at,created_at,updated_at
from public.device_push_tokens on conflict(user_id,device_id) do nothing;

create or replace function public.handle_new_user()
returns trigger language plpgsql security definer set search_path=''
as $function$
begin
  insert into public.profiles(id,display_name)
  values(new.id,coalesce(
    nullif(trim(new.raw_user_meta_data->>'display_name'),''),
    nullif(trim(new.raw_user_meta_data->>'full_name'),''),
    nullif(split_part(coalesce(new.email,''),'@',1),''),
    'TapChat user'
  )) on conflict(id) do nothing;
  insert into public.user_settings(user_id) values(new.id) on conflict(user_id) do nothing;
  insert into private.profile_contacts(user_id) values(new.id) on conflict(user_id) do nothing;
  return new;
end;
$function$;

create or replace function private.tapchat_sync_verified_phone()
returns trigger language plpgsql security definer set search_path=''
as $function$
begin
  if new.phone is not null and new.phone_confirmed_at is not null and new.phone ~ '^\+[1-9][0-9]{7,14}$' then
    insert into private.profile_contacts(user_id,phone_number) values(new.id,new.phone)
    on conflict(user_id) do update set phone_number=excluded.phone_number,phone_discoverable=false,updated_at=now();
  else
    update private.profile_contacts set phone_number=null,phone_discoverable=false,updated_at=now()
    where user_id=new.id;
  end if;
  return new;
end;
$function$;
revoke all on function private.tapchat_sync_verified_phone() from public,anon,authenticated;
drop trigger if exists tapchat_sync_verified_phone_insert on auth.users;
create trigger tapchat_sync_verified_phone_insert after insert on auth.users
  for each row execute function private.tapchat_sync_verified_phone();
drop trigger if exists tapchat_sync_verified_phone_update on auth.users;
create trigger tapchat_sync_verified_phone_update after update of phone,phone_confirmed_at on auth.users
  for each row execute function private.tapchat_sync_verified_phone();

create or replace function public.set_my_username(p_username text)
returns text language plpgsql security definer set search_path=''
as $function$
declare v_username text:=lower(trim(coalesce(p_username,'')));
begin
  if auth.uid() is null then raise exception 'Authentication required' using errcode='28000'; end if;
  if v_username !~ '^[a-z0-9_]{3,24}$' then raise exception 'Invalid username' using errcode='22023'; end if;
  update public.profiles set username=v_username where id=auth.uid();
  if not found then raise exception 'Profile not found' using errcode='P0002'; end if;
  return v_username;
end;
$function$;

create or replace function public.search_profiles_page(p_query text,p_limit integer default 20,p_offset integer default 0)
returns table(profile_id uuid,username text,display_name text,avatar_path text,about text)
language plpgsql volatile security definer set search_path=''
as $function$
declare
  v_query text := trim(coalesce(p_query,''));
  v_count integer;
begin
  if auth.uid() is null then raise exception 'Authentication required' using errcode='28000'; end if;
  if length(v_query) not between 2 and 32 then return; end if;

  insert into private.profile_search_limits(user_id,window_started_at,request_count,updated_at)
  values(auth.uid(),now(),1,now())
  on conflict(user_id) do update set
    request_count=case
      when private.profile_search_limits.window_started_at < now()-interval '1 hour' then 1
      else private.profile_search_limits.request_count+1 end,
    window_started_at=case
      when private.profile_search_limits.window_started_at < now()-interval '1 hour' then now()
      else private.profile_search_limits.window_started_at end,
    updated_at=now()
  returning request_count into v_count;
  if v_count > 60 then
    raise exception 'Profile search rate limit exceeded' using errcode='P0001';
  end if;

  return query
  select p.id,p.username,p.display_name,
    case when p.id=auth.uid() or coalesce(s.profile_photo_visibility,'everyone')='everyone' then p.avatar_path else null end,
    p.about
  from public.profiles p left join public.user_settings s on s.user_id=p.id
  where p.id<>auth.uid()
    and (left(lower(coalesce(p.username,'')),length(v_query))=lower(v_query)
      or position(lower(v_query) in lower(p.display_name))>0)
    and not exists(select 1 from public.user_blocks b
      where (b.blocker_id=auth.uid() and b.blocked_id=p.id) or (b.blocker_id=p.id and b.blocked_id=auth.uid()))
  order by case when lower(coalesce(p.username,''))=lower(v_query) then 0 else 1 end,p.display_name,p.id
  limit greatest(1,least(coalesce(p_limit,20),50))
  offset greatest(0,least(coalesce(p_offset,0),10000));
end;
$function$;

-- Keep the existing RPC signature for older clients, but route it through the
-- new block-aware, privacy-aware search implementation.
create or replace function public.search_profiles(p_query text,p_limit integer default 25)
returns table(id uuid,username text,display_name text,avatar_path text)
language sql volatile set search_path=''
as $function$
  select r.profile_id,r.username,r.display_name,r.avatar_path
  from public.search_profiles_page(p_query,p_limit,0) r;
$function$;
revoke all on function public.search_profiles(text,integer) from public,anon;
grant execute on function public.search_profiles(text,integer) to authenticated;

create or replace function public.get_profile_presence(p_profile_id uuid)
returns table(last_seen_at timestamptz,is_online boolean)
language sql stable security definer set search_path=''
as $function$
  select
    case when p.id=auth.uid() or coalesce(s.last_seen_visibility,'everyone')='everyone' then p.last_seen_at else null end,
    case when p.id=auth.uid() or coalesce(s.online_visibility,'everyone')='everyone' then p.is_online else null end
  from public.profiles p left join public.user_settings s on s.user_id=p.id
  where auth.uid() is not null and p.id=p_profile_id
    and not exists(select 1 from public.user_blocks b
      where (b.blocker_id=auth.uid() and b.blocked_id=p.id)
         or (b.blocker_id=p.id and b.blocked_id=auth.uid()));
$function$;

create or replace function public.update_my_presence(p_is_online boolean)
returns void language plpgsql security definer set search_path=''
as $function$
begin
  if auth.uid() is null then raise exception 'Authentication required' using errcode='28000'; end if;
  update public.profiles set is_online=coalesce(p_is_online,false),
    last_seen_at=case when coalesce(p_is_online,false) then last_seen_at else now() end
  where id=auth.uid();
end;
$function$;

create or replace function public.get_my_phone_discoverable()
returns boolean language plpgsql stable security definer set search_path=''
as $function$
declare v_enabled boolean;
begin
  if auth.uid() is null then raise exception 'Authentication required' using errcode='28000'; end if;
  select phone_discoverable into v_enabled from private.profile_contacts where user_id=auth.uid();
  return coalesce(v_enabled,false);
end;
$function$;

create or replace function public.set_my_phone_discoverable(p_enabled boolean)
returns void language plpgsql security definer set search_path=''
as $function$
begin
  if auth.uid() is null then raise exception 'Authentication required' using errcode='28000'; end if;
  update private.profile_contacts set phone_discoverable=coalesce(p_enabled,false),updated_at=now()
  where user_id=auth.uid() and phone_number is not null;
  if not found then raise exception 'Verified phone number required' using errcode='22023'; end if;
end;
$function$;

create or replace function public.register_user_device(p_device_id uuid,p_device_name text,p_platform text,p_push_token text default null)
returns uuid language plpgsql security definer set search_path=''
as $function$
declare
  v_user_id uuid:=auth.uid();
  v_device_row_id uuid;
  v_name text:=trim(coalesce(p_device_name,''));
  v_token text:=nullif(trim(coalesce(p_push_token,'')),'');
begin
  if v_user_id is null then raise exception 'Authentication required' using errcode='28000'; end if;
  if p_device_id is null or v_name='' or char_length(v_name)>80 or coalesce(p_platform,'')<>'android'
     or (v_token is not null and char_length(v_token)>4096) then
    raise exception 'Invalid device registration' using errcode='22023';
  end if;
  insert into public.user_devices(user_id,device_id,device_name,platform,push_token,last_active_at)
  values(v_user_id,p_device_id,v_name,'android',v_token,now())
  on conflict(user_id,device_id) do update set device_name=excluded.device_name,platform=excluded.platform,
    push_token=excluded.push_token,last_active_at=now(),updated_at=now()
  returning id into v_device_row_id;

  if v_token is null then
    delete from public.device_push_tokens where user_id=v_user_id and device_id=p_device_id;
  else
    delete from public.device_push_tokens where fcm_token=v_token and (user_id<>v_user_id or device_id<>p_device_id);
    insert into public.device_push_tokens(user_id,device_id,fcm_token,platform)
    values(v_user_id,p_device_id,v_token,'android')
    on conflict(user_id,device_id) do update set fcm_token=excluded.fcm_token,platform=excluded.platform,updated_at=now();
  end if;
  return v_device_row_id;
end;
$function$;

create or replace function public.unregister_user_device(p_device_id uuid)
returns void language plpgsql security definer set search_path=''
as $function$
begin
  if auth.uid() is null then raise exception 'Authentication required' using errcode='28000'; end if;
  delete from public.user_devices where user_id=auth.uid() and device_id=p_device_id;
  delete from public.device_push_tokens where user_id=auth.uid() and device_id=p_device_id;
end;
$function$;

create or replace function public.lookup_phone_discovery(p_requester_id uuid,p_phone_e164 text)
returns table(profile_id uuid,username text,display_name text,avatar_path text)
language plpgsql security definer set search_path=''
as $function$
declare v_count integer;
begin
  if p_requester_id is null or p_phone_e164 is null or p_phone_e164 !~ '^\+[1-9][0-9]{7,14}$' then return; end if;
  insert into private.phone_discovery_limits(user_id,window_started_at,request_count)
  values(p_requester_id,now(),1)
  on conflict(user_id) do update set
    window_started_at=case when private.phone_discovery_limits.window_started_at<now()-interval '1 hour'
      then now() else private.phone_discovery_limits.window_started_at end,
    request_count=case when private.phone_discovery_limits.window_started_at<now()-interval '1 hour'
      then 1 else private.phone_discovery_limits.request_count+1 end
  returning request_count into v_count;
  if v_count>30 then raise exception 'Phone discovery rate limit exceeded' using errcode='P0001'; end if;
  return query
  select p.id,p.username,p.display_name,
    case when coalesce(s.profile_photo_visibility,'everyone')='everyone' then p.avatar_path else null end
  from private.profile_contacts c join public.profiles p on p.id=c.user_id
  left join public.user_settings s on s.user_id=p.id
  where c.phone_number=p_phone_e164 and c.phone_discoverable and p.id<>p_requester_id
    and not exists(select 1 from public.user_blocks b
      where (b.blocker_id=p_requester_id and b.blocked_id=p.id) or (b.blocker_id=p.id and b.blocked_id=p_requester_id))
  limit 1;
end;
$function$;

create or replace function public.can_view_profile_image(p_owner_id text)
returns boolean language sql stable security definer set search_path=''
as $function$
  select auth.uid() is not null and (
    p_owner_id=auth.uid()::text or (
      exists(select 1 from public.user_settings s where s.user_id::text=p_owner_id and s.profile_photo_visibility='everyone')
      and not exists(select 1 from public.user_blocks b
        where (b.blocker_id=auth.uid() and b.blocked_id::text=p_owner_id)
           or (b.blocker_id::text=p_owner_id and b.blocked_id=auth.uid()))
    )
  );
$function$;

revoke all on function public.set_my_username(text) from public,anon;
grant execute on function public.set_my_username(text) to authenticated;
revoke all on function public.search_profiles_page(text,integer,integer) from public,anon;
grant execute on function public.search_profiles_page(text,integer,integer) to authenticated;
revoke all on function public.get_profile_presence(uuid) from public,anon;
grant execute on function public.get_profile_presence(uuid) to authenticated;
revoke all on function public.update_my_presence(boolean) from public,anon;
grant execute on function public.update_my_presence(boolean) to authenticated;
revoke all on function public.get_my_phone_discoverable() from public,anon;
grant execute on function public.get_my_phone_discoverable() to authenticated;
revoke all on function public.set_my_phone_discoverable(boolean) from public,anon;
grant execute on function public.set_my_phone_discoverable(boolean) to authenticated;
revoke all on function public.register_user_device(uuid,text,text,text) from public,anon;
grant execute on function public.register_user_device(uuid,text,text,text) to authenticated;
revoke all on function public.unregister_user_device(uuid) from public,anon;
grant execute on function public.unregister_user_device(uuid) to authenticated;
revoke all on function public.lookup_phone_discovery(uuid,text) from public,anon,authenticated;
grant execute on function public.lookup_phone_discovery(uuid,text) to service_role;
revoke all on function public.can_view_profile_image(text) from public,anon;
grant execute on function public.can_view_profile_image(text) to authenticated;

insert into storage.buckets(id,name,public,file_size_limit,allowed_mime_types)
values('profile-images','profile-images',false,5242880,array['image/jpeg','image/png','image/webp'])
on conflict(id) do nothing;

do $$
begin
  if not exists(select 1 from storage.buckets where id='profile-images' and public=false and file_size_limit=5242880
    and allowed_mime_types=array['image/jpeg','image/png','image/webp']::text[]) then
    raise exception 'Existing profile-images bucket differs from required configuration; refusing overwrite';
  end if;
  if not exists(select 1 from pg_policies where schemaname='storage' and tablename='objects' and policyname='profile_images_read_visible') then
    create policy profile_images_read_visible on storage.objects for select to authenticated
      using(bucket_id='profile-images' and name ~ '^[0-9a-fA-F-]{36}/[0-9a-fA-F-]{36}\.(jpg|jpeg|png|webp)$'
        and public.can_view_profile_image((storage.foldername(name))[1]));
  end if;
  if not exists(select 1 from pg_policies where schemaname='storage' and tablename='objects' and policyname='profile_images_insert_owner') then
    create policy profile_images_insert_owner on storage.objects for insert to authenticated
      with check(bucket_id='profile-images' and name ~ '^[0-9a-fA-F-]{36}/[0-9a-fA-F-]{36}\.(jpg|jpeg|png|webp)$'
        and (storage.foldername(name))[1]=(select auth.uid())::text);
  end if;
  if not exists(select 1 from pg_policies where schemaname='storage' and tablename='objects' and policyname='profile_images_update_owner') then
    create policy profile_images_update_owner on storage.objects for update to authenticated
      using(bucket_id='profile-images' and name ~ '^[0-9a-fA-F-]{36}/[0-9a-fA-F-]{36}\.(jpg|jpeg|png|webp)$'
        and (storage.foldername(name))[1]=(select auth.uid())::text)
      with check(bucket_id='profile-images' and name ~ '^[0-9a-fA-F-]{36}/[0-9a-fA-F-]{36}\.(jpg|jpeg|png|webp)$'
        and (storage.foldername(name))[1]=(select auth.uid())::text);
  end if;
  if not exists(select 1 from pg_policies where schemaname='storage' and tablename='objects' and policyname='profile_images_delete_owner') then
    create policy profile_images_delete_owner on storage.objects for delete to authenticated
      using(bucket_id='profile-images' and name ~ '^[0-9a-fA-F-]{36}/[0-9a-fA-F-]{36}\.(jpg|jpeg|png|webp)$'
        and (storage.foldername(name))[1]=(select auth.uid())::text);
  end if;
end $$;

do $$
begin
  if not exists(select 1 from pg_publication_tables where pubname='supabase_realtime' and schemaname='public' and tablename='user_settings') then
    alter publication supabase_realtime add table public.user_settings;
  end if;
  if not exists(select 1 from pg_publication_tables where pubname='supabase_realtime' and schemaname='public' and tablename='user_devices') then
    alter publication supabase_realtime add table public.user_devices;
  end if;
end $$;

commit;
