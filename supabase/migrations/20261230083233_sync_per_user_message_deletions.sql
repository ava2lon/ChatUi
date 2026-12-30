-- Reconcile per-user message deletions across the account's devices.
begin;

create or replace function public.list_my_deleted_message_ids(
 p_conversation_id uuid
) returns setof uuid
language sql
stable
security definer
set search_path=''
as $function$
 select d.message_id
 from public.message_user_deletions d
 join public.messages m on m.id=d.message_id
 where d.user_id=auth.uid()
  and m.conversation_id=p_conversation_id
  and private.is_active_conversation_member(p_conversation_id);
$function$;
revoke all on function public.list_my_deleted_message_ids(uuid) from public,anon;
grant execute on function public.list_my_deleted_message_ids(uuid) to authenticated;

-- Broadcast only an invalidation signal. Never expose the tombstone row or
-- the deleting user's identity to other conversation members.
create or replace function private.broadcast_message_visibility_change()
returns trigger
language plpgsql
security definer
set search_path=''
as $function$
declare
 v_conversation_id uuid;
begin
 select conversation_id into v_conversation_id
 from public.messages
 where id=new.message_id;

 if v_conversation_id is not null then
  perform realtime.send(
   jsonb_build_object('event','message_visibility_changed'),
   'message_visibility_changed',
   'conversation:'||v_conversation_id::text,
   true
  );
 end if;
 return null;
end;
$function$;
revoke all on function private.broadcast_message_visibility_change() from public,anon,authenticated;

drop trigger if exists tapchat_broadcast_message_visibility_change on public.message_user_deletions;
create trigger tapchat_broadcast_message_visibility_change
after insert on public.message_user_deletions
for each row execute function private.broadcast_message_visibility_change();

commit;
