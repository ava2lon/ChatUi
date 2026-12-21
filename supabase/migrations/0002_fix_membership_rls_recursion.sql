-- Fix membership RLS without recursive policies.
create or replace function public.is_conversation_member(p_conversation_id uuid)
returns boolean
language sql
stable
security definer
set search_path = public
as $$
    select exists (
        select 1
        from public.conversation_members cm
        where cm.conversation_id = p_conversation_id
          and cm.user_id = auth.uid()
    );
$$;

revoke all on function public.is_conversation_member(uuid) from public;
grant execute on function public.is_conversation_member(uuid) to authenticated;

drop policy if exists "Members can read their conversations" on public.conversations;
create policy "Members can read their conversations"
on public.conversations for select to authenticated
using (public.is_conversation_member(id));

drop policy if exists "Members can read conversation membership" on public.conversation_members;
create policy "Members can read conversation membership"
on public.conversation_members for select to authenticated
using (public.is_conversation_member(conversation_id));

drop policy if exists "Members can read messages" on public.messages;
create policy "Members can read messages"
on public.messages for select to authenticated
using (public.is_conversation_member(conversation_id));

drop policy if exists "Members can send as themselves" on public.messages;
create policy "Members can send as themselves"
on public.messages for insert to authenticated
with check (
    sender_id = auth.uid()
    and public.is_conversation_member(conversation_id)
);

drop policy if exists "Senders can edit their own messages" on public.messages;
create policy "Senders can edit their own messages"
on public.messages for update to authenticated
using (
    sender_id = auth.uid()
    and public.is_conversation_member(conversation_id)
)
with check (
    sender_id = auth.uid()
    and public.is_conversation_member(conversation_id)
);
