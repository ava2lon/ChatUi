-- Client channels may publish Presence only. Durable events and typing
-- are emitted by trusted database triggers / SECURITY DEFINER RPCs.
begin;

drop policy if exists "TapChat members publish ephemeral conversation events" on realtime.messages;
create policy "TapChat members publish conversation presence" on realtime.messages
for insert to authenticated
with check (
 extension = 'presence'
 and split_part(realtime.topic(),':',1)='conversation'
 and (select private.is_active_conversation_member(
  nullif(split_part(realtime.topic(),':',2),'')::uuid
 ))
);

commit;
