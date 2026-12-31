begin;

-- The project URL is public configuration, not a credential. Keeping it explicit
-- avoids relying on app.settings.supabase_url, which cannot be changed by the
-- managed database role in this project.
create or replace function public.invoke_call_maintenance_cron()
returns bigint
language plpgsql
security definer
set search_path = ''
as $function$
declare
    v_secret text;
    v_request_id bigint;
    v_supabase_url constant text := 'https://agwilnbnaswwxnrtjjxv.supabase.co';
begin
    select decrypted_secret
      into v_secret
      from vault.decrypted_secrets
     where name = 'tapchat_call_maintenance_secret';

    if v_secret is null or length(v_secret) < 32 then
        raise exception 'Call maintenance cron secret is not configured';
    end if;

    select net.http_post(
        url := v_supabase_url || '/functions/v1/tapchat-call-maintenance',
        body := '{}'::jsonb,
        headers := jsonb_build_object(
            'content-type', 'application/json',
            'x-tapchat-call-maintenance-secret', v_secret
        ),
        timeout_milliseconds := 10000
    ) into v_request_id;

    return v_request_id;
end;
$function$;

revoke all on function public.invoke_call_maintenance_cron() from public, anon, authenticated;
grant execute on function public.invoke_call_maintenance_cron() to postgres;

commit;
