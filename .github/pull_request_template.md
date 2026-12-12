## Summary

<!-- Briefly describe what this pull request changes. -->

## Motivation & Context

<!-- Why is this change needed? What problem does it solve? -->

## Related Issue

<!-- Reference any related issue (e.g., Closes #12 or Relates to #12). -->

## Testing Performed

- [ ] `./gradlew testDebugUnitTest` passes
- [ ] `./gradlew assembleDebug` succeeds

### Android Version & Device Details

<!-- Specify whether verification ran only on Robolectric/JVM or also on emulator/physical device(s) (Android version, API level, manufacturer/model, and permission mode tested). -->

## Privacy & Deletion-Safety Impact

- [ ] Preserves offline-only behavior (no `INTERNET` permission, tracking, or external SDKs)
- [ ] Preserves explicit deletion confirmation, `MediaStore` reconciliation, and no auto-retry on recovery
- [ ] Keeps permission `maxSdkVersion` bounds (`READ_EXTERNAL_STORAGE <= 32`, `WRITE_EXTERNAL_STORAGE <= 28`) and backup exclusions intact
- [ ] Logs only privacy-safe metadata via `SafeLogger` (no URIs, photo names, paths, or MediaStore IDs)

## Documentation Updates

- [ ] Updated `README.md`, `PRIVACY.md`, `THIRD_PARTY_LICENSES.md`, or `CHANGELOG.md` if applicable (or not needed)

## Checklist

- [ ] Changes are scoped to this fix or feature
- [ ] No keystores, passwords, `.env*`, `local.properties`, or personal media files are included
