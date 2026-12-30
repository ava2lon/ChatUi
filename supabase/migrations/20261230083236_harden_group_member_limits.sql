-- Enforce the group size limit and preserve existing member roles on re-add.
begin;

create or replace function public.add_group_member(
 p_conversation_id uuid,
 p_user_id uuid
) returns void
language plpgsql
security definer
set search_path=''
as $function$
declare
 v_me uuid := auth.uid();
 v_active_count integer;
begin
 if v_me is null then
  raise exception 'Authentication required' using errcode='28000';
 end if;
 if p_conversation_id is null or p_user_id is null then
  raise exception 'Invalid group member' using errcode='22023';
 end if;

 -- Serialize membership additions so concurrent admins cannot exceed the cap.
 perform pg_advisory_xact_lock(hashtextextended(p_conversation_id::text,0));

 if not exists(select 1 from public.conversations
   where id=p_conversation_id and kind='group')
  or not exists(select 1 from public.conversation_members
   where conversation_id=p_conversation_id and user_id=v_me
    and is_active and role in ('owner','admin')) then
  raise exception 'Group admin required' using errcode='42501';
 end if;

 -- Re-adding an active member is an idempotent no-op: do not demote an
 -- administrator, reset their joined_at timestamp, or emit a false join event.
 if exists(select 1 from public.conversation_members
   where conversation_id=p_conversation_id and user_id=p_user_id and is_active) then
  return;
 end if;

 if p_user_id=v_me then
  raise exception 'Cannot add yourself to a group' using errcode='22023';
 end if;
 if not exists(select 1 from public.profiles where id=p_user_id) then
  raise exception 'User unavailable' using errcode='P0001';
 end if;

 select count(*)::integer into v_active_count
 from public.conversation_members
 where conversation_id=p_conversation_id and is_active;
 if v_active_count>=200 then
  raise exception 'Group member limit exceeded' using errcode='22023';
 end if;

 insert into public.conversation_members(conversation_id,user_id,role,is_active)
 values(p_conversation_id,p_user_id,'member',true)
 on conflict(conversation_id,user_id) do update
  set is_active=true,joined_at=now(),role='member';

 insert into public.conversation_settings(conversation_id,user_id)
 values(p_conversation_id,p_user_id) on conflict do nothing;

 insert into public.messages(conversation_id,sender_id,client_message_id,body,message_type,metadata)
 values(p_conversation_id,v_me,gen_random_uuid(),'added a member','system',
  jsonb_build_object('event','member_added','member_id',p_user_id));
end;
$function$;

revoke all on function public.add_group_member(uuid,uuid) from public,anon;
grant execute on function public.add_group_member(uuid,uuid) to authenticated;

create or replace function public.create_group_conversation(
 p_title text,
 p_description text default null,
 p_member_ids uuid[] default '{}'
) returns uuid
language plpgsql
security definer
set search_path=''
as $function$
declare
 v_me uuid:=auth.uid();
 v_id uuid;
 v_user uuid;
begin
 if v_me is null then
  raise exception 'Authentication required' using errcode='28000';
 end if;
 if p_title is null or length(trim(p_title)) not between 1 and 80
  or (p_description is not null and length(p_description)>500) then
  raise exception 'Invalid group metadata' using errcode='22023';
 end if;
 if coalesce(cardinality(p_member_ids),0)>199 then
  raise exception 'Group member limit exceeded' using errcode='22023';
 end if;
 if exists(select 1 from unnest(coalesce(p_member_ids,'{}'::uuid[])) x
  where not exists(select 1 from public.profiles p where p.id=x)) then
  raise exception 'User unavailable' using errcode='P0001';
 end if;

 insert into public.conversations(kind,title,description,created_by)
 values('group',trim(p_title),nullif(trim(p_description),''),v_me)
 returning id into v_id;

 insert into public.conversation_members(conversation_id,user_id,role,is_active)
 values(v_id,v_me,'owner',true);
 insert into public.conversation_settings(conversation_id,user_id)
 values(v_id,v_me);

 for v_user in
  select distinct x from unnest(coalesce(p_member_ids,'{}'::uuid[])) x where x<>v_me
 loop
  insert into public.conversation_members(conversation_id,user_id,role,is_active)
  values(v_id,v_user,'member',true) on conflict do nothing;
  insert into public.conversation_settings(conversation_id,user_id)
  values(v_id,v_user) on conflict do nothing;
 end loop;

 insert into public.messages(conversation_id,sender_id,client_message_id,body,message_type,metadata)
 values(v_id,v_me,gen_random_uuid(),'created the group','system',
  jsonb_build_object('event','group_created','actor_id',v_me));
 return v_id;
end;
$function$;

revoke all on function public.create_group_conversation(text,text,uuid[]) from public,anon;
grant execute on function public.create_group_conversation(text,text,uuid[]) to authenticated;

commit;
