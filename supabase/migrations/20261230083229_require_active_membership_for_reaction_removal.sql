-- Prevent former conversation members from mutating reaction state.
begin;

create or replace function public.remove_message_reaction(
 p_message_id uuid,
 p_reaction text
) returns void
language plpgsql
security definer
set search_path=''
as $function$
declare
 v_conversation_id uuid;
begin
 if auth.uid() is null then
  raise exception 'Authentication required' using errcode='28000';
 end if;

 select conversation_id into v_conversation_id
 from public.messages
 where id=p_message_id and deleted_at is null;

 if v_conversation_id is null
   or not private.is_active_conversation_member(v_conversation_id) then
  raise exception 'Message unavailable' using errcode='P0001';
 end if;

 delete from public.message_reactions
 where message_id=p_message_id
  and user_id=auth.uid()
  and reaction=p_reaction;
end;
$function$;

revoke all on function public.remove_message_reaction(uuid,text) from public,anon;
grant execute on function public.remove_message_reaction(uuid,text) to authenticated;

commit;
