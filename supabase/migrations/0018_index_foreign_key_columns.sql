-- Cover foreign keys used by parent deletes and message reply lookups.
create index if not exists conversations_created_by_idx
    on public.conversations (created_by);

create index if not exists messages_reply_to_id_idx
    on public.messages (reply_to_id)
    where reply_to_id is not null;
