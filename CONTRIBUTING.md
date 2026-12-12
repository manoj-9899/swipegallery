# Contributing to SwipeGallery

Thank you for considering contributing to **SwipeGallery** — an open-source, offline-only Android photo cleanup application (`com.manoj.swipegallery`) licensed under the [Apache License, Version 2.0](LICENSE).

SwipeGallery helps people clean device photo galleries calmly one photo at a time using swipe gestures (`Keep` / `Delete`), source album filtering, undo, local session persistence, and explicit user confirmation before any file is moved to Trash or deleted.

---

## Project Status & Expectations

SwipeGallery is currently in pre-release preparation for `v1.0`:
- Phase 1 release-readiness cleanup and Phase 2 reliability/data-safety hardening are complete in the codebase.
- Automated GitHub Actions CI, GitHub issue/PR templates, and a public signed APK release do **not** exist yet.
- All pull requests are reviewed manually by the maintainer. Opening an issue or pull request does not guarantee a specific review timeline or acceptance, especially for large UI changes or new dependencies.

If you plan a substantial change, architecture adjustment, or new feature, please open an issue on [GitHub Issues](https://github.com/manoj-9899/swipegallery/issues) first to discuss the approach before investing significant time.

---

## Prerequisites & Setup

### Required Tools
- **JDK 11 or higher** (the build targets Java 11 bytecode; local builds and tests are currently verified on JDK 21).
- **Android SDK** with **API 36 (minor API level 1)** installed (`compileSdk = 36`, `targetSdk = 36`, `minSdk = 24`) and `ANDROID_HOME` (or `ANDROID_SDK_ROOT`) configured.
- **Android Studio** or command-line **Gradle wrapper** (`./gradlew` using Gradle `9.3.1`).

### Clone & Configure
```bash
git clone https://github.com/manoj-9899/swipegallery.git
cd swipegallery
```

SwipeGallery requires **no API keys, Firebase files, or release signing secrets** to build, test, or run debug builds locally. Debug builds automatically use Android Gradle Plugin's standard debug keystore.

---

## Build & Test Commands

Run these verified commands from the repository root:

```bash
# Run all JVM & Robolectric unit and Compose UI tests
./gradlew testDebugUnitTest

# Build a debug APK (output: app/build/outputs/apk/debug/app-debug.apk)
./gradlew assembleDebug

# Build an unsigned release APK when signing env vars are absent
# (output: app/build/outputs/apk/release/app-release-unsigned.apk)
./gradlew assembleRelease
```

To install a debug build on a connected device or emulator:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

---

## Architecture & Source Layout

SwipeGallery uses **Kotlin + Jetpack Compose (Material 3) + MVVM** with `MediaStore` and Jetpack DataStore Preferences (`gradle/libs.versions.toml`):

```text
app/src/main/
├── AndroidManifest.xml                  # Permissions & android:allowBackup="false"
├── java/com/manoj/swipegallery/
│   ├── MainActivity.kt                  # Edge-to-edge Activity, NavHost, permission/consent launchers
│   ├── data/
│   │   ├── FormatUtils.kt               # File size/date formatters & Coil ImageLoader (diskCache=null)
│   │   ├── MediaStorePhotoRepository.kt # MediaStore queries, BUCKET_ID albums, Trash/delete APIs
│   │   ├── PhotoPermissionHelper.kt     # API 24–36 permission evaluation (incl. partial & legacy write)
│   │   ├── SafeLogger.kt                # Privacy-scrubbed structured Android Log wrapper
│   │   ├── SessionPreferencesStore.kt   # DataStore persistence & pending-deletion recovery
│   │   └── model/PhotoItem.kt           # Photo, album, permission, swipe & deletion outcome models
│   └── ui/
│       ├── GalleryViewModel.kt          # Session state, refresh concurrency & reconciliation
│       ├── components/
│       │   └── SwipePhotoDeck.kt        # Uncropped swipe card deck & gesture physics
│       ├── screens/
│       │   ├── HomeScreen.kt            # Entry, permission/partial-access status & recovery banner
│       │   ├── AlbumSelectionScreen.kt  # Dynamic source album selector
│       │   ├── ReviewScreen.kt          # Newest-first swipe review & Undo
│       │   └── SummaryScreen.kt         # Deletion queue review, confirmation dialog & outcomes
│       └── theme/                       # Color, Motion, Theme, Type
└── res/
    ├── font/                            # dm_sans.ttf, playfair_display.ttf (SIL OFL 1.1)
    ├── values/                          # colors.xml, strings.xml, themes.xml
    └── xml/                             # backup_rules.xml, data_extraction_rules.xml
app/src/test/java/com/manoj/swipegallery/ # JVM, Robolectric, and Compose UI tests
```

---

## Branch & Commit Conventions

### Suggested Branch Names
Use short, descriptive branch names prefixed by change type:
- `fix/summary-dialog-state`
- `feat/album-filter-chip`
- `test/android-10-consent`
- `docs/update-testing-notes`
- `chore/cleanup-resources`

### Commit Messages
Follow [Conventional Commits](https://www.conventionalcommits.org/) with imperative subjects:

```text
feat(albums): add source album selection and clean up unused dependencies
fix(deletion): preserve queue when MediaStore query returns null cursor
test(permissions): cover API 28 legacy storage denial path
docs: clarify WRITE_EXTERNAL_STORAGE maxSdkVersion in privacy notes
chore: remove unused string resources
```

---

## Reporting Bugs & Requesting Features

Because issue templates are not yet configured in `.github/`, please include the following manually when opening an issue on [GitHub Issues](https://github.com/manoj-9899/swipegallery/issues):

**For bug reports:**
- Device manufacturer/model and Android version (e.g., Pixel 7 on Android 14, Xiaomi on Android 12).
- Permission mode granted (Full access, Selected Photos / Partial access, or Denied).
- Clear steps to reproduce, expected behavior, and actual behavior.
- Relevant logs **only after confirming they contain no filenames, content URIs, MediaStore IDs, or personal photos**.

**For feature requests:**
- Problem statement and why it fits a calm, local-first photo cleanup workflow.
- Impact on permissions, offline behavior, deletion safety, and existing swipe/album UX.

---

## Privacy, Deletion Safety & Security Rules (Strict)

These invariants are core to SwipeGallery and must **never** be weakened:

1. **Offline-only guarantee:** Do not add `INTERNET` or network permissions, accounts, backends, cloud sync, ads, analytics, crash reporting, or Google Play Services / Firebase SDKs.
2. **Deletion safety is critical:**
   - Never delete or trash photos silently on swipe; always require explicit user confirmation on the Summary screen and use Android's native Trash (`MediaStore.createTrashRequest()` on API 30+) or consent (`RecoverableSecurityException` on API 29) mechanisms.
   - Never treat a failed/null `MediaStore` query, permission revocation, or partial-access empty set as proof that photos were deleted.
   - Never trigger automatic deletion retries on process recreation or duplicate taps.
3. **Permission scoping:** Keep `READ_EXTERNAL_STORAGE` scoped with `android:maxSdkVersion="32"` and `WRITE_EXTERNAL_STORAGE` scoped with `android:maxSdkVersion="28"`. Support Android 14+ partial access (`READ_MEDIA_VISUAL_USER_SELECTED`) cleanly.
4. **No PII in logs:** Route diagnostics through [`SafeLogger`](app/src/main/java/com/manoj/swipegallery/data/SafeLogger.kt). Never log photo display names, file paths, `content://` URIs, MediaStore `_ID`s, album names, thumbnails, or raw exception messages.
5. **Backup exclusions:** Keep `android:allowBackup="false"` in [`AndroidManifest.xml`](app/src/main/AndroidManifest.xml) and DataStore exclusions in [`backup_rules.xml`](app/src/main/res/xml/backup_rules.xml) and [`data_extraction_rules.xml`](app/src/main/res/xml/data_extraction_rules.xml), since MediaStore IDs are device-specific.
6. **Never commit sensitive data or secrets:** Contributors must **never** commit signing keystores (`*.jks`, `*.keystore`, `*.p12`, `*.bks`, `*.base64`), passwords, `.env*` files, `local.properties`, `google-services.json`, or personal photos/test fixtures containing private media.

---

## Testing Expectations

- Add or update focused unit/Robolectric/Compose tests under `app/src/test/java/com/manoj/swipegallery/` for any bug fix or behavioral change.
- Run `./gradlew testDebugUnitTest` and `./gradlew assembleDebug` locally before opening a pull request (as automated CI checks are not configured yet).
- When modifying permission, `MediaStore`, Trash/deletion, or lifecycle behavior, test relevant API-level variations where practical:
  - **API 24–28:** `READ_EXTERNAL_STORAGE` + `WRITE_EXTERNAL_STORAGE` and `ContentResolver.delete()`.
  - **API 29:** `RecoverableSecurityException` consent flow.
  - **API 30–32 / 33:** `MediaStore.createTrashRequest()` and cancellation/partial selection.
  - **API 34+:** `GrantedPartial` (`READ_MEDIA_VISUAL_USER_SELECTED`) and Manage Photo Access updates.
- Clearly state in your pull request description whether changes were tested only under Robolectric/JVM or also on an emulator/physical device (including Android version and OEM).

---

## Code Style & Documentation

- Kotlin code follows official Kotlin style (`kotlin.code.style=official` in [`gradle.properties`](gradle.properties)).
- Keep Compose UI responsive, preserve existing animations and `rememberReducedMotion()` support, and put user-facing text in [`strings.xml`](app/src/main/res/values/strings.xml).
- Update [`README.md`](README.md) or [`PRIVACY.md`](PRIVACY.md) whenever your change alters permissions, storage behavior, project structure, or build prerequisites.

---

## License & Third-Party Dependencies

- By contributing to SwipeGallery, you agree that your contributions will be licensed under the **Apache License, Version 2.0** ([`LICENSE`](LICENSE)).
- Avoid adding new dependencies unless strictly necessary. Any added library or asset must use an Apache 2.0–compatible open-source license, require no network access or proprietary tracking, and be documented in [`THIRD_PARTY_LICENSES.md`](THIRD_PARTY_LICENSES.md).
- Do not modify or misattribute bundled SIL OFL 1.1 fonts (`Playfair Display` with its Reserved Font Name notice and `DM Sans`) documented in [`THIRD_PARTY_LICENSES.md`](THIRD_PARTY_LICENSES.md) and [`LICENSES/OFL-1.1.txt`](LICENSES/OFL-1.1.txt).

---

## Pull Request Checklist

Before opening a pull request:
- [ ] Changes are scoped cleanly to a single fix or feature on a dedicated branch.
- [ ] `./gradlew testDebugUnitTest` passes with 0 failures and 0 skipped tests.
- [ ] `./gradlew assembleDebug` succeeds.
- [ ] Deletion confirmation, reconciliation, permission scoping, and `SafeLogger` privacy rules remain intact.
- [ ] No secrets, keystores, `.env` files, `local.properties`, or personal photos are staged or committed.
- [ ] Documentation (`README.md`, `PRIVACY.md`, `THIRD_PARTY_LICENSES.md`) is updated if behavior, permissions, or dependencies changed.
- [ ] PR description states exact commands run and whether real-device testing was performed.
