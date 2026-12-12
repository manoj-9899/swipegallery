# Third-Party Licenses and Attributions

SwipeGallery is licensed under the [Apache License, Version 2.0](LICENSE).
The project bundles open-source fonts and depends on open-source libraries listed below.

## Bundled Fonts

The following font files are included unmodified in `app/src/main/res/font/` and remain licensed under the **SIL Open Font License, Version 1.1** ([`LICENSES/OFL-1.1.txt`](LICENSES/OFL-1.1.txt)):

### Playfair Display
- **File:** `app/src/main/res/font/playfair_display.ttf`
- **Copyright:** Copyright 2017 The Playfair Display Project Authors (https://github.com/clauseggers/Playfair-Display)
- **Reserved Font Name:** `"Playfair Display"` (Modified versions may not use the Reserved Font Name without prior written permission from the copyright holder, per SIL OFL 1.1 Section 3)
- **License:** SIL Open Font License, Version 1.1 (`OFL-1.1`)
- **Full License Text:** [`LICENSES/OFL-1.1.txt`](LICENSES/OFL-1.1.txt)

### DM Sans
- **File:** `app/src/main/res/font/dm_sans.ttf`
- **Copyright:** Copyright 2014 The DM Sans Project Authors (https://github.com/googlefonts/dm-fonts)
- **License:** SIL Open Font License, Version 1.1 (`OFL-1.1`)
- **Full License Text:** [`LICENSES/OFL-1.1.txt`](LICENSES/OFL-1.1.txt)

---

## Runtime Dependencies

All runtime libraries declared in `app/build.gradle.kts` and `gradle/libs.versions.toml` are open-source and licensed under the Apache License, Version 2.0:

- **AndroidX & Jetpack Compose** (`androidx.core`, `androidx.activity`, `androidx.compose.*`, `androidx.lifecycle`, `androidx.navigation`, `androidx.datastore`) — Copyright The Android Open Source Project — Apache License 2.0
- **Kotlinx Coroutines** (`org.jetbrains.kotlinx:kotlinx-coroutines-core`, `kotlinx-coroutines-android`) — Copyright JetBrains s.r.o. and Kotlin Programming Language contributors — Apache License 2.0
- **Coil** (`io.coil-kt:coil-compose`) — Copyright Coil Contributors — Apache License 2.0

## Testing Dependencies

- **JUnit 4** (`junit:junit`) — Eclipse Public License 1.0
- **Robolectric** (`org.robolectric:robolectric`) — MIT License / Apache License 2.0
- **AndroidX Test & Espresso** (`androidx.test.*`) — Apache License 2.0
- **Kotlinx Coroutines Test** (`org.jetbrains.kotlinx:kotlinx-coroutines-test`) — Apache License 2.0
