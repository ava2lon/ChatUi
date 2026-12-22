-- TapChat status updates: 24-hour expiry, viewer receipts, private media.
create table if not exists public.statuses (
  id uuid primary key,
  user_id uuid not null references auth.users(id) on delete cascade,
  content_text text not null default '',
  media_type text not null default 'text' check (media_type in ('text','image','video')),
  media_path text,
  background_color text not null default '#075E54',
  created_at timestamptz not null default now(),
  expires_at timestamptz not null default (now() + interval '24 hours'),
  constraint statuses_content_or_media check (
    (media_type = 'text' and length(trim(content_text)) between 1 and 700 and media_path is null)
    or (media_type in ('image','video') and length(trim(content_text)) <= 700 and media_path is not null)
  ),
  constraint statuses_media_path_owner check (
    media_path is null or media_path like user_id::text || '/' || id::text || '.%'
  ),
  constraint statuses_expiry_window check (
    expires_at > created_at and expires_at <= created_at + interval '24 hours'
  )
);
create index if not exists statuses_user_created_idx on public.statuses(user_id, created_at desc);
create index if not exists statuses_expiry_idx on public.statuses(expires_at);

create table if not exists public.status_views (
  status_id uuid not null references public.statuses(id) on delete cascade,
  viewer_id uuid not null references auth.users(id) on delete cascade,
  viewed_at timestamptz not null default now(),
  primary key(status_id, viewer_id)
);
create index if not exists status_views_viewer_idx on public.status_views(viewer_id, viewed_at desc);

alter table public.statuses enable row level security;
alter table public.status_views enable row level security;
revoke all on public.statuses, public.status_views from anon, authenticated;
grant select, insert, delete on public.statuses to authenticated;
grant select, insert on public.status_views to authenticated;

drop policy if exists "Authenticated users can view active statuses" on public.statuses;
create policy "Authenticated users can view active statuses" on public.statuses
for select to authenticated using (expires_at > now());

drop policy if exists "Users can publish their own statuses" on public.statuses;
create policy "Users can publish their own statuses" on public.statuses
for insert to authenticated with check (
  user_id = (select auth.uid()) and expires_at > now()
  and expires_at <= created_at + interval '24 hours'
);

drop policy if exists "Users can delete their own statuses" on public.statuses;
create policy "Users can delete their own statuses" on public.statuses
for delete to authenticated using (user_id = (select auth.uid()));

drop policy if exists "Viewers can record status views" on public.status_views;
create policy "Viewers can record status views" on public.status_views
for insert to authenticated with check (
  viewer_id = (select auth.uid())
  and exists (select 1 from public.statuses s where s.id = status_id
    and s.user_id <> (select auth.uid()) and s.expires_at > now())
);

drop policy if exists "Users can read relevant status views" on public.status_views;
create policy "Users can read relevant status views" on public.status_views
for select to authenticated using (
  viewer_id = (select auth.uid())
  or exists (select 1 from public.statuses s where s.id = status_id and s.user_id = (select auth.uid()))
);

insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
values ('status-media','status-media',false,52428800,
  array['image/jpeg','image/png','image/webp','image/gif','video/mp4','video/quicktime','video/webm'])
on conflict (id) do update set public=false,file_size_limit=excluded.file_size_limit,allowed_mime_types=excluded.allowed_mime_types;

drop policy if exists "Users upload media for their own active statuses" on storage.objects;
create policy "Users upload media for their own active statuses" on storage.objects
for insert to authenticated with check (
  bucket_id = 'status-media' and exists (
    select 1 from public.statuses s where s.user_id = (select auth.uid())
    and s.media_path = name and s.expires_at > now() and s.media_type in ('image','video')
  )
);

drop policy if exists "Users read media for active statuses" on storage.objects;
create policy "Users read media for active statuses" on storage.objects
for select to authenticated using (
  bucket_id = 'status-media' and exists (
    select 1 from public.statuses s where s.media_path = name and s.expires_at > now()
  )
);

do $$
begin
  alter publication supabase_realtime add table public.statuses;
exception when duplicate_object then null;
when undefined_object then null;
end $$;
