begin;

-- Typing is ephemeral. Attribute the sender on the server so clients cannot
-- impersonate another participant by supplying a user_id in a Broadcast payload.
create or replace function public.broadcast_typing_status(
 p_conversation_id uuid,
 p_is_typing boolean
) returns void
language plpgsql
security definer
set search_path=''
as $function$
declare
 v_user_id uuid := auth.uid();
begin
 if v_user_id is null then
  raise exception 'Authentication required' using errcode='28000';
 end if;

 if p_conversation_id is null
   or not private.is_active_conversation_member(p_conversation_id) then
  raise exception 'Active conversation membership required' using errcode='42501';
 end if;

 perform realtime.send(
  payload => jsonb_build_object(
   'user_id',v_user_id,
   'is_typing',coalesce(p_is_typing,false)
  ),
  event => 'typing',
  topic => 'conversation:'||p_conversation_id::text,
  private => true
 );
end;
$function$;

revoke all on function public.broadcast_typing_status(uuid,boolean) from public,anon;
grant execute on function public.broadcast_typing_status(uuid,boolean) to authenticated;

commit;
