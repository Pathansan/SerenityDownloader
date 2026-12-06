# Serenity Downloader

A native Android (Kotlin + Jetpack Compose) multi-threaded HTTP/HTTPS and BitTorrent download manager.

## Features
- **Multi-threaded HTTP/HTTPS downloads (1–16 threads):** Splits range-supported files into parallel byte-range chunks written via `RandomAccessFile`, with storage space pre-checks and `206 Partial Content` validation.
- **BitTorrent & Magnet support:** Built-in torrent engine powered by `libtorrent4j` (`arm64-v8a`, `armeabi-v7a`, `x86_64`) supporting `magnet:` links and `.torrent` files.
- **Persistent pause, resume & crash recovery:** Stores download metadata and per-thread byte offsets in Room (`serenity_downloader.db`), automatically recovering interrupted tasks on restart.
- **Built-in Browser with AdBlocker & Media Sniffer:** Integrated `WebView` browser that blocks common ad hosts, intercepts downloadable files/magnets, and detects streamable media.
- **Smart file management:** Auto-categorizes completed downloads (`Videos`, `Music`, `Documents`, `APKs`, `Archives`, `Other`) into public `Downloads/Serenity` or user-selected SAF folders, plus SHA-256 / MD5 checksum verification.
- **Batch URL import & Scheduling:** Enqueue multiple URLs at once, schedule delayed downloads, enforce Wi-Fi-only or speed limits, and control active transfers from the foreground service notification.
- **Material 3 UI:** Dynamic Material You colors, search, status/category filters, and share/magnet intent handling (`ACTION_SEND`, `ACTION_VIEW`).

## Setup & Build
1. Install **Android Studio** (JDK 17+ and Android SDK API 35).
2. Open the repository root in Android Studio and let Gradle sync dependencies.
3. Run on an emulator or physical Android device (Android 8.0 / API 26+).
4. Run unit tests and debug builds via Gradle (requires Gradle 8.10.2+):
   ```bash
   gradle testDebugUnitTest assembleDebug
   ```
