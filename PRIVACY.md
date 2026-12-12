# Privacy Policy for SwipeGallery

**Last updated:** 2026

SwipeGallery is an open-source, offline-only Android application designed to help you review and clean photos stored on your device. Your photos and cleaning decisions stay on your device.

---

## 1. No Network Access or Data Collection

SwipeGallery **does not** request the `INTERNET` permission in `AndroidManifest.xml` and **cannot** transmit data over the network.

Specifically, SwipeGallery does **not**:
- Upload, copy, or transmit your photos or photo metadata to any server or cloud service.
- Collect personal information, device identifiers, location data, or usage analytics.
- Include advertising SDKs, crash-reporting trackers, Firebase, or Google Play Services tracking libraries.
- Require sign-in, accounts, or registration.

---

## 2. Permissions Used

SwipeGallery requests only the storage and media permissions required by Android to read your local photo gallery and remove photos you explicitly confirm via `MediaStore`:

- **`READ_MEDIA_IMAGES`** (Android 13 / API 33 and above): Allows the app to list and display image files and photo albums stored on your device.
- **`READ_MEDIA_VISUAL_USER_SELECTED`** (Android 14 / API 34 and above): Supports Android's partial photo access mode so you can grant access only to selected photos if preferred.
- **`READ_EXTERNAL_STORAGE`** (Android 7.0–12 / API 24–32 only, declared with `android:maxSdkVersion="32"`): Allows the app to list and display device photos on Android versions prior to Android 13.
- **`WRITE_EXTERNAL_STORAGE`** (Android 7.0–9 / API 24–28 only, declared with `android:maxSdkVersion="28"`): Required on pre-scoped-storage Android versions only so `ContentResolver.delete()` can remove photos after you explicitly confirm deletion in the app. Not requested on Android 10 (API 29) or newer.

SwipeGallery queries only images (`MediaStore.Images.Media`) and excludes videos.

---

## 3. Photo Deletion & User Consent

SwipeGallery **never** deletes photos silently or automatically:
- Swiping left only places a photo reference in an in-app deletion queue.
- Before any deletion occurs, you review the queued photos on the Summary screen and can unmark any photo.
- **Android 11+ (API 30+):** Confirmed deletions invoke Android's `MediaStore.createTrashRequest()`, displaying the system confirmation dialog and moving approved photos to the system Trash (with 30-day recovery governed by Android).
- **Android 10 (API 29) and Android 7.0–9 (API 24–28):** Confirmed deletions require explicit user confirmation (and Android's `RecoverableSecurityException` system consent dialog on Android 10) before removing files via `ContentResolver`.

---

## 4. Local On-Device Storage

SwipeGallery stores minimal app state locally using Jetpack DataStore Preferences (`SessionPreferencesStore`) so your session can be resumed:
- Selected album bucket IDs.
- In-progress session state (reviewed photo IDs and queued deletion IDs).

This data contains only local MediaStore identifiers and preferences—no photo copies are stored by SwipeGallery.

**Android Auto Backup note:** `android:allowBackup="false"` is set in `AndroidManifest.xml`, and SwipeGallery's DataStore preferences directory is explicitly excluded from both cloud backups and device-to-device transfers in `backup_rules.xml` and `data_extraction_rules.xml` because MediaStore identifiers are device-specific. Your local session state and photos are never backed up or transferred by SwipeGallery.

---

## 5. Third-Party Libraries

SwipeGallery uses only open-source AndroidX, Jetpack Compose, Kotlin Coroutines, and Coil libraries for local UI rendering, image decoding, and local preference storage. None of these libraries transmit user data from SwipeGallery, as the app has no network permission. See [`THIRD_PARTY_LICENSES.md`](THIRD_PARTY_LICENSES.md) for the complete list of dependencies and bundled fonts.

---

## 6. Transparency & Contact

Because SwipeGallery is open source, you can inspect `app/src/main/AndroidManifest.xml` and the full Kotlin source code under `app/src/main/java/com/manoj/swipegallery/` to verify every claim in this policy.

If you have questions or privacy concerns, please open an issue in the [SwipeGallery GitHub Issues](https://github.com/manoj-9899/swipegallery/issues) tracker.
