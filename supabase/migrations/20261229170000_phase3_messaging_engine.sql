-- TapChat Phase 3 additive schema. Reuses conversation_members and messages.
begin;
alter table public.conversations add column if not exists description text, add column if not exists avatar_url text, add column if not exists last_message_id uuid, add column if not exists last_message_at timestamptz, add column if not exists direct_pair_key text;
alter table public.conversation_members add column if not exists is_active boolean not null default true, add column if not exists muted_until timestamptz, add column if not exists archived_at timestamptz, add column if not exists pinned_at timestamptz;
alter table public.messages add column if not exists updated_at timestamptz, add column if not exists forwarded_from_message_id uuid;
do $$ begin
 if not exists(select 1 from pg_constraint where conname='messages_forwarded_from_message_id_fkey') then
  alter table public.messages add constraint messages_forwarded_from_message_id_fkey foreign key(forwarded_from_message_id) references public.messages(id) on delete set null;
 end if;
 if not exists(select 1 from pg_constraint where conname='conversations_last_message_id_fkey') then
  alter table public.conversations add constraint conversations_last_message_id_fkey foreign key(last_message_id) references public.messages(id) on delete set null;
 end if;
 if not exists(select 1 from pg_constraint where conname='conversation_members_role_phase3_check') then
  alter table public.conversation_members drop constraint if exists conversation_members_role_check;
  alter table public.conversation_members add constraint conversation_members_role_phase3_check check(role in ('owner','admin','member'));
 end if;
end $$;
create unique index if not exists conversations_direct_pair_key_uidx on public.conversations(direct_pair_key) where kind='direct' and direct_pair_key is not null;
create index if not exists conversations_last_message_at_idx on public.conversations(last_message_at desc,id desc);
create index if not exists conversation_members_active_user_idx on public.conversation_members(user_id,conversation_id) where is_active;
create index if not exists messages_conversation_cursor_idx on public.messages(conversation_id,created_at desc,id desc);
create table if not exists public.message_receipts(
 id uuid primary key default gen_random_uuid(), message_id uuid not null references public.messages(id) on delete cascade,
 user_id uuid not null references auth.users(id) on delete cascade, delivered_at timestamptz, read_at timestamptz,
 created_at timestamptz not null default now(), unique(message_id,user_id),
 check(read_at is null or delivered_at is not null));
create index if not exists message_receipts_user_read_idx on public.message_receipts(user_id,read_at,message_id);
create table if not exists public.message_reactions(
 id uuid primary key default gen_random_uuid(), message_id uuid not null references public.messages(id) on delete cascade,
 user_id uuid not null references auth.users(id) on delete cascade, reaction text not null check(char_length(reaction) between 1 and 16),
 created_at timestamptz not null default now(), unique(message_id,user_id,reaction));
create index if not exists message_reactions_message_idx on public.message_reactions(message_id,created_at);
create table if not exists public.message_user_deletions(
 message_id uuid not null references public.messages(id) on delete cascade,
 user_id uuid not null references auth.users(id) on delete cascade, deleted_at timestamptz not null default now(),
 primary key(message_id,user_id));
create table if not exists public.conversation_settings(
 conversation_id uuid not null references public.conversations(id) on delete cascade,
 user_id uuid not null references auth.users(id) on delete cascade, muted_until timestamptz, archived_at timestamptz,
 pinned_at timestamptz, notifications_enabled boolean not null default true,
 notification_preferences jsonb not null default '{"messages":true,"mentions":true}'::jsonb check(jsonb_typeof(notification_preferences)='object'),
 updated_at timestamptz not null default now(), primary key(conversation_id,user_id));
create index if not exists conversation_settings_user_pinned_idx on public.conversation_settings(user_id,pinned_at desc,archived_at);
create or replace function private.is_active_conversation_member(p_id uuid) returns boolean language sql stable security definer set search_path='' as $function$
 select auth.uid() is not null and exists(select 1 from public.conversation_members cm where cm.conversation_id=p_id and cm.user_id=auth.uid() and cm.is_active);
$function$;
revoke all on function private.is_active_conversation_member(uuid) from public,anon;
grant execute on function private.is_active_conversation_member(uuid) to authenticated;

-- Preserve the Phase 2 helper contracts while making every legacy RPC honor active membership.
create or replace function private.is_conversation_member(p_conversation_id uuid)
returns boolean language sql stable security definer set search_path=''
as $function$
 select private.is_active_conversation_member(p_conversation_id);
$function$;
create or replace function private.require_group_admin(p_conversation_id uuid)
returns uuid language plpgsql stable security definer set search_path=''
as $function$
declare v_user_id uuid:=auth.uid();
begin
 if v_user_id is null then raise exception 'Authentication required' using errcode='28000'; end if;
 if not exists(select 1 from public.conversations c join public.conversation_members cm on cm.conversation_id=c.id
  where c.id=p_conversation_id and c.kind='group' and cm.user_id=v_user_id
   and cm.is_active and cm.role in ('owner','admin')) then
  raise exception 'Group administrator permission required' using errcode='42501';
 end if;
 return v_user_id;
end;
$function$;

alter table public.message_receipts enable row level security;
alter table public.message_reactions enable row level security;
alter table public.message_user_deletions enable row level security;
alter table public.conversation_settings enable row level security;
create policy "Participants read message receipts" on public.message_receipts for select to authenticated using(exists(select 1 from public.messages m where m.id=message_id and private.is_active_conversation_member(m.conversation_id)));
create policy "Participants read message reactions" on public.message_reactions for select to authenticated using(exists(select 1 from public.messages m where m.id=message_id and private.is_conversation_member(m.conversation_id)));
create policy "Users read own message deletions" on public.message_user_deletions for select to authenticated using(user_id=(select auth.uid()));
create policy "Users read own conversation settings" on public.conversation_settings for select to authenticated using(user_id=(select auth.uid()) and private.is_conversation_member(conversation_id));
revoke all on public.message_receipts,public.message_reactions,public.message_user_deletions,public.conversation_settings from anon,authenticated;
grant select on public.message_receipts,public.message_reactions,public.message_user_deletions,public.conversation_settings to authenticated;
create or replace function private.is_active_conversation_member(p_id uuid) returns boolean language sql stable security definer set search_path='' as $$
 select auth.uid() is not null and exists(select 1 from public.conversation_members cm where cm.conversation_id=p_id and cm.user_id=auth.uid() and cm.is_active);
$$;
revoke all on function private.is_active_conversation_member(uuid) from public,anon;
grant execute on function private.is_active_conversation_member(uuid) to authenticated;

-- Replace legacy membership checks so deactivated members cannot read future rows.
drop policy if exists "Members can read their conversations" on public.conversations;
create policy "Active members can read their conversations" on public.conversations
for select to authenticated using (private.is_active_conversation_member(id));
drop policy if exists "Members can read messages" on public.messages;
create policy "Active members can read messages" on public.messages
for select to authenticated using (private.is_active_conversation_member(conversation_id));
drop policy if exists "Members can read conversation membership" on public.conversation_members;
create policy "Active members can read conversation membership" on public.conversation_members
for select to authenticated using (private.is_active_conversation_member(conversation_id));

-- Keep legacy list RPCs aligned with active-membership authorization.
create or replace function public.list_my_conversations()
returns table(id uuid,kind text,title text,updated_at timestamptz,unread_count integer,last_read_at timestamptz)
language sql stable set search_path=''
as $function$
 select c.id,c.kind,
  case when c.kind='direct' then coalesce(nullif(other_profile.display_name,''),other_profile.username) else c.title end,
  c.updated_at,
  (select count(*)::integer from public.messages m where m.conversation_id=c.id and m.sender_id<>auth.uid()
   and m.deleted_at is null and m.created_at>coalesce(cm.last_read_at,cm.joined_at)),
  cm.last_read_at
 from public.conversations c
 join public.conversation_members cm on cm.conversation_id=c.id
 left join lateral (
  select p.display_name,p.username from public.conversation_members other_member
  join public.profiles p on p.id=other_member.user_id
  where other_member.conversation_id=c.id and other_member.user_id<>auth.uid()
   and other_member.is_active order by other_member.joined_at asc limit 1
 ) other_profile on c.kind='direct'
 where cm.user_id=auth.uid() and cm.is_active
 order by c.updated_at desc,c.created_at desc;
$function$;

create or replace function public.list_group_members(p_conversation_id uuid)
returns table(user_id uuid,username text,display_name text,role text,joined_at timestamptz)
language sql stable set search_path=''
as $function$
 select cm.user_id,p.username,p.display_name,cm.role,cm.joined_at
 from public.conversation_members cm join public.profiles p on p.id=cm.user_id
 join public.conversations c on c.id=cm.conversation_id
 where cm.conversation_id=p_conversation_id and c.kind='group'
  and cm.is_active and private.is_conversation_member(p_conversation_id)
 order by case when cm.role in ('owner','admin') then 0 else 1 end,cm.joined_at,cm.user_id;
$function$;

create or replace function public.start_direct_conversation(p_other_user_id uuid) returns uuid language plpgsql security definer set search_path='' as $$
declare v_me uuid:=auth.uid(); v_pair text; v_id uuid;
begin
 if v_me is null then raise exception 'Authentication required' using errcode='28000'; end if;
 if p_other_user_id is null or p_other_user_id=v_me or not exists(select 1 from public.profiles where id=p_other_user_id and username is not null) then raise exception 'User is unavailable' using errcode='22023'; end if;
 if exists(select 1 from public.user_blocks where (blocker_id=v_me and blocked_id=p_other_user_id) or (blocker_id=p_other_user_id and blocked_id=v_me)) then raise exception 'Conversation cannot be started' using errcode='P0001'; end if;
 v_pair:=least(v_me::text,p_other_user_id::text)||':'||greatest(v_me::text,p_other_user_id::text);
 perform pg_advisory_xact_lock(hashtextextended(v_pair,0));
 select id into v_id from public.conversations where kind='direct' and direct_pair_key=v_pair limit 1;
 if v_id is null then
  insert into public.conversations(kind,created_by,direct_pair_key) values('direct',v_me,v_pair) returning id into v_id;
  insert into public.conversation_members(conversation_id,user_id,role,is_active) values(v_id,v_me,'owner',true),(v_id,p_other_user_id,'member',true);
  insert into public.conversation_settings(conversation_id,user_id) values(v_id,v_me),(v_id,p_other_user_id);
 end if;
 return v_id;
end $$;
revoke all on function public.start_direct_conversation(uuid) from public,anon;
grant execute on function public.start_direct_conversation(uuid) to authenticated;

create or replace function public.create_group_conversation(p_title text,p_description text default null,p_member_ids uuid[] default '{}') returns uuid language plpgsql security definer set search_path='' as $$
declare v_me uuid:=auth.uid(); v_id uuid; v_user uuid;
begin
 if v_me is null then raise exception 'Authentication required' using errcode='28000'; end if;
 if p_title is null or length(trim(p_title)) not between 1 and 80 then raise exception 'Invalid group title' using errcode='22023'; end if;
 if coalesce(cardinality(p_member_ids),0)>199 then raise exception 'Group member limit exceeded' using errcode='22023'; end if;
 if exists(select 1 from unnest(coalesce(p_member_ids,'{}'::uuid[])) x where not exists(select 1 from public.profiles p where p.id=x)) then raise exception 'User unavailable' using errcode='P0001'; end if;
 insert into public.conversations(kind,title,description,created_by) values('group',trim(p_title),nullif(trim(p_description),''),v_me) returning id into v_id;
 insert into public.conversation_members(conversation_id,user_id,role,is_active) values(v_id,v_me,'owner',true);
 insert into public.conversation_settings(conversation_id,user_id) values(v_id,v_me);
 for v_user in select distinct x from unnest(coalesce(p_member_ids,'{}'::uuid[])) x where x<>v_me loop
  insert into public.conversation_members(conversation_id,user_id,role,is_active) values(v_id,v_user,'member',true) on conflict do nothing;
  insert into public.conversation_settings(conversation_id,user_id) values(v_id,v_user) on conflict do nothing;
 end loop;
 insert into public.messages(conversation_id,sender_id,client_message_id,body,message_type,metadata) values(v_id,v_me,gen_random_uuid(),'created the group','system',jsonb_build_object('event','group_created','actor_id',v_me));
 return v_id;
end $$;
revoke all on function public.create_group_conversation(text,text,uuid[]) from public,anon;
grant execute on function public.create_group_conversation(text,text,uuid[]) to authenticated;

create or replace function public.send_message_v2(p_conversation_id uuid,p_client_message_id uuid,p_body text,p_reply_to_message_id uuid default null,p_forwarded_from_message_id uuid default null) returns setof public.messages language plpgsql security definer set search_path='' as $$
declare v_me uuid:=auth.uid(); v_row public.messages%rowtype;
begin
 if v_me is null then raise exception 'Authentication required' using errcode='28000'; end if;
 if p_conversation_id is null or p_client_message_id is null or p_body is null or length(trim(p_body)) not between 1 and 10000 then raise exception 'Invalid message payload' using errcode='22023'; end if;
 if not private.is_active_conversation_member(p_conversation_id) then raise exception 'Conversation not found' using errcode='P0001'; end if;
 if p_reply_to_message_id is not null and not exists(select 1 from public.messages where id=p_reply_to_message_id and conversation_id=p_conversation_id and deleted_at is null) then raise exception 'Reply target unavailable' using errcode='22023'; end if;
 if p_forwarded_from_message_id is not null and not exists(select 1 from public.messages m where m.id=p_forwarded_from_message_id and private.is_active_conversation_member(m.conversation_id) and m.deleted_at is null) then raise exception 'Forward source unavailable' using errcode='22023'; end if;
 insert into public.messages(conversation_id,sender_id,client_message_id,body,message_type,reply_to_id,forwarded_from_message_id)
 values(p_conversation_id,v_me,p_client_message_id,p_body,'text',p_reply_to_message_id,p_forwarded_from_message_id) on conflict(sender_id,client_message_id) do nothing;
 select * into v_row from public.messages where sender_id=v_me and client_message_id=p_client_message_id;
 if v_row.id is null or v_row.conversation_id<>p_conversation_id or v_row.body<>p_body or v_row.reply_to_id is distinct from p_reply_to_message_id or v_row.forwarded_from_message_id is distinct from p_forwarded_from_message_id then raise exception 'Idempotency key reused with different payload' using errcode='P0001'; end if;
 return next v_row;
end $$;
revoke all on function public.send_message_v2(uuid,uuid,text,uuid,uuid) from public,anon;
grant execute on function public.send_message_v2(uuid,uuid,text,uuid,uuid) to authenticated;

create or replace function public.acknowledge_message_delivery(p_message_id uuid) returns void language plpgsql security definer set search_path='' as $$
declare v_me uuid:=auth.uid(); v_conversation uuid; v_sender uuid;
begin
 if v_me is null then raise exception 'Authentication required' using errcode='28000'; end if;
 select conversation_id,sender_id into v_conversation,v_sender from public.messages where id=p_message_id and deleted_at is null;
 if v_conversation is null or not private.is_active_conversation_member(v_conversation) or v_sender=v_me then raise exception 'Message unavailable' using errcode='P0001'; end if;
 insert into public.message_receipts(message_id,user_id,delivered_at) values(p_message_id,v_me,now())
 on conflict(message_id,user_id) do update set delivered_at=coalesce(message_receipts.delivered_at,excluded.delivered_at);
end $$;
revoke all on function public.acknowledge_message_delivery(uuid) from public,anon;
grant execute on function public.acknowledge_message_delivery(uuid) to authenticated;

create or replace function public.acknowledge_messages_delivered(p_message_ids uuid[])
returns integer language plpgsql security definer set search_path=''
as $function$
declare v_me uuid:=auth.uid(); v_count integer:=0;
begin
 if v_me is null then raise exception 'Authentication required' using errcode='28000'; end if;
 if coalesce(cardinality(p_message_ids),0)>100 then raise exception 'Receipt batch limit exceeded' using errcode='22023'; end if;
 if coalesce(cardinality(p_message_ids),0)=0 then return 0; end if;
 insert into public.message_receipts(message_id,user_id,delivered_at)
 select distinct m.id,v_me,now() from public.messages m
 where m.id=any(p_message_ids) and m.sender_id<>v_me and m.deleted_at is null
  and private.is_active_conversation_member(m.conversation_id)
 on conflict(message_id,user_id) do update
  set delivered_at=coalesce(message_receipts.delivered_at,excluded.delivered_at);
 get diagnostics v_count=row_count;
 return v_count;
end;
$function$;
revoke all on function public.acknowledge_messages_delivered(uuid[]) from public,anon;
grant execute on function public.acknowledge_messages_delivered(uuid[]) to authenticated;

create or replace function public.mark_conversation_read_v2(p_conversation_id uuid) returns integer language plpgsql security definer set search_path='' as $$
declare v_me uuid:=auth.uid(); v_enabled boolean:=true; v_count integer:=0; v_cursor timestamptz;
begin
 if v_me is null then raise exception 'Authentication required' using errcode='28000'; end if;
 if not private.is_active_conversation_member(p_conversation_id) then raise exception 'Conversation not found' using errcode='P0001'; end if;
 select last_read_at into v_cursor from public.conversation_members where conversation_id=p_conversation_id and user_id=v_me and is_active;
 select coalesce(read_receipts_enabled,true) into v_enabled from public.user_settings where user_id=v_me;
 if v_enabled then
  insert into public.message_receipts(message_id,user_id,delivered_at,read_at)
  select m.id,v_me,now(),now() from public.messages m where m.conversation_id=p_conversation_id and m.sender_id<>v_me and m.deleted_at is null and (v_cursor is null or m.created_at>v_cursor)
  on conflict(message_id,user_id) do update set delivered_at=coalesce(message_receipts.delivered_at,excluded.delivered_at),read_at=coalesce(message_receipts.read_at,excluded.read_at);
  get diagnostics v_count=row_count;
 end if;
 update public.conversation_members set last_read_at=now() where conversation_id=p_conversation_id and user_id=v_me and is_active;
 return v_count;
end $$;
revoke all on function public.mark_conversation_read_v2(uuid) from public,anon;
grant execute on function public.mark_conversation_read_v2(uuid) to authenticated;

create or replace function public.get_message_receipt_status(p_message_ids uuid[])
returns table(message_id uuid,delivered_count integer,read_count integer,recipient_count integer)
language sql stable security definer set search_path=''
as $function$
 select m.id,
  count(r.delivered_at)::integer,
  count(r.read_at)::integer,
  (select count(*)::integer from public.conversation_members cm
    where cm.conversation_id=m.conversation_id and cm.is_active and cm.user_id<>m.sender_id and cm.joined_at<=m.created_at)
 from public.messages m
 left join public.message_receipts r on r.message_id=m.id and r.user_id<>m.sender_id and exists(select 1 from public.conversation_members active_recipient where active_recipient.conversation_id=m.conversation_id and active_recipient.user_id=r.user_id and active_recipient.is_active and active_recipient.joined_at<=m.created_at)
 where m.id=any(coalesce(p_message_ids,'{}'::uuid[]))
  and m.sender_id=auth.uid() and private.is_active_conversation_member(m.conversation_id)
 group by m.id,m.conversation_id,m.sender_id;
$function$;
revoke all on function public.get_message_receipt_status(uuid[]) from public,anon;
grant execute on function public.get_message_receipt_status(uuid[]) to authenticated;

create or replace function private.broadcast_message_child_change()
returns trigger language plpgsql security definer set search_path=''
as $function$
declare v_message_id uuid; v_conversation_id uuid;
begin
 v_message_id:=case when tg_op='DELETE' then old.message_id else new.message_id end;
 select conversation_id into v_conversation_id from public.messages where id=v_message_id;
 if v_conversation_id is not null then
  perform realtime.broadcast_changes('conversation:'||v_conversation_id::text,tg_op,tg_op,tg_table_name,tg_table_schema,new,old);
 end if;
 return null;
end;
$function$;
revoke all on function private.broadcast_message_child_change() from public,anon,authenticated;
drop trigger if exists tapchat_broadcast_receipt_changes on public.message_receipts;
create trigger tapchat_broadcast_receipt_changes after insert or update or delete on public.message_receipts
for each row execute function private.broadcast_message_child_change();
drop trigger if exists tapchat_broadcast_reaction_changes on public.message_reactions;
create trigger tapchat_broadcast_reaction_changes after insert or update or delete on public.message_reactions
for each row execute function private.broadcast_message_child_change();

create or replace function public.edit_message(p_message_id uuid,p_body text) returns public.messages language plpgsql security definer set search_path='' as $$
declare v_me uuid:=auth.uid(); v_row public.messages%rowtype;
begin
 if v_me is null then raise exception 'Authentication required' using errcode='28000'; end if;
 if p_body is null or length(trim(p_body)) not between 1 and 10000 then raise exception 'Invalid body' using errcode='22023'; end if;
 update public.messages set body=p_body,edited_at=now(),updated_at=now() where id=p_message_id and sender_id=v_me and deleted_at is null and created_at>now()-interval '15 minutes' and private.is_active_conversation_member(conversation_id) returning * into v_row;
 if v_row.id is null then raise exception 'Message cannot be edited' using errcode='P0001'; end if;
 return v_row;
end $$;
revoke all on function public.edit_message(uuid,text) from public,anon;
grant execute on function public.edit_message(uuid,text) to authenticated;

create or replace function public.delete_message_for_everyone(p_message_id uuid) returns void language plpgsql security definer set search_path='' as $$
begin
 if auth.uid() is null then raise exception 'Authentication required' using errcode='28000'; end if;
 update public.messages set body='',metadata='{}'::jsonb,deleted_at=now(),updated_at=now() where id=p_message_id and sender_id=auth.uid() and deleted_at is null and created_at>now()-interval '1 hour' and private.is_active_conversation_member(conversation_id);
 if not found then raise exception 'Message cannot be deleted for everyone' using errcode='P0001'; end if;
end $$;
revoke all on function public.delete_message_for_everyone(uuid) from public,anon;
grant execute on function public.delete_message_for_everyone(uuid) to authenticated;

create or replace function public.delete_message_for_me(p_message_id uuid) returns void language plpgsql security definer set search_path='' as $$
declare v_conversation uuid;
begin
 if auth.uid() is null then raise exception 'Authentication required' using errcode='28000'; end if;
 select conversation_id into v_conversation from public.messages where id=p_message_id;
 if v_conversation is null or not private.is_active_conversation_member(v_conversation) then raise exception 'Message unavailable' using errcode='P0001'; end if;
 insert into public.message_user_deletions(message_id,user_id) values(p_message_id,auth.uid()) on conflict do nothing;
end $$;
revoke all on function public.delete_message_for_me(uuid) from public,anon;
grant execute on function public.delete_message_for_me(uuid) to authenticated;

create or replace function public.set_message_reaction(p_message_id uuid,p_reaction text) returns void language plpgsql security definer set search_path='' as $$
declare v_conversation uuid;
begin
 if auth.uid() is null then raise exception 'Authentication required' using errcode='28000'; end if;
 if p_reaction is null or char_length(p_reaction) not between 1 and 16 then raise exception 'Invalid reaction' using errcode='22023'; end if;
 select conversation_id into v_conversation from public.messages where id=p_message_id and deleted_at is null;
 if v_conversation is null or not private.is_active_conversation_member(v_conversation) then raise exception 'Message unavailable' using errcode='P0001'; end if;
 insert into public.message_reactions(message_id,user_id,reaction) values(p_message_id,auth.uid(),p_reaction)
 on conflict(message_id,user_id,reaction) do nothing;
end $$;
revoke all on function public.set_message_reaction(uuid,text) from public,anon;
grant execute on function public.set_message_reaction(uuid,text) to authenticated;
create or replace function public.remove_message_reaction(p_message_id uuid,p_reaction text) returns void language plpgsql security definer set search_path='' as $$
begin
 if auth.uid() is null then raise exception 'Authentication required' using errcode='28000'; end if;
 delete from public.message_reactions where message_id=p_message_id and user_id=auth.uid() and reaction=p_reaction;
end $$;
revoke all on function public.remove_message_reaction(uuid,text) from public,anon;
grant execute on function public.remove_message_reaction(uuid,text) to authenticated;

create or replace function public.set_conversation_settings(p_conversation_id uuid,p_muted_until timestamptz,p_archived boolean,p_pinned boolean,p_notifications_enabled boolean default true) returns void language plpgsql security definer set search_path='' as $$
begin
 if auth.uid() is null then raise exception 'Authentication required' using errcode='28000'; end if;
 if not private.is_active_conversation_member(p_conversation_id) then raise exception 'Conversation not found' using errcode='P0001'; end if;
 insert into public.conversation_settings(conversation_id,user_id,muted_until,archived_at,pinned_at,notifications_enabled,updated_at)
 values(p_conversation_id,auth.uid(),p_muted_until,case when p_archived then now() end,case when p_pinned then now() end,p_notifications_enabled,now())
 on conflict(conversation_id,user_id) do update set muted_until=excluded.muted_until,archived_at=excluded.archived_at,pinned_at=excluded.pinned_at,notifications_enabled=excluded.notifications_enabled,updated_at=now();
end $$;
revoke all on function public.set_conversation_settings(uuid,timestamptz,boolean,boolean,boolean) from public,anon;
grant execute on function public.set_conversation_settings(uuid,timestamptz,boolean,boolean,boolean) to authenticated;

create or replace function public.add_group_member(p_conversation_id uuid,p_user_id uuid) returns void language plpgsql security definer set search_path='' as $$
begin
 if auth.uid() is null then raise exception 'Authentication required' using errcode='28000'; end if;
 if not exists(select 1 from public.conversations where id=p_conversation_id and kind='group') or not exists(select 1 from public.conversation_members where conversation_id=p_conversation_id and user_id=auth.uid() and is_active and role in ('owner','admin')) then raise exception 'Group admin required' using errcode='42501'; end if;
 if not exists(select 1 from public.profiles where id=p_user_id) then raise exception 'User unavailable' using errcode='P0001'; end if;
 insert into public.conversation_members(conversation_id,user_id,role,is_active) values(p_conversation_id,p_user_id,'member',true)
 on conflict(conversation_id,user_id) do update set is_active=true,joined_at=now(),role='member';
 insert into public.conversation_settings(conversation_id,user_id) values(p_conversation_id,p_user_id) on conflict do nothing;
 insert into public.messages(conversation_id,sender_id,client_message_id,body,message_type,metadata) values(p_conversation_id,auth.uid(),gen_random_uuid(),'added a member','system',jsonb_build_object('event','member_added','member_id',p_user_id));
end $$;
revoke all on function public.add_group_member(uuid,uuid) from public,anon;
grant execute on function public.add_group_member(uuid,uuid) to authenticated;

create or replace function public.remove_group_member(p_conversation_id uuid,p_user_id uuid) returns void language plpgsql security definer set search_path='' as $$
declare v_role text;
begin
 if auth.uid() is null then raise exception 'Authentication required' using errcode='28000'; end if;
 select role into v_role from public.conversation_members where conversation_id=p_conversation_id and user_id=p_user_id and is_active;
 if not exists(select 1 from public.conversations where id=p_conversation_id and kind='group') or not exists(select 1 from public.conversation_members where conversation_id=p_conversation_id and user_id=auth.uid() and is_active and role in ('owner','admin')) then raise exception 'Group admin required' using errcode='42501'; end if;
 if v_role='owner' or (v_role='admin' and not exists(select 1 from public.conversation_members where conversation_id=p_conversation_id and user_id=auth.uid() and role='owner')) then raise exception 'Cannot remove this administrator' using errcode='42501'; end if;
 update public.conversation_members set is_active=false where conversation_id=p_conversation_id and user_id=p_user_id and is_active;
 if not found then raise exception 'Member unavailable' using errcode='P0001'; end if;
 insert into public.messages(conversation_id,sender_id,client_message_id,body,message_type,metadata) values(p_conversation_id,auth.uid(),gen_random_uuid(),'removed a member','system',jsonb_build_object('event','member_removed','member_id',p_user_id));
end $$;
revoke all on function public.remove_group_member(uuid,uuid) from public,anon;
grant execute on function public.remove_group_member(uuid,uuid) to authenticated;

create or replace function public.leave_group(p_conversation_id uuid) returns void language plpgsql security definer set search_path='' as $$
begin
 if auth.uid() is null then raise exception 'Authentication required' using errcode='28000'; end if;
 if exists(select 1 from public.conversation_members where conversation_id=p_conversation_id and user_id=auth.uid() and role='owner' and is_active) then raise exception 'Transfer ownership before leaving' using errcode='P0001'; end if;
 update public.conversation_members set is_active=false where conversation_id=p_conversation_id and user_id=auth.uid() and is_active;
 if not found then raise exception 'Membership not found' using errcode='P0001'; end if;
 insert into public.messages(conversation_id,sender_id,client_message_id,body,message_type,metadata) values(p_conversation_id,auth.uid(),gen_random_uuid(),'left the group','system',jsonb_build_object('event','member_left'));
end $$;
revoke all on function public.leave_group(uuid) from public,anon;
grant execute on function public.leave_group(uuid) to authenticated;

create or replace function public.transfer_group_ownership(p_conversation_id uuid,p_new_owner_id uuid) returns void language plpgsql security definer set search_path='' as $$
begin
 if auth.uid() is null then raise exception 'Authentication required' using errcode='28000'; end if;
 if not exists(select 1 from public.conversation_members where conversation_id=p_conversation_id and user_id=auth.uid() and role='owner' and is_active) then raise exception 'Only owner can transfer ownership' using errcode='42501'; end if;
 if not exists(select 1 from public.conversation_members where conversation_id=p_conversation_id and user_id=p_new_owner_id and is_active) then raise exception 'New owner must be active member' using errcode='22023'; end if;
 update public.conversation_members set role='admin' where conversation_id=p_conversation_id and user_id=auth.uid();
 update public.conversation_members set role='owner' where conversation_id=p_conversation_id and user_id=p_new_owner_id;
 insert into public.messages(conversation_id,sender_id,client_message_id,body,message_type,metadata) values(p_conversation_id,auth.uid(),gen_random_uuid(),'transferred group ownership','system',jsonb_build_object('event','ownership_transferred','new_owner_id',p_new_owner_id));
end $$;
revoke all on function public.transfer_group_ownership(uuid,uuid) from public,anon;
grant execute on function public.transfer_group_ownership(uuid,uuid) to authenticated;

create or replace function public.update_group_metadata(p_conversation_id uuid,p_title text,p_description text,p_avatar_url text default null)
returns void language plpgsql security definer set search_path=''
as $function$
declare v_me uuid:=private.require_group_admin(p_conversation_id);
begin
 if not exists(select 1 from public.conversations where id=p_conversation_id and kind='group') then
  raise exception 'Group not found' using errcode='P0001';
 end if;
 if p_title is null or length(trim(p_title)) not between 1 and 80
   or (p_description is not null and length(p_description)>500)
   or (p_avatar_url is not null and (length(p_avatar_url)>2048 or p_avatar_url !~ '^https://')) then
  raise exception 'Invalid group metadata' using errcode='22023';
 end if;
 update public.conversations set title=trim(p_title),description=nullif(trim(p_description),''),
  avatar_url=p_avatar_url,updated_at=now() where id=p_conversation_id;
 insert into public.messages(conversation_id,sender_id,client_message_id,body,message_type,metadata)
 values(p_conversation_id,v_me,gen_random_uuid(),'updated group information','system',
  jsonb_build_object('event','group_metadata_updated','actor_id',v_me));
end;
$function$;
revoke all on function public.update_group_metadata(uuid,text,text,text) from public,anon;
grant execute on function public.update_group_metadata(uuid,text,text,text) to authenticated;

create or replace function public.set_group_member_admin(p_conversation_id uuid,p_user_id uuid,p_is_admin boolean)
returns void language plpgsql security definer set search_path=''
as $function$
declare v_me uuid:=auth.uid(); v_role text;
begin
 if v_me is null then raise exception 'Authentication required' using errcode='28000'; end if;
 if not exists(select 1 from public.conversation_members where conversation_id=p_conversation_id
   and user_id=v_me and role='owner' and is_active) then
  raise exception 'Only the group owner can manage administrators' using errcode='42501';
 end if;
 select role into v_role from public.conversation_members where conversation_id=p_conversation_id
  and user_id=p_user_id and is_active;
 if v_role is null or v_role='owner' then raise exception 'Target must be an active non-owner member' using errcode='22023'; end if;
 update public.conversation_members set role=case when p_is_admin then 'admin' else 'member' end
  where conversation_id=p_conversation_id and user_id=p_user_id and is_active;
 insert into public.messages(conversation_id,sender_id,client_message_id,body,message_type,metadata)
 values(p_conversation_id,v_me,gen_random_uuid(),case when p_is_admin then 'promoted a group administrator' else 'removed a group administrator' end,
  'system',jsonb_build_object('event','group_admin_changed','member_id',p_user_id,'is_admin',p_is_admin));
end;
$function$;
revoke all on function public.set_group_member_admin(uuid,uuid,boolean) from public,anon;
grant execute on function public.set_group_member_admin(uuid,uuid,boolean) to authenticated;

drop policy if exists "TapChat members receive private conversation events" on realtime.messages;
create policy "TapChat members receive private conversation events" on realtime.messages for select to authenticated using(
 extension in ('broadcast','presence') and split_part(realtime.topic(),':',1)='conversation'
 and (select private.is_active_conversation_member(nullif(split_part(realtime.topic(),':',2),'')::uuid)));
drop policy if exists "TapChat members publish ephemeral conversation events" on realtime.messages;
create policy "TapChat members publish ephemeral conversation events" on realtime.messages for insert to authenticated with check(
 extension in ('broadcast','presence') and split_part(realtime.topic(),':',1)='conversation'
 and (select private.is_active_conversation_member(nullif(split_part(realtime.topic(),':',2),'')::uuid)));

create or replace function private.touch_conversation_after_message() returns trigger language plpgsql security definer set search_path='' as $$
begin
 update public.conversations set last_message_id=new.id,last_message_at=new.created_at,updated_at=now() where id=new.conversation_id;
 return new;
end $$;
revoke all on function private.touch_conversation_after_message() from public,anon,authenticated;
drop trigger if exists tapchat_touch_conversation_after_message on public.messages;
create trigger tapchat_touch_conversation_after_message after insert on public.messages for each row execute function private.touch_conversation_after_message();

-- Fan out durable message mutations as private Realtime Broadcasts.
-- Channel authorization is evaluated by the policies above; clients still reconcile via SQL.
create or replace function private.broadcast_conversation_message_change()
returns trigger language plpgsql security definer set search_path=''
as $function$
begin
 perform realtime.broadcast_changes(
  'conversation:'||coalesce(new.conversation_id,old.conversation_id)::text,
  tg_op,tg_op,tg_table_name,tg_table_schema,new,old
 );
 return null;
end $function$;
revoke all on function private.broadcast_conversation_message_change() from public,anon,authenticated;
drop trigger if exists tapchat_broadcast_message_changes on public.messages;
create trigger tapchat_broadcast_message_changes
after insert or update or delete on public.messages
for each row execute function private.broadcast_conversation_message_change();

commit;
