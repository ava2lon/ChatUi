-- Keep conversation ordering current for every sender and recipient.
create or replace function public.touch_conversation_updated_at()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
begin
    update public.conversations
    set updated_at = greatest(updated_at, new.created_at)
    where id = new.conversation_id;
    return new;
end;
$$;

revoke all on function public.touch_conversation_updated_at() from public, anon, authenticated;

drop trigger if exists touch_conversation_updated_at on public.messages;
create trigger touch_conversation_updated_at
after insert on public.messages
for each row
execute function public.touch_conversation_updated_at();
