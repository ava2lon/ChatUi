begin;

create extension if not exists pg_cron;

do $schedule$
begin
    if not exists (
        select 1 from cron.job
        where jobname = 'tapchat-call-expiry-every-minute'
    ) then
        perform cron.schedule(
            'tapchat-call-expiry-every-minute',
            '* * * * *',
            'select public.expire_stale_calls_service();'
        );
    end if;

    if not exists (
        select 1 from cron.job
        where jobname = 'tapchat-call-signal-cleanup-every-minute'
    ) then
        perform cron.schedule(
            'tapchat-call-signal-cleanup-every-minute',
            '* * * * *',
            'select public.cleanup_expired_call_signals_service();'
        );
    end if;
end;
$schedule$;

commit;
