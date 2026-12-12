<div align="center">

<img src="app/src/main/res/mipmap-xxxhdpi/ic_launcher_round.png" width="96" height="96" alt="SwipeGallery app icon" />

# SwipeGallery

**Clean your Android camera roll one calm swipe at a time.**

An open-source, offline-only Android photo cleanup app built with Kotlin, Jetpack Compose, and Android `MediaStore` — with zero accounts, zero network permissions, and explicit confirmation before anything is removed.

![Platform](https://img.shields.io/badge/Platform-Android%207.0%2B%20%28API%2024%E2%80%9336%29-3DDC84?style=flat-square&logo=android&logoColor=white)
![Release](https://img.shields.io/badge/Release-v1.0.0-16A34A?style=flat-square&logo=github)
![Kotlin](https://img.shields.io/badge/Kotlin-2.4.21-7F52FF?style=flat-square&logo=kotlin&logoColor=white)
![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?style=flat-square&logo=jetpackcompose&logoColor=white)
![Architecture](https://img.shields.io/badge/Architecture-MVVM-1F2937?style=flat-square)
![Offline](https://img.shields.io/badge/Network-Offline%20Only-0F766E?style=flat-square)
![License](https://img.shields.io/badge/License-Apache%202.0-blue?style=flat-square)

</div>

### Download SwipeGallery (`v1.0.0`)

| | Details |
| --- | --- |
| **Latest Release** | [**SwipeGallery v1.0.0**](https://github.com/manoj-9899/swipegallery/releases/tag/v1.0.0) (Android 7.0+ / API 24–36) |
| **Direct APK** | [**Download `SwipeGallery-v1.0.0.apk`**](https://github.com/manoj-9899/swipegallery/releases/download/v1.0.0/SwipeGallery-v1.0.0.apk) |
| **Checksum** | [`SHA256SUMS.txt`](https://github.com/manoj-9899/swipegallery/releases/download/v1.0.0/SHA256SUMS.txt) |
| **All Releases** | [GitHub Releases](https://github.com/manoj-9899/swipegallery/releases) |

See [Download & Installation](#download--installation) below for step-by-step Android installation and SHA-256 verification instructions. Google Play distribution is not available yet.

---

## Table of Contents

- [About SwipeGallery](#about-swipegallery)
- [How It Works](#how-it-works)
- [Features](#features)
- [Download & Installation](#download--installation)
- [Privacy & Permissions](#privacy--permissions)
- [Screenshots](#screenshots)
- [Technology Stack](#technology-stack)
- [Build from Source](#build-from-source)
- [Project Structure](#project-structure)
- [Contributing](#contributing)
- [Roadmap](#roadmap)
- [License & Attributions](#license--attributions)

---

## About SwipeGallery

Most phone galleries accumulate thousands of duplicates, blurry shots, receipts, screenshots, and messaging downloads over time. Deleting them inside a dense grid is tedious, and accidental taps are easy to miss.

**SwipeGallery** turns photo cleanup into a focused, single-photo review session — inspired by Tinder-style card swiping, built specifically for safety and calm:

- **One photo at a time, full frame:** Every image renders uncropped (`ContentScale.Fit`) on a quiet surface so you see the whole shot before deciding.
- **Zero risk while swiping:** Swiping left never deletes a file immediately. It only stages the photo in a local review queue that you inspect and confirm on the Summary screen.
- **Private by architecture:** The app has no `INTERNET` permission, no user accounts, and no server component. Everything stays on your phone.

---

## How It Works

1. **Choose albums to clean** — Pick specific folders detected on your device (such as Camera, WhatsApp Images, Screenshots, or Downloads) or clean across all albums.
2. **Review newest first** — Photos from selected albums appear in reverse chronological order, one card at a time.
3. **Swipe to decide:**
   - **Swipe right** (or tap **Keep**) to keep the photo.
   - **Swipe left** (or tap **Delete**) to add it to your deletion queue.
4. **Undo anytime during review** — Changed your mind? Tap **Undo** to restore the most recent swipe decision, or tap any photo on the Summary grid to unmark it.
5. **Review Summary & confirm** — Inspect total kept count, queued count, and estimated space to reclaim, then explicitly confirm removal. Supported Android versions present Android's native Trash/consent dialog before any file is moved or deleted.

---

## Features

- **Dynamic Album Discovery (`BUCKET_ID`):** Automatically discovers local image folders present on your device (Camera, WhatsApp Images, Screenshots, Downloads, Telegram, and more) with cover thumbnails, item counts, and Select All / Deselect All controls. Videos are excluded.
- **Newest-First Swipe Deck:** Deterministic chronological ordering (`DATE_TAKEN` / `DATE_ADDED`) with spring animations, reduced-motion support, and subtle haptic feedback.
- **Safe Queuing & Undo:** Review sessions persist locally via Jetpack DataStore Preferences so progress survives app restarts; undo decisions directly in the review deck or unmark photos on the Summary grid.
- **Explicit Confirmation & Native Consent:** Two-step confirmation (in-app Summary dialog plus Android system Trash/consent prompt where supported) with safe reconciliation against `MediaStore` and recovery if the app is closed mid-operation.
- **Offline & Account-Free:** No sign-in, no cloud uploads, no ads, no analytics, and no third-party tracking SDKs.
- **Android 14+ Selected Photos Support:** Respects `GrantedPartial` photo access cleanly with a direct **Manage Photo Access** flow when limited photos are selected.

---

## Download & Installation

### For Android Users (`v1.0.0`)

The current public release is [**SwipeGallery v1.0.0**](https://github.com/manoj-9899/swipegallery/releases/tag/v1.0.0) for **Android 7.0+ (API 24–36)**, distributed through [GitHub Releases](https://github.com/manoj-9899/swipegallery/releases) (Google Play is not available yet):

1. Download [**`SwipeGallery-v1.0.0.apk`**](https://github.com/manoj-9899/swipegallery/releases/download/v1.0.0/SwipeGallery-v1.0.0.apk) (and optionally [`SHA256SUMS.txt`](https://github.com/manoj-9899/swipegallery/releases/download/v1.0.0/SHA256SUMS.txt) to verify integrity).
2. Open the downloaded `.apk` file from your browser downloads or file manager.
3. If Android prompts you, allow app installation from that source in your device settings.
4. Confirm and install SwipeGallery.
5. Open SwipeGallery and grant the requested photo permission so the app can display your local albums.

> **Security note:** Download SwipeGallery APKs only from the official [manoj-9899/swipegallery GitHub Releases](https://github.com/manoj-9899/swipegallery/releases) page.

#### Verify APK Checksum (Linux)

Download both `SwipeGallery-v1.0.0.apk` and `SHA256SUMS.txt` into the same directory, then run:

```bash
sha256sum -c SHA256SUMS.txt
```

Confirm that `SwipeGallery-v1.0.0.apk: OK` is printed before transferring or installing the APK.

### For Developers

Developers and testers who prefer to compile from source can build and install a debug APK using Android Studio or Gradle — see [Build from Source](#build-from-source) below (`./gradlew assembleDebug` followed by `adb install -r app/build/outputs/apk/debug/app-debug.apk`).

---

## Privacy & Permissions

SwipeGallery is strictly **local-only**:

- **No `INTERNET` permission** is declared in [`AndroidManifest.xml`](app/src/main/AndroidManifest.xml).
- **No backend, user accounts, cloud photo storage, analytics, crash-reporting trackers, or advertising SDKs.**
- **No backup of device-specific IDs:** `android:allowBackup="false"` is set in [`AndroidManifest.xml`](app/src/main/AndroidManifest.xml), and [`backup_rules.xml`](app/src/main/res/xml/backup_rules.xml) + [`data_extraction_rules.xml`](app/src/main/res/xml/data_extraction_rules.xml) explicitly exclude the local DataStore preferences file from cloud backup and device-to-device transfer.
- **Privacy-safe diagnostics:** Local diagnostic events logged via [`SafeLogger.kt`](app/src/main/java/com/manoj/swipegallery/data/SafeLogger.kt) scrub filenames, display names, `content://` URIs, MediaStore IDs, album names, paths, and raw exception messages.

### Read Access vs. Deletion Permissions

SwipeGallery strictly separates **photo reading** from **photo deletion** according to Android's storage model:

| Android Version | Declared Permissions | Purpose & Deletion Mechanism |
| --- | --- | --- |
| **Android 14+ (API 34+)** | `READ_MEDIA_IMAGES`<br>`READ_MEDIA_VISUAL_USER_SELECTED` | Read full library or user-selected photos only. Deletion uses `MediaStore.createTrashRequest()` system confirmation (30-day system Trash). No storage write permission requested. |
| **Android 13 (API 33)** | `READ_MEDIA_IMAGES` | Read local images only. Deletion uses `MediaStore.createTrashRequest()` system confirmation (30-day system Trash). |
| **Android 11–12 (API 30–32)** | `READ_EXTERNAL_STORAGE` (`maxSdkVersion="32"`) | Read local images only. Deletion uses `MediaStore.createTrashRequest()` system confirmation (30-day system Trash). |
| **Android 10 (API 29)** | `READ_EXTERNAL_STORAGE` (`maxSdkVersion="32"`) | Read local images; deletion triggers explicit in-app confirmation and Android's `RecoverableSecurityException` system consent dialog before removal. |
| **Android 7.0–9 (API 24–28)** | `READ_EXTERNAL_STORAGE` (`maxSdkVersion="32"`)<br>`WRITE_EXTERNAL_STORAGE` (`maxSdkVersion="28"`) | Legacy pre-scoped-storage Android versions require `WRITE_EXTERNAL_STORAGE` (scoped strictly to API `<= 28`) to execute `ContentResolver.delete()` after you explicitly confirm deletion in the Summary dialog. Never requested on Android 10+. |

Read the full privacy details in [`PRIVACY.md`](PRIVACY.md).

---

## Screenshots

> App screenshots are not included in the repository yet and will be added later.

---

## Technology Stack

| Layer | Verified Technology |
| --- | --- |
| **Language** | Kotlin (`2.4.21`) |
| **UI & Design System** | Jetpack Compose (BOM `2024.09.00`), Material 3, Material Icons (`core` & `extended`) |
| **Navigation** | Jetpack Navigation Compose (`2.8.9`) |
| **Architecture & Async** | MVVM (`AndroidViewModel`, `StateFlow`), Kotlin Coroutines (`1.10.2`) |
| **Media & Image Loading** | Android `MediaStore`, Coil Compose (`2.7.0`, disk cache disabled for local URIs) |
| **Local Persistence** | Jetpack DataStore Preferences (`1.1.7`) with `ReplaceFileCorruptionHandler` |
| **Testing** | JUnit 4 (`4.13.2`), Robolectric (`4.16.1`), Compose UI Test (`ui-test-junit4`), Kotlinx Coroutines Test (`1.10.2`) |
| **Toolchain & Targets** | Gradle `9.3.1` (wrapper), Android Gradle Plugin `9.1.1`, Java 11 bytecode target, `minSdk = 24`, `targetSdk = 36`, `compileSdk = 36` (minor 1) |
| **Package / Application ID** | `com.manoj.swipegallery` |

---

## Build from Source

### Prerequisites

- **JDK 11 or higher** (verified with JDK 21; Gradle compiles targeting Java 11 bytecode)
- **Android SDK** with **API 36 (minor API level 1)** installed and `ANDROID_HOME` / `ANDROID_SDK_ROOT` configured
- **Android Studio** or the included Gradle wrapper (`./gradlew`)

### Clone & Verify Locally

```bash
git clone https://github.com/manoj-9899/swipegallery.git
cd swipegallery
```

Run the local JVM & Robolectric unit test suite (currently 63 tests across 15 suites):

```bash
./gradlew testDebugUnitTest
```

Build and install a debug APK on a connected device or emulator:

```bash
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Debug builds (`app/build/outputs/apk/debug/app-debug.apk`) automatically use Android Gradle Plugin's standard debug keystore — no custom keystore or secrets are needed.

### Release Builds & Conditional Signing

By default, **release builds require no signing credentials** and produce an **unsigned** APK:

```bash
./gradlew assembleRelease
```

- **Default output (no signing variables):** `app/build/outputs/apk/release/app-release-unsigned.apk` (unsigned — cannot be installed on Android devices without signing).
- **Signed output (optional local/CI release):** [`app/build.gradle.kts`](app/build.gradle.kts) creates and applies a `release` signing configuration **only** when `KEYSTORE_PATH` points to an existing file and `STORE_PASSWORD` and `KEY_PASSWORD` are non-blank (`KEY_ALIAS` is optional and defaults to `upload`).

Example local signed release without placing secrets in the repository or shell history:

```bash
keytool -genkeypair -v \
  -keystore "$HOME/.android/swipegallery-release.jks" \
  -alias upload \
  -keyalg RSA -keysize 2048 -validity 10000

export KEYSTORE_PATH="$HOME/.android/swipegallery-release.jks"
export KEY_ALIAS="upload"
read -rsp "Keystore password: " STORE_PASSWORD && echo && export STORE_PASSWORD
read -rsp "Key password: " KEY_PASSWORD && echo && export KEY_PASSWORD
./gradlew assembleRelease
```

Signed output path: `app/build/outputs/apk/release/app-release.apk`.

> **Security note:** Never commit keystores or environment files. `.env`, `.env.*`, `*.jks`, `*.keystore`, `*.p12`, `*.bks`, `*.base64`, `debug.keystore`, `local.properties`, and `google-services.json` are excluded by [`.gitignore`](.gitignore).

---

## Project Structure

```text
swipegallery/
├── .github/                                 # Issue forms, PR template & Android CI
├── CHANGELOG.md                             # Version history
├── CONTRIBUTING.md                          # Contributor workflow & safety rules
├── LICENSE                                  # Apache License 2.0
├── LICENSES/OFL-1.1.txt                     # SIL Open Font License 1.1
├── PRIVACY.md                               # Local-only privacy policy & permissions
├── README.md
├── SECURITY.md                              # Vulnerability reporting policy
├── THIRD_PARTY_LICENSES.md                  # Dependency & font attributions
├── build.gradle.kts
├── gradle/
│   ├── libs.versions.toml                   # Dependency & plugin version catalog
│   └── wrapper/
├── settings.gradle.kts
└── app/
    ├── build.gradle.kts                     # SDK targets & conditional release signing
    ├── proguard-rules.pro
    └── src/
        ├── main/
        │   ├── AndroidManifest.xml          # Offline manifest, permissions, allowBackup=false
        │   ├── java/com/manoj/swipegallery/
        │   │   ├── MainActivity.kt          # Edge-to-edge host, NavHost, launchers
        │   │   ├── data/
        │   │   │   ├── FormatUtils.kt       # File size/date formatting & Coil ImageLoader
        │   │   │   ├── MediaStorePhotoRepository.kt  # MediaStore queries & Trash/delete APIs
        │   │   │   ├── PhotoPermissionHelper.kt      # API 24–36 permission evaluation
        │   │   │   ├── SafeLogger.kt        # Privacy-scrubbed structured diagnostics
        │   │   │   ├── SessionPreferencesStore.kt    # DataStore session & pending recovery
        │   │   │   └── model/PhotoItem.kt   # Domain models, permission & deletion outcomes
        │   │   └── ui/
        │   │       ├── GalleryViewModel.kt  # Session state, concurrency & reconciliation
        │   │       ├── components/
        │   │       │   └── SwipePhotoDeck.kt
        │   │       ├── screens/
        │   │       │   ├── AlbumSelectionScreen.kt
        │   │       │   ├── HomeScreen.kt
        │   │       │   ├── ReviewScreen.kt
        │   │       │   └── SummaryScreen.kt
        │   │       └── theme/
        │   │           ├── Color.kt
        │   │           ├── Motion.kt
        │   │           ├── Theme.kt
        │   │           └── Type.kt
        │   └── res/
        │       ├── font/
        │       │   ├── dm_sans.ttf
        │       │   └── playfair_display.ttf
        │       ├── values/
        │       │   ├── colors.xml
        │       │   ├── strings.xml
        │       │   └── themes.xml
        │       └── xml/
        │           ├── backup_rules.xml
        │           └── data_extraction_rules.xml
        └── test/java/com/manoj/swipegallery/ # 63 JVM & Robolectric unit/UI tests
```

---

## Contributing

Contributions, bug reports, feature suggestions, and Android-device compatibility feedback are welcome!

- Read [`CONTRIBUTING.md`](CONTRIBUTING.md) for local setup, coding expectations, privacy/deletion-safety rules, and the PR checklist.
- Report bugs or propose features through [GitHub Issues](https://github.com/manoj-9899/swipegallery/issues).
- Submit changes via [Pull Requests](https://github.com/manoj-9899/swipegallery/pulls) after running `./gradlew testDebugUnitTest` and `./gradlew assembleDebug` locally.

---

## Roadmap

### Completed
- **Open-Source Repository Publication:** Migrated namespace to `com.manoj.swipegallery`, added Apache 2.0 & font attributions, hardened `.gitignore` and build signing, and published the clean codebase to `main`.
- **Reliability & Data-Safety Hardening:** Safe `MediaStore` null-cursor reconciliation, deletion re-entrancy & Back guards, partial deletion & cancellation visibility, API 24–28 `WRITE_EXTERNAL_STORAGE` scoping, process-death pending recovery, refresh serialization, permission revocation & DataStore hardening, backup exclusions, privacy-safe `SafeLogger`, and `rememberSaveable` confirmation dialogs.
- **CI Configuration & Verification:** Configured GitHub Actions [Android CI](.github/workflows/android-ci.yml) and verified all 63 JVM/Robolectric unit and Compose UI tests (`0 failed`, `0 skipped`).
- **Physical-Device Core Workflow Testing:** Verified core swipe, album selection, and deletion workflows on physical Android hardware.
- **Signed APK Publication on GitHub Releases:** Published signed release [`v1.0.0`](https://github.com/manoj-9899/swipegallery/releases/tag/v1.0.0) with `SHA256SUMS.txt`.

### Future Work
- **Additional Android-Version & OEM Compatibility Testing:** Expand runtime verification across Android 7–13 and additional OEM MediaStore implementations.
- **Android 14 Partial-Photo-Access Verification:** Complete dedicated real-device validation of `READ_MEDIA_VISUAL_USER_SELECTED` selection and re-selection flows.
- **Screenshot Documentation:** Capture and commit verified app screenshots to the repository.
- **R8 / Minification Evaluation:** Test R8 code shrinking (`isMinifyEnabled`) and Keep rules for smaller release artifacts.
- **Google Play Preparation & Distribution:** Verify signed `.aab` builds, complete Play Console Data Safety / store listing assets, and publish to Google Play.

---

## License & Attributions

SwipeGallery is licensed under the **Apache License, Version 2.0**. See [`LICENSE`](LICENSE) for the full license text.

Bundled typography under `app/src/main/res/font/` is licensed under the **SIL Open Font License, Version 1.1** ([`LICENSES/OFL-1.1.txt`](LICENSES/OFL-1.1.txt)):
- **Playfair Display** (`playfair_display.ttf`) — subject to the Reserved Font Name notice in SIL OFL 1.1 Section 3
- **DM Sans** (`dm_sans.ttf`)

See [`THIRD_PARTY_LICENSES.md`](THIRD_PARTY_LICENSES.md) for complete font and library attributions.
