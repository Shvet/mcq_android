# MCQ Android app

Kotlin + Jetpack Compose reader for chapter-wise study PDFs (NEET-AIPMT style), backed by the
Laravel admin panel in [Shvet/mcq](https://github.com/Shvet/mcq).

## Features

- Splash screen with the brand badge, lab illustration and app title
- Single scrolling **home screen**: gradient header with greeting and logo, quick actions
  (PDF Notes, MCQ Tests, Continue reading, Bookmarks), a continue-reading card, then the
  sections built in the admin panel's *Home Screen Sections* for this app's package
  (`GET /api/home?package_name=…`) as horizontal cards, grid tiles, list rows or a banner slider,
  each with *See all*. Apps with no sections show their PDF and MCQ categories instead.
- PDF Notes list (index numbers) and MCQ Tests list behind the quick actions, plus a 320x50 ad on home
- Navigation drawer: Home, Pdf BookMark (with count badge), Share App, Rate Us, Feedback (mail)
- Chapter lists (any depth the backend provides) with a per-category label such as "Chapter-wise"
- PDF viewer
  - Questions / Answers section tabs (each section is its own PDF)
  - Page counter (tap to jump to a page), pinch to zoom
  - Night mode, full-text search (PdfBox-Android), bookmarks
  - Draw mode with eraser, stroke size, colour, opacity, undo / redo
  - Screenshot of the page with drawings, shared through the system share sheet
  - PDFs are cached on the device after the first download
- Bookmarks screen with delete
- MCQ tests (home screen's **MCQ Test** tab), from the admin panel's MCQ section
  - Same category → sub category → sub sub category tree as the PDFs; every leaf is a test
  - Questions and answers can be text, images (tap to zoom) or both; 4 or 5 answers
  - Timer starts when the student taps *Start test*; pause/resume, auto-pause when the app is left
  - Question grid to jump around, finish confirmation with the un-attempted count
  - Result screen: score ring, right / wrong / un-attempted counts, time taken, accuracy,
    answer review with filters and the admin's note for the right answer
  - *Share result* sends the score card as a screenshot
- **Ask AI** (home card, shown once the admin panel has an AI subject for this app)
  - Sign in / create account (backend JWT, refreshed automatically)
  - Pick a subject; *Get a question* asks the backend, which sends the subject's admin prompt to the
    AI model and returns a question with its answer (answer hidden until tapped). Users can also type
    their own question.
  - Free questions (admin Settings) first, then credits; balance shown on every AI screen
  - *Buy credits*: credit packs entered in admin (Google Play product IDs) are loaded at runtime and
    bought with Google Play Billing; the backend verifies each purchase, adds credits once and
    consumes it. Paid but unconfirmed purchases are retried when the screen opens.
- "Show Your Support" rate dialog on exit
- AdMob banners and interstitials (every N PDF opens), Google test IDs by default

Titles, dialog texts, feedback email, share text, ad unit IDs and the ads switch come from the
admin panel's **App Settings** (matched by the app's `applicationId`), with built-in fallbacks.

## Configuration

| What | Where |
| --- | --- |
| Backend URL | `-Pmcq.baseUrl=https://your-domain/` or edit `BASE_URL` in `app/build.gradle.kts` (default `http://10.0.2.2:8000/`, the host machine from the emulator) |
| Package name used for content | `applicationId` in `app/build.gradle.kts` — must match the categories' *Package Name* and the App Settings entry in the admin panel |
| AdMob app ID | `-Pmcq.admobAppId=ca-app-pub-…~…` (defaults to Google's test app ID) |
| AdMob unit IDs | Admin panel → App Settings (empty = Google test ads) |
| AI subjects and prompts | Admin panel → Ask AI → AI Subjects |
| Credit packs (Play product IDs) | Admin panel → Ask AI → Credit Packages; create the same IDs in Play Console as one-time (consumable) in-app products |

The backend serves files from the project root, so `BASE_URL` is the URL where `index.php` lives.

## Build

Requires JDK 17 and the Android SDK (API 35).

```sh
./gradlew assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest
```

## Project layout

```
app/src/main/java/com/onegoal/mcq/
  data/remote   Retrofit API + DTOs for the Laravel endpoints
  data/local    Room database for bookmarks
  data/prefs    DataStore: last read position, cached app settings, night mode
  data/pdf      PDF download cache
  data/quiz     In-memory hand-off of finished test results to the result screen
  ui/…          Compose screens (splash, home, list, bookmarks, pdf, quiz) and shared components
  ads           AdMob helpers
```
