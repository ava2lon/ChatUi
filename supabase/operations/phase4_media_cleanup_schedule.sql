-- Optional production scheduling template. Run only after the Phase 4 migrations
-- and Edge Function have been reviewed and deployed to the intended Supabase project.
-- Enable pg_cron and pg_net first. Store secrets in Vault; never commit real values.

select vault.create_secret('https://YOUR_PROJECT_REF.supabase.co', 'tapchat_project_url');
select vault.create_secret('YOUR_PUBLISHABLE_OR_ANON_KEY', 'tapchat_function_apikey');
select vault.create_secret('YOUR_LONG_RANDOM_CRON_SECRET', 'tapchat_media_cleanup_cron_secret');

select cron.schedule(
    'tapchat-media-object-cleanup',
    '*/10 * * * *',
    $job$
    select net.http_post(
        url := (
            select decrypted_secret
            from vault.decrypted_secrets
            where name = 'tapchat_project_url'
        ) || '/functions/v1/tapchat-media-cleanup',
        headers := jsonb_build_object(
            'Content-Type', 'application/json',
            'apikey', (
                select decrypted_secret
                from vault.decrypted_secrets
                where name = 'tapchat_function_apikey'
            ),
            'Authorization', 'Bearer ' || (
                select decrypted_secret
                from vault.decrypted_secrets
                where name = 'tapchat_media_cleanup_cron_secret'
            )
        ),
        body := '{}'::jsonb,
        timeout_milliseconds := 10000
    );
    $job$
);

-- Inspect schedule and recent execution history:
-- select jobid, jobname, schedule, active from cron.job
-- where jobname = 'tapchat-media-object-cleanup';
-- select * from cron.job_run_details
-- where jobid = (select jobid from cron.job where jobname = 'tapchat-media-object-cleanup')
-- order by start_time desc limit 20;
