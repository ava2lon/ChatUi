# TapChat

Android-first, local-first messaging application built with Kotlin, Jetpack Compose, Room, WorkManager, and Supabase Realtime.

## Project status

Initial Android project scaffold is being established. Chat history is stored locally in Room; Supabase is the synchronization backend and source of cross-device history.

## Build

GitHub Actions builds both a debug APK and an Android App Bundle (AAB). Download artifacts from the Actions run.

## Configuration

Set `SUPABASE_URL` and `SUPABASE_PUBLISHABLE_KEY` in `local.properties` for local development. In GitHub Actions, configure repository secrets with the same names. Do not commit service-role keys or private secrets.

## Minimum Android version

Android 8.0 (API 26).
