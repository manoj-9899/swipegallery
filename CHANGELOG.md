# Changelog

All notable changes to **SwipeGallery** (`com.manoj.swipegallery`) are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/).
SwipeGallery is currently in **pre-release `1.0` preparation** (`versionCode = 1`, `versionName = "1.0"` in [`app/build.gradle.kts`](app/build.gradle.kts)). No official signed public APK, Git tag, or Google Play release has been published yet.

---

## [Unreleased]

Repository documentation updates prepared on the pre-release working tree (awaiting commit/merge to `main` and physical-device validation before tagging an official signed release):

### Added
- **Repository & Release Engineering:** Added [`CONTRIBUTING.md`](CONTRIBUTING.md), [`SECURITY.md`](SECURITY.md), and `CHANGELOG.md` following open-source maintainer standards.

### Changed
- **Repository & Release Engineering:** Redesigned [`README.md`](README.md) with accurate permission tables, build instructions, project structure, and honest pre-release status; updated [`PRIVACY.md`](PRIVACY.md) to document `WRITE_EXTERNAL_STORAGE` (`maxSdkVersion="28"`) for Android 7.0–9.

---

## [1.0] - Initial Pre-Release (Not Yet Published)

Initial open-source codebase and Phase 1–2 reliability hardening (`versionCode = 1`, `versionName = "1.0"`). Core behavior has been verified with 63 JVM and Robolectric unit/Compose UI tests (`./gradlew testDebugUnitTest`); physical-device testing across Android OEMs and signed binary distribution remain pending.

### Added
- **Application Features:**
  - Single-photo swipe review deck ([`SwipePhotoDeck.kt`](app/src/main/java/com/manoj/swipegallery/ui/components/SwipePhotoDeck.kt), [`ReviewScreen.kt`](app/src/main/java/com/manoj/swipegallery/ui/screens/ReviewScreen.kt)): swipe right (or tap Keep) to keep photos, swipe left (or tap Delete) to queue photos for removal, with uncropped `ContentScale.Fit` presentation, reduced-motion awareness, haptic feedback, and Undo support.
  - Dynamic source album selection ([`AlbumSelectionScreen.kt`](app/src/main/java/com/manoj/swipegallery/ui/screens/AlbumSelectionScreen.kt), [`MediaStorePhotoRepository.kt`](app/src/main/java/com/manoj/swipegallery/data/MediaStorePhotoRepository.kt)): discovers device image folders via `MediaStore` `BUCKET_ID` (Camera, Screenshots, Downloads, WhatsApp Images, Telegram, etc. when present) with thumbnails, photo counts, Select All / Deselect All controls, and video exclusion.
  - Deterministic newest-first ordering across device MediaStore rows (`DATE_TAKEN` / `DATE_ADDED` descending).
  - Deletion summary and two-step confirmation ([`SummaryScreen.kt`](app/src/main/java/com/manoj/swipegallery/ui/screens/SummaryScreen.kt)): displays kept count, queued deletion count, estimated storage to free, tappable grid to unmark photos, confirmation dialog with `rememberSaveable` state survival, and native Android consent flows (`MediaStore.createTrashRequest()` on Android 11+ / API 30+, `RecoverableSecurityException` consent on Android 10 / API 29, and explicit confirmation + `ContentResolver.delete()` on Android 7.0–9 / API 24–28).
  - Local Jetpack DataStore Preferences persistence ([`SessionPreferencesStore.kt`](app/src/main/java/com/manoj/swipegallery/data/SessionPreferencesStore.kt)): persists swipe decisions, selected album `BUCKET_ID`s, and pending deletion operation records across restarts and process death.
  - Partial photo access support for Android 14+ (`READ_MEDIA_VISUAL_USER_SELECTED`), including dedicated guidance and a **Manage Photo Access** flow when granted limited access with zero accessible photos ([`HomeScreen.kt`](app/src/main/java/com/manoj/swipegallery/ui/screens/HomeScreen.kt)).
  - Distinct deletion outcome visibility (`Success`, `Partial`, `Cancelled`, `Error`, and `Recovered`) across full, partial, cancelled, and externally removed photo scenarios ([`PhotoItem.kt`](app/src/main/java/com/manoj/swipegallery/data/model/PhotoItem.kt)).
- **Repository & Release Engineering:**
  - Added Apache License 2.0 ([`LICENSE`](LICENSE)), SIL OFL 1.1 font text ([`LICENSES/OFL-1.1.txt`](LICENSES/OFL-1.1.txt)), [`THIRD_PARTY_LICENSES.md`](THIRD_PARTY_LICENSES.md) (including Playfair Display Reserved Font Name and DM Sans notices), [`PRIVACY.md`](PRIVACY.md), and privacy-scrubbed local diagnostic logging ([`SafeLogger.kt`](app/src/main/java/com/manoj/swipegallery/data/SafeLogger.kt)).
  - Added 63 JVM/Robolectric unit and Compose UI tests across 15 suites in `app/src/test/java/com/manoj/swipegallery/`.

### Changed
- **Repository & Release Engineering:**
  - Migrated package/namespace and `applicationId` to `com.manoj.swipegallery`, removed Google Services, Secrets Gradle Plugin, KSP, unused dependencies, `.env.example`, and `metadata.json`.
  - Updated [`app/build.gradle.kts`](app/build.gradle.kts) so debug builds use the standard Android Gradle Plugin debug keystore automatically and release builds produce an unsigned APK by default unless `KEYSTORE_PATH`, `STORE_PASSWORD`, and `KEY_PASSWORD` (plus optional `KEY_ALIAS`) are provided.
  - Hardened [`.gitignore`](.gitignore) against keystores (`*.jks`, `*.keystore`, `*.p12`, `*.bks`, `*.base64`), `.env*`, `local.properties`, `debug.keystore`, `google-services.json`, and build directories.

### Fixed
- **Application Reliability & Data Safety:**
  - Prevented null `MediaStore` cursors or query failures from being treated as an empty gallery, preserving swipe history, album selections, and deletion queues and emitting an explicit error outcome instead of false deletion success.
  - Guarded `confirmAndStartDeletion()` against re-entrant taps, duplicate launches, binder/consent-launch exceptions, legacy deletion exceptions, and Back navigation bypassing active deletion operations.
  - Separated partial deletions, user cancellations, externally removed items, and reconciliation failures so full success is never reported while queued photos remain.
  - Persisted pending deletion records before launching system consent or legacy batches and reconciled safely after process death without automatically re-launching deletion requests.
  - Serialized and generation-tagged gallery refreshes (`refreshJob`, `activeRefreshGeneration`, `statePersistenceMutex`, `CancellationException` propagation) so stale refreshes and `ON_RESUME` syncs cannot overwrite newer user decisions or active deletions.
  - Protected secondary routes against runtime permission revocation (returning to Home) and prevented destructive history pruning during temporary revocation, partial access, or storage unavailability.
  - Added `ReplaceFileCorruptionHandler` and guarded DataStore write handling (`persistSafely`) to recover cleanly from preference corruption or transient write errors, and sanitized UI error banners with a generic fallback.

### Security
- **Privacy & Storage Hardening:**
  - Built strictly offline with zero `INTERNET` permission, zero analytics/crash-reporting/advertising SDKs, and Coil disk caching disabled (`.diskCache(null)` in [`FormatUtils.kt`](app/src/main/java/com/manoj/swipegallery/data/FormatUtils.kt)).
  - Added `WRITE_EXTERNAL_STORAGE` strictly scoped with `android:maxSdkVersion="28"` (API 24–28 only) alongside `READ_EXTERNAL_STORAGE` (`maxSdkVersion="32"`), `READ_MEDIA_IMAGES`, and `READ_MEDIA_VISUAL_USER_SELECTED` in [`AndroidManifest.xml`](app/src/main/AndroidManifest.xml).
  - Disabled Android backup (`android:allowBackup="false"`) and excluded DataStore preferences from cloud backup and device-to-device transfer in [`backup_rules.xml`](app/src/main/res/xml/backup_rules.xml) and [`data_extraction_rules.xml`](app/src/main/res/xml/data_extraction_rules.xml) to avoid restoring device-specific MediaStore IDs.
  - Enforced PII scrubbing in [`SafeLogger.kt`](app/src/main/java/com/manoj/swipegallery/data/SafeLogger.kt) to redact photo names, `content://`/`file://` URIs, MediaStore IDs, album names, filesystem paths, and raw exception messages.
