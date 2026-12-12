# SwipeGallery

> **Project Status:** Pre-release / early open-source preparation (`v1.0` work in progress). No official public binary releases are published yet.

SwipeGallery is a minimal, offline-only native Android app for cleaning your photo gallery one photo at a time using swipe gestures. Built with Kotlin, Jetpack Compose, Material 3, and Android MediaStore.

---

## Features

- **Source Album Selection:** Dynamically discovers device photo albums via Android `MediaStore` using stable `BUCKET_ID` identifiers (such as Camera, Screenshots, Downloads, WhatsApp Images, and Telegram when present), showing album thumbnails and photo counts with multi-select, Select All, and Deselect All controls. Videos are excluded.
- **Swipe-to-Clean Photo Review:** Displays photos from selected albums in reverse chronological order (newest first), one full-frame photo at a time:
  - **Swipe right** (or tap **Keep**) to keep a photo.
  - **Swipe left** (or tap **Delete**) to add a photo to the deletion queue.
  - **Uncropped presentation:** Photos render with `ContentScale.Fit` on a neutral surface so all four edges and original aspect ratios (portrait, landscape, square, panoramic) remain intact.
  - **Undo:** Undo the most recent swipe decision.
  - **Progress & early finish:** Tracks live progress (e.g., `12 / 250`) and lets you finish a session early to review and clean the current deletion batch.
- **Explicit Deletion Summary & Safe Consent:** Before removing anything, SwipeGallery shows a summary of kept photos, queued deletions, estimated storage to be freed, and a thumbnail grid where you can unmark any queued photo.
- **Local Session Persistence:** Saves selected albums and session progress locally on-device with Jetpack DataStore Preferences so you can resume where you left off.
- **Polished Motion & Accessibility:** Subtle spring physics, reduced-motion awareness, haptic feedback on swipe decisions, and Material 3 light theme styling.

---

## Permissions & Safe Deletion Behavior

SwipeGallery never deletes photos silently. All removals require explicit user confirmation through Android's supported MediaStore APIs:

| Android Version | Photo Read Permission | Deletion Behavior |
| --- | --- | --- |
| **Android 14+ (API 34+)** | `READ_MEDIA_IMAGES` and `READ_MEDIA_VISUAL_USER_SELECTED` (supports full or partial photo access) | `MediaStore.createTrashRequest()` — system dialog moves confirmed photos to Android system Trash (30-day recovery) |
| **Android 13 (API 33)** | `READ_MEDIA_IMAGES` | `MediaStore.createTrashRequest()` — system dialog moves confirmed photos to Android system Trash (30-day recovery) |
| **Android 11–12 (API 30–32)** | `READ_EXTERNAL_STORAGE` (`maxSdkVersion="32"`) | `MediaStore.createTrashRequest()` — system dialog moves confirmed photos to Android system Trash (30-day recovery) |
| **Android 10 (API 29)** | `READ_EXTERNAL_STORAGE` | Explicit in-app confirmation + Android `RecoverableSecurityException` system consent flow |
| **Android 7.0–9 (API 24–28)** | `READ_EXTERNAL_STORAGE` | Explicit in-app confirmation dialog before `ContentResolver.delete()` |

---

## Privacy

SwipeGallery is designed as a strictly local, offline-only utility:

- **No `INTERNET` permission** declared in `AndroidManifest.xml`.
- **No cloud uploads, remote servers, user accounts, analytics, crash reporting, or ads.**
- **Zero proprietary Google Play Services or Firebase SDKs.**

Read the full [Privacy Policy](PRIVACY.md) for details on permissions and local storage.

---

## Tech Stack

- **Language:** Kotlin (`2.4.21`)
- **UI:** Jetpack Compose (Compose BOM `2024.09.00`), Material 3, Material Icons
- **Navigation:** Jetpack Navigation Compose (`2.8.9`)
- **Media & Image Loading:** Android `MediaStore`, Coil Compose (`2.7.0`)
- **Local Persistence:** Jetpack DataStore Preferences (`1.1.7`)
- **Concurrency:** Kotlin Coroutines (`1.10.2`) & `StateFlow`
- **Build Toolchain:** Gradle `9.3.1`, Android Gradle Plugin `9.1.1`, Java 11
- **Android SDK Targets:** `minSdk = 24`, `targetSdk = 36`, `compileSdk = 36`
- **Application ID / Namespace:** `com.manoj.swipegallery`

---

## Building from Source

### Prerequisites

- **JDK 11** or higher (Gradle targets Java 11 bytecode)
- **Android SDK** with API level 36 (`compileSdk = 36`, minor API level 1) installed and `ANDROID_SDK_ROOT` (or `ANDROID_HOME`) configured
- **Android Studio** (or command-line Gradle wrapper `./gradlew`)

### Clone & Build

```bash
git clone <repository-url>
cd SwipeGallery
```

Run unit and Robolectric tests:

```bash
./gradlew testDebugUnitTest
```

Build a debug APK:

```bash
./gradlew assembleDebug
```

The debug APK is generated at `app/build/outputs/apk/debug/app-debug.apk`.

Install on a connected device via Android Studio or `adb`:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

### Release Builds & Signing

The release signing configuration in `app/build.gradle.kts` reads signing credentials from environment variables (`KEYSTORE_PATH`, `STORE_PASSWORD`, `KEY_PASSWORD`) with key alias `upload` (and defaults `KEYSTORE_PATH` to `my-upload-key.jks` at the project root).

To build a signed release APK with your own keystore:

```bash
export KEYSTORE_PATH=/path/to/your-keystore.jks
export STORE_PASSWORD=your-store-password
export KEY_PASSWORD=your-key-password
./gradlew assembleRelease
```

> **Note:** Keystore files and signing credentials are never committed to this repository. If you want to produce an unsigned release APK locally without a keystore, configure conditional signing in `app/build.gradle.kts` before running `./gradlew assembleRelease`.

---

## Project Structure

```text
app/src/main/
├── AndroidManifest.xml
├── java/com/manoj/swipegallery/
│   ├── MainActivity.kt
│   ├── data/
│   │   ├── FormatUtils.kt
│   │   ├── MediaStorePhotoRepository.kt
│   │   ├── PhotoPermissionHelper.kt
│   │   ├── SessionPreferencesStore.kt
│   │   └── model/PhotoItem.kt
│   └── ui/
│       ├── GalleryViewModel.kt
│       ├── components/SwipePhotoDeck.kt
│       ├── screens/
│       │   ├── AlbumSelectionScreen.kt
│       │   ├── HomeScreen.kt
│       │   ├── ReviewScreen.kt
│       │   └── SummaryScreen.kt
│       └── theme/
│           ├── Color.kt
│           ├── Motion.kt
│           ├── Theme.kt
│           └── Type.kt
└── res/
    ├── font/
    │   ├── dm_sans.ttf
    │   └── playfair_display.ttf
    └── ...
```

---

## Contributing

Bug reports, device compatibility feedback (especially across Android 10–15 MediaStore OEM behaviors), and pull requests are welcome. Please open an issue describing the problem or proposal before making large changes.

---

## License & Attributions

SwipeGallery is licensed under the **Apache License, Version 2.0**. See [`LICENSE`](LICENSE) for the full text.

This app bundles two open-source font families in `app/src/main/res/font/` under the **SIL Open Font License, Version 1.1**:
- **Playfair Display** (`playfair_display.ttf`)
- **DM Sans** (`dm_sans.ttf`)

See [`THIRD_PARTY_LICENSES.md`](THIRD_PARTY_LICENSES.md) and [`LICENSES/OFL-1.1.txt`](LICENSES/OFL-1.1.txt) for complete third-party attribution and license notices.
