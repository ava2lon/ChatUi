begin;

do $schedule$
begin
    if not exists (
        select 1 from cron.job
        where jobname = 'tapchat-call-maintenance-every-minute'
    ) then
        perform cron.schedule(
            'tapchat-call-maintenance-every-minute',
            '* * * * *',
            'select public.invoke_call_maintenance_cron();'
        );
    end if;
end;
$schedule$;

commit;
