# FitMe — weather, wardrobe and AI style scanning

FitMe is a native Kotlin / Jetpack Compose Android application. It retains the existing five-tab wardrobe, weather, outfit builder, favorites, planner and profile experience, and adds genuine Firebase email/password accounts plus an AI Style Scanner.

Firebase configuration for accounts and saved scan history belongs in `app/google-services.json` and is ignored by Git. The bundled scanner and styling engine run on the phone. An Android build can compile without Firebase configuration, but the normal account entry screen then asks for setup. [Verification record](VERIFICATION.md)

## What changed

- Replaced the local demo login with Firebase registration, login, logout, password reset, email verification, restored sessions and editable profiles. Firestore is the source of the display name. Unknown emails and wrong passwords are handled by the authentication provider.
- Kept private Room outfits and device preferences scoped to the authenticated UID. Previous `local_demo` and ownerless records remain preserved and are not assigned to a newly registered user.
- Retained account ViewModels across Activity recreation, while clearing them when the account changes. Fixed editor reloads that discarded selections, favorite status overwrites, non-atomic outfit/favorite saves, duplicate recommendation saves, planner date loss, missing-item states and several uncaught operations.
- Added CameraX preview, camera switching, permission recovery, capture, Android Photo Picker / system document-picker fallback, preview, optional cropping, compression and EXIF orientation correction.
- Added a bundled fashion detector, editable proposals with confidence and optional dominant color, and catalog-based recommendations after review.
- Added dynamic Shopee Philippines searches to reviewed and recommended items. History can save the reviewed descriptions on request. Older saved analyses, product snapshots and shopping favorites remain readable.
- Preserved aqua branding with darker text/button colors, an adaptive launcher icon, responsive cards and loading/error states. Converted the 48 catalog PNGs to 768 px WebP resources: approximately 96.8 MiB → 2.37 MiB. Removed the stock photograph that obscured the actual recommended outfit.

## Build and run

Use this folder directly in Android Studio. Install Android SDK platform 36, use JDK 21 for Gradle, and sync the project. The app supports API 26+, compiles against API 36, and retains target API 35 pending a separate target-SDK rollout review. This target is suitable for a local academic demo; check current Play distribution requirements before publishing.

```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug --console=plain
```

Debug APK: `app/build/outputs/apk/debug/app-debug.apk`. `:app:assembleRelease` produces an **unsigned** release artifact; supply your own signing configuration for distribution.

Gradle uses AGP 8.13.2, Gradle 8.13, Kotlin 2.1.21 and JVM target 17. CameraX 1.6.2 supplies preview and capture. AndroidX Activity supplies the Photo Picker and ExifInterface 1.4.1 handles image orientation. LiteRT 1.4.2 runs the bundled model on the CPU. Coroutines run image processing and ranking off the main thread. The results use the existing Compose theme, Coil catalog art, Room 2.7.2 catalog and UID-scoped outfit storage. Firebase BoM 34.7.0 supplies account and Firestore functionality.

## Firebase configuration

1. Choose or create your Firebase project. Stay on the no-cost Spark plan unless you explicitly decide to enable billing. Register Android package **`com.fitme.app`** and download its `google-services.json` into **`app/google-services.json`**. This file is ignored by Git; the Google Services plugin is applied only when it exists. Firebase client configuration is not a server secret, but its API key should be restricted to the required Firebase APIs and app configuration.
2. Enable **Authentication → Email/Password**. Configure password policy, email verification/reset templates and authorized action-link domains. Enable email enumeration protection. Passwords are submitted only to Firebase Authentication, never stored by FitMe. Verification is required before entering the wardrobe/scanner. A separate, non-secret logout flag is committed off the UI thread; it prevents an abruptly stopped app from restoring a session after logout.
3. Create **Cloud Firestore**, selecting the region before storing data. Deploy the supplied rules and index exemptions to your chosen project after reviewing them:

   ```sh
   npm --prefix backend ci
   backend/node_modules/.bin/firebase login
   backend/node_modules/.bin/firebase deploy --only firestore --project YOUR_PROJECT_ID
   ```

   These commands are setup instructions; no deployment has been performed by this implementation. Do not use permissive test-mode rules. [Firestore security rules](https://firebase.google.com/docs/firestore/security/get-started) protect data ownership.
4. Configure the existing App Check providers for the Firebase services your project enforces. Debug uses the debug provider and release uses Play Integrity. Keep development tokens private. [Android App Check](https://firebase.google.com/docs/app-check/android/play-integrity-provider)
5. Register and verify an account, then complete style and location setup. The scanner’s machine learning runtime requires no separate service configuration.

## Outfit scanning

1. Open **Home → Outfit scanner**. Capture an image with CameraX or choose one using the system picker. Camera permission is optional for gallery input. The preview offers crop, retake and **Analyze Outfit**.
2. FITME strips metadata, rotates the image upright, and detects items locally. Review the numbered boxes and clothing cards. Confirm uncertain categories, correct colors, remove extra items and add missed pieces. Poor-quality or empty detections lead to manual entry or retake.
3. **View recommendations** uses the same Room catalog that powers Explore. The assessment uses the current temperature and conditions, preferred occasion, style settings and reviewed pieces. Philippine weather is evaluated by temperature and rainfall. When weather is unavailable the other inputs still work.
4. **Recommended for you** combines a dress or a top and bottom with footwear and an appropriate layer. **Similar to your outfit** matches reviewed clothing families. **Complete your look** fills compatible, unoccupied slots. Each card shows its catalog image and reason. Use Builder to add or replace one item or customize the whole look, or save the recommended look to Favorites.
5. **Find on Shopee** opens a Philippines keyword search in an installed handler or browser. The keyword uses the reviewed item or catalog name, color and type. If Android cannot open it, the user can copy the link. Shopping is optional. Search URLs contain clothing terms only.

The scoring weights are configurable in `RecommendationWeights`. Weather contributes 35%, style 25%, occasion 20%, clothing compatibility 15% and color coordination 5%. The engine filters unsuitable items first, normalizes over available factors and uses catalog IDs to break ties. The catalog provides stable IDs, names, slots, color, style and occasion/weather tags, and local images. Empty sections explain when suitable catalog items are unavailable.

The sanitized image and crops stay in private cache. Leaving the scanner, starting another scan or restarting the app clears them. Saving text history is an explicit action. Catalog tags supply style information and the detector has a separate review policy for each supported category. [Model, licenses, preprocessing and measured accuracy](tools/scanner/MODEL.md)

## Database and architecture

Compose screens → lifecycle-aware ViewModels → repositories → Firebase / Room / DataStore. Existing application structure and Compose UI remain intact; no fragment or XML UI migration was introduced.

| Storage / path | Contents and ownership |
|---|---|
| Firebase Authentication | UID, email, password-provider state, verification and session tokens |
| `users/{uid}` | `displayName`, `schemaVersion=1`, `createdAt` when initially created, `updatedAt`, optional `stylePreferences` |
| `users/{uid}/scans/{scanId}` | `schemaVersion`, server `createdAt`, model ID, bounded `analysisJson` |
| `users/{uid}/favorites/{favoriteId}` | `schemaVersion`, server `savedAt`, bounded `recordJson` with type `SEARCH`, `SIMILAR_PRODUCT` or `VISUAL_MATCH` and provider snapshot |
| Room v3 | Existing clothing catalog, UID-owned outfits, outfit pieces and plans; existing migrations preserved |
| DataStore | UID-scoped device appearance, location, occasion and onboarding preferences; cached style choices |
| Private app cache | Temporary sanitized photos and crops only; backups/device transfer excluded |

New scan records reuse the existing `OutfitAnalysis` format for reviewed clothing, optional colors, assessment and catalog suggestions. Older analyses can still contain aesthetic, brand and product data. Each scan occupies one bounded document. The JSON fields have indexing disabled in `firestore.indexes.json`.

`firestore.rules` denies all unspecified access, restricts each private path to its UID, requires verified email for scans/favorites, validates document keys and sizes, and prohibits changing profile creation timestamps. Rules do not parse JSON strings: the app validates analysis structure when saving and reading it. Profiles may be repaired by their unverified owner; they cannot read private scans before verification. History displays the latest 100 scans; Delete all removes older records too. Favorites displays the latest 200, with removal revealing older entries.

## Local tests and demonstration

Start Android emulator `Medium_Phone` or another API 26+ device. For Firebase SDK integration tests on the Android emulator, start local services from the project root:

```sh
backend/node_modules/.bin/firebase emulators:start --project demo-fitme --only auth,firestore
```

Keep them running, then in another terminal:

```sh
./gradlew :app:connectedDebugAndroidTest --console=plain
cd backend
node --test test/firestore-rules.test.mjs
```

Auth emulator: port 9099; Firestore: 8085. Android tests use `10.0.2.2`; Node rules tests use localhost and the isolated `demo-fitme-rules` project. These are test-only Firebase apps with emulated accounts; there is no production login bypass. For a physical device, adapt the test-only emulator addresses or use ADB port forwarding. Debug network exceptions are restricted to emulator/loopback hosts and are absent from release builds.

The full Android build, JVM tests, lint and test APK can be produced with `./gradlew :app:build :app:lintDebug :app:lintRelease :app:assembleDebugAndroidTest`. The instrumentation suite exercises the shipped weights on different photos, cropping, camera and picker behavior, error recovery, review, Builder and Favorites. Local Firebase emulators are needed for the account tests. Test results and physical-device coverage are recorded separately. [Verification](VERIFICATION.md) · [Implementation inventory](IMPLEMENTATION_FILES.md)
