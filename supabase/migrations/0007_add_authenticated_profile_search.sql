-- Search public profiles for the authenticated user's new-chat flow.
-- SECURITY INVOKER preserves profiles table grants and RLS.
create or replace function public.search_profiles(
    p_query text,
    p_limit integer default 25
)
returns table (
    id uuid,
    username text,
    display_name text,
    avatar_path text
)
language sql
stable
security invoker
set search_path = ''
as $$
    select p.id, p.username, p.display_name, p.avatar_path
    from public.profiles p
    where auth.uid() is not null
      and p.id <> auth.uid()
      and length(trim(coalesce(p_query, ''))) >= 2
      and lower(p.display_name) like '%' || lower(trim(p_query)) || '%'
    order by p.display_name asc
    limit greatest(1, least(coalesce(p_limit, 25), 50));
$$;

revoke all on function public.search_profiles(text, integer) from public, anon;
grant execute on function public.search_profiles(text, integer) to authenticated;
