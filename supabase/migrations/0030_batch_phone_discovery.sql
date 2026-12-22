-- Batch phone matching for an explicit, user-initiated contact discovery flow.
-- The client sends normalized phone digits only; contact names are never sent.
-- This still discloses phone numbers to the TapChat backend, so the UI must
-- obtain clear consent before reading contacts and calling this RPC.
create or replace function public.search_profiles_by_phones(
    p_phones text[],
    p_limit integer default 100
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
    with supplied as (
        select distinct regexp_replace(coalesce(value, ''), '[^0-9]', '', 'g') as digits
        from unnest(coalesce(p_phones, array[]::text[])) as input(value)
        limit 500
    ),
    valid_numbers as (
        select digits
        from supplied
        where length(digits) between 7 and 15
    )
    select distinct p.id, p.username, p.display_name, p.avatar_path, p.phone_number
    from public.profiles p
    join valid_numbers n
      on regexp_replace(coalesce(p.phone_number, ''), '[^0-9]', '', 'g') = n.digits
    where auth.uid() is not null
      and p.id <> auth.uid()
    order by p.display_name asc
    limit greatest(1, least(coalesce(p_limit, 100), 200));
$$;

revoke all on function public.search_profiles_by_phones(text[], integer) from public, anon;
grant execute on function public.search_profiles_by_phones(text[], integer) to authenticated;
