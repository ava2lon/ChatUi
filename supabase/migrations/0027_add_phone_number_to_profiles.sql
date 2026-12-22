-- Add phone_number column to profiles for WhatsApp-style discovery.
alter table public.profiles
    add column if not exists phone_number text unique;

-- Index for fast phone number lookups.
create index if not exists profiles_phone_number_idx
    on public.profiles (phone_number)
    where phone_number is not null;

grant select, insert, update on public.profiles to authenticated;
