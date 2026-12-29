-- Disposable messaging schema fixture reconstructed from the live TapChat schema.
-- No production data is included. Supabase local stack provides auth.users and auth.uid().
create schema if not exists private;

create table if not exists public.conversations (
  id uuid primary key default gen_random_uuid(),
  kind text not null check (kind in ('direct','group')),
  title text,
  created_by uuid not null references auth.users(id) on delete restrict,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);
create index if not exists conversations_created_by_idx on public.conversations(created_by);

create table if not exists public.conversation_members (
  conversation_id uuid not null references public.conversations(id) on delete cascade,
  user_id uuid not null references auth.users(id) on delete cascade,
  role text not null default 'member' check (role in ('member','admin')),
  joined_at timestamptz not null default now(),
  last_read_at timestamptz,
  primary key(conversation_id,user_id)
);
create index if not exists conversation_members_user_idx on public.conversation_members(user_id,conversation_id);

create table if not exists public.messages (
  id uuid primary key default gen_random_uuid(),
  conversation_id uuid not null references public.conversations(id) on delete cascade,
  sender_id uuid not null references auth.users(id) on delete restrict,
  client_message_id uuid not null,
  body text not null default '',
  message_type text not null default 'text'
    check(message_type in ('text','image','video','audio','document','system')),
  reply_to_id uuid references public.messages(id) on delete set null,
  metadata jsonb not null default '{}'::jsonb,
  created_at timestamptz not null default now(),
  edited_at timestamptz,
  deleted_at timestamptz,
  constraint messages_sender_id_client_message_id_key unique(sender_id,client_message_id)
);
create index if not exists messages_conversation_created_idx on public.messages(conversation_id,created_at desc);
create index if not exists messages_reply_to_id_idx on public.messages(reply_to_id) where reply_to_id is not null;

create or replace function private.is_conversation_member(p_conversation_id uuid)
returns boolean language sql stable security definer set search_path=''
as $function$
  select auth.uid() is not null and exists(
    select 1 from public.conversation_members cm
    where cm.conversation_id=p_conversation_id and cm.user_id=auth.uid()
  );
$function$;
grant usage on schema private to authenticated;
grant execute on function private.is_conversation_member(uuid) to authenticated;

alter table public.conversations enable row level security;
alter table public.conversation_members enable row level security;
alter table public.messages enable row level security;

drop policy if exists "Members can read conversation membership" on public.conversation_members;
create policy "Members can read conversation membership" on public.conversation_members
  for select to authenticated using(private.is_conversation_member(conversation_id));
drop policy if exists "Users can update their own conversation read cursor" on public.conversation_members;
create policy "Users can update their own conversation read cursor" on public.conversation_members
  for update to authenticated using(user_id=(select auth.uid()))
  with check(user_id=(select auth.uid()));
drop policy if exists "Members can read their conversations" on public.conversations;
create policy "Members can read their conversations" on public.conversations
  for select to authenticated using(private.is_conversation_member(id));
drop policy if exists "Members can read messages" on public.messages;
create policy "Members can read messages" on public.messages
  for select to authenticated using(private.is_conversation_member(conversation_id));
drop policy if exists "Members can send as themselves" on public.messages;
create policy "Members can send as themselves" on public.messages
  for insert to authenticated with check(sender_id=(select auth.uid()) and private.is_conversation_member(conversation_id));
drop policy if exists "Senders can edit their own messages" on public.messages;
create policy "Senders can edit their own messages" on public.messages
  for update to authenticated using(sender_id=(select auth.uid()) and private.is_conversation_member(conversation_id))
  with check(sender_id=(select auth.uid()) and private.is_conversation_member(conversation_id));

grant select on public.conversations,public.conversation_members,public.messages to authenticated;
grant update(last_read_at) on public.conversation_members to authenticated;
grant insert,update on public.messages to authenticated;

create or replace function public.send_message(p_conversation_id uuid,p_client_message_id uuid,p_body text)
returns setof public.messages language plpgsql set search_path=''
as $function$
declare
  v_message public.messages%rowtype;
  v_sender_id uuid:=auth.uid();
begin
  if v_sender_id is null then raise exception 'Authentication required'; end if;
  if p_body is null or length(trim(p_body))=0 or length(p_body)>10000 then
    raise exception 'Message body must contain 1 to 10000 characters';
  end if;
  if not private.is_conversation_member(p_conversation_id) then raise exception 'Conversation not found'; end if;
  insert into public.messages(id,conversation_id,sender_id,client_message_id,body,message_type)
  values(p_client_message_id,p_conversation_id,v_sender_id,p_client_message_id,p_body,'text')
  on conflict(sender_id,client_message_id) do nothing;
  select * into v_message from public.messages
  where sender_id=v_sender_id and client_message_id=p_client_message_id;
  if v_message.id is null or v_message.conversation_id<>p_conversation_id or v_message.body<>p_body then
    raise exception 'Idempotency key was already used for a different message';
  end if;
  return next v_message;
end;
$function$;
revoke all on function public.send_message(uuid,uuid,text) from public,anon;
grant execute on function public.send_message(uuid,uuid,text) to authenticated;
