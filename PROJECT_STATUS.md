# FitMe: Where We Are Now

*Last reviewed: December 4, 2026*

This document explains what FitMe can do today, what is still missing, and what to work on next.

It is based on reading the current code. The app was not built or run for this review, so "built" means the code is there. Test results come from [VERIFICATION.md](VERIFICATION.md).

## The short version

- **Most of the app is built.** Accounts, weather, outfit recommendations, the outfit builder, the planner and the scanner all have working code behind them.
- **Recommended clothes have no Shopee links yet.** This is the main gap against our professor's feedback.
- **The scanner is built, but has no recorded test with the real AI service.** This is our biggest demo risk.
- **The Firebase config file is missing from the project folder that was reviewed.** Without it, the app stops at the account setup screen.

## What is already built

| Feature | What it does |
|---|---|
| **Accounts** | Register, log in, log out, verify email, reset password and edit profile, using Firebase |
| **Onboarding** | Introduces the app and asks for preferred styles and location |
| **Weather** | Shows current weather and a 7-day forecast from Open-Meteo |
| **Recommendations** | Suggests an outfit based on weather, occasion and style. It uses simple scoring rules, not AI, so it costs nothing |
| **Explore** | Lets users search and filter 48 built-in clothing items |
| **Outfit builder** | Combines items into an outfit that can be saved, edited or marked as a favorite |
| **Planner** | Assigns saved outfits to dates |
| **Preferences** | Location, styles, occasion and dark mode |
| **AI Style Scanner** | Takes or selects a photo, then uses Gemini to identify the clothes in it |
| **Scanner shopping links** | Opens searches on Shopee, Lazada, Zalora and Google Shopping for each detected item |
| **Scan history and saved products** | Keeps scan results and shopping finds in the user's account. Photos are not saved |

## Built, but not ready to use

| Item | What is needed |
|---|---|
| **Firebase on this computer** | Add `app/google-services.json`. Git ignores this file, so each teammate needs their own copy |
| **Live AI scanning** | Set up Firebase AI Logic and App Check, then test with a real photo |
| **Product cards with prices and photos** | These need a SerpApi key and a running server. Neither is set up here. **This is optional**, since the Shopee search links work without it |

## Known gaps

### Fix before the demo

**1. Recommended clothes cannot be shopped**

The recommended look and clothing details screens have no shopping button. The catalog does not store product links either. Shopee links currently appear only in the scanner.

**2. The app cannot get past account setup without the Firebase file**

The README says the working copy is configured, but `app/google-services.json` was not found during this review.

**3. The scanner has not been proven with real AI**

The latest verification record says no live Gemini request was made. A live test exists in the code, but there is no recorded result for it.

### Improve if there is time

**4. The catalog items are not real products**

They have general names such as "Cloud Cotton Tee", so an exact Shopee match may not exist.

**5. Home never recommends a dress**

The recommender can create up to three looks, but the app shows only the first one. The first look is always a top and bottom, so dress-based looks never appear. There is also no button to see another suggestion.

This matters most for "Special Events", because the only two items with that label are dresses.

**6. Tapping a recommended item opens the builder**

Users would probably expect to see that item's details instead.

**7. There is no men's or women's label**

Recommendations and shopping searches cannot be narrowed this way.

**8. Image credits need checking**

The Profile screen credits Unsplash, but the team says the clothing pictures came from Google. We should confirm the sources and correct the credit.

### Good to know

- **Outfits and plans stay on one phone.** They are not backed up to the user's account. Scan history and saved products are.
- **The scanner finds similar items.** It does not promise the exact product in the photo.
- **Catalog edits do not reach existing installs.** Clear the app's data after changing items, or add an update step. Clearing data also removes saved outfits on that phone.
- **Some old screens are unused.** The files in `ui/screens` are not part of the current navigation. The active screens are in `ui/wireframe` and `ui/scanner`.

## The plan for Shopee links

This is the proposed approach. **It is not built yet.**

Each item gets a short search phrase. Tapping **Find similar on Shopee** opens Shopee with that phrase already filled in.

| Catalog item | Search phrase |
|---|---|
| Midnight Polo | navy polo shirt |
| Peach Floral Dress | peach floral summer dress |
| Stone Rain Jacket | beige waterproof rain jacket |

For example, the phrase "summer pink dress" opens:

`https://shopee.ph/search?keyword=summer+pink+dress`

**Why this works for us:**

- It needs no AI, paid API or server.
- It can cover all 48 items.
- The app already has code that creates Shopee search links.

**Its limit:** it shows similar products, not one exact item. If our professor wants exact products, we can add hand-picked links and keep the search as a backup.

## What does it cost?

| Part | Expected cost |
|---|---|
| Outfit recommendations | Free, runs on the phone |
| Shopee search links | Free |
| Firebase | Free within the Spark plan limits |
| Gemini scanner | Free tier available, with usage limits |
| SerpApi product cards | Not needed. Has a limited free plan |

**Important:** keep Firebase on the **Spark plan**, with no billing account linked. Linking billing can turn Gemini usage into paid usage. Check the project's actual limits in Google AI Studio before the demo.

On the free tier, Google may use submitted photos to improve its products. Avoid scanning faces or private details.

## Recommendations

The goal is a working demo **without paying for anything**. Work from top to bottom.

### High priority: do these first

- [ ] **Get login working.** Add `app/google-services.json`, then log in with a verified account.
- [ ] **Stay on the free plan.** Confirm that Firebase is on Spark with no billing account linked.
- [ ] **Test one real scan.** Record whether it works and how accurate it is.
- [ ] **Ask our professor one question:** "Do you need exact product links, or are Shopee searches for similar items okay?"
- [ ] **Add the Shopee button.** Write and test a search phrase for each item, then put the button on the recommended look and clothing details screens.

### Medium priority: do these before the demo if possible

- [ ] **Show more looks.** Let users see other suggestions, including dresses.
- [ ] **Open item details when a recommended item is tapped.**
- [ ] **Fix the image credits.** Confirm where each picture came from and whether we can use it.
- [ ] **Prepare a demo backup.** Save a few successful scans and record a short video.

### Low priority: do these only if there is time

- [ ] **Add men's, women's and unisex labels** to improve recommendations and searches.
- [ ] **Remove the unused screens** in `ui/screens`.

### Optional: the app works without these

- **Exact Shopee links:** Choose 10 to 15 real products by hand, starting with the most recommended items. Update the item names and pictures to match. *This becomes high priority if our professor requires exact products.*
- **ML Kit scanner backup:** Use free, on-device image labels if Gemini is unreliable. It is less accurate, so users would confirm the color and clothing type.

### What to avoid

- **Paid services or a custom AI model.** We do not need them for this project.
- **Scraping Shopee.** It breaks easily and may be blocked.
- **Using seller photos without permission.** Use our own or openly licensed pictures.

## Where our other documents may mislead you

- **README.md** says Firebase is configured in the working copy. That was not true for the folder reviewed here.
- **VERIFICATION.md** records checks from November 27 to 29. The code was committed on December 3 and 4, so run the tests again before relying on those results.

For setup steps, see [README.md](README.md). For past test results, see [VERIFICATION.md](VERIFICATION.md).
