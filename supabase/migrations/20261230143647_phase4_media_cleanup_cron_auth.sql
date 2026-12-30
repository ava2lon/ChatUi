begin;

create extension if not exists pg_cron;

create or replace function public.verify_media_cleanup_cron_secret(p_secret text)
returns boolean
language plpgsql
security definer
set search_path = ''
as $function$
declare
    v_expected text;
begin
    if coalesce(auth.jwt() ->> 'role', '') <> 'service_role' then
        raise exception 'Service role required' using errcode = '42501';
    end if;

    select decrypted_secret
    into v_expected
    from vault.decrypted_secrets
    where name = 'tapchat_media_cleanup_cron_secret';

    if v_expected is null
       or p_secret is null
       or length(p_secret) <> length(v_expected) then
        return false;
    end if;

    return extensions.digest(convert_to(p_secret, 'UTF8'), 'sha256')
        = extensions.digest(convert_to(v_expected, 'UTF8'), 'sha256');
end;
$function$;

revoke all on function public.verify_media_cleanup_cron_secret(text) from public, anon, authenticated;
grant execute on function public.verify_media_cleanup_cron_secret(text) to service_role;

commit;
