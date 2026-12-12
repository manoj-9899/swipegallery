# Security Policy

## Supported Versions & Release Status

SwipeGallery (`com.manoj.swipegallery`) is currently in **pre-release `v1.0` preparation**. No official signed public APK release has been published yet.

| Version / State | Security Support Status |
| --- | --- |
| Current pre-release source (`main` / development builds) | Active fixes applied directly in repository source |
| Published `v1.0+` signed releases | None published yet |

Once official signed APK releases are published on GitHub Releases, only the latest release is expected to receive security updates.

---

## Reporting a Vulnerability

GitHub Private Vulnerability Reporting is currently **disabled** on `manoj-9899/swipegallery`. **Do not report security or data-safety vulnerabilities in public [GitHub Issues](https://github.com/manoj-9899/swipegallery/issues)**, because public issues do not provide confidentiality and could expose other users before a fix is available.

Instead, please report suspected vulnerabilities privately to the maintainer:

- **Email:** `mp2838946@gmail.com`
- **Subject suggestion:** `[SECURITY] SwipeGallery: <short summary>`

### What to Include in a Report

To help reproduce and assess the issue efficiently, please include:
- Affected build or commit hash (or whether you built `debug` or `release` from source).
- Android version and device manufacturer/model (e.g., Android 14 on Pixel, Android 12 on Samsung).
- Permission state during reproduction (Full access, Android 14+ Selected Photos / Partial access, or API 24–28 legacy storage permissions).
- Affected component or file path, if known.
- Clear step-by-step reproduction instructions, observed behavior, expected behavior, and potential data-safety or security impact.

### What NOT to Include

To protect your privacy and device security, **never** send:
- Personal photos, screenshots containing private media, or real album/folder names.
- Unredacted device logs containing filenames, `content://` URIs, MediaStore `_ID`s, or filesystem paths.
- Keystores (`*.jks`, `*.keystore`, `*.p12`, `*.bks`, `*.base64`), signing passwords, `.env` files, or credentials.

---

## Scope & Security-Sensitive Areas

SwipeGallery is an offline-only Android application licensed under the [Apache License 2.0](LICENSE) with **no `INTERNET` permission**, no backend, no accounts, and no third-party analytics or crash-reporting SDKs.

Security and data-safety reviews focus primarily on these components:

1. **`MediaStore` Permissions & Access Boundaries** ([`AndroidManifest.xml`](app/src/main/AndroidManifest.xml), [`PhotoPermissionHelper.kt`](app/src/main/java/com/manoj/swipegallery/data/PhotoPermissionHelper.kt)):
   - Runtime scoping for `READ_MEDIA_IMAGES` (API 33+), `READ_MEDIA_VISUAL_USER_SELECTED` partial access (API 34+), `READ_EXTERNAL_STORAGE` (`maxSdkVersion="32"`), and legacy `WRITE_EXTERNAL_STORAGE` (`maxSdkVersion="28"`).
   - Ensuring no `INTERNET` or unnecessary permissions are declared, and preventing access-state bypasses across screens.
2. **Native Deletion-Consent Workflows** ([`MediaStorePhotoRepository.kt`](app/src/main/java/com/manoj/swipegallery/data/MediaStorePhotoRepository.kt), [`MainActivity.kt`](app/src/main/java/com/manoj/swipegallery/MainActivity.kt)):
   - Explicit confirmation before invoking `MediaStore.createTrashRequest()` (API 30+), `RecoverableSecurityException` system consent (API 29), or `ContentResolver.delete()` (API 24–28).
3. **Deletion Reconciliation & Process-Death Recovery** ([`GalleryViewModel.kt`](app/src/main/java/com/manoj/swipegallery/ui/GalleryViewModel.kt), [`SummaryScreen.kt`](app/src/main/java/com/manoj/swipegallery/ui/screens/SummaryScreen.kt)):
   - Preventing silent deletion, re-entrant/duplicate deletion launches, misclassifying failed queries or permission changes as deleted files, or auto-retrying deletions after process death.
4. **DataStore Persistence & Backup Exclusions** ([`SessionPreferencesStore.kt`](app/src/main/java/com/manoj/swipegallery/data/SessionPreferencesStore.kt), [`backup_rules.xml`](app/src/main/res/xml/backup_rules.xml), [`data_extraction_rules.xml`](app/src/main/res/xml/data_extraction_rules.xml)):
   - Keeping `android:allowBackup="false"` and excluding device-specific MediaStore IDs from cloud backup and device-to-device transfer, as well as handling corrupted or unwritable DataStore state safely.
5. **Privacy-Safe Logging & Error Handling** ([`SafeLogger.kt`](app/src/main/java/com/manoj/swipegallery/data/SafeLogger.kt), [`SummaryScreen.kt`](app/src/main/java/com/manoj/swipegallery/ui/screens/SummaryScreen.kt)):
   - Ensuring photo names, URIs, MediaStore IDs, file paths, thumbnails, and raw exception details never leak into `android.util.Log` output or user-facing error banners.
6. **Build Signing Keys & Release Artifacts** ([`app/build.gradle.kts`](app/build.gradle.kts), [`.gitignore`](.gitignore)):
   - Conditional release signing via external environment variables (`KEYSTORE_PATH`, `STORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`), keeping release signing material out of source control, and integrity of future signed APKs.

---

## Handling & Disclosure Principles

When a private report is received:
- The maintainer will make best-effort attempts to acknowledge receipt, validate the issue, and develop a fix or mitigation on a best-effort basis (no guaranteed response or resolution timeline is promised).
- Please allow reasonable time for investigation and remediation before publicly sharing exploit details or reproduction steps.
- Once a fix is merged (and shipped in a release, once binary releases exist), public credit can be included in release notes if requested by the reporter.

---

## Guidance for Users

If you suspect a security or data-safety issue affects an installation on your device:
1. **Pause deletion actions** and do not confirm queued deletions until the issue is clarified.
2. **Revoke storage/photo permissions** immediately in Android **Settings → Apps → SwipeGallery → Permissions** (no network access exists, so local revocation stops further `MediaStore` reads and deletions).
3. **Install only from trusted sources:** Once official releases exist, verify APK signatures/checksums from the official `manoj-9899/swipegallery` repository rather than using unverified third-party builds.

---

## Security Expectations for Contributors

Contributors submitting code or documentation changes must uphold the security invariants documented in [`CONTRIBUTING.md`](CONTRIBUTING.md) and [`PRIVACY.md`](PRIVACY.md):
- Never introduce network permissions, remote endpoints, telemetry, or tracking SDKs.
- Never weaken deletion confirmation, reconciliation, or permission `maxSdkVersion` bounds.
- Route diagnostic logging strictly through [`SafeLogger`](app/src/main/java/com/manoj/swipegallery/data/SafeLogger.kt) with sensitive fields redacted.
- Never commit keystores, credentials, environment files, or private media assets.
