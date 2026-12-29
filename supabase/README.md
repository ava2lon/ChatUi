# Supabase project files

The live TapChat project has 29 applied migration records, but their SQL source files are not checked into this repository. The Phase 2 migration is prepared for isolated testing only. Do not push it to the live project until the complete remote schema baseline and migration history have been reconciled.

Do not create no-op files for historical migration versions. Do not run supabase db push against production from this branch.

The phone discovery Edge Function requires SUPABASE_URL, SUPABASE_ANON_KEY and SUPABASE_SERVICE_ROLE_KEY in the server environment. The service-role key is server-side only and must never be placed in Android BuildConfig, committed Gradle properties, or APKs.

The existing tapchat-push function intentionally keeps verify_jwt=false because its webhook ingress authenticates with its existing shared webhook secret. Do not change its deployed settings without reviewing that webhook.

The fixture SQL under tests/fixtures is disposable local-test setup, not a production migration.
