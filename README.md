# TapChat

TapChat is a native Android messaging application foundation. Phase 1 delivers the Android application shell, Compose design system, navigation, dependency injection, Room persistence, DataStore preferences, and automated build/test workflows. Messaging, authentication, status publishing, communities, and calling are explicitly future-phase features; this foundation does not simulate successful network actions.

## Technology Stack

| Component | Version |
|---|---:|
| Android Gradle Plugin | 8.7.0 |
| Gradle Wrapper | 8.9 |
| Kotlin | 1.9.23 |
| Compose BOM | 2024.09.00 |
| Compose Compiler | 1.5.13 |
| Material 3 | 1.3.0 |
| Navigation Compose | 2.8.2 |
| Hilt | 2.51.1 |
| Room | 2.6.1 |
| DataStore | 1.1.1 |
| WorkManager | 2.10.0 |
| Coroutines | 1.9.0 |
| Compile / Target SDK | 35 |
| Minimum SDK | 26 |
| Java toolchain | 17 |

The Compose compiler version is aligned with Kotlin 1.9.23 according to the official Android compatibility table.

## Application ID

`com.ava2lon.tapchat`

## Architecture

The application uses MVVM with unidirectional state flow and separates presentation, domain, and data responsibilities.

```
app/src/main/java/com/ava2lon/tapchat/
├── TapChatApplication.kt
├── MainActivity.kt
├── core/theme/             # TapChat colors, typography, shapes, light/dark theme
├── design/                 # Reusable avatars, badges, buttons, chat list rows
├── navigation/             # Typed destinations and Navigation Compose shell
├── feature/
│   ├── chats/              # Searchable Room-backed chat list and empty/loading states
│   ├── updates/            # Status/updates foundation and honest empty state
│   ├── communities/        # Community foundation and empty state
│   ├── calls/              # Call history foundation and empty state
│   └── settings/           # Settings entry points and preference-backed theme state
├── domain/
│   ├── model/
│   ├── repository/         # Repository contracts
│   └── usecase/
├── data/
│   ├── local/              # Room-backed data sources
│   ├── remote/             # Supabase configuration boundary only
│   └── repository/
├── database/               # Room entities, DAOs, UUID/time converters
├── datastore/              # Typed DataStore preferences
└── di/                     # Hilt database and repository providers
```

- ViewModels expose immutable `StateFlow` state.
- Composables receive state and emit events through explicit callbacks.
- Repositories isolate data sources.
- Hilt constructor injection is used; no service locator or global mutable app state.
- Room queries are bounded and entity relationships use foreign keys.
- DataStore contains preferences only; it does not store credentials or private keys.

See [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) and [docs/ROADMAP.md](docs/ROADMAP.md).

## Phase 1 screen scope

| Area | Phase 1 status |
|---|---|
| Chats | Room-backed list, search field, loading and empty states |
| Updates | Navigation and explicit empty state; status publishing is future work |
| Communities | Navigation and explicit empty state; creation is future work |
| Calls | Navigation and explicit empty state; calling is future work |
| Settings | Reachable from overflow menu; settings entries are foundations/placeholders |
| Authentication | Not implemented in Phase 1 |
| Message send/receive | Not implemented in Phase 1 |
| E2EE | Protocol selection and implementation are future security milestones |
| Audio/video calls | Not implemented in Phase 1 |

No sample conversations or fabricated users are presented as real account data. The disabled camera action and explicit empty states do not claim unavailable features work.

## Prerequisites

- Android Studio (stable)
- JDK 17
- Android SDK Platform 35 and Build Tools 35.0.1
- Android Emulator or physical device (API 26+)

## Build

```bash
git clone https://github.com/ava2lon/ChatUi.git
cd ChatUi
git checkout feat/tapchat-foundation
```

Set `sdk.dir` in `local.properties` to your Android SDK path, then run:

```bash
./gradlew clean
./gradlew :app:compileDebugKotlin
./gradlew testDebugUnitTest
./gradlew lintDebug
./gradlew assembleDebug
```

The debug APK is generated at:

`app/build/outputs/apk/debug/app-debug.apk`

To run Compose instrumentation tests, start an API 35 emulator and run:

```bash
./gradlew connectedDebugAndroidTest
```

## Supabase configuration

Phase 1 defines a configuration boundary only. Authentication, schema, RLS policies, and Realtime integration are later phases.

Optional local Gradle properties:

```properties
SUPABASE_URL=https://YOUR_PROJECT_REF.supabase.co
SUPABASE_PUBLISHABLE_KEY=YOUR_PUBLISHABLE_KEY
```

Do not commit production credentials. Never place service-role keys, secret keys, private keys, or production tokens in the Android application. CI does not require Supabase credentials.

## CI

`.github/workflows/android-ci.yml` runs on pushes to `main` and `feat/tapchat-foundation`, and pull requests targeting `main`.

The workflow:
1. Checks out source and configures JDK 17 / Android SDK.
2. Validates the Gradle wrapper.
3. Compiles Kotlin.
4. Runs unit tests.
5. Runs Compose instrumentation tests on an API 34 x86_64 emulator using TCG software acceleration when KVM is unavailable.
6. Runs Android lint.
7. Assembles the debug APK.
8. Uploads the APK artifact when all preceding steps pass.

## Known limitations

- Supabase authentication and production backend integration are not part of Phase 1.
- Real-time messaging, encrypted message handling, attachments, status publishing, communities, notifications, and calls are future phases.
- The instrumented CI job has passed on the current Phase 1 branch head; the CI job validates emulator execution but does not replace physical-device compatibility testing.
- Dependency versions are pinned in the version catalog and Gradle dependency locking is enabled. No generated dependency lock state is currently committed, so the version catalog remains the reviewed version baseline.

## License

MIT
