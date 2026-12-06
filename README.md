# FitMe — weather, wardrobe and AI style scanning

FitMe is a native Kotlin / Jetpack Compose Android application. It retains the existing five-tab wardrobe, weather, outfit builder, favorites, planner and profile experience, and adds genuine Firebase email/password accounts plus an AI Style Scanner.

**Firebase configuration is local and ignored by Git.** The current working copy is configured for `fitme-145d1` / `com.fitme.app`; a clean checkout still needs its own `app/google-services.json`. The shopping proxy is optional: without it, detected items open real marketplace searches with no shopping API key. FitMe never simulates a successful analysis or product listing. See [VERIFICATION.md](VERIFICATION.md) for executed checks and remaining live-service checks.

## What changed

- Replaced the local demo login with Firebase registration, login, logout, password reset, email verification, restored sessions and editable profiles. Firestore is the source of the display name. Unknown emails and wrong passwords are handled by the authentication provider.
- Kept private Room outfits and device preferences scoped to the authenticated UID. Previous `local_demo` and ownerless records remain preserved and are not assigned to a newly registered user.
- Retained account ViewModels across Activity recreation, while clearing them when the account changes. Fixed editor reloads that discarded selections, favorite status overwrites, non-atomic outfit/favorite saves, duplicate recommendation saves, planner date loss, missing-item states and several uncaught operations.
- Added CameraX preview, camera switching, permission recovery, capture, Android Photo Picker / system document-picker fallback, preview, optional cropping, compression and EXIF orientation correction.
- Added consent-based Gemini image analysis, structured Kotlin models, strict response validation, palette, item descriptions and styling advice. Brands require reported visible evidence. No AI-generated prices or individual product links are used.
- Added per-item Google Shopping recommendations through the existing authenticated SerpApi proxy, with actual retailer URLs, images and optional listed prices/ratings. Shopee PH, Lazada PH, Zalora PH and Google Shopping **search links** remain available without a shopping API. TikTok Shop uses copied keywords. Google Lens remains an optional crop-based refinement.
- Added saved analysis plus bounded shopping snapshots, history deletion, product/search favorites and synchronized style preferences. Outfit images remain temporary and are not uploaded to Firestore or Cloud Storage.
- Preserved aqua branding with darker text/button colors, an adaptive launcher icon, responsive cards and loading/error states. Converted the 48 catalog PNGs to 768 px WebP resources: approximately 96.8 MiB → 2.37 MiB. Removed the stock photograph that obscured the actual recommended outfit.

## Build and run

Use this folder directly in Android Studio. Install Android SDK platform 36, use JDK 21 for Gradle, and sync the project. The app supports API 26+, compiles against API 36, and retains target API 35 pending a separate target-SDK rollout review. This target is suitable for a local academic demo; check current Play distribution requirements before publishing.

```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug --console=plain
```

Debug APK: `app/build/outputs/apk/debug/app-debug.apk`. `:app:assembleRelease` produces an **unsigned** release artifact; supply your own signing configuration for distribution.

The project uses AGP 8.13.2 / Gradle 8.13, Kotlin / Compose compiler 2.1.21, KSP 2.1.21-2.0.1, Room 2.7.2, CameraX 1.6.2, Firebase BoM 34.7.0 and Firebase AI Logic 18.2.0 explicitly. BoM 35.x's Authentication 25 requires Kotlin metadata 2.4 and failed compilation with this project's compiler. The compatible authentication/Firestore baseline is intentional; the current AI SDK is selected separately. Existing Compose/navigation libraries were preserved. No `-ktx` Firebase modules or secret Gemini keys are used.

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
4. Enable **Firebase AI Logic → Gemini Developer API** in the Firebase console. Let Firebase manage the Gemini credential behind its proxy. Do **not** place a Gemini API key in Kotlin, Gradle, resources or `local.properties`. Follow the [Android AI Logic setup](https://firebase.google.com/docs/ai-logic/get-started?platform=android).
5. Configure **App Check**. Debug builds use the debug provider; register the development token shown locally by the SDK and keep that token private. Release builds use **Play Integrity**; register the appropriate app signing SHA-256 certificate and configure integrity requirements for your distribution channel. Debug attestation code is absent from release builds. Enforce App Check for supported Firebase services, including Firestore and AI Logic, and enable AI Logic's authenticated-user requirement where available. App Check does not replace UID-based Firestore rules. [App Check setup](https://firebase.google.com/docs/app-check/android/play-integrity-provider).
6. Rebuild, register an account, open its verification email, and tap **I have verified my email**. A successful refresh forces a new ID token, so Firestore sees the verified claim. If profile creation was interrupted, the app offers profile completion. Enable the real project's password-reset email flow and verify delivery to both inbox and spam folders.

No Firebase Storage, Cloud Functions, Blaze billing, third-party subscription or paid hosting was enabled.

## AI model and privacy

The default model is **`gemini-3.8-flash`**, verified against the current [Firebase model list](https://firebase.google.com/docs/ai-logic/models) and [model specification](https://aistudio.google.com/docs/models/gemini-3.8-flash) on 2026-11-27. It supports image input, structured JSON and low thinking level. FitMe uses a response schema, a 7,000-token output ceiling and a 90-second timeout. Reconfirm availability for your project and region before demonstrating.

Optional, non-secret `local.properties` settings:

```properties
fitme.geminiModel=gemini-3.8-flash
fitme.shoppingProxyUrl=https://YOUR_SECURE_PROXY_HOST
```

Only change the model to one supporting image understanding, structured output and the configured thinking level. [Structured-output documentation](https://firebase.google.com/docs/ai-logic/generate-structured-output).

A photo is decoded at bounded resolution, oriented correctly and re-encoded without original EXIF metadata. Analysis uploads are at most 1.5 MB / 1600 px on the longest side; visual-search crops are at most 480 KB / 1000 px. The app asks for separate consent before Google analysis and SerpApi visual search. It never streams camera frames to an external service.

Temporary photos are cleared on replacement, explicit scanner exit/new scan, logout, account-scope destruction and the next app process start. Unsaved scans do not survive process death. Saved history contains analysis and bounded product snapshots. Keyword searches work from history; reselect and rescan an image to perform photo-based visual matching. Provider retention is separate from FitMe history deletion. Gemini free-tier submissions may be used to improve Google's products, as disclosed in the consent screen and [service terms](https://ai.google.dev/gemini-api/terms).

### Emulator analysis fails with App Check HTTP 403

The 2026-12-03 investigation found `FirebaseException: Error returned from API. code: 403 body: App attestation failed.`, followed by `Too many attempts.` The emulator's debug attestation was rejected before analysis could succeed. Successful sign-in or camera capture does not establish AI access. The configured `gemini-3.8-flash` remains a supported image-capable model; changing models or adding a Gemini API key does not fix this attestation failure.

1. Run the **debug** build. In local Android Studio Logcat, filter for `DebugAppCheckProvider` to obtain this installation's debug token. Keep the value private; never put it in Kotlin, Gradle, resources, source control, or a shared log.
2. In Firebase Console, select **fitme-145d1 → App Check → Apps → com.fitme.app → Manage debug tokens**, and register that exact value for this Android app. A token registered under another project/app does not verify this installation. Keep App Check enforcement enabled. See the [official debug-provider setup](https://firebase.google.com/docs/app-check/android/debug-provider).
3. Stop and reopen FitMe after registration, keeping app data intact. Wait if verification is temporarily throttled. Clearing app data or reinstalling can generate a different token that needs registration again.
4. Sign in with a verified account, capture or select an outfit, give consent, and confirm analysis. Expect **Verifying secure AI access**, then **Analyzing colors, pieces and styling**, followed by real items and recommendations. Check marketplace search links for the detected items.

The app now awaits `FirebaseAppCheck.getAppCheckToken(false)` before decoding/uploading the image. It uses the SDK's cached token and preserves the existing debug/Play Integrity providers. Verification errors do not send a photo or manufacture results. Debug Logcat tag `FitMeAI` reports the failing phase, error category, and exception types without logging provider messages, tokens, photos, preferences, or responses. Network errors, throttling, model availability, access denial and quota errors have separate messages. Release messages omit development-token instructions.

After console registration, an opt-in test can exercise the actual confirmation UI, image preparation, Gemini response validation and marketplace buttons. It sends the existing green-shirt catalog image to the live service, uses the currently signed-in verified account, and may consume provider quota; ordinary test runs skip it. Install without clearing app data:

```sh
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest --console=plain
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w \
  -e class com.fitme.app.ui.ScannerLiveAiTest \
  -e liveAiVerification true \
  com.fitme.app.test/androidx.test.runner.AndroidJUnitRunner
```

An App Check failure must be resolved before project-specific model access and AI quota can be verified. If verification succeeds but generation fails, use the reported phase/category to check **Firebase AI Logic → Gemini Developer API** setup, the selected model, API restrictions, and quotas. Do not disable App Check or substitute example responses. The optional product-listing proxy is configured separately below; normal marketplace search links need no shopping API key.

## Shopping recommendations and manual provider setup

The scanner keeps the existing camera and image upload flow. Gemini returns visible pieces with category, color, pattern, style, fit, silhouette, description, evidence-backed brands, optional regions and search keywords. `styleTags` label the outfit; each styling suggestion may include separate keywords for a complementary item. Gemini never supplies merchant names, product URLs, prices or reviews.

After analysis, the first **three items** automatically request similar products when `fitme.shoppingProxyUrl` is configured, with at most two Android requests running at once. Additional items have a **Find similar products** button. Each item retains independent loading/error/results state; retries do not re-analyze the image. The light/teal results screen shows the captured image, tags, palette, identified pieces, **Shop This Look** carousels, **Complete the Look** search suggestions, save actions and scan history.

### Provider decision — reviewed 2026-11-28

| Option | Decision |
|---|---|
| [SerpApi Google Shopping](https://serpapi.com/google-shopping-api) | Primary provider; reuses the existing server and key. `gl=ph`, `hl=en`, `google_domain=google.com.ph`; [Philippines is supported](https://serpapi.com/google-shopping-countries). |
| Existing Google Lens integration | Optional photo crop refinement with its existing separate consent. Lens pages are labeled **visual matches** with **View match**, rather than claiming every result is a purchasable listing. |
| [DataForSEO Merchant API](https://dataforseo.com/pricing/merchant) | Viable usage-priced alternative, but requires a second integration/account and has no advantage for this initial implementation. |
| [Google Merchant API](https://developers.google.com/merchant/api/overview) | Manages a merchant's own catalog; not a general cross-store product discovery API. |
| [SerpApi TikTok Shop](https://serpapi.com/tiktok-shop-api) | Its current documented search results are for the United States. No Philippine support is assumed; copy keywords into TikTok Shop instead. |

SerpApi's [free plan](https://serpapi.com/pricing) currently lists **250 searches/month, 50/hour**. Google Shopping often returns a Google catalog URL. The backend uses at most **two additional product-detail lookups per item** to obtain actual retailer offers from the [Immersive Product API](https://serpapi.com/google-immersive-product-api). A fresh item search therefore uses up to three upstream requests; three automatically searched items can use up to nine. It returns up to six products per item, sorting Shopee PH, Lazada PH and Zalora PH first, then supported retailer domains such as UNIQLO and H&M. Their presence, shipping to the Philippines and availability are not guaranteed.

Only returned provider data is displayed. Unknown prices/ratings remain absent; prices retain the returned currency, with PHP identified only when supplied or explicitly indicated by the price. There is no invented exchange-rate conversion or exact-match claim. Retailer details keep each store's price and reviews attached to its own offer. Unsafe URLs, Google catalog pages, social/editorial destinations, local addresses, credentials and search pages are excluded from product cards. Links are checked again before opening Custom Tabs/browser; this is URL validation, not a guarantee of stock or permanent listing availability.

### Configure the optional backend

The code is ready, but the reviewed machine has **no SerpApi key, backend service-account credentials or shopping proxy URL configured**. No paid plan, hosting, Firebase Functions or billing change has been enabled.

1. Register at [SerpApi](https://serpapi.com/users/sign_up), select the free plan, and copy your private API key from its dashboard. Put it only in the backend environment below.
2. Set up server credentials for `fitme-145d1`. Prefer your host's application-default identity. For a local demonstration, create a dedicated service account in Google Cloud Console → IAM & Admin → Service Accounts, and grant the **Firebase Authentication Viewer** role (`roles/firebaseauth.viewer`, which includes `firebaseauth.users.get` for revoked/disabled-user checks). Open that service account → Keys → Add key → Create new key → JSON. Save the downloaded private key **outside this repository**, and point `GOOGLE_APPLICATION_CREDENTIALS` to that file. See the [role permissions](https://docs.cloud.google.com/iam/docs/roles-permissions/firebaseauth). The Android `google-services.json` is not a server credential. See [Firebase Admin setup](https://firebase.google.com/docs/admin/setup).
3. Use Node **24.12+**. From the project root, run:

   ```sh
   cp backend/env.example backend/.env
   npm --prefix backend ci
   npm --prefix backend run build
   ```

   Edit the ignored `backend/.env` file. The example includes the current project's non-secret Firebase IDs; fill the private credential path and `SERPAPI_KEY`. `npm start` loads this file explicitly using Node's environment-file support.

   | Setting | Value / purpose |
   |---|---|
   | `FIREBASE_PROJECT_ID` | `fitme-145d1` |
   | `FIREBASE_APP_ID` | `1:439952206763:android:489fb809e621044c17c0ee` — must match the registered Android app |
   | `GOOGLE_APPLICATION_CREDENTIALS` | External server credential path; omit when using a managed application-default identity |
   | `SERPAPI_KEY` | Server-only key; empty disables provider requests |
   | `HOST`, `PORT` | Defaults `127.0.0.1`, `8080` |
   | `NODE_ENV` | `production`; the server rejects Auth emulator configuration in production |
   | `SHOPPING_BUDGET_PATH` | Durable budget ledger; default `.shopping-budget.json` in the backend working directory |

4. Start the server:

   ```sh
   npm --prefix backend start
   ```

   `http://127.0.0.1:8080/health` should return `{"status":"ok"}`. This checks server startup, not credentials or provider access. Protected searches require a verified Firebase user token and a valid App Check token for the exact Android app. Debug devices must have their debug token registered in Firebase App Check; release uses the existing Play Integrity provider. [Backend App Check verification](https://firebase.google.com/docs/app-check/custom-resource-backend).
5. Expose the server through **HTTPS**. An existing Node host/reverse proxy can serve it with a 500 KB request-body ceiling and short timeouts. For a temporary local demonstration, install `cloudflared` using [Cloudflare's instructions](https://developers.cloudflare.com/tunnel/downloads/), then run:

   ```sh
   cloudflared tunnel --url http://localhost:8080
   ```

   Copy the printed HTTPS `trycloudflare.com` address. [Quick Tunnels](https://developers.cloudflare.com/tunnel/get-started/quick-tunnels/) need no Cloudflare account or domain, are for development, and stop working when the process stops. The hostname changes on restart. The proxy still enforces Firebase authentication and App Check; do not add a browser-only email gate to this API. No tunnel or hosting has been started by this implementation.
6. Add the actual HTTPS address to the existing root `local.properties`:

   ```properties
   fitme.shoppingProxyUrl=https://YOUR_ACTUAL_BACKEND_HOST
   ```

   This is a public base URL, not an API key. Sync Gradle, rebuild and run the app. Keep the backend/tunnel running during a local demo. Scan a real outfit, consent to Gemini analysis, and check each item's products. A `401/403` indicates identity/App Check setup; `429` means allowance reached; `503` means the provider is unconfigured. Every case keeps marketplace searches available.

### Request and storage limits

- `POST /v1/shopping/search` accepts bounded JSON `{ "query": "white oversized shirt", "category": "TOP" }`. The Android app generates it from the detected item. The backend fixes the provider and country; clients cannot supply keys, provider URLs or image URLs.
- `POST /v1/visual-search` keeps the existing sanitized JPEG crop flow. Keyword searches send no photo to SerpApi.
- Both endpoints verify a non-revoked Firebase ID token with verified email and an App Check token for `FIREBASE_APP_ID`. They keep request deadlines and a maximum of three simultaneous server requests.
- Per account: eight requests/hour; process total: forty requests/hour. The separate provider ledger caps **all attempted upstream calls**, including details and Lens calls, at forty/hour and **200 per rolling 31 days**. Failed calls are counted conservatively. Keep the ledger on persistent storage and use **one server process**; multiple replicas require a shared atomic budget store. Calls made elsewhere with the same SerpApi key also consume its allowance.
- A bounded 128-entry in-memory catalog cache lasts thirty minutes (empty results: one minute); identical in-flight queries share one lookup. It contains no identity tokens or photos. A restart loses cached products but retains the budget when the ledger is persistent. Refresh buttons respect this cache.
- `users/{uid}/scans/{scanId}` keeps the same allowed fields and `schemaVersion=1`. `analysisJson` now contains a versioned analysis/shopping envelope; old analysis-only records remain readable. Up to three products per item are retained, trimming further if needed to stay within **60,000 UTF-8 bytes**. The UI reports truncation; favorite additional products separately. Saving updated results refreshes the server `createdAt` timestamp as required by the existing rules.
- `users/{uid}/favorites/{favoriteId}` keeps its existing fields, server `savedAt`, URL-based IDs and **12,000-byte** record ceiling. Favorites reopen their actual links and can be removed. Photos are temporary; history reopens saved product snapshots and can repeat keyword searches without re-uploading a photo. Snapshots are not live price guarantees.
- Firestore rules were not changed. The backend's service account never writes scans or favorites; those remain verified-user client operations under the existing rules.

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

`analysisJson` is a versioned serialization of validated `OutfitAnalysis`: status, message, aesthetic, occasions, palette, detected items and recommendations. Each item has ID/name/category/color/pattern/style/silhouette/description, optional evidence-backed brand and normalized crop region, plus search keywords. There are no per-item Firestore queries; the entire bounded result is saved/deleted atomically. The JSON fields have indexing disabled in `firestore.indexes.json`.

`firestore.rules` denies all unspecified access, restricts each private path to its UID, requires verified email for scans/favorites, validates document keys and sizes, and prohibits changing profile creation timestamps. Rules do not parse JSON strings: the app validates analysis structure when saving and reading it. Profiles may be repaired by their unverified owner; they cannot read private scans before verification. History displays the latest 100 scans; Delete all removes older records too. Favorites displays the latest 200, with removal revealing older entries.

## Costs and limits — checked 2026-11-27

- Firebase Spark offers no-cost quotas. Firestore includes 1 GiB stored, 50,000 reads/day, 20,000 writes/day and 20,000 deletes/day; listeners, reconnects and history removal consume operations. [Firebase pricing](https://firebase.google.com/pricing).
- Gemini 3.8 Flash has a limited free tier. Standard paid pricing is $0.75 / million input tokens and $3.75 / million output tokens including thinking through December 31, 2026; the listed January 1, 2027 prices are $1.50 and $7.50. A hypothetical 2,000-input / 2,000-output-token scan would cost about $0.009 at the current paid rates; actual image and thinking usage varies. Project limits are not guaranteed. [Gemini pricing](https://aistudio.google.com/docs/pricing#gemini-3.8-flash).
- SerpApi currently lists a free plan with 250 searches/month and 50/hour; Starter is $25/month for 1,000 searches. Enable only a plan you approve. Provider availability, image retention and account terms must be reviewed for your use. [SerpApi pricing](https://serpapi.com/pricing).
- No search provider verifies that every result ships to the Philippines. Prices, ratings and availability are snapshots; confirm them with the retailer. Shopee, Lazada and Zalora search URLs were checked using a generic “white shirt” query. TikTok has no enabled search URL here; use copied keywords inside its app.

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

For a live academic demo: configure Firebase/App Check, register and verify an account, finish style/location setup, open **Home → AI Style Scanner**, choose a clear photo, review/crop it, consent and analyze. Open a marketplace search, save details, revisit history, remove a favorite, delete a scan and log out. Enable visual matching only after configuring the optional proxy. Check the [verification record](VERIFICATION.md) before claiming any scenario was tested.

The complete change inventory is in [IMPLEMENTATION_FILES.md](IMPLEMENTATION_FILES.md).
