# FitMe implementation file inventory

Compared with the source backup taken immediately before this implementation. Pre-existing project changes were preserved. Generated build output, installed dependencies, local configuration and Gradle caches are excluded.

## On-device outfit scanner

- `data/scanner/FashionDetector.kt`, `AutomaticLabels.kt`, `PhotoAttributes.kt` and `ImageProcessor.kt` implement the local inference and bounded photo processing pipeline. `domain/scanner/ScanPiece.kt` maps model labels and user-confirmed subtypes to catalog slots.
- `ui/scanner/CameraScreen.kt`, `ScannerScreens.kt` and `ui/viewmodel/ScannerViewModel.kt` implement camera and gallery input, preview, crop, review, results and cleanup. `ui/scanner/ShoppingComponents.kt` builds and opens optional Shopee searches.
- `domain/recommendation/OutfitRecommender.kt` ranks the catalog and selects compatible slots. `ui/navigation/FitMeApp.kt` connects the scanner to the existing catalog, weather, profile, Builder and Favorites.
- `app/src/main/assets/fashion/` contains the model and distribution notices. `tools/scanner/` contains the validation script and per-class measurements. [Model and test image provenance](tools/scanner/MODEL.md)
- `FashionDetectorTest`, `ScannerUiTest`, `ScannerWorkflowTest`, `ShoppingUiTest` and `ScannerRecommendationTest` cover model inference, UI, styling and shopping. [Test results](VERIFICATION.md)

The following dated sections describe earlier releases.

## Shopping integration update — 2026-11-28

This pass adds per-item product search and recommendation persistence. It does not change CameraScreen, ImageProcessor, Firebase account/authentication code, Firestore rules, Room, Gradle dependencies or theme tokens.

Android implementation:

- `app/src/main/java/com/fitme/app/domain/scanner/StyleModels.kt` — fit/tags/complementary queries, richer products, encoded Google Shopping fallback and public URL checks.
- `app/src/main/java/com/fitme/app/domain/scanner/ShoppingModels.kt` **new** — request/snapshot models, product validation and backward-compatible bounded scan storage.
- `app/src/main/java/com/fitme/app/data/scanner/AiStyleRepository.kt` — structured response schema and per-item/complementary query instructions.
- `app/src/main/java/com/fitme/app/data/scanner/VisualShoppingRepository.kt` — authenticated keyword endpoint alongside the existing optional crop endpoint.
- `app/src/main/java/com/fitme/app/data/scanner/StyleCloudRepository.kt` — shopping snapshots, validated favorites, byte limits and server timestamps.
- `app/src/main/java/com/fitme/app/ui/viewmodel/ScannerViewModel.kt` — per-item state, bounded automatic requests, cancellation, retry and favorite toggling.
- `app/src/main/java/com/fitme/app/ui/scanner/ScannerScreens.kt` — analysis, shopping, complementary searches, history and saved products.
- `app/src/main/java/com/fitme/app/ui/scanner/ShoppingComponents.kt` **new** — product carousels/cards, skeletons, fallback states and validated browser opening.

Backend/configuration:

- `backend/src/shopping.ts` **new** — Google Shopping/product-details mapping, merchant validation, cache and persistent provider budget.
- `backend/src/server.ts` — protected keyword endpoint, JSON limits and shared caching.
- `backend/src/provider.ts` — stricter public URLs and shared budgeting for existing Lens calls.
- `backend/package.json` — explicitly loads an optional local `.env` at startup.
- `backend/env.example` **new** — non-secret configuration template; the private `.env` stays ignored.
- `.gitignore` — excludes the runtime budget ledger.

Tests:

- `backend/test/shopping.test.ts` **new** — mapping, localization, merchant metadata, failures, request validation, cache and quota behavior.
- `backend/test/firestore-rules.test.mjs` — snapshot compatibility and unchanged size/verification restrictions.
- `app/src/test/java/com/fitme/app/domain/scanner/AnalysisValidationTest.kt` — query-parameter-aware fallback URL assertions.
- `app/src/test/java/com/fitme/app/domain/scanner/ShoppingStorageTest.kt` **new** — old/new scan compatibility, bounded snapshots and invalid products.
- `app/src/androidTest/java/com/fitme/app/ui/ShoppingUiTest.kt` **new** — products, favorite callbacks, retries, empty/loading states and fallback actions.
- `app/src/androidTest/java/com/fitme/app/data/repository/FirebaseAccountTest.kt` — persists/reopens/deletes shopping snapshots and product favorites using emulators.

Documentation: `README.md`, `VERIFICATION.md`, and this inventory.

## Modified existing files

- `.gitignore`
- `README.md`
- `VERIFICATION.md`
- `app/build.gradle.kts`
- `app/src/androidTest/java/com/fitme/app/data/repository/DemoSessionTest.kt`
- `app/src/main/AndroidManifest.xml`
- `app/src/main/java/com/fitme/app/FitMeApplication.kt`
- `app/src/main/java/com/fitme/app/data/local/SettingsRepository.kt`
- `app/src/main/java/com/fitme/app/data/repository/AuthRepository.kt`
- `app/src/main/java/com/fitme/app/data/repository/OutfitRepository.kt`
- `app/src/main/java/com/fitme/app/domain/recommendation/OutfitRecommender.kt`
- `app/src/main/java/com/fitme/app/ui/navigation/FitMeApp.kt`
- `app/src/main/java/com/fitme/app/ui/screens/ClothingDetailScreen.kt`
- `app/src/main/java/com/fitme/app/ui/theme/Theme.kt`
- `app/src/main/java/com/fitme/app/ui/viewmodel/AuthViewModel.kt`
- `app/src/main/java/com/fitme/app/ui/viewmodel/CatalogViewModel.kt`
- `app/src/main/java/com/fitme/app/ui/viewmodel/OutfitViewModel.kt`
- `app/src/main/java/com/fitme/app/ui/viewmodel/SettingsViewModel.kt`
- `app/src/main/java/com/fitme/app/ui/wireframe/DesignKit.kt`
- `app/src/main/java/com/fitme/app/ui/wireframe/EntryScreens.kt`
- `app/src/main/java/com/fitme/app/ui/wireframe/HomeAndCatalog.kt`
- `app/src/main/java/com/fitme/app/ui/wireframe/OutfitScreens.kt`
- `app/src/main/java/com/fitme/app/ui/wireframe/ProfileScreens.kt`
- `build.gradle.kts`

## Added files

- `app/src/androidTest/java/com/fitme/app/data/repository/FirebaseAccountTest.kt`
- `app/src/androidTest/java/com/fitme/app/data/repository/SessionRestartTest.kt`
- `app/src/androidTest/java/com/fitme/app/data/scanner/ImageProcessorTest.kt`
- `app/src/androidTest/java/com/fitme/app/ui/ScannerUiTest.kt`
- `app/src/debug/AndroidManifest.xml`
- `app/src/debug/java/com/fitme/app/UiTestActivity.kt`
- `app/src/debug/java/com/fitme/app/data/firebase/AppAttestation.kt`
- `app/src/debug/res/xml/debug_network_security.xml`
- `app/src/main/java/com/fitme/app/data/firebase/FirebaseServices.kt`
- `app/src/main/java/com/fitme/app/data/repository/LogoutStore.kt`
- `app/src/main/java/com/fitme/app/data/repository/OperationError.kt`
- `app/src/main/java/com/fitme/app/data/scanner/AiStyleRepository.kt`
- `app/src/main/java/com/fitme/app/data/scanner/ImageProcessor.kt`
- `app/src/main/java/com/fitme/app/data/scanner/StyleCloudRepository.kt`
- `app/src/main/java/com/fitme/app/data/scanner/VisualShoppingRepository.kt`
- `app/src/main/java/com/fitme/app/domain/auth/AccountValidation.kt`
- `app/src/main/java/com/fitme/app/domain/scanner/StyleModels.kt`
- `app/src/main/java/com/fitme/app/ui/scanner/CameraScreen.kt`
- `app/src/main/java/com/fitme/app/ui/scanner/ScannerScreens.kt`
- `app/src/main/java/com/fitme/app/ui/viewmodel/ScannerViewModel.kt`
- `app/src/main/java/com/fitme/app/ui/wireframe/AccountScreens.kt`
- `app/src/main/res/drawable/ic_fitme_foreground.xml`
- `app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml`
- `app/src/main/res/values/launcher_colors.xml`
- `app/src/main/res/xml/backup_rules.xml`
- `app/src/main/res/xml/data_extraction_rules.xml`
- `app/src/release/java/com/fitme/app/data/firebase/AppAttestation.kt`
- `app/src/test/java/com/fitme/app/domain/auth/AccountValidationTest.kt`
- `app/src/test/java/com/fitme/app/domain/scanner/AnalysisValidationTest.kt`
- `backend/package-lock.json`
- `backend/package.json`
- `backend/src/provider.ts`
- `backend/src/server.ts`
- `backend/test/firestore-rules.test.mjs`
- `backend/test/provider.test.ts`
- `backend/tsconfig.json`
- `firebase.json`
- `firestore.indexes.json`
- `firestore.rules`
- `IMPLEMENTATION_FILES.md`

## Artwork replacements

These 48 resources retain their names and catalog mappings, replacing the original PNGs with compressed WebP files:

- `app/src/main/res/drawable-nodpi/clothing_001.webp` (replaces `.png`)
- `app/src/main/res/drawable-nodpi/clothing_002.webp` (replaces `.png`)
- `app/src/main/res/drawable-nodpi/clothing_003.webp` (replaces `.png`)
- `app/src/main/res/drawable-nodpi/clothing_004.webp` (replaces `.png`)
- `app/src/main/res/drawable-nodpi/clothing_005.webp` (replaces `.png`)
- `app/src/main/res/drawable-nodpi/clothing_006.webp` (replaces `.png`)
- `app/src/main/res/drawable-nodpi/clothing_007.webp` (replaces `.png`)
- `app/src/main/res/drawable-nodpi/clothing_008.webp` (replaces `.png`)
- `app/src/main/res/drawable-nodpi/clothing_009.webp` (replaces `.png`)
- `app/src/main/res/drawable-nodpi/clothing_010.webp` (replaces `.png`)
- `app/src/main/res/drawable-nodpi/clothing_011.webp` (replaces `.png`)
- `app/src/main/res/drawable-nodpi/clothing_012.webp` (replaces `.png`)
- `app/src/main/res/drawable-nodpi/clothing_013.webp` (replaces `.png`)
- `app/src/main/res/drawable-nodpi/clothing_014.webp` (replaces `.png`)
- `app/src/main/res/drawable-nodpi/clothing_015.webp` (replaces `.png`)
- `app/src/main/res/drawable-nodpi/clothing_016.webp` (replaces `.png`)
- `app/src/main/res/drawable-nodpi/clothing_017.webp` (replaces `.png`)
- `app/src/main/res/drawable-nodpi/clothing_018.webp` (replaces `.png`)
- `app/src/main/res/drawable-nodpi/clothing_019.webp` (replaces `.png`)
- `app/src/main/res/drawable-nodpi/clothing_020.webp` (replaces `.png`)
- `app/src/main/res/drawable-nodpi/clothing_021.webp` (replaces `.png`)
- `app/src/main/res/drawable-nodpi/clothing_022.webp` (replaces `.png`)
- `app/src/main/res/drawable-nodpi/clothing_023.webp` (replaces `.png`)
- `app/src/main/res/drawable-nodpi/clothing_024.webp` (replaces `.png`)
- `app/src/main/res/drawable-nodpi/clothing_025.webp` (replaces `.png`)
- `app/src/main/res/drawable-nodpi/clothing_026.webp` (replaces `.png`)
- `app/src/main/res/drawable-nodpi/clothing_027.webp` (replaces `.png`)
- `app/src/main/res/drawable-nodpi/clothing_028.webp` (replaces `.png`)
- `app/src/main/res/drawable-nodpi/clothing_029.webp` (replaces `.png`)
- `app/src/main/res/drawable-nodpi/clothing_030.webp` (replaces `.png`)
- `app/src/main/res/drawable-nodpi/clothing_031.webp` (replaces `.png`)
- `app/src/main/res/drawable-nodpi/clothing_032.webp` (replaces `.png`)
- `app/src/main/res/drawable-nodpi/clothing_033.webp` (replaces `.png`)
- `app/src/main/res/drawable-nodpi/clothing_034.webp` (replaces `.png`)
- `app/src/main/res/drawable-nodpi/clothing_035.webp` (replaces `.png`)
- `app/src/main/res/drawable-nodpi/clothing_036.webp` (replaces `.png`)
- `app/src/main/res/drawable-nodpi/clothing_037.webp` (replaces `.png`)
- `app/src/main/res/drawable-nodpi/clothing_038.webp` (replaces `.png`)
- `app/src/main/res/drawable-nodpi/clothing_039.webp` (replaces `.png`)
- `app/src/main/res/drawable-nodpi/clothing_040.webp` (replaces `.png`)
- `app/src/main/res/drawable-nodpi/clothing_041.webp` (replaces `.png`)
- `app/src/main/res/drawable-nodpi/clothing_042.webp` (replaces `.png`)
- `app/src/main/res/drawable-nodpi/clothing_043.webp` (replaces `.png`)
- `app/src/main/res/drawable-nodpi/clothing_044.webp` (replaces `.png`)
- `app/src/main/res/drawable-nodpi/clothing_045.webp` (replaces `.png`)
- `app/src/main/res/drawable-nodpi/clothing_046.webp` (replaces `.png`)
- `app/src/main/res/drawable-nodpi/clothing_047.webp` (replaces `.png`)
- `app/src/main/res/drawable-nodpi/clothing_048.webp` (replaces `.png`)

Room remains schema version 3; no destructive migration or automatic reassignment of legacy records was introduced. Existing unused UI alternatives in `ui/screens` remain outside active navigation.

Local recovery archives: `/tmp/fitme-before-ai-20261127-132110.zip` (source) and `/tmp/fitme-original-artwork.zip` (original PNGs). The existing `FitMe.zip` was left unchanged. These temporary archives are not part of the Git repository.
