# TapChat Authentication

## Provider and SDK

- Provider: Supabase Auth.
- Android SDK line: Supabase Kotlin 3.6.0 (stable), with Ktor 3.4.3.
- Auth methods: email registration, email/password login, email confirmation pending state, password reset, password update and sign-out.
- Passwords are never copied into application tables or Room.

## Android components

- `AuthRepository`: domain contract.
- `AuthRepositoryImpl`: Supabase Auth SDK adapter.
- `AuthViewModel`: validation, loading/error/message state and session observation.
- `AuthRootScreen`: authentication navigation and username setup gate.
- `EncryptedAuthStorage`: Android Keystore-backed AES-GCM storage for Auth session and PKCE verifier.
- `MainActivity`: handles the Auth callback deep link.

## Session lifecycle

1. The Supabase client is configured with the project URL and publishable key.
2. Auth SDK restores the encrypted session on application startup.
3. `sessionStatus` is mapped to `AuthSessionState` and observed by ViewModels.
4. The Auth trigger creates a profile/settings row after registration.
5. The user selects a unique username before entering the main app.
6. Auth SDK manages refresh-token renewal; sign-out removes the persisted session.
7. A password reset link returns through `tapchat://auth-callback`; the app exposes the password update flow.

## Local configuration

Add to local Gradle properties (never commit real values):

```properties
SUPABASE_URL=https://YOUR_PROJECT_REF.supabase.co
SUPABASE_PUBLISHABLE_KEY=YOUR_PUBLISHABLE_KEY
```

No service-role key is read by Android.

## Supabase dashboard requirements

The connected management tools expose project/schema resources but not the full Auth provider, SMTP, email confirmation, or redirect configuration. Before live end-to-end verification:

- Confirm email/password provider is enabled.
- Configure production SMTP and sender identity.
- Confirm email confirmation is enabled as intended.
- Add `tapchat://auth-callback` to allowed redirect URLs.
- Review password policy and enable leaked-password protection.
- Test registration, confirmation, login, reset, refresh and logout using isolated users.

Until those settings are verified and a dedicated test environment is approved, the Android flow is implemented but not production-verified.
