# Call notifications

## Current source state
The existing `tapchat-push` Edge Function sends message notifications. The new call-control function publishes incoming call invitations to private Realtime user topics while the client is connected. This does not wake a terminated app and is not a reliable incoming-call push path.

## Required production implementation
- Extend the trusted FCM sender to dispatch high-priority call data messages from the server after the call row and invitees are committed.
- Use call ID, caller ID, call type and expiry only; never include SDP, ICE, TURN credentials or secrets.
- Register/refresh FCM tokens against the authenticated owner and remove or invalidate them on sign-out/account change.
- Android must verify the invitation against the backend before presenting accept/reject actions.
- Use Android CallStyle and full-screen intent only when OS policy, permission and user settings permit. Otherwise retain an actionable notification.
- Use explicit immutable PendingIntents, deduplicate by call ID, and expire notifications when the server invitation expires.

## Android requirements
The manifest declares POST_NOTIFICATIONS and microphone/camera foreground service permissions. Runtime notification permission request, FCM service/token registration, CallStyle incoming notifications, accept/reject receivers and terminated-app verification remain outstanding. Do not claim guaranteed incoming-call delivery until physical-device tests cover Doze, background and terminated states.
