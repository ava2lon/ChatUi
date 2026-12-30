# Call notifications

## Existing infrastructure
The production tapchat-push Edge Function sends FCM data notifications for new message rows. The device_push_tokens table has owner-scoped RLS. The deployed function currently handles messages, not call invitations. Android source currently lacks Firebase Messaging registration and token synchronization.

## Call delivery
Extend the existing FCM sender to deliver high-priority data messages for authorized incoming calls and missed calls. Use a call-specific event payload with call UUID, caller identity, call type and invitation expiry; never include SDP, ICE, TURN credentials or private profile data.

Android receives the FCM message, verifies the invitation against the authenticated backend, then posts an Android call-style notification with secure accept/reject PendingIntents. A full-screen intent is used only where OS policy and user settings allow it; otherwise the notification remains actionable without forcibly launching an activity.

## Android requirements
- Firebase Messaging SDK and app config.
- Owner-bound FCM token registration and removal on logout/account change.
- POST_NOTIFICATIONS runtime permission on Android 13+.
- Notification channel and CallStyle notification.
- Immutable, explicit PendingIntents.
- Duplicate call-ID suppression and server expiry checks.
- Doze/background/terminated-app verification on physical devices.

## Current blocker
Firebase server credentials are configured in the deployed Edge Function, but the Android Firebase app configuration is not present in the repository. Provide the Firebase Android app's API key, app ID, project ID and sender ID through local/CI secrets before expecting FCM token registration to work. No FCM delivery guarantee is claimed until tested on devices.
