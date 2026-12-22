-- Replace broad default API table grants with least-privilege grants.
-- RLS remains enabled and is the row-level authorization boundary.

revoke all privileges on table
    public.profiles,
    public.conversations,
    public.conversation_members,
    public.messages
from anon;

revoke all privileges on table
    public.profiles,
    public.conversations,
    public.conversation_members,
    public.messages
from authenticated;

grant select, insert, update on table public.profiles to authenticated;
grant select on table public.conversations to authenticated;
grant select, update on table public.conversation_members to authenticated;
grant select, insert, update on table public.messages to authenticated;
