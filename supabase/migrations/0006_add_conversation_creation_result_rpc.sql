-- Table-shaped wrapper makes the created conversation ID straightforward to decode
-- with the Kotlin PostgREST client.
create or replace function public.create_conversation_result(
    p_kind text,
    p_title text,
    p_participant_ids uuid[]
)
returns table (conversation_id uuid)
language sql
security invoker
set search_path = ''
as $$
    select public.create_conversation(p_kind, p_title, p_participant_ids);
$$;

revoke all on function public.create_conversation_result(text, text, uuid[]) from public, anon;
grant execute on function public.create_conversation_result(text, text, uuid[]) to authenticated;
