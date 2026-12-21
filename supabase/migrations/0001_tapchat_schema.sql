-- TapChat initial schema. Apply only to the dedicated TapChat Supabase project.
create extension if not exists pgcrypto;

create table if not exists public.profiles (
    id uuid primary key references auth.users(id) on delete cascade,
    username text unique,
    display_name text not null default '',
    avatar_path text,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now()
);

create table if not exists public.conversations (
    id uuid primary key default gen_random_uuid(),
    kind text not null check (kind in ('direct', 'group')),
    title text,
    created_by uuid not null references auth.users(id) on delete restrict,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now()
);

create table if not exists public.conversation_members (
    conversation_id uuid not null references public.conversations(id) on delete cascade,
    user_id uuid not null references auth.users(id) on delete cascade,
    role text not null default 'member' check (role in ('member', 'admin')),
    joined_at timestamptz not null default now(),
    last_read_at timestamptz,
    primary key (conversation_id, user_id)
);

create table if not exists public.messages (
    id uuid primary key default gen_random_uuid(),
    conversation_id uuid not null references public.conversations(id) on delete cascade,
    sender_id uuid not null references auth.users(id) on delete restrict,
    client_message_id uuid not null,
    body text not null default '',
    message_type text not null default 'text'
        check (message_type in ('text', 'image', 'video', 'audio', 'document', 'system')),
    reply_to_id uuid references public.messages(id) on delete set null,
    metadata jsonb not null default '{}'::jsonb,
    created_at timestamptz not null default now(),
    edited_at timestamptz,
    deleted_at timestamptz,
    unique (sender_id, client_message_id)
);

create index if not exists messages_conversation_created_idx
    on public.messages (conversation_id, created_at desc);
create index if not exists conversation_members_user_idx
    on public.conversation_members (user_id, conversation_id);

alter table public.profiles enable row level security;
alter table public.conversations enable row level security;
alter table public.conversation_members enable row level security;
alter table public.messages enable row level security;

grant select, insert, update on public.profiles to authenticated;
grant select on public.conversations to authenticated;
grant select on public.conversation_members to authenticated;
grant select, insert, update on public.messages to authenticated;

create policy "Profiles are visible to authenticated users"
on public.profiles for select to authenticated using (true);
create policy "Users create their own profile"
on public.profiles for insert to authenticated with check ((select auth.uid()) = id);
create policy "Users update their own profile"
on public.profiles for update to authenticated
using ((select auth.uid()) = id)
with check ((select auth.uid()) = id);

create policy "Members can read their conversations"
on public.conversations for select to authenticated
using (
    exists (
        select 1 from public.conversation_members cm
        where cm.conversation_id = conversations.id
          and cm.user_id = (select auth.uid())
    )
);

create policy "Members can read conversation membership"
on public.conversation_members for select to authenticated
using (
    exists (
        select 1 from public.conversation_members mine
        where mine.conversation_id = conversation_members.conversation_id
          and mine.user_id = (select auth.uid())
    )
);

create policy "Members can read messages"
on public.messages for select to authenticated
using (
    exists (
        select 1 from public.conversation_members cm
        where cm.conversation_id = messages.conversation_id
          and cm.user_id = (select auth.uid())
    )
);

create policy "Members can send as themselves"
on public.messages for insert to authenticated
with check (
    sender_id = (select auth.uid())
    and exists (
        select 1 from public.conversation_members cm
        where cm.conversation_id = messages.conversation_id
          and cm.user_id = (select auth.uid())
    )
);

create policy "Senders can edit their own messages"
on public.messages for update to authenticated
using (
    sender_id = (select auth.uid())
    and exists (
        select 1 from public.conversation_members cm
        where cm.conversation_id = messages.conversation_id
          and cm.user_id = (select auth.uid())
    )
)
with check (sender_id = (select auth.uid()));

create or replace function public.create_conversation(
    p_kind text,
    p_title text,
    p_participant_ids uuid[]
)
returns uuid
language plpgsql
security definer
set search_path = public
as $$
declare
    v_user_id uuid := auth.uid();
    v_conversation_id uuid;
begin
    if v_user_id is null then
        raise exception 'Authentication required';
    end if;
    if p_kind not in ('direct', 'group') then
        raise exception 'Invalid conversation kind';
    end if;
    if coalesce(array_length(p_participant_ids, 1), 0) > 499 then
        raise exception 'Too many participants';
    end if;

    insert into public.conversations(kind, title, created_by)
    values (p_kind, nullif(trim(p_title), ''), v_user_id)
    returning id into v_conversation_id;

    insert into public.conversation_members(conversation_id, user_id, role)
    select v_conversation_id, participant_id,
           case when participant_id = v_user_id then 'admin' else 'member' end
    from (
        select distinct unnest(coalesce(p_participant_ids, '{}'::uuid[])) as participant_id
        union
        select v_user_id
    ) participants;

    return v_conversation_id;
end;
$$;

revoke all on function public.create_conversation(text, text, uuid[]) from public;
revoke all on function public.create_conversation(text, text, uuid[]) from anon;
grant execute on function public.create_conversation(text, text, uuid[]) to authenticated;

do $$
begin
    alter publication supabase_realtime add table public.messages;
exception
    when duplicate_object then null;
    when undefined_object then null;
end;
$$;
