create extension if not exists pgtap with schema extensions;
set search_path = public, extensions;

begin;
select plan(82);

select has_table('public', 'calls', 'calls table exists');
select has_table('public', 'call_participants', 'call participants table exists');
select has_table('public', 'call_events', 'call lifecycle events table exists');
select ok((select relrowsecurity from pg_class where oid = 'public.calls'::regclass), 'calls has RLS enabled');
select ok((select relrowsecurity from pg_class where oid = 'public.call_participants'::regclass), 'call participants has RLS enabled');
select ok((select relrowsecurity from pg_class where oid = 'public.call_events'::regclass), 'call events has RLS enabled');
select ok(not has_table_privilege('authenticated', 'public.calls', 'INSERT'), 'authenticated clients cannot insert calls directly');
select ok(not has_table_privilege('authenticated', 'public.calls', 'UPDATE'), 'authenticated clients cannot update call lifecycle directly');
select has_function('public', 'create_call', array['uuid','text','uuid','uuid[]'], 'trusted call creation RPC exists');
select has_function('public', 'transition_call', array['uuid','text','uuid','text'], 'trusted call transition RPC exists');
select has_function('public', 'set_call_media_state', array['uuid','boolean','boolean','uuid'], 'participant media-state RPC exists');
select has_function('public', 'report_call_connection_state', array['uuid','text','uuid'], 'participant connection-state RPC exists');
select has_function('public', 'expire_stale_calls_service', array[]::text[], 'service call-expiry function exists');
select ok(has_function_privilege('authenticated', 'public.create_call(uuid,text,uuid,uuid[])', 'EXECUTE'), 'authenticated users can invoke call creation');
select ok(not has_function_privilege('anon', 'public.create_call(uuid,text,uuid,uuid[])', 'EXECUTE'), 'anonymous users cannot create calls');
select ok(not has_function_privilege('authenticated', 'public.expire_stale_calls_service()', 'EXECUTE'), 'authenticated users cannot expire calls');
select ok(has_function_privilege('service_role', 'public.expire_stale_calls_service()', 'EXECUTE'), 'service role can expire calls');
select ok(exists(select 1 from pg_policies where schemaname='realtime' and tablename='messages' and policyname='TapChat participants receive private call signals' and cmd='SELECT'), 'private call topic receive policy exists');
select ok(exists(select 1 from pg_policies where schemaname='realtime' and tablename='messages' and policyname='TapChat users receive their private call invitations' and cmd='SELECT'), 'private user invitation receive policy exists');
select ok(not exists(select 1 from pg_policies where schemaname='realtime' and tablename='messages' and cmd='INSERT' and policyname ilike '%call%'), 'clients cannot publish directly to call topics');
select ok(exists(select 1 from cron.job where jobname='tapchat-call-expiry-every-minute' and schedule='* * * * *' and active), 'stale call expiry is scheduled every minute');
select has_table('public', 'call_devices', 'temporary call device routing table exists');
select has_table('public', 'call_signal_replay_guard', 'signaling replay guard table exists');
select ok((select relrowsecurity from pg_class where oid = 'public.call_devices'::regclass), 'call devices has RLS enabled');
select ok((select relrowsecurity from pg_class where oid = 'public.call_signal_replay_guard'::regclass), 'signal replay guard has RLS enabled');
select ok(not has_table_privilege('authenticated', 'public.call_devices', 'SELECT'), 'clients cannot read transient call device routing');
select ok(not has_table_privilege('authenticated', 'public.call_signal_replay_guard', 'INSERT'), 'clients cannot write replay guard rows');
select has_function('public', 'authorize_call_signal_service', array['uuid','uuid','uuid','uuid','text'], 'trusted signaling authorization RPC exists');
select ok(not has_function_privilege('authenticated', 'public.authorize_call_signal_service(uuid,uuid,uuid,uuid,text)', 'EXECUTE'), 'authenticated clients cannot bypass signaling Edge Function');
select ok(has_function_privilege('service_role', 'public.authorize_call_signal_service(uuid,uuid,uuid,uuid,text)', 'EXECUTE'), 'service role can authorize signaling events');
select ok(exists(select 1 from cron.job where jobname='tapchat-call-signal-cleanup-every-minute' and schedule='* * * * *' and active), 'expired signaling state is cleaned every minute');

insert into auth.users(id, aud, role, email, encrypted_password, email_confirmed_at, created_at, updated_at)
values
('10000000-0000-4000-8000-000000000001','authenticated','authenticated','caller1@tapchat.test','x',now(),now(),now()),
('10000000-0000-4000-8000-000000000002','authenticated','authenticated','caller2@tapchat.test','x',now(),now(),now()),
('10000000-0000-4000-8000-000000000003','authenticated','authenticated','caller3@tapchat.test','x',now(),now(),now()),
('10000000-0000-4000-8000-000000000004','authenticated','authenticated','caller4@tapchat.test','x',now(),now(),now())
on conflict(id) do nothing;

insert into public.conversations(id,kind,title,created_by)
values
('20000000-0000-4000-8000-000000000001','direct','Direct call test','10000000-0000-4000-8000-000000000001'),
('20000000-0000-4000-8000-000000000002','group','Group call test','10000000-0000-4000-8000-000000000001');

insert into public.conversation_members(conversation_id,user_id,role)
values
('20000000-0000-4000-8000-000000000001','10000000-0000-4000-8000-000000000001','admin'),
('20000000-0000-4000-8000-000000000001','10000000-0000-4000-8000-000000000002','member'),
('20000000-0000-4000-8000-000000000002','10000000-0000-4000-8000-000000000001','admin'),
('20000000-0000-4000-8000-000000000002','10000000-0000-4000-8000-000000000002','member'),
('20000000-0000-4000-8000-000000000002','10000000-0000-4000-8000-000000000003','member');

select set_config('request.jwt.claim.sub','10000000-0000-4000-8000-000000000001',true);
set local role authenticated;
select set_config(
  'test.direct_call_id',
  public.create_call(
    '20000000-0000-4000-8000-000000000001',
    'voice',
    '30000000-0000-4000-8000-000000000001',
    null
  )::text,
  true
);
select is((select status from public.calls where id=current_setting('test.direct_call_id')::uuid), 'ringing', 'direct call starts in ringing state');
select is(
  public.create_call(
    '20000000-0000-4000-8000-000000000001',
    'voice',
    '30000000-0000-4000-8000-000000000001',
    null
  ),
  current_setting('test.direct_call_id')::uuid,
  'call creation is idempotent'
);
select is((select count(*)::integer from public.call_participants where call_id=current_setting('test.direct_call_id')::uuid), 2, 'direct call has exactly two participants');
reset role;

select set_config('request.jwt.claim.sub','10000000-0000-4000-8000-000000000002',true);
set local role authenticated;
select public.transition_call(current_setting('test.direct_call_id')::uuid,'accept','40000000-0000-4000-8000-000000000001',null);
select is((select status from public.calls where id=current_setting('test.direct_call_id')::uuid), 'connecting', 'accept moves call to connecting');
select public.transition_call(current_setting('test.direct_call_id')::uuid,'accept','40000000-0000-4000-8000-000000000001',null);
select is((select count(*)::integer from public.call_events where call_id=current_setting('test.direct_call_id')::uuid and event_key='40000000-0000-4000-8000-000000000001'), 1, 'duplicate lifecycle event is idempotent');
reset role;

select set_config('request.jwt.claim.sub','10000000-0000-4000-8000-000000000001',true);
set local role authenticated;
select public.report_call_connection_state(current_setting('test.direct_call_id')::uuid,'connected','40000000-0000-4000-8000-000000000002');
select is((select status from public.calls where id=current_setting('test.direct_call_id')::uuid), 'connecting', 'one connected peer does not mark the call connected');
select public.set_call_media_state(current_setting('test.direct_call_id')::uuid,false,false,'40000000-0000-4000-8000-000000000003');
select ok((select audio_enabled=false and video_enabled=false from public.call_participants where call_id=current_setting('test.direct_call_id')::uuid and user_id='10000000-0000-4000-8000-000000000001'), 'media controls persist only the caller participant state');
select throws_ok($$select public.set_call_media_state(current_setting('test.direct_call_id')::uuid,false,true,'40000000-0000-4000-8000-000000000005')$$,'22023',null,'voice calls cannot enable camera tracks');
reset role;

select set_config('request.jwt.claim.sub','10000000-0000-4000-8000-000000000002',true);
set local role authenticated;
select public.report_call_connection_state(current_setting('test.direct_call_id')::uuid,'connected','40000000-0000-4000-8000-000000000004');
select is((select status from public.calls where id=current_setting('test.direct_call_id')::uuid), 'connected', 'direct call connects only after both peers report media connectivity');
set local role service_role;
select is(public.authorize_call_signal_service(current_setting('test.direct_call_id')::uuid,'50000000-0000-4000-8000-000000000001','10000000-0000-4000-8000-000000000001','60000000-0000-4000-8000-000000000001','sdp_offer'),1::bigint,'first signal receives sequence one');
select is(public.authorize_call_signal_service(current_setting('test.direct_call_id')::uuid,'50000000-0000-4000-8000-000000000002','10000000-0000-4000-8000-000000000001','60000000-0000-4000-8000-000000000001','ice_candidate'),2::bigint,'next signal receives a strictly increasing sequence');
select throws_ok($$select public.authorize_call_signal_service(current_setting('test.direct_call_id')::uuid,'50000000-0000-4000-8000-000000000001','10000000-0000-4000-8000-000000000001','60000000-0000-4000-8000-000000000001','ice_candidate')$$,'23505',null,'duplicate signal event ID is rejected');
select ok(not exists(select 1 from information_schema.columns where table_schema='public' and table_name='call_signal_replay_guard' and column_name in ('sdp','candidate','payload')), 'replay guard stores no SDP or ICE payload');
reset role;
reset role;

select set_config('request.jwt.claim.sub','10000000-0000-4000-8000-000000000001',true);
set local role authenticated;
select public.transition_call(current_setting('test.direct_call_id')::uuid,'end','40000000-0000-4000-8000-000000000005','hangup');
select is((select status from public.calls where id=current_setting('test.direct_call_id')::uuid), 'ended', 'ending a direct call makes it terminal');
select ok(private.is_call_participant(current_setting('test.direct_call_id')::uuid), 'participant history authorization survives terminal state');
select ok(not private.is_active_call_participant(current_setting('test.direct_call_id')::uuid), 'terminal calls no longer authorize live signaling');
select is((select count(*)::integer from public.calls where id=current_setting('test.direct_call_id')::uuid), 1, 'participant can still read terminal call history');
reset role;

select set_config('request.jwt.claim.sub','10000000-0000-4000-8000-000000000004',true);
set local role authenticated;
select is((select count(*)::integer from public.calls where id=current_setting('test.direct_call_id')::uuid), 0, 'nonparticipant cannot read another user call history');
reset role;

insert into public.user_blocks(blocker_id,blocked_id)
values('10000000-0000-4000-8000-000000000001','10000000-0000-4000-8000-000000000002');

select set_config('request.jwt.claim.sub','10000000-0000-4000-8000-000000000001',true);
set local role authenticated;
select throws_ok(
  $$select public.create_call('20000000-0000-4000-8000-000000000001','voice','30000000-0000-4000-8000-000000000002',null)$$,
  '42501', null, 'blocked users cannot be invited to a direct call'
);
reset role;
delete from public.user_blocks
where blocker_id='10000000-0000-4000-8000-000000000001'
  and blocked_id='10000000-0000-4000-8000-000000000002';

select set_config('request.jwt.claim.sub','10000000-0000-4000-8000-000000000001',true);
set local role authenticated;
select set_config(
  'test.group_call_id',
  public.create_call(
    '20000000-0000-4000-8000-000000000002',
    'video',
    '30000000-0000-4000-8000-000000000003',
    array['10000000-0000-4000-8000-000000000002'::uuid,'10000000-0000-4000-8000-000000000003'::uuid]
  )::text,
  true
);
select is((select call_scope from public.calls where id=current_setting('test.group_call_id')::uuid), 'group', 'group conversation creates a group call');
select is((select count(*)::integer from public.call_participants where call_id=current_setting('test.group_call_id')::uuid), 3, 'group call contains caller and selected invitees');
reset role;

select set_config('request.jwt.claim.sub','10000000-0000-4000-8000-000000000002',true);
set local role authenticated;
select public.transition_call(current_setting('test.group_call_id')::uuid,'reject','40000000-0000-4000-8000-000000000006','declined');
select is((select participant_status from public.call_participants where call_id=current_setting('test.group_call_id')::uuid and user_id='10000000-0000-4000-8000-000000000002'), 'rejected', 'group participant rejection is scoped to that participant');
reset role;

select set_config('request.jwt.claim.sub','10000000-0000-4000-8000-000000000003',true);
set local role authenticated;
select public.transition_call(current_setting('test.group_call_id')::uuid,'accept','40000000-0000-4000-8000-000000000007',null);
select is((select status from public.calls where id=current_setting('test.group_call_id')::uuid), 'connecting', 'group call continues when another participant accepts');
reset role;

select set_config('request.jwt.claim.sub','10000000-0000-4000-8000-000000000001',true);
set local role authenticated;
select public.transition_call(current_setting('test.group_call_id')::uuid,'end','40000000-0000-4000-8000-000000000008','hangup');
select is((select status from public.calls where id=current_setting('test.group_call_id')::uuid), 'connecting', 'group call remains active while another participant remains');
reset role;

select set_config('request.jwt.claim.sub','10000000-0000-4000-8000-000000000003',true);
set local role authenticated;
select public.transition_call(current_setting('test.group_call_id')::uuid,'end','40000000-0000-4000-8000-000000000009','hangup');
select is((select status from public.calls where id=current_setting('test.group_call_id')::uuid), 'ended', 'last group participant ends the call');
reset role;

select set_config('request.jwt.claim.sub','10000000-0000-4000-8000-000000000001',true);
set local role authenticated;
select throws_ok(
  $$select public.create_call('20000000-0000-4000-8000-000000000002','voice','30000000-0000-4000-8000-000000000004',array['10000000-0000-4000-8000-000000000004'::uuid])$$,
  '42501', null, 'group call cannot invite a nonmember'
);
select set_config(
  'test.expired_call_id',
  public.create_call(
    '20000000-0000-4000-8000-000000000001',
    'voice',
    '30000000-0000-4000-8000-000000000005',
    null
  )::text,
  true
);
reset role;

update public.calls
   set invitation_expires_at = now() - interval '1 minute'
 where id = current_setting('test.expired_call_id')::uuid;

set local role service_role;
select is(public.expire_stale_calls_service(), 1, 'service expiry marks the unanswered invitee missed');
reset role;

select is((select status from public.calls where id=current_setting('test.expired_call_id')::uuid), 'missed', 'expired direct call becomes missed');
select is((select participant_status from public.call_participants where call_id=current_setting('test.expired_call_id')::uuid and user_id='10000000-0000-4000-8000-000000000002'), 'missed', 'unanswered invitee is marked missed');
select is((select participant_status from public.call_participants where call_id=current_setting('test.expired_call_id')::uuid and user_id='10000000-0000-4000-8000-000000000001'), 'left', 'initiator is closed after a missed call');

select has_table('public', 'call_notification_outbox', 'call notification outbox table exists');
select has_function('public', 'claim_call_notifications_service', array['integer'], 'trusted outbox claim function exists');
select has_function('public', 'complete_call_notification_service', array['uuid'], 'trusted outbox completion function exists');
select has_function('public', 'verify_call_maintenance_cron_secret', array['text'], 'maintenance secret verifier exists');
select ok((select relrowsecurity from pg_class where oid='public.call_notification_outbox'::regclass), 'notification outbox has RLS enabled');
select ok(not has_table_privilege('authenticated','public.call_notification_outbox','SELECT'), 'authenticated users cannot read notification outbox');
select is((select count(*)::integer from public.call_notification_outbox where call_id=current_setting('test.expired_call_id')::uuid and user_id='10000000-0000-4000-8000-000000000002' and notification_type='missed_call'),1,'expired invite enqueues exactly one missed-call notification');
select is((select count(*)::integer from public.claim_call_notifications_service(25)),1,'trusted worker claims missed-call notification');
select is((select status from public.call_notification_outbox where call_id=current_setting('test.expired_call_id')::uuid and user_id='10000000-0000-4000-8000-000000000002'),'processing','claimed notification is leased for delivery');
select is(public.complete_call_notification_service((select id from public.call_notification_outbox where call_id=current_setting('test.expired_call_id')::uuid and user_id='10000000-0000-4000-8000-000000000002')),true,'trusted worker can complete delivery');
select is((select status from public.call_notification_outbox where call_id=current_setting('test.expired_call_id')::uuid and user_id='10000000-0000-4000-8000-000000000002'),'sent','completed notification is marked sent');
select ok(exists(select 1 from cron.job where jobname='tapchat-call-maintenance-every-minute' and active),'missed-call notification maintenance is scheduled');

select throws_ok(
  format(
    'insert into public.call_events(call_id,actor_id,event_type,event_key,metadata) values (%L::uuid,null,%L,%L::uuid,%L::jsonb)',
    current_setting('test.expired_call_id'),
    'call_created',
    gen_random_uuid()::text,
    '{"sdp":"must-not-persist"}'
  ),
  '23514', null, 'call event metadata rejects SDP payloads'
);

select has_table('public', 'call_sfu_sessions', 'Metered SFU session mapping exists');
select ok((select relrowsecurity from pg_class where oid='public.call_sfu_sessions'::regclass), 'SFU session mapping has RLS enabled');
select ok(not has_table_privilege('authenticated','public.call_sfu_sessions','SELECT'), 'authenticated users cannot enumerate SFU session mappings');
select ok(not has_table_privilege('authenticated','public.call_sfu_sessions','INSERT'), 'authenticated users cannot create SFU session mappings');
select ok(not has_table_privilege('authenticated','public.call_sfu_sessions','UPDATE'), 'authenticated users cannot alter SFU session mappings');
select ok(has_table_privilege('service_role','public.call_sfu_sessions','SELECT'), 'trusted service role can read SFU session mappings');
select has_trigger('public', 'calls', 'close_call_sfu_sessions_after_call_terminal', 'terminal calls close their SFU session mappings');
select has_trigger('public', 'call_participants', 'close_call_sfu_sessions_after_participant_leave', 'departed participants close their SFU session mappings');

select * from finish();
rollback;
