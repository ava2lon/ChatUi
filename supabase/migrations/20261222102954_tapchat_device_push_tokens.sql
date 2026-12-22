create table if not exists public.device_push_tokens (
    id uuid primary key default gen_random_uuid(),
    user_id uuid not null references auth.users(id) on delete cascade,
    device_id uuid not null,
    fcm_token text not null,
    platform text not null default 'android' check (platform = 'android'),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    unique (user_id, device_id),
    unique (fcm_token)
);

create index if not exists device_push_tokens_user_id_idx
    on public.device_push_tokens (user_id);

alter table public.device_push_tokens enable row level security;

revoke all on table public.device_push_tokens from anon, authenticated;
grant select, insert, update, delete on table public.device_push_tokens to authenticated;

drop policy if exists "Users can view their own push tokens" on public.device_push_tokens;
create policy "Users can view their own push tokens"
    on public.device_push_tokens for select to authenticated
    using ((select auth.uid()) = user_id);

drop policy if exists "Users can register their own push tokens" on public.device_push_tokens;
create policy "Users can register their own push tokens"
    on public.device_push_tokens for insert to authenticated
    with check ((select auth.uid()) = user_id);

drop policy if exists "Users can update their own push tokens" on public.device_push_tokens;
create policy "Users can update their own push tokens"
    on public.device_push_tokens for update to authenticated
    using ((select auth.uid()) = user_id)
    with check ((select auth.uid()) = user_id);

drop policy if exists "Users can delete their own push tokens" on public.device_push_tokens;
create policy "Users can delete their own push tokens"
    on public.device_push_tokens for delete to authenticated
    using ((select auth.uid()) = user_id);
