-- Keep per-user message deletions effective across every history reconciliation.
begin;

create or replace function public.list_messages(
 p_conversation_id uuid,
 p_before timestamptz default null,
 p_before_id uuid default null,
 p_limit integer default 50
) returns setof public.messages
language sql
stable
set search_path=''
as $function$
 select m.*
 from public.messages m
 where m.conversation_id=p_conversation_id
  and private.is_active_conversation_member(p_conversation_id)
  and not exists (
   select 1
   from public.message_user_deletions d
   where d.message_id=m.id
    and d.user_id=auth.uid()
  )
  and (
   p_before is null
   or date_trunc('milliseconds',m.created_at)<p_before
   or (
    p_before_id is not null
    and date_trunc('milliseconds',m.created_at)=p_before
    and m.id<p_before_id
   )
  )
 order by date_trunc('milliseconds',m.created_at) desc,m.id desc
 limit greatest(1,least(coalesce(p_limit,50),100));
$function$;

revoke all on function public.list_messages(uuid,timestamptz,uuid,integer) from public,anon;
grant execute on function public.list_messages(uuid,timestamptz,uuid,integer) to authenticated;

commit;
