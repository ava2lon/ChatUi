-- Guard group-only RPCs against direct conversations.
begin;

create or replace function public.leave_group(p_conversation_id uuid)
returns void language plpgsql security definer set search_path=''
as $function$
begin
 if auth.uid() is null then
  raise exception 'Authentication required' using errcode='28000';
 end if;
 if not exists(select 1 from public.conversations where id=p_conversation_id and kind='group') then
  raise exception 'Group not found' using errcode='P0001';
 end if;
 if exists(select 1 from public.conversation_members
  where conversation_id=p_conversation_id and user_id=auth.uid() and role='owner' and is_active) then
  raise exception 'Transfer ownership before leaving' using errcode='P0001';
 end if;
 update public.conversation_members set is_active=false
  where conversation_id=p_conversation_id and user_id=auth.uid() and is_active;
 if not found then raise exception 'Membership not found' using errcode='P0001'; end if;
 insert into public.messages(conversation_id,sender_id,client_message_id,body,message_type,metadata)
 values(p_conversation_id,auth.uid(),gen_random_uuid(),'left the group','system',jsonb_build_object('event','member_left'));
end
$function$;
revoke all on function public.leave_group(uuid) from public,anon;
grant execute on function public.leave_group(uuid) to authenticated;

create or replace function public.transfer_group_ownership(p_conversation_id uuid,p_new_owner_id uuid)
returns void language plpgsql security definer set search_path=''
as $function$
begin
 if auth.uid() is null then
  raise exception 'Authentication required' using errcode='28000';
 end if;
 if not exists(select 1 from public.conversations where id=p_conversation_id and kind='group') then
  raise exception 'Group not found' using errcode='P0001';
 end if;
 if not exists(select 1 from public.conversation_members
  where conversation_id=p_conversation_id and user_id=auth.uid() and role='owner' and is_active) then
  raise exception 'Only owner can transfer ownership' using errcode='42501';
 end if;
 if not exists(select 1 from public.conversation_members
  where conversation_id=p_conversation_id and user_id=p_new_owner_id and is_active) then
  raise exception 'New owner must be active member' using errcode='22023';
 end if;
 update public.conversation_members set role='admin'
  where conversation_id=p_conversation_id and user_id=auth.uid();
 update public.conversation_members set role='owner'
  where conversation_id=p_conversation_id and user_id=p_new_owner_id;
 insert into public.messages(conversation_id,sender_id,client_message_id,body,message_type,metadata)
 values(p_conversation_id,auth.uid(),gen_random_uuid(),'transferred group ownership','system',
  jsonb_build_object('event','ownership_transferred','new_owner_id',p_new_owner_id));
end
$function$;
revoke all on function public.transfer_group_ownership(uuid,uuid) from public,anon;
grant execute on function public.transfer_group_ownership(uuid,uuid) to authenticated;

create or replace function public.set_group_member_admin(p_conversation_id uuid,p_user_id uuid,p_is_admin boolean)
returns void language plpgsql security definer set search_path=''
as $function$
declare v_me uuid:=auth.uid(); v_role text;
begin
 if v_me is null then
  raise exception 'Authentication required' using errcode='28000';
 end if;
 if not exists(select 1 from public.conversations where id=p_conversation_id and kind='group') then
  raise exception 'Group not found' using errcode='P0001';
 end if;
 if not exists(select 1 from public.conversation_members where conversation_id=p_conversation_id
   and user_id=v_me and role='owner' and is_active) then
  raise exception 'Only the group owner can manage administrators' using errcode='42501';
 end if;
 select role into v_role from public.conversation_members
  where conversation_id=p_conversation_id and user_id=p_user_id and is_active;
 if v_role is null or v_role='owner' then
  raise exception 'Target must be an active non-owner member' using errcode='22023';
 end if;
 update public.conversation_members
  set role=case when p_is_admin then 'admin' else 'member' end
  where conversation_id=p_conversation_id and user_id=p_user_id and is_active;
 insert into public.messages(conversation_id,sender_id,client_message_id,body,message_type,metadata)
 values(p_conversation_id,v_me,gen_random_uuid(),
  case when p_is_admin then 'promoted a group administrator' else 'removed a group administrator' end,
  'system',jsonb_build_object('event','group_admin_changed','member_id',p_user_id,'is_admin',p_is_admin));
end
$function$;
revoke all on function public.set_group_member_admin(uuid,uuid,boolean) from public,anon;
grant execute on function public.set_group_member_admin(uuid,uuid,boolean) to authenticated;

commit;
