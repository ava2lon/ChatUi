-- Group membership administration. Mutations are exposed only through authenticated RPCs.
create or replace function private.require_group_admin(p_conversation_id uuid)
returns uuid language plpgsql stable security definer set search_path = ''
as $$
declare v_user_id uuid := auth.uid();
begin
    if v_user_id is null then raise exception 'Authentication required' using errcode = '28000'; end if;
    if not exists (select 1 from public.conversations c join public.conversation_members cm on cm.conversation_id = c.id where c.id = p_conversation_id and c.kind = 'group' and cm.user_id = v_user_id and cm.role = 'admin') then
        raise exception 'Group administrator permission required' using errcode = '42501';
    end if;
    return v_user_id;
end;
$$;
revoke all on function private.require_group_admin(uuid) from public, anon, authenticated;
grant execute on function private.require_group_admin(uuid) to authenticated;

create or replace function public.list_group_members(p_conversation_id uuid)
returns table (user_id uuid, username text, display_name text, role text, joined_at timestamptz)
language sql stable security invoker set search_path = ''
as $$
    select cm.user_id, p.username, p.display_name, cm.role, cm.joined_at
    from public.conversation_members cm join public.profiles p on p.id = cm.user_id
    join public.conversations c on c.id = cm.conversation_id
    where cm.conversation_id = p_conversation_id and c.kind = 'group' and private.is_conversation_member(p_conversation_id)
    order by case when cm.role = 'admin' then 0 else 1 end, cm.joined_at, cm.user_id;
$$;
revoke all on function public.list_group_members(uuid) from public, anon;
grant execute on function public.list_group_members(uuid) to authenticated;

create or replace function private.update_group_title(p_conversation_id uuid, p_title text)
returns void language plpgsql security definer set search_path = ''
as $$
declare v_title text := nullif(trim(coalesce(p_title, '')), '');
begin
    perform private.require_group_admin(p_conversation_id);
    if v_title is null or char_length(v_title) > 80 then raise exception 'Group name must contain 1 to 80 characters'; end if;
    update public.conversations set title = v_title, updated_at = now() where id = p_conversation_id and kind = 'group';
    if not found then raise exception 'Group not found'; end if;
end;
$$;
revoke all on function private.update_group_title(uuid, text) from public, anon, authenticated;
grant execute on function private.update_group_title(uuid, text) to authenticated;
create or replace function public.update_group_title(p_conversation_id uuid, p_title text)
returns void language sql security invoker set search_path = ''
as $$ select private.update_group_title(p_conversation_id, p_title); $$;
revoke all on function public.update_group_title(uuid, text) from public, anon;
grant execute on function public.update_group_title(uuid, text) to authenticated;

create or replace function private.add_group_members(p_conversation_id uuid, p_user_ids uuid[])
returns integer language plpgsql security definer set search_path = ''
as $$
declare v_admin_id uuid; v_new_ids uuid[]; v_existing_count integer; v_new_count integer;
begin
    v_admin_id := private.require_group_admin(p_conversation_id);
    select coalesce(array_agg(user_id), '{}'::uuid[]) into v_new_ids
    from (select distinct u.user_id from unnest(coalesce(p_user_ids, '{}'::uuid[])) as u(user_id)
          where u.user_id is not null and u.user_id <> v_admin_id
          and not exists (select 1 from public.conversation_members cm where cm.conversation_id = p_conversation_id and cm.user_id = u.user_id)) candidates;
    select count(*) into v_existing_count from public.conversation_members cm where cm.conversation_id = p_conversation_id;
    v_new_count := cardinality(v_new_ids);
    if v_existing_count + v_new_count > 500 then raise exception 'A group can contain at most 500 participants'; end if;
    insert into public.conversation_members(conversation_id, user_id, role)
    select p_conversation_id, u.user_id, 'member' from unnest(v_new_ids) as u(user_id)
    on conflict (conversation_id, user_id) do nothing;
    update public.conversations set updated_at = now() where id = p_conversation_id;
    return v_new_count;
end;
$$;
revoke all on function private.add_group_members(uuid, uuid[]) from public, anon, authenticated;
grant execute on function private.add_group_members(uuid, uuid[]) to authenticated;
create or replace function public.add_group_members(p_conversation_id uuid, p_user_ids uuid[])
returns integer language sql security invoker set search_path = ''
as $$ select private.add_group_members(p_conversation_id, p_user_ids); $$;
revoke all on function public.add_group_members(uuid, uuid[]) from public, anon;
grant execute on function public.add_group_members(uuid, uuid[]) to authenticated;

create or replace function private.remove_group_member(p_conversation_id uuid, p_user_id uuid)
returns void language plpgsql security definer set search_path = ''
as $$
declare v_actor_id uuid := auth.uid(); v_actor_role text; v_target_role text; v_admin_count integer;
begin
    if v_actor_id is null then raise exception 'Authentication required' using errcode = '28000'; end if;
    if not exists (select 1 from public.conversations c where c.id = p_conversation_id and c.kind = 'group') then raise exception 'Group not found'; end if;
    select role into v_actor_role from public.conversation_members where conversation_id = p_conversation_id and user_id = v_actor_id;
    if v_actor_role is null then raise exception 'Group membership required' using errcode = '42501'; end if;
    if v_actor_id <> p_user_id and v_actor_role <> 'admin' then raise exception 'Only a group administrator can remove another member' using errcode = '42501'; end if;
    select role into v_target_role from public.conversation_members where conversation_id = p_conversation_id and user_id = p_user_id;
    if v_target_role is null then raise exception 'Group member not found'; end if;
    if v_target_role = 'admin' then
        select count(*) into v_admin_count from public.conversation_members where conversation_id = p_conversation_id and role = 'admin';
        if v_admin_count <= 1 then raise exception 'The last group administrator cannot leave or be removed'; end if;
    end if;
    delete from public.conversation_members where conversation_id = p_conversation_id and user_id = p_user_id;
    update public.conversations set updated_at = now() where id = p_conversation_id;
end;
$$;
revoke all on function private.remove_group_member(uuid, uuid) from public, anon, authenticated;
grant execute on function private.remove_group_member(uuid, uuid) to authenticated;
create or replace function public.remove_group_member(p_conversation_id uuid, p_user_id uuid)
returns void language sql security invoker set search_path = ''
as $$ select private.remove_group_member(p_conversation_id, p_user_id); $$;
revoke all on function public.remove_group_member(uuid, uuid) from public, anon;
grant execute on function public.remove_group_member(uuid, uuid) to authenticated;
