# AGENTS.md

Notes for working on hn2, for people and coding agents alike. What the app does is in
[README.md](README.md); background research on Materialistic is in
[docs/research.md](docs/research.md).

## Stack

- Kotlin 2.4, AGP 9.5 (with its built-in Kotlin support), Gradle 9.6 (wrapper), JDK 17
- `compileSdk` 37.1, `targetSdk` 35, `minSdk` 26
- Jetpack Compose + Material 3 Expressive (material3 1.5) for the app UI, with dynamic color on
  Android 12+
- Jetpack Glance for the widget, WorkManager for its refreshes
- OkHttp + kotlinx.serialization for networking, coroutines throughout
- JUnit 4 for unit tests

Versions live in [gradle/libs.versions.toml](gradle/libs.versions.toml).

## Build and test

You need JDK 17 and the Android SDK with platform 37.1 (AGP downloads it if it's missing). Point Gradle at the SDK with `sdk.dir` in
`local.properties` (gitignored) or `ANDROID_HOME`.

```sh
./scripts/fetch-sherpa.sh        # once: downloads the sherpa-onnx library into app/libs/ (not in git)
./gradlew assembleFullDebug      # app/build/outputs/apk/full/debug/app-full-debug.apk
./gradlew testFullDebugUnitTest testFdroidDebugUnitTest   # unit tests, both flavors
./gradlew lintFullDebug lintFdroidDebug                   # lint, both flavors (errors fail CI)
adb install -r app/build/outputs/apk/full/debug/app-full-debug.apk
```

### Build flavors

- **`full`** (the default) is the complete app, published on GitHub as `hn2.apk`.
- **`fdroid`** leaves out sherpa-onnx, so it has no Piper or Kokoro voices, only the phone's system
  text-to-speech. sherpa-onnx ships prebuilt native libraries that F-Droid can't build from source.
  This is the build F-Droid makes (`assembleFdroidRelease`), and it builds without
  `fetch-sherpa.sh`. It's also on GitHub releases as `hn2-fdroid.apk`.

Code that uses sherpa-onnx or downloads voices lives in `app/src/full/` (`SherpaSpeechEngine`,
`VoiceDownloadWorker`). `app/src/fdroid/` has stand-ins with the same names so shared code
compiles. Shared code checks `BuildConfig.NEURAL_VOICES` to hide the voice engine choice and
downloads. Don't import `com.k2fsa` or `org.apache.commons.compress` outside `app/src/full/`.

## Project layout

All code is in the single `:app` module, under `app/src/main/java/app/hn2/`:

| Package | What's there |
|---|---|
| `Hn2App.kt` | Application class. Builds the shared OkHttp client, `HnRepository` and `HnAccount`; `Context.repository` and `Context.account` get them. |
| `data/` | `HnApi` (Firebase + Algolia), `HnRepository` (fetching, in-memory story cache, comment tree), `HnAccount` (login, votes, comments), the cancellable `fetch` helper, models and `Section`. |
| `ui/account/` | The login dialog and `signedInUser`. |
| `ui/settings/` | `SettingsActivity`, opened by the gear in the story list's top bar: who's signed in, settings rows and Log out. |
| `ui/list/` | `MainActivity` and the story list screen with section chips. |
| `ui/item/` | `ItemActivity`: the story screen with its collapsing header, the Comments/Article pager, the article WebView, the comments list, the long-press comment actions and the comment box. |
| `ui/common/`, `ui/theme/` | Shared composables (`Pill`, `ErrorMessage`, `groupedShape`) and the Material You theme. |
| `listen/` | Reading stories aloud: Readability text extraction (`ArticleText.kt`), speech engines, the Media3 `PlaybackService`, `ListenSession` (shared state) and the `MiniPlayer` bar. |
| `widget/` | The Glance widget, its stored state, refresh worker, refresh action and configuration activity. |
| `util/` | Pure helpers: formatting, comment HTML parsing, HN page parsing (`HnPages.kt`), `runSuspendCatching`. |

Unit tests mirror this layout under `app/src/test/`. Keep logic that can be tested (tree building,
row flattening, HTML parsing, formatting) out of composables so it stays testable on the JVM.

## Data sources

- Story ID lists and items come from the [HN Firebase API](https://github.com/HackerNews/API). A
  list loads the first 30 items in parallel and drops dead and deleted ones.
- Comment trees come from Algolia's `items/{id}` in one request. Algolia returns comments
  oldest-first, so `buildCommentTree` re-sorts the top level by the story's `kids`, which are in
  HN's ranked order. Nested replies stay chronological. Deleted comments with no replies are pruned.
- Logging in, voting and commenting go through news.ycombinator.com itself, since HN has no write
  API. `HnAccount` posts the login form and keeps HN's `user` cookie (not the password) in the
  `account` SharedPreferences; backup is off so the cookie stays on the device. A signed-in story
  page carries a vote `auth` token for every item on it and the `hmac` for its comment form. A
  comment fetches its `hmac` from the parent's own `item?id=` page when it's sent, so it's never
  stale. Don't use `reply?id=`: its bare header has no profile link, so it looks signed out. HN
  answers a successful action with a redirect and a failure with a short text page, which becomes
  the error message. The app logs out only when HN rejects the cookie by clearing it
  (`Set-Cookie: user=;`), not because a page lacks the `id='me'` profile link.
- Algolia lists new comments after a few minutes, so a comment you post is added to the tree
  locally (`withReply`) with a negative stand-in id. It can't be voted on or replied to until a
  reload picks up the real one.

## Conventions and gotchas

- **The widget's look is final.** Don't change its layout, colors or text sizes without being asked.
  Its layout follows the designer's "B · Glass + mono meta line" mockup: a header with an orange
  Y badge (`ic_hn_badge`) and "/ TOP", bold two-line titles and a monospaced meta line of an up
  arrow and points, a comment bubble and count, and the site, with no ranks or dividers. Points
  of stories with `HotScore` or more are HN orange. The Transparent theme is dark glass with a
  hairline edge (`drawable/widget_glass.xml`, since Glance can't draw borders). Themes, text sizes and spacings
  live in `widget/WidgetState.kt`, separate from the app theme, and the widget settings screen
  picks one of each. Its preview (`WidgetPreview`) redraws the widget in Compose, so keep the
  two in step.
- **The widget's monospaced text is drawn as images.** Widgets can only use the phone's fonts, and
  a custom system font can replace even `monospace`, so the header and refresh time are drawn
  with the bundled JetBrains Mono (`res/font/`, OFL licenses in `licenses/`) by `MonoText` into
  bitmaps. All of a widget's bitmaps travel in one update with a size limit (about 1 MB), so
  don't draw per-story text as images; keep new images small.
- **Widget titles are plain TextViews** (`widget_story_title.xml`, embedded with `AndroidRemoteViews`). On a test phone the home screen
  drew all widget TextView text in the system font, ignoring `android:fontFamily` (bundled fonts
  included), and that font has no bold, so Glance's `FontWeight.Bold` and `textStyle="bold"`
  did nothing. Titles are bolded with the `FAKE_BOLD_TEXT_FLAG` paint flag instead (`storyText`).
- **The meta line is a Glance `Row` of tinted icon images and Glance `Text`** in the phone's
  monospace font, because widget text can't hold image spans. Embedded TextViews don't work there:
  in a Row, nothing after the first `AndroidRemoteViews` drew.
- **Put a story's tap on a `Row`, never on its `Column`.** Glance wraps a clickable view in a box
  and stretches it to fill that box, and a stretched Column drew only its first child (the title).
  Glance modifiers also apply in order, so `padding(...).size(...)` shrinks an image; put a
  `Spacer` before it instead.
- **The refresh icon spins while the widget loads.** A widget can only animate a few built-in views;
  the spinner is an indeterminate `ProgressBar` whose drawable is the refresh icon
  (`widget_refresh_spinner.xml`, `_light` for the Light theme; their tint matches the theme's text).
- **Widget taps use `ItemActivity.widgetIntent`, not Glance action parameters.** Glance keys a
  tap's intent by row, so after a refresh Android matched a new tap to the task an old tap started
  and showed the old story. The intent carries the story's URL as data to stay distinct, and
  `CLEAR_TOP` replaces a story screen that's already open.
- **Never put the article WebView inside another scroll container.** It is `match_parent` and
  scrolls itself. Materialistic wrapped a `wrap_content` WebView in a `NestedScrollView`, which
  cut off long pages; that is the bug this app exists to fix.
- **A WebView's page can die without the app.** `onRenderProcessGone` must return true or Android
  kills the app too. That WebView can't be reused, so the story screen drops it and offers a retry.
- **Swiping off the article is custom.** A WebView eats every touch, so the pager has user scrolling
  turned off on the article page, and `Modifier.swipeFromArticle` (`ui/item/ArticleSwipe.kt`)
  watches drags first and drives the pager. It takes over only quick sideways swipes, or slow ones
  across most of the screen. Smaller and slower drags stay with the page, because a WebView can't
  say when a code block or table inside it scrolls sideways. Pages that scroll sideways as a whole
  keep the gesture.
- **`http://` stories load over `https://` first** (`HttpsFirst` in `ui/item/ArticleWebView.kt`), and
  over `http://` only if that fails or shows nothing within 5 seconds. Cleartext traffic is allowed
  in the manifest for this alone; everything else must use `https://`.
- **The article WebView blocks ad hosts.** `shouldInterceptRequest` answers requests (never the page
  itself) to EasyList's plain `||host^` domains, bundled in `assets/adhosts.txt`, plus the trackers
  in `util/AdBlock.kt`. Builds use only the committed list, so a tag always builds the same APK
  (F-Droid's reproducible builds need that). A weekly workflow (`adhosts.yml`) runs
  `scripts/update-adhosts.sh` and commits the list when it changes; run it by hand before a release
  for a fresher list.
  EasyList's path, option, exception and element-hiding rules are skipped; they need a filter engine.
- **Listening is one pipeline for every engine.** The story screen extracts the text (Mozilla's
  `assets/readability.js`, run on the loaded WebView; Apache-2.0, license in `licenses/`), splits it with
  `speechChunks` and hands a `ListenRequest` to `ListenSession`. The `MiniPlayer` connects a
  `MediaController`, which starts `PlaybackService`; the service turns chunks into WAV files a few ahead of
  playback and plays them with ExoPlayer, so background play, the notification and skipping work the
  same for every `SpeechEngine`. WAVs live in `cacheDir/listen`, named by a hash of voice and text so
  replays reuse them; the app deletes ones unused for 3 days at startup (`AudioCache`).
- **Piper and Kokoro run on the phone through sherpa-onnx**, pinned to **1.13.8**: 2.0 removed
  espeak-ng, which the published Piper voices still need. `scripts/fetch-sherpa.sh` downloads its AAR
  into the gitignored `app/libs/` (CI runs it before building). Only `arm64-v8a` is packaged, with the
  C/C++ API libraries left out and native libraries compressed, which keeps the APK about 12 MB larger
  instead of 70. Voices (`VoiceModel`) are downloaded from sherpa-onnx's `tts-models` release by
  `VoiceDownloadWorker` into `files/voices/`; a `.installed` file marks a finished unpack. Kokoro is the
  full-precision model (int8 runs about half as fast on ARM and sounds metallic) and is boosted 6 dB
  because it's quiet. **Raise `KOKORO_AUDIO_VERSION` whenever its processing changes**: it's part of
  the cache key, or stories already listened to replay the old sound.
- **Use `runSuspendCatching`, not `runCatching`, in coroutines.** Plain `runCatching` reports a
  cancelled job as an error.
- **`ItemActivity` handles its own configuration changes** so rotating doesn't reload the article.
- **Comment rows are flat.** `flattenComments` turns the tree into `CommentRow`s with depth, collapse
  state, which thread lines continue (`linesContinue`) and whether the row ends its thread.
  The comments page only draws rows.
- Write plain, explicit Kotlin. Prefer small focused files and comments that explain why, not what.

## CI and releases

[.github/workflows/android.yml](.github/workflows/android.yml) runs on every push to `main`, on pull
requests and by hand. It builds the debug APK, runs lint (`lintFullDebug lintFdroidDebug`; errors
fail the build, warnings don't) and the unit tests, and uploads the APK as a workflow artifact.

A push to `main` is a release when `versionName` in `app/build.gradle.kts` has no `v<versionName>`
tag yet. Pushes that only change docs (`*.md`, `docs/`, `fastlane/`) don't build at all. CI builds
both flavors' release APKs and signs them with the release key. `scripts/smoke-test.sh` then installs
each on an emulator, opens the story list and a story, and fails the run if the app crashes, so a
broken release build is never published. A manual run (Actions → Android → Run workflow) builds and
smoke-tests the release APKs without publishing. If the smoke test passes, CI publishes a GitHub release
`v<versionName>`, marked as the repo's latest, with `hn2.apk` (full), `hn2-fdroid.apk` (fdroid)
and `hn2-debug.apk` (a full debug build, labeled as such). The newest release build is always at:

https://github.com/ndom91/android-hn/releases/latest/download/hn2.apk

The README links there, so keep the asset name. Releases must be full releases, not pre-releases:
GitHub's `/releases/latest` skips pre-releases.

**To cut a release**, in one commit:

1. Raise `versionName` (tags are `v<versionName>`).
2. Raise `versionCode` by at least 1.
3. Add `fastlane/metadata/android/en-US/changelogs/<versionCode>.txt` (500 characters max).

- **`versionCode` and `versionName` are static literals.** F-Droid's update checker reads them from
  source at each tag, so CI must never compute or rewrite them.
- **Keep `fastlane/metadata/android/en-US/` in sync with the README.** It's the F-Droid listing:
  title, short and full description (from the README intro, features and privacy sections), icon
  (rendered from `docs/icon.svg`) and screenshots (copies of `docs/screenshots/`).
- **Crop the top 100 px off new phone screenshots** before adding them to `docs/screenshots/`
  (`magick in.jpg -crop 909x1900+0+100 +repage -quality 90 out.jpg` for a 909×2000 one). The
  phone hides the status bar in screenshots but leaves its empty space. Copy the result over the
  matching `fastlane/.../phoneScreenshots/` file too.
- **`assembleRelease` works without any signing secrets.** It then builds unsigned APKs
  (`app-fdroid-release-unsigned.apk` is what F-Droid builds and signs with its own key). The release
  key is used only when all four values are set, as env vars or in `local.properties`:

  | Env var | `local.properties` | GitHub secret |
  |---|---|---|
  | `HN2_RELEASE_KEYSTORE` (path) | `hn2.release.storeFile` | `RELEASE_KEYSTORE_BASE64` (base64 of the keystore) |
  | `HN2_RELEASE_STORE_PASSWORD` | `hn2.release.storePassword` | `RELEASE_STORE_PASSWORD` |
  | `HN2_RELEASE_KEY_ALIAS` | `hn2.release.keyAlias` | `RELEASE_KEY_ALIAS` |
  | `HN2_RELEASE_KEY_PASSWORD` | `hn2.release.keyPassword` | `RELEASE_KEY_PASSWORD` |

  Never commit a keystore or its passwords. The release step fails if a secret is missing rather
  than publish an unsigned APK.
- **Debug builds are `app.hn2.debug`**, labeled "hn2 debug" (`app/src/debug/res`), so they install
  next to the release build. CI signs them with a fixed debug keystore from the
  `DEBUG_KEYSTORE_BASE64` secret, passed to Gradle through `HN2_DEBUG_KEYSTORE`, so each debug build
  installs over the last. A CI step fails the run if the debug APK's signing certificate doesn't
  match the expected SHA-256.
- **Keep builds reproducible.** Nothing may embed timestamps, machine paths or CI-only values: the
  commit shown in Settings comes from `git rev-parse`, not from CI env vars.
- **R8 runs on release builds.** sherpa-onnx and Room (WorkManager's database) need the keep rules in `app/proguard-rules.pro`
  (both find classes by name). The CI smoke test only catches crashes on startup and on opening a
  story; check a release build on a device after adding libraries that use reflection or JNI.
- **Dependabot** (`.github/dependabot.yml`) opens a weekly PR for Gradle updates and one for GitHub
  Actions. Dependabot PRs don't get the repo's secrets, so their debug APKs aren't signed with the
  fixed key; that's expected.
- **F-Droid submission is pending.** The first merge request (fdroiddata!59914) was closed because
  F-Droid only accepts projects at least 3 months old. **Resubmit on or after 2027-02-27.** Reuse
  its `metadata/app.hn2.yml`, but point `Builds`, `CurrentVersion` and `CurrentVersionCode` at the
  latest release (full commit hash of its tag). Use 0.2.4 or later: older APKs carry the Google
  Play dependency metadata that F-Droid's `check apk` job rejects. The file must end with a newline.

## Workflow

- Commit straight to `main`; there's no PR process for this repo.
- Run `./gradlew assembleDebug lintFullDebug lintFdroidDebug testFullDebugUnitTest testFdroidDebugUnitTest` before pushing.
- There's no instrumented or screenshot test suite yet. UI changes need checking on a device.
