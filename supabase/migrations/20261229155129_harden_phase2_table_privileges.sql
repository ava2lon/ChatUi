-- Supabase's existing default ACLs can leave broad table-level grants in place
-- even when this migration later grants a narrower set of column privileges.
-- Reset both table-level and column-level grants before applying the intended
-- client access model.

do $migration$
declare
  v_table record;
  v_columns text;
begin
  for v_table in
    select table_name
      from information_schema.tables
     where table_schema = 'public'
       and table_name in (
         'user_settings',
         'user_devices',
         'user_blocks',
         'user_reports'
       )
       and table_type = 'BASE TABLE'
  loop
    select string_agg(format('%I', column_name), ', ' order by ordinal_position)
      into v_columns
      from information_schema.columns
     where table_schema = 'public'
       and table_name = v_table.table_name;

    execute format(
      'revoke all privileges on table public.%I from public, anon, authenticated',
      v_table.table_name
    );

    if v_columns is not null then
      execute format(
        'revoke select (%1$s), insert (%1$s), update (%1$s), references (%1$s) on table public.%2$I from public, anon, authenticated',
        v_columns,
        v_table.table_name
      );
    end if;
  end loop;
end;
$migration$;

-- Settings: read own row and update only preference fields.
grant select on public.user_settings to authenticated;
grant update(
  read_receipts_enabled,
  last_seen_visibility,
  profile_photo_visibility,
  online_visibility,
  notifications_enabled,
  notification_preferences
) on public.user_settings to authenticated;

-- Device registry: clients read their own devices; writes go through RPCs.
grant select on public.user_devices to authenticated;

-- Blocks: clients can read their own block list, add a blocked user, and unblock.
grant select on public.user_blocks to authenticated;
grant insert(blocked_id) on public.user_blocks to authenticated;
grant delete on public.user_blocks to authenticated;

-- Reports: clients can submit and read their own reports; moderation fields are
-- writable only by trusted server-side roles.
grant select on public.user_reports to authenticated;
grant insert(reported_user_id, reason, description)
  on public.user_reports to authenticated;
