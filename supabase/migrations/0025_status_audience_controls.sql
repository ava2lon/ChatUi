-- Restrict status visibility and private media to the configured audience.
create schema if not exists private;

alter table public.statuses
  add column if not exists audience text not null default 'everyone'
  check (audience in ('everyone', 'selected'));

create table if not exists public.status_audience_users (
  status_id uuid not null references public.statuses(id) on delete cascade,
  user_id uuid not null references auth.users(id) on delete cascade,
  created_at timestamptz not null default now(),
  primary key (status_id, user_id)
);
create index if not exists status_audience_users_user_idx
  on public.status_audience_users(user_id, status_id);

alter table public.status_audience_users enable row level security;
revoke all on public.status_audience_users from anon, authenticated;
grant select, insert, delete on public.status_audience_users to authenticated;

create or replace function private.is_status_owner(p_status_id uuid)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
  select exists (
    select 1 from public.statuses s
    where s.id = p_status_id
      and s.user_id = (select auth.uid())
  );
$$;

create or replace function private.can_view_status(p_status_id uuid)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
  select exists (
    select 1
    from public.statuses s
    where s.id = p_status_id
      and s.expires_at > now()
      and (
        s.user_id = (select auth.uid())
        or s.audience = 'everyone'
        or exists (
          select 1 from public.status_audience_users sau
          where sau.status_id = s.id
            and sau.user_id = (select auth.uid())
        )
      )
  );
$$;

create or replace function private.can_view_status_media(p_path text)
returns boolean
language sql
stable
security definer
set search_path = ''
as $$
  select exists (
    select 1
    from public.statuses s
    where s.media_path = p_path
      and s.expires_at > now()
      and (
        s.user_id = (select auth.uid())
        or s.audience = 'everyone'
        or exists (
          select 1 from public.status_audience_users sau
          where sau.status_id = s.id
            and sau.user_id = (select auth.uid())
        )
      )
  );
$$;

revoke all on function private.is_status_owner(uuid) from public, anon;
revoke all on function private.can_view_status(uuid) from public, anon;
revoke all on function private.can_view_status_media(text) from public, anon;
grant usage on schema private to authenticated;
grant execute on function private.is_status_owner(uuid) to authenticated;
grant execute on function private.can_view_status(uuid) to authenticated;
grant execute on function private.can_view_status_media(text) to authenticated;

drop policy if exists "Authenticated users can view active statuses" on public.statuses;
create policy "Users can view statuses allowed by audience"
on public.statuses for select to authenticated
using ((select private.can_view_status(id)));

drop policy if exists "Status owners manage audience recipients" on public.status_audience_users;
create policy "Status owners manage audience recipients"
on public.status_audience_users for all to authenticated
using ((select private.is_status_owner(status_id)))
with check ((select private.is_status_owner(status_id)));

drop policy if exists "Users read media for active statuses" on storage.objects;
create policy "Users read media allowed by status audience"
on storage.objects for select to authenticated
using (
  bucket_id = 'status-media'
  and (select private.can_view_status_media(name))
);

comment on table public.status_audience_users is
  'Private recipient allowlist for selected-audience status updates; only the status owner can manage it.';
