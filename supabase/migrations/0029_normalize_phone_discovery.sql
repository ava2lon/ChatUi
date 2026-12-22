-- Match phone numbers consistently even when users store them with spaces,
-- parentheses, or international dialing punctuation. This RPC remains
-- SECURITY INVOKER so the profiles table RLS policy is still enforced.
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
    with normalized_input as (
        select regexp_replace(coalesce(p_phone, ''), '[^0-9]', '', 'g') as digits
    )
    select p.id, p.username, p.display_name, p.avatar_path, p.phone_number
    from public.profiles p
    cross join normalized_input input
    where auth.uid() is not null
      and p.id <> auth.uid()
      and input.digits <> ''
      and length(input.digits) between 7 and 15
      and regexp_replace(coalesce(p.phone_number, ''), '[^0-9]', '', 'g') = input.digits
    order by p.display_name asc
    limit greatest(1, least(coalesce(p_limit, 25), 50));
$$;

revoke all on function public.search_profiles_by_phone(text, integer) from public, anon;
grant execute on function public.search_profiles_by_phone(text, integer) to authenticated;
