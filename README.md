# Serenity Downloader

A native Android (Kotlin + Jetpack Compose) multi-threaded HTTP/HTTPS download manager.

## Features
- **Multi-threaded downloads (1–16 threads):** Splits range-supported files into parallel byte-range chunks written via `RandomAccessFile`.
- **Persistent pause & resume:** Stores download metadata and per-thread byte offsets in Room (`serenity_downloader.db`).
- **Foreground service & live notifications:** Displays progress, speed, and Pause/Cancel actions in the notification shade.
- **Share-to-Serenity:** Supports receiving shared HTTP/HTTPS URLs from browsers via `ACTION_SEND`.
- **Material 3 UI:** Filter tabs (`All`, `Active`, `Completed`), speed/ETA indicators, and configurable thread count per download.

## Setup & Build
1. Install **Android Studio** (which bundles JDK 17+ and the Android SDK with API 35).
2. Open `C:\Users\spathania\.gemini\antigravity\scratch\SerenityDownloader` in Android Studio.
3. Let Gradle sync dependencies, then click **Run** on an emulator or physical Android device (Android 8.0 / API 26+).
4. To run unit tests from Android Studio or CLI (once Gradle/JDK are available):
   ```bash
   ./gradlew testDebugUnitTest
   ```
