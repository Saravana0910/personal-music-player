# Personal Music Player (Android / Kotlin / Jetpack Compose / Media3)

A lightweight, personal-use AMOLED dark + mint-accent Android music player powered directly by an isolated `JioSaavnProvider` adapter inspired by `saavn-extension-main.zip` — no Cloudflare Worker or external backend required.

## Tech Stack
- **Language / UI:** Kotlin 2.1.0, Jetpack Compose (BOM `2024.12.01`), Material 3
- **Playback:** AndroidX Media3 `1.5.1` (`ExoPlayer`, `MediaSessionService`, `OkHttpDataSource`)
- **Networking / Parsing:** OkHttp `4.12.0`, Kotlinx Serialization JSON `1.7.3` (tolerant `JsonObject` parsing)
- **Images:** Coil `2.7.0` (18% RAM cap, 50 MB disk cache, `150x150` list / `500x500` Now Playing sizes)
- **Persistence:** Room `2.6.1` (favorites, listening history, search history), Preferences DataStore `1.1.1` (Recommended Song Language, autoplay, audio quality, shuffle, repeat, AMOLED pure black)
- **SDK:** `minSdk = 26`, `compileSdk = 35`, `targetSdk = 35`, Gradle `8.9`, JDK `17`

## Feature Status
- **Implemented:** AMOLED Home/Now Playing/Settings/Search/Library/Detail UI, Media3 background playback & lock-screen/Bluetooth controls, notification permission request (Android 13+), queue management (play next, add, reorder, remove, clear), autoplay radio refill with dedup & non-blocking failure handling, stream bitrate fallback (`320 → 160 → 96 → 48 → 12 kbps`) + one-shot URL refresh, Recommended Song Language preference (DataStore, live Home refresh, metadata-based filtering, manual search unrestricted), Room Favorites/History/Recent Searches, unit tests (JVM + MockWebServer), GitHub Actions APK build workflow.
- **Partial:** Home Discovery uses language-seeded search queries + verified metadata filtering because `saavn-extension-main.zip` contains no charts/trending module.
- **Blocked (honest fallback):** Lyrics — `saavn-extension-main.zip` contains no lyrics module/endpoint. `LyricsBottomSheet` supports plain and timestamp-synced lyrics whenever `MusicProvider.getLyrics()` returns real data, and shows an honest unavailable notice otherwise.
- **Not tested in generator environment:** Gradle compilation, unit test execution, live `jiosaavn.com` network calls, and physical-device playback verification must be run via GitHub Actions and on your Android phone.

## Build APK via GitHub Actions (No Local Android Studio Needed)
1. Push this project (including `.github/workflows/build.yml`) to a GitHub repository.
2. Open the **Actions** tab → select **Build Android APK** (triggers automatically on push to `main`/`master` or manually via **Run workflow**).
3. Once green, download the **`personal-music-player-debug-apk`** artifact (unzip to get `app-debug.apk`).
4. Install on your Android phone (enable *Install unknown apps* for your browser/Files app).

*(Note: No binary `gradle-wrapper.jar` is committed; `.github/workflows/build.yml` provisions Gradle 8.9 cleanly via `gradle/actions/setup-gradle@v4`.)*

## Physical Phone Performance Testing Checklist
Run on your OnePlus device after installing `app-debug.apk` (with USB/wireless ADB):
1. **Cold RAM usage:** `adb shell am force-stop com.personal.saavnplayer.debug && adb shell am start -n com.personal.saavnplayer.debug/com.personal.saavnplayer.MainActivity`, wait 5s, check `adb shell dumpsys meminfo com.personal.saavnplayer.debug`.
2. **Active streaming RAM:** Play a track for 5 minutes across Home → Search → Library → Now Playing → Lyrics → Queue, then re-run `dumpsys meminfo` and inspect `TOTAL PSS`, `Graphics`, and `Native Heap` for leaks.
3. **Background / Lock-screen playback:** Lock screen for 15 minutes with Bluetooth headphones connected; confirm no stutter, working pause/skip buttons, and single `MediaSessionService` notification.
4. **Autoplay resilience:** Enable Airplane Mode near the end of the queue; verify playback finishes the buffered queue without crashing when recommendation fetching fails.
5. **Battery usage:** Check **Settings → Battery → App usage** after a 30-minute screen-off session.

## Troubleshooting
- **GitHub Actions fails with `UnknownHost` or missing SDK:** Re-run the workflow; ensure `sdkmanager` accepted licenses in `.github/workflows/build.yml`.
- **Songs play silently or return HTTP 403/404:** Upstream JioSaavn endpoints/headers can change. Inspect `JioSaavnEndpoints.kt`, `SaavnCrypto.kt`, and `JioSaavnMapper.kt` against your local `saavn-extension-main.zip`.
- **No recommendations for a chosen language:** That happens cleanly when upstream omits or mismatches `language` metadata on returned tracks. Manual search still finds songs in every language.
- **Hidden `.github/` folder missing after push:** Always push via `git` (e.g., from Termux) rather than GitHub's drag-and-drop web uploader.
