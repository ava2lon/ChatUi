# TapChat Phase 0 — Source Inventory

**Repository:** `ava2lon/ChatUi`  
**Inspected branch:** `main`  
**Inspected commit:** `09cfcbb59eefe27f3f91f36ed31a16486a2549b1`  
**Status:** Read-only baseline inspection; no production data or Supabase schema changed.

## Confirmed application baseline

| Area | Observed configuration |
|---|---|
| Android application ID / namespace | `com.ava2lon.tapchat` |
| Language and UI | Kotlin, Jetpack Compose, Material 3 |
| Local persistence | Room 2.8.3 |
| Background work | WorkManager 2.10.5 |
| Backend SDK | Supabase Kotlin BOM 3.5.0 |
| Supabase modules | Auth, PostgREST, Realtime, Storage |
| HTTP client | Ktor Android 3.0.3 |
| Push | Firebase Cloud Messaging |
| Serialization | kotlinx.serialization 1.9.0 |
| Minimum Android | API 26 |
| Compile / target SDK | 36 / 36 |
| Java target | 17 |
| Kotlin plugin | 2.2.21 |
| Android Gradle Plugin | 8.13.2 |
| CI Gradle | 8.14.3 |

The repository README describes TapChat as an Android-first, local-first messaging app. Room stores local chat history; Supabase is the synchronization backend and cross-device history source.

## Existing build and CI observations

- CI workflow: `.github/workflows/android.yml`.
- CI validates Supabase URL and publishable key, restores Firebase configuration from a GitHub secret, installs Android SDK 36, runs Kotlin compilation and unit tests, then builds a debug APK and release AAB.
- CI expects the following repository secrets: `SUPABASE_URL`, `SUPABASE_PUBLISHABLE_KEY`, and `GOOGLE_SERVICES_JSON_B64`. Release signing uses four optional secrets.
- The workflow uses Gradle 8.14.3 and JDK 17.
- `gradle.properties` enables `kapt.incremental.apt=true`.
- Room compiler is currently wired through KAPT.

## Verified CI failure at baseline

Workflow run for commit `09cfcbb59eefe27f3f91f36ed31a16486a2549b1` failed at `:app:kaptDebugKotlin`, during `compileDebugKotlin testDebugUnitTest`.

The log reports unresolved annotation stubs in `ui/theme/TapChatThemeKt.java` and then Room's processor throws `NullPointerException: processingEnv must not be null`. The Kotlin source uses `@Stable` but the inspected `TapChatTheme.kt` did not import `androidx.compose.runtime.Stable`. Phase 0 includes this narrow compile fix; CI must confirm whether any further processor issue remains.

## Scope boundaries

This inventory is limited to files and CI output directly inspected for this phase. It does not claim that every existing screen, repository, DAO, migration, Supabase policy, Edge Function, or push path has been audited.

The previously supplied Telegram Android archive is not currently part of this repository's Gradle build. No Telegram source files, MTProto runtime, or Telegram backend dependency are being added by Phase 0.

## Required follow-up inspection

1. Enumerate app source packages and map screens to ViewModels and repositories.
2. Enumerate Room entities, DAOs, database versions, and migration tests.
3. Inspect Supabase migrations, RLS policies, RPCs, Realtime publication/channel authorization, and Storage policies.
4. Trace message send, receive, retry, attachment, notification, and account lifecycle paths.
5. Audit licenses and notices before importing or adapting third-party Telegram source.
