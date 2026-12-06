# FitMe verification record

Implementation and checks: 2026-11-27–2026-12-03, macOS, JDK 21, Gradle 8.13. Android device: `Medium_Phone`, Android 17 / API 37, ARM64 emulator. The most recent checks are recorded first; earlier sections are historical. Authentication/database integration tests use local Firebase emulators.

## Project error review — 2026-12-03

The initial debug/release builds, instrumentation compilation, backend tests and Android lint completed successfully. There were no compiler or lint errors; lint reported 35 warnings. `.gitignore` was reviewed and did not need changes. The following runtime defects and resource issues were reported before editing:

| Finding | Fix |
|---|---|
| System Back exited the scanner without its photo/request cleanup. | `ScannerScreen` now routes system Back and its header button through the same cleanup and navigation callback. |
| Cancellation while returning from image preparation/cropping could discard the file result without deleting it. | `ImageProcessor` retains ownership until delivery and deletes an undelivered output on failure/cancellation; an existing crop input remains intact. This covers the [coroutine result-delivery cancellation behavior](https://kotlinlang.org/api/kotlinx.coroutines/kotlinx-coroutines-core/kotlinx.coroutines/with-context.html). |
| Shared shopping requests used the first HTTP client's cancellation signal, so its disconnect could fail another account's request. | The cache owns the provider signal and tracks waiting callers. One caller can cancel independently; the provider is cancelled when the last caller leaves. Late abandoned results cannot overwrite a retry. |
| JSON `null`, arrays and scalar provider responses became successful empty results. | The provider reader now rejects these shapes with a sanitized HTTP 502 error. A valid empty result object is still accepted. |
| The logo and three onboarding bitmap assets had unspecified density. | Moved the four unchanged files from `drawable` to `drawable-nodpi`, retaining their resource names and avoiding implicit density scaling. File hashes match their original contents. |
| Final visual inspection showed 26° on the weather card and 25°C on the outfit badge for the same reading. This additional finding was reported before its fix. | Home and forecast temperature labels now share one rounding function, including highs/lows. Missing or non-finite temperatures display a dash. |

| Executed check | Result |
|---|---|
| `./gradlew :app:assembleDebug :app:assembleDebugAndroidTest :app:testDebugUnitTest :app:lintDebug :app:assembleRelease --max-workers=2 --console=plain` | Passed; **38 JVM tests**, 0 failures/errors/skips. Debug and unsigned release APKs built. |
| Android lint | **0 errors / 31 warnings**. The four bitmap warnings are resolved. Remaining warnings concern dependency/toolchain updates, target SDK, a redundant resource qualifier and the existing checked `SharedPreferences.commit` call. |
| `npm --prefix backend test` | Passed; **23 tests**, including malformed response validation, cancellation isolation, abandoned-request retry and an actual two-client HTTP disconnect regression. |
| Backend regression tests against a temporary copy of the original staged source | Both targeted tests failed as expected: invalid JSON shapes were accepted, and the first HTTP client's disconnect aborted the shared provider. The same tests pass with the fixes. |
| `npm --prefix backend run test:rules` | Passed; **7 tests** against a local Firestore emulator. Expected denied writes are asserted by the tests. |
| Selected instrumentation on `Medium_Phone`, installed with `adb install -r` | Passed; **14 tests**, 0 failures. Four image tests, scanner entry/setup/system Back/camera capture, five shopping UI tests and local outfit account isolation. App data was not cleared and APKs were not uninstalled. |
| `git diff --check` | Passed. |

The device selection was `ImageProcessorTest`, `OutfitAccountIsolationTest`, `ShoppingUiTest`, and these `ScannerUiTest` methods: `scannerOffersRealCameraAndGalleryWithoutUploadingAnything`, `missingConfigurationHasNoDemoLoginBypass`, `systemBackClearsThePhotoAndExitsScanner`, `zCameraPermissionAndPreviewCaptureProduceSanitizedPhoto`.

Live Gemini generation, Firebase Console App Check registration and paid shopping-provider calls were not performed in this review. The earlier attestation investigation below remains the last recorded live-service result. Dependency and target-SDK migrations were not needed to resolve the verified defects. Existing staged work and prior documentation were preserved.

## AI analysis investigation — 2026-12-03

**Status: client changes built and tested; successful live outfit analysis remains unverified. Firebase still rejects this emulator's App Check attestation.**

The actual captured Logcat exception was `com.google.firebase.FirebaseException: Error returned from API. code: 403 body: App attestation failed.`, from the debug App Check provider, with subsequent `Too many attempts.` failures. The AI SDK's App Check header provider logged the attestation error and continued with a placeholder token; the app then replaced the AI exception with a generic error. Camera capture and preview had already succeeded. Firebase authentication logs showed a signed-in user; successful authentication does not imply successful App Check verification.

A fresh request to Google's documented `projects.apps.exchangeDebugToken` endpoint at **2026-12-03 14:38 UTC**, using the same locally captured emulator secret, the existing Firebase client configuration, package name and built APK signing certificate, returned **HTTP 403 / PERMISSION_DENIED / App attestation failed**. No token, API key or photo was printed or committed. This confirms a current attestation rejection, not merely an old Logcat error. It does not establish whether any later generation/quota issue also exists.

Configuration review found:

- Project `fitme-145d1`, app ID `1:439952206763:android:489fb809e621044c17c0ee`, and package `com.fitme.app` match the local client configuration.
- The existing debug provider is installed before Firebase services are used. Release uses Play Integrity. No provider, enforcement setting, Firebase configuration, dependency version or model was changed.
- `gemini-3.8-flash` is still in the [supported model list](https://firebase.google.com/docs/ai-logic/models); image input and the configured low thinking level are supported. The image pipeline already bounds resolution/size and removes EXIF metadata. Internet and camera permissions are present. The HTTP response demonstrates connectivity to App Check.
- There is no signed-in Firebase CLI administrator, so the required Console registration could not be performed from this workspace. Project-specific Gemini access and quota cannot be verified until attestation succeeds.

Changes in this pass:

| File | Change |
|---|---|
| `app/src/main/java/com/fitme/app/data/scanner/AiStyleRepository.kt` | Await valid App Check verification before decoding/uploading a photo; preserve cancellation, the existing prompt/schema/model, and original response-validation causes; log safe failure phases in debug builds. |
| `app/src/main/java/com/fitme/app/data/scanner/AiRequestAccess.kt` | Fail before the photo request when token retrieval fails or returns an empty token; keep generation failures separate from attestation failures. |
| `app/src/main/java/com/fitme/app/data/scanner/AiFailure.kt` | Distinguish attestation rejection/backoff, network, timeout, quota, model/configuration/access, blocked photos and unreadable responses. Debug diagnostics contain fixed labels and exception types only. |
| `app/src/main/java/com/fitme/app/data/repository/OperationError.kt` | Use specific AI messages and retain exception causes; release messages omit development-token instructions. |
| `app/src/main/java/com/fitme/app/ui/viewmodel/ScannerViewModel.kt` | Show verification and analysis progress in the existing loading UI. |
| `app/src/test/java/com/fitme/app/data/scanner/AiRequestAccessTest.kt` | Six tests cover rejection, empty tokens, successful gating, cancellation, deadlines and preservation of request errors. |
| `app/src/test/java/com/fitme/app/data/scanner/AiFailureTest.java` | Seven tests cover actual SDK exception types, actionable attestation messages, backoff, wrapped network failures and diagnostic privacy. |
| `app/src/androidTest/java/com/fitme/app/ui/ScannerLiveAiTest.kt` | Add an explicitly enabled live test using a catalog garment as input, the real confirmation UI and actual Gemini results. No canned response or production fallback. Compiled, but not executed successfully in this pass. |
| `app/src/androidTest/java/com/fitme/app/ui/ScannerUiTest.kt` | Update the setup-screen assertion to the existing `Account setup` wording from the prior branding update. |
| `README.md`, `VERIFICATION.md` | Record the attestation fix required in Console, safe repeatable testing, executed checks and limitations. |

| Executed check | Result |
|---|---|
| `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:assembleDebugAndroidTest --console=plain` | Passed; **38 JVM tests**, 0 failures/errors/skips. Includes 13 new tests. |
| Selected `:app:connectedDebugAndroidTest` on `Medium_Phone` | Passed; **9 tests**, 0 failures/skips: two image-processing tests, camera capture, account setup, and five shopping UI tests. |
| `./gradlew :app:assembleRelease :app:lintDebug --max-workers=1 --console=plain` | Passed. First packaging attempt ran out of disk space; the sequential retry passed. Lint: **0 errors / 35 warnings**, none in the changed AI implementation files. Release APK is unsigned. |
| APK inspection | `DebugAppCheckProviderFactory` is absent from release DEX and present in debug DEX; Play Integrity remains in release. |
| Fresh App Check token exchange | **Rejected**, HTTP 403. The emulator secret matched the private registration file before the connected tests finished. |
| Opt-in live UI/Gemini test | **Not verified.** The connected-test runner removed the installed APKs after its run, so the first standalone invocation could not start instrumentation. The saved `default_boot` snapshot restore command completed, but after shutdown the AVD refused to restart for insufficient disk space (about 400 MiB free). No new successful model response is claimed. |
| `git diff --check` | Passed. |

Selected connected command (the Gradle runner can uninstall the test and target APKs afterward; use a disposable AVD or the manual `adb install -r`/instrumentation flow in README to retain an existing login):

```sh
./gradlew :app:connectedDebugAndroidTest \
  '-Pandroid.testInstrumentationRunnerArguments.class=com.fitme.app.data.scanner.ImageProcessorTest,com.fitme.app.ui.ScannerUiTest#zCameraPermissionAndPreviewCaptureProduceSanitizedPhoto,com.fitme.app.ui.ScannerUiTest#missingConfigurationHasNoDemoLoginBypass,com.fitme.app.ui.ShoppingUiTest' \
  --console=plain
```

To complete verification, register this installation's private debug token under **Firebase Console → fitme-145d1 → App Check → Apps → com.fitme.app → Manage debug tokens**, keeping enforcement enabled. Free enough host disk space to restart the AVD, install the built debug APK without clearing data, check that the current SDK secret matches the registration, and run the opt-in live test documented in README. If the device generated a new secret, register that current value instead. Then verify a real captured outfit and the resulting item/recommendation links. No admin action, Play Integrity attestation or successful live Gemini generation was performed by this pass.

The optional shopping proxy remains unconfigured. Marketplace search links are implemented and tested; live retailer product listings and visual shopping still require the existing separate backend setup. Build logs, sanitized App Check probe results and private investigation files are local to `/tmp/fitme-ai-investigation/`; raw SDK logs and the registration secret are private and must not be shared or committed.

## Shopping integration verification — 2026-11-28

Current local configuration was checked without printing keys: Firebase project `fitme-145d1`, Android package `com.fitme.app`. `gemini-3.8-flash` remains listed as a stable supported Firebase AI Logic model with image input and structured output. No live Gemini request was made during this pass. The shopping proxy URL, SerpApi key and backend server credentials are not configured locally.

| Executed check | Result |
|---|---|
| `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:assembleDebugAndroidTest :app:lintDebug --console=plain` | Passed; 25 JVM tests, lint: 0 errors / 31 warnings, primarily existing dependency/SDK advisories. |
| Final `./gradlew :app:assembleDebug :app:testDebugUnitTest --console=plain` after the Google Shopping URL adjustment | Passed; 25 tests, 0 failures. |
| `npm --prefix backend test` | Passed; 18 tests including 10 new shopping cases. |
| `node --test backend/test/firestore-rules.test.mjs` with local Firestore | Passed; 7 tests. Expected permission-denied messages are assertions of rejected writes. |
| Selected connected Android suite on `Medium_Phone`, API 37 | Passed; 11 tests, 0 failures / skips. |
| Protected-file hashes compared with the start-of-task backup | CameraScreen, ImageProcessor, AuthRepository, AuthViewModel, AccountScreens and firestore.rules are identical. |

The connected selection was:

```sh
./gradlew :app:connectedDebugAndroidTest \
  '-Pandroid.testInstrumentationRunnerArguments.class=com.fitme.app.ui.ShoppingUiTest,com.fitme.app.data.repository.FirebaseAccountTest,com.fitme.app.ui.ScannerUiTest#zCameraPermissionAndPreviewCaptureProduceSanitizedPhoto' \
  --console=plain
```

This checks the existing CameraX capture path, real Firebase SDK operations against isolated Auth/Firestore emulators, verified-user scan/product-favorite save/read/delete, provider-card URL/favorite callbacks, loading/empty/error/retry states and marketplace buttons. Provider fixtures are synthetic and confined to tests; the app ships no example listings. The camera implementation was not edited.

Backend tests check PH localization, bounded product-detail calls, preservation of each merchant's offer metadata, rejecting unsafe/private/aggregator destinations, missing/invalid identity, malformed/oversized requests, missing providers, 429s, network exceptions, invalid JSON, empty responses, cancellation, cache coalescing and a budget ledger that survives restart. JVM tests check reserved characters/Unicode in marketplace queries, invalid URLs and metadata, old/new scan decoding, product-to-item references, and storage trimming within the unchanged 60,000-byte scan limit. A failed early storage test exposed an omitted format-version marker; it was fixed and the suite passed.

### External link checks

Direct HTTPS GET requests used the query `white oversized shirt` on 2026-11-28:

- Shopee: HTTP 200 at `/search?keyword=white+oversized+shirt`. It serves an application shell; server-side HTML alone does not verify rendered product results or logged-in access.
- Lazada: HTTP 200, redirected to `/tag/white-oversized-shirt/?q=white+oversized+shirt&catalog_redirect_tag=true`, retaining the query.
- Zalora: HTTP 200, redirected to `/c?q=white+oversized+shirt`, retaining the query.
- Google Shopping: the final `https://www.google.com.ph/search?q=white+oversized+shirt&udm=28` returned HTTP 200 with the query and Shopping parameter retained. Earlier combinations of localization flags redirected to general search and were replaced.
- An Android `ACTION_VIEW` launch of the final Google URL successfully opened Chrome. This emulator presented Chrome's first-run screen, so first-run browser setup and browsing/checkout are manual checks. No terms or browser account prompts were accepted automatically.

These checks establish reachable search destinations and correct encoding. Retailer login requirements, anti-bot checks, inventory, shipping and prices can change. No purchase was attempted.

### Final delivery follow-up — 2026-11-29

The debug build was run again successfully after final cleanup. The emulator had stopped by this follow-up; restarting the existing `Medium_Phone` AVD failed its disk-space check. The Mac reported approximately **431 MiB free**. The previously passing test results remain recorded above, and the APK is available, but the final emulator launch and retrieval of its test screenshot are blocked until disk space is freed. No personal files, camera settings or AVD data were deleted to bypass that check. Complete visual inspection of the screenshot is therefore not claimed.

### Remaining live checks

- Provide a server-side SerpApi key, Firebase server credentials and an HTTPS proxy address using the exact steps in README. Live authenticated shopping retrieval and real provider images/prices/retailer offers cannot be claimed tested without them.
- Run the actual captured outfit through Gemini after consent, verify clothing accuracy and the new structured fields, then retrieve live recommendations. Model support was verified from official documentation; live model/project access and recognition quality still need this check.
- Register/verify the emulator's App Check debug token and validate the deployed backend's token enforcement. Automated server tests use injected token verification and do not attest a live device.
- Complete Chrome's first-run setup and open actual returned retailer product URLs on the device. Google Shopping coverage of each Philippine retailer and TikTok availability are not guaranteed.
- Scans save up to three recommendations per item, trimming further to meet the existing document limit. Photos stay temporary. Price snapshots may be stale; refresh listings or confirm with the retailer.
- Deploy only one proxy process with a durable budget file. Multi-instance shared quotas/caches and production hosting are not implemented or enabled. No Firebase plan upgrade, paid provider plan or hosting subscription was made.

The product-card interaction test was also rerun directly with ADB and passed (1 test) to capture a visual inspection artifact. Gradle connected testing uninstalls its target at cleanup; the updated debug APK was subsequently reinstalled. Signing in again and re-registering a newly generated App Check debug token may be necessary on the emulator.

Logs: `/tmp/fitme-shopping-android.log`, `/tmp/fitme-shopping-final-build.log`, `/tmp/fitme-shopping-backend.log`, `/tmp/fitme-shopping-rules.log`, `/tmp/fitme-shopping-connected.log`. The modified-file inventory is at the top of IMPLEMENTATION_FILES.md.

## Earlier baseline checks

| Check | Actual result |
|---|---|
| `:app:assembleDebug` | Passed; signed debug APK generated |
| `:app:assembleDebugAndroidTest` | Passed |
| `:app:assembleRelease` | Passed; unsigned release APK generated |
| `:app:testDebugUnitTest` | 20 passed, 0 failed |
| `:app:connectedDebugAndroidTest` | 18 passed, 0 failed, 0 skipped |
| `:app:lintDebug` | Passed, 0 errors; 31 advisory warnings |
| Backend TypeScript build / Node tests | 8 passed, 0 failed |
| Firestore security rules | 6 passed, 0 failed against the emulator |
| `npm audit` including development dependencies | 0 reported vulnerabilities with the checked lockfile |
| `git diff --check` | Passed |
| Separate Android process restart stages | 4 stages passed in separate instrumentation processes, with force-stop between stages |

Lint advisories concern retained dependency versions, target API 35, the available Gradle update an existing redundant SDK-level check, and a KTX suggestion for the deliberately checked synchronous logout-flag commit. No lint baseline was added and lint errors were not suppressed. Retaining the compatible Kotlin/Android dependency baseline avoids an unrelated full toolchain migration.

Final build/check commands executed:

```sh
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest :app:assembleRelease :app:testDebugUnitTest :app:lintDebug --console=plain
./gradlew :app:connectedDebugAndroidTest :app:testDebugUnitTest :app:lintDebug :app:assembleRelease --console=plain
npm --prefix backend test
npm --prefix backend audit --json
cd backend
node --test test/firestore-rules.test.mjs
```

The emulator must be running, with local Firebase Authentication on port 9099 and Firestore on 8085, before running connected tests. Follow README.md. The default unconfigured application intentionally cannot authenticate through a demo shortcut.

## What the tests establish

- **20 JVM tests:** the original catalog filtering/recommendation checks, account input validation, valid/multiple-item analysis decoding, malformed/oversized JSON rejection, brand-evidence requirements, duplicate IDs, bad item references, invalid colors/bounds, unclear/no-clothing statuses, URL encoding and unsafe-link rejection.
- **18 Android tests:** local outfit/favorite/plan account isolation; missing-backend login rejection; actual Firebase SDK registration, duplicate rejection, unregistered/wrong-password rejection, valid login, profile updates, reset-code use and new-password login; email verification and refreshed Firestore access; scan/favorite save/read/delete, delete-all history and cloud style synchronization; staged session restoration/logout; EXIF rotation, metadata removal and image compression/cropping; invalid image handling; scanner entry UI, absent demo bypass, denied camera permission/recovery and real CameraX preview/capture.
- **8 backend tests:** only provider-supplied fields are mapped, Philippine-store preference, unsafe URL rejection, duplicate-result handling, quotas, upload-ID-based provider requests, malformed upstream responses, absent/invalid authorization, authorization timeout, unconfigured fallback, image type/size checks and metadata-stripping re-encoding. Provider responses are test fixtures; no paid search was executed.
- **6 Firestore-rule tests:** owner-only profiles, no anonymous or cross-account access, unverified-user limitations, private query/delete restrictions, favorites isolation, prohibited/oversized fields, valid style updates and immutable creation timestamps.

The source contains production API adapters and test-only emulator/fixture code in separate source sets. No mocked AI result, hardcoded product listing or fabricated price is used by the application.

## Additional findings resolved during verification

The initial current-Firebase-BoM compile failed because Authentication 25 requires Kotlin metadata 2.4. The compatible BoM 34.7.0 with explicit AI Logic 18.2.0 compiles for debug and release.

The older Espresso library failed on the Android 17 emulator's input API. Updating the Android test libraries resolved it. A test's non-void JVM signature and debug network-config XML attributes were also corrected. All tests above were rerun after their fixes.

A separate-process check initially exposed a logout persistence race: an immediate process stop could leave Firebase's previous cached user restorable. `LogoutStore` now commits a non-secret logout flag off the UI thread before reporting completion. Startup honors that flag, and only a successful registration/login clears it. The flag contains no email, password or token. The main test suite passes with this protection. On 2026-11-28, four separate instrumentation runs also passed: register → force-stop → restore signed-in session → force-stop → logout → force-stop → remain signed out. No Activity or FirebaseApp recreation was substituted for those process restarts.

To repeat the independent process checks after installing both debug APKs, run each `SessionRestartTest` method separately with ADB (`stage1Register`, `stage2Restored`, `stage3Logout`, `stage4StillSignedOut`), using `am force-stop com.fitme.app` before each invocation:

```sh
adb shell am instrument -w -e class 'com.fitme.app.data.repository.SessionRestartTest#stage1Register' com.fitme.app.test/androidx.test.runner.AndroidJUnitRunner
```

Change the method name for each subsequent stage. Local Firebase emulators must remain running throughout. The Android app is left installed on the emulator at its honest Firebase-configuration screen.

## Artifacts and reports

- Debug APK: `app/build/outputs/apk/debug/app-debug.apk` (approximately 31.7 MiB).
- Unsigned release APK: `app/build/outputs/apk/release/app-release-unsigned.apk` (approximately 22.5 MiB).
- JVM report: `app/build/reports/tests/testDebugUnitTest/index.html`.
- Instrumentation report: `app/build/reports/androidTests/connected/debug/index.html`.
- Lint report: `app/build/reports/lint-results-debug.html`.
- Local run logs: `/tmp/fitme-final-validation.log`, `/tmp/fitme-backend-tests.log`, `/tmp/fitme-rules-tests.log`, `/tmp/fitme-process-restart-tests.log`.
- Original artwork was approximately 96.8 MiB; 48 WebP replacements total approximately 2.37 MiB. The original PNGs are backed up outside the project.

## Not yet verified against live services or physical devices

These are remaining checks, not successful test claims:

- Your real Firebase configuration, App Check enforcement and Play Integrity attestations.
- Actual delivery of verification/password-reset emails to a real mailbox. Emulator action codes were tested successfully.
- Live Gemini image recognition quality, real multi-item/brand accuracy, real model/region availability, latency and quota exhaustion. JSON validation and error paths are implemented, but no authenticated live Gemini request was made.
- Live SerpApi upload/search, provider-key authorization and an externally deployed HTTPS proxy. No subscription or billing activation was performed.
- End-to-end selection from every device's Photo Picker/provider, physical front/rear camera variations and comprehensive accessibility/font-scale testing. CameraX capture and URI image processing were executed on the emulator.
- Full offline/reconnection journeys across Firebase/AI/weather; provider-failure handling was tested where noted, but there was no comprehensive airplane-mode matrix.
- Every existing UI editing/planning journey and real upgrades from a backed-up legacy v1/v2 database. Existing migrations remain; no destructive migration was added.
- App Store / Play release distribution, signing, newer target-SDK behavior, multiple server instances and large-scale load.

Shopee's generic search was checked through the browser tool. Lazada and Zalora returned HTTP 200 and redirected to valid query pages when requested directly; the browser tool itself could not access those two sites. TikTok's Philippine query route was not verified, so FitMe offers copied keywords instead of an invented link.
