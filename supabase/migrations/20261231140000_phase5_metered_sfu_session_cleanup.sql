begin;

create or replace function private.close_call_sfu_sessions_on_lifecycle()
returns trigger
language plpgsql
security definer
set search_path = ''
as $function$
begin
    if tg_table_name = 'calls' then
        if new.status in ('ended', 'rejected', 'missed', 'failed', 'cancelled') then
            update public.call_sfu_sessions
               set session_state = 'closed',
                   updated_at = now()
             where call_id = new.id
               and session_state = 'active';
        end if;
    elsif tg_table_name = 'call_participants' then
        if new.participant_status in ('left', 'rejected', 'missed', 'failed', 'removed', 'cancelled') then
            update public.call_sfu_sessions
               set session_state = 'closed',
                   updated_at = now()
             where call_id = new.call_id
               and user_id = new.user_id
               and session_state = 'active';
        end if;
    end if;
    return new;
end;
$function$;

revoke all on function private.close_call_sfu_sessions_on_lifecycle() from public, anon, authenticated;

create trigger close_call_sfu_sessions_after_call_terminal
after update of status on public.calls
for each row
when (new.status in ('ended', 'rejected', 'missed', 'failed', 'cancelled'))
execute function private.close_call_sfu_sessions_on_lifecycle();

create trigger close_call_sfu_sessions_after_participant_leave
after update of participant_status on public.call_participants
for each row
when (new.participant_status in ('left', 'rejected', 'missed', 'failed', 'removed', 'cancelled'))
execute function private.close_call_sfu_sessions_on_lifecycle();

commit;
