-- Per-user status muting. Muted accounts disappear from the viewer's status feed.
create table if not exists public.status_mutes (
  user_id uuid not null references auth.users(id) on delete cascade,
  muted_user_id uuid not null references auth.users(id) on delete cascade,
  created_at timestamptz not null default now(),
  primary key (user_id, muted_user_id),
  constraint status_mutes_no_self check (user_id <> muted_user_id)
);
create index if not exists status_mutes_muted_user_idx
  on public.status_mutes(muted_user_id, user_id);

alter table public.status_mutes enable row level security;
revoke all on public.status_mutes from anon, authenticated;
grant select, insert, delete on public.status_mutes to authenticated;

drop policy if exists "Users manage their own status mutes" on public.status_mutes;
create policy "Users manage their own status mutes"
on public.status_mutes for all to authenticated
using (user_id = (select auth.uid()))
with check (user_id = (select auth.uid()));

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
        or (
          not exists (
            select 1 from public.status_mutes sm
            where sm.user_id = (select auth.uid())
              and sm.muted_user_id = s.user_id
          )
          and (
            s.audience = 'everyone'
            or exists (
              select 1 from public.status_audience_users sau
              where sau.status_id = s.id
                and sau.user_id = (select auth.uid())
            )
          )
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
      and (select private.can_view_status(s.id))
  );
$$;

revoke all on function private.can_view_status(uuid) from public, anon;
revoke all on function private.can_view_status_media(text) from public, anon;
grant execute on function private.can_view_status(uuid) to authenticated;
grant execute on function private.can_view_status_media(text) to authenticated;

comment on table public.status_mutes is
  'Per-viewer status mute list. A user can read and manage only their own muted accounts.';
