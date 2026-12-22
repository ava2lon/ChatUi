-- Search profiles by phone number (WhatsApp-style discovery).
-- SECURITY INVOKER preserves profiles table grants and RLS.
create or replace function public.search_profiles_by_phone(
    p_phone text,
    p_limit integer default 25
)
returns table (
    id uuid,
    username text,
    display_name text,
    avatar_path text,
    phone_number text
)
language sql
stable
security invoker
set search_path = ''
as $$
    select p.id, p.username, p.display_name, p.avatar_path, p.phone_number
    from public.profiles p
    where auth.uid() is not null
      and p.id <> auth.uid()
      and p.phone_number is not null
      and trim(p_phone) <> ''
      and p.phone_number = trim(p_phone)
    order by p.display_name asc
    limit greatest(1, least(coalesce(p_limit, 25), 50));
$$;

revoke all on function public.search_profiles_by_phone(text, integer) from public, anon;
grant execute on function public.search_profiles_by_phone(text, integer) to authenticated;

-- Search profiles by username (Telegram-style discovery).
-- SECURITY INVOKER preserves profiles table grants and RLS.
create or replace function public.search_profiles_by_username(
    p_username text,
    p_limit integer default 25
)
returns table (
    id uuid,
    username text,
    display_name text,
    avatar_path text,
    phone_number text
)
language sql
stable
security invoker
set search_path = ''
as $$
    select p.id, p.username, p.display_name, p.avatar_path, p.phone_number
    from public.profiles p
    where auth.uid() is not null
      and p.id <> auth.uid()
      and p.username is not null
      and trim(p_username) <> ''
      and lower(p.username) = lower(trim(p_username))
    order by p.display_name asc
    limit greatest(1, least(coalesce(p_limit, 25), 50));
$$;

revoke all on function public.search_profiles_by_username(text, integer) from public, anon;
grant execute on function public.search_profiles_by_username(text, integer) to authenticated;
