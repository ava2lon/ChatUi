# TapChat

TapChat is a production-quality Android messaging application foundation inspired by WhatsApp. This is Phase 1 of the implementation, focusing on the Android project foundation with working navigation, dependency injection, local persistence, application configuration, and automated CI.

## Technology Stack

| Component | Version |
|-----------|---------|
| Kotlin | 1.9.23 |
| Android Gradle Plugin | 8.7.0 |
| Gradle Wrapper | 8.9 |
| Jetpack Compose | 2024.06.00 BOM |
| Material 3 | 1.3.0 |
| Navigation Compose | 2.8.2 |
| Hilt | 2.51.1 |
| Room | 2.6.1 |
| DataStore | 1.1.1 |
| WorkManager | 2.10.0 |
| Coroutines | 1.9.0 |
| Compile SDK | 35 |
| Min SDK | 26 |
| Target SDK | 35 |
| JDK Toolchain | 17 |

## Application ID

`com.ava2lon.tapchat`

## Project Architecture

The project follows MVVM architecture with unidirectional data flow, separated into UI, domain, and data layers:

```
app/src/main/java/com/ava2lon/tapchat/
├── TapChatApplication.kt      # Hilt Application class
├── MainActivity.kt            # Compose activity with navigation host
├── core/
│   └── theme/                 # Design system: Color, Type, Theme
├── design/                    # Reusable UI components
│   ├── avatars/TapChatAvatar.kt
│   ├── badges/UnreadBadge.kt
│   ├── buttons/TapChatButton.kt
│   └── listitems/ChatListItem.kt
├── navigation/                # Navigation Compose setup
│   ├── Screen.kt              # Screen destinations (sealed interface)
│   └── NavGraph.kt            # Bottom nav + NavHost wiring
├── database/                  # Room local database
│   ├── TapChatDatabase.kt
│   ├── TypeConverters.kt      # UUID and Instant converters
│   ├── entities: Conversation, ConversationParticipant, Message, UserProfile, AttachmentMetadata
│   └── daos: ConversationDao, MessageDao, UserProfileDao, AttachmentMetadataDao, ConversationParticipantDao
├── datastore/                 # DataStore preferences
│   ├── PreferenceKeys.kt
│   ├── TapChatDataStore.kt    # Typed preference accessors (theme, notifications, privacy, last nav)
│   └── DataStoreModule.kt     # Hilt module
├── di/                        # Hilt dependency injection modules
│   ├── DatabaseModule.kt
│   └── RepositoryModule.kt
├── domain/
│   ├── model/                 # Domain models (ConversationSummary, MessageModel, UserProfileModel)
│   ├── repository/            # Repository interfaces
│   └── usecase/               # Use cases (GetConversations)
├── data/
│   ├── local/                 # Local data sources (Room-based)
│   ├── remote/                # Supabase integration boundary (configuration only)
│   └── repository/            # Repository implementations
└── feature/                   # Feature screens
    ├── chats/                 # Chats screen (ViewModel, UiState, Compose)
    ├── updates/               # Updates screen
    ├── communities/           # Communities screen
    ├── calls/                 # Calls screen
    ├── settings/              # Settings screen
    └── placeholder/           # Phase 2 placeholder screens
```

### Architecture Principles

- **ViewModels expose immutable UI state using StateFlow**
- **UI events flow through explicit callbacks**
- **Repositories isolate data sources**
- **Constructor injection via Hilt**
- **No global mutable state or service locators**
- **Loading, empty, success, and error states handled**
- **No business logic inside composables**
- **No placeholder implementations disguised as completed features**

## Prerequisites

- Android Studio (latest stable)
- JDK 17
- Android SDK with:
  - Compile SDK 35
  - Build Tools 35.0.1
  - Android SDK Platform 35
- Android Emulator or physical device (API 26+)

## Build Instructions

### Clone the repository

```bash
git clone https://github.com/ava2lon/ChatUi.git
cd ChatUi
git checkout feat/tapchat-foundation
```

### Configure local SDK

Create a `local.properties` file in the project root:

```properties
sdk.dir=/path/to/Android/Sdk
```

### Build the debug APK

```bash
./gradlew assembleDebug
```

The debug APK will be generated at:
```
app/build/outputs/apk/debug/app-debug.apk
```

### Clean build

```bash
./gradlew clean
```

### Compile Kotlin

```bash
./gradlew :app:compileDebugKotlin
```

## Test Commands

### Run unit tests

```bash
./gradlew testDebugUnitTest
```

### Run lint

```bash
./gradlew lintDebug
```

### Full verification

```bash
./gradlew clean
./gradlew testDebugUnitTest
./gradlew lintDebug
./gradlew assembleDebug
```

## Supabase Environment Configuration

Supabase configuration is provided through build-time `buildConfigField` values in `app/build.gradle.kts`. The values are placeholders and must be replaced with your project's publishable credentials before connecting to Supabase.

**Never commit:**
- Supabase service-role keys
- Secret keys
- Private credentials
- Production tokens

Only a publishable (anon) key may be included in the Android client.

Authentication and backend schema implementation belong to Phase 2 and Phase 3. Phase 1 establishes configuration and repository interfaces only.

## CI Workflow

The GitHub Actions workflow at `.github/workflows/android-ci.yml` runs on pushes to `main` and `feat/tapchat-foundation`, and on pull requests targeting `main`. It:

1. Checks out the repository
2. Sets up JDK 17
3. Configures the Android SDK
4. Validates the Gradle wrapper
5. Caches Gradle dependencies
6. Runs Kotlin compilation
7. Runs unit tests
8. Runs Android lint
9. Assembles the debug APK
10. Uploads the debug APK as a workflow artifact

CI does not require production Supabase credentials.

## Design System

TapChat uses a custom design system built on Material 3:

- **Light and dark themes** with TapChat-specific color tokens
- **Typography scale** with display, headline, title, body, and label styles
- **Spacing system** from 2dp to 64dp
- **Shapes and elevations** for consistent visual hierarchy
- **Reusable components**: buttons, cards, avatars, badges, list items
- **Edge-to-edge layout** with transparent status/navigation bars
- **Accessibility labels** and 48dp minimum touch targets

## Screens

| Screen | Status | Description |
|--------|--------|-------------|
| Chats | Implemented | Chat list with search, empty state, FAB |
| Updates | Implemented | My Status, recent/viewed updates, creation entry |
| Communities | Implemented | Community list, creation entry, empty state |
| Calls | Implemented | Call history layout, new-call entry |
| Settings | Implemented | Profile, Account, Privacy, Notifications, Storage, Help |
| Chat Detail | Phase 2 | Conversation view (placeholder) |
| Profile | Phase 2 | User profile settings (placeholder) |
| Privacy | Phase 2 | Privacy settings (placeholder) |

## Limitations

- **Gradle/AAPT2 architecture**: This environment runs on aarch64 Android/Termux. AAPT2 is distributed as an x86-64 binary by Google and cannot run natively on aarch64 without x86-64 emulation and shared libraries. Full builds (resource processing, APK assembly) require an x86_64 build machine or emulation environment.
- **Supabase integration**: Phase 1 provides configuration and repository interfaces only. Actual authentication and backend schema are Phase 2 and Phase 3.
- **Messaging/calling**: No real-time messaging or calling functionality is implemented in Phase 1. These are Phase 2 and Phase 3 features.
- **No fake data**: No fake conversations, users, messages, or calls are presented as real data. Empty states are shown where data would appear.

## License

MIT
