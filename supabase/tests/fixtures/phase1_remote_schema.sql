-- Disposable local-test fixture only. This approximates the inspected pre-Phase-2
-- schema and contains no production user data.
create schema if not exists private;

create table if not exists public.profiles (
  id uuid primary key references auth.users(id) on delete cascade,
  username text unique,
  display_name text not null default '',
  avatar_path text,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);
alter table public.profiles enable row level security;
drop policy if exists profiles_read_authenticated on public.profiles;
create policy profiles_read_authenticated on public.profiles for select to authenticated using(true);
drop policy if exists profiles_insert_own on public.profiles;
create policy profiles_insert_own on public.profiles for insert to authenticated with check(id=(select auth.uid()));
drop policy if exists profiles_update_own on public.profiles;
create policy profiles_update_own on public.profiles for update to authenticated
  using(id=(select auth.uid())) with check(id=(select auth.uid()));
grant select,insert,update on public.profiles to authenticated;

create table if not exists public.device_push_tokens (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  device_id uuid not null,
  fcm_token text not null unique,
  platform text not null default 'android' check(platform='android'),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  unique(user_id,device_id)
);

create or replace function public.handle_new_user()
returns trigger language plpgsql security definer set search_path=''
as $function$
begin
  insert into public.profiles(id,display_name)
  values(new.id,coalesce(nullif(trim(new.raw_user_meta_data->>'display_name'),''),'TapChat user'))
  on conflict(id) do nothing;
  return new;
end;
$function$;
drop trigger if exists on_auth_user_created on auth.users;
create trigger on_auth_user_created after insert on auth.users
  for each row execute function public.handle_new_user();
