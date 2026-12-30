# Call notifications

## Implemented source path
- The call-control Edge Function publishes incoming invitations to private Realtime user topics and invokes the internal `tapchat-call-push` Edge Function.
- `tapchat-call-push` validates the active call and ringing participant rows, then sends high-priority FCM data messages with a TTL bounded by invitation expiry.
- `tapchat-register-push-token` binds FCM tokens to the authenticated user and app installation ID; the app refreshes the token on startup/resume and attempts unregister on sign-out.
- Android's FirebaseMessagingService re-reads the call under the current user's RLS, verifies the local participant is still invited, then posts a CallStyle incoming-call notification.
- Accept opens the app before requesting microphone/camera permission; decline is processed through the trusted call lifecycle coordinator.
- The call-notification outbox records missed-call delivery jobs. A pg_cron job invokes the secret-authenticated maintenance Edge Function, which leases jobs, sends FCM, and records completion/retry.

## Required secrets and deployment
Edge Function secrets:
- `FIREBASE_PROJECT_ID`
- `FIREBASE_CLIENT_EMAIL`
- `FIREBASE_PRIVATE_KEY`
- Supabase-provided `SUPABASE_URL`, `SUPABASE_ANON_KEY`, `SUPABASE_SERVICE_ROLE_KEY`

The call-maintenance SQL migration creates a random secret in Vault. Its database trigger uses `app.settings.supabase_url` to invoke the Edge Function. Verify that setting is populated in the target Supabase project before enabling the cron job.

## Android requirements
The manifest declares POST_NOTIFICATIONS and microphone/camera foreground service permissions. The app requests notification permission with media permissions when starting or answering a call; denial of notification permission does not block the media call. Full-screen incoming call UI is not forced; Android CallStyle and OS policy/user settings govern presentation.

## Delivery limits
FCM high-priority data messages improve background delivery but do not guarantee delivery across Doze, force-stop, OEM battery restrictions or disabled notifications. Physical-device tests are required for background, locked and terminated-app behavior. These Edge Functions and migrations are source-only on the feature branch until separately deployed.
