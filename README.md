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
- Home shows playlist covers, mood filters, song recommendations, selected artist profiles, one rotating artist song row and recent plays. The mini-player stays above navigation while a track is loaded.
- JioSaavn supplies an excerpt on some tracks. Optional LRCLIB lookups can supply synchronized or plain lyrics. Availability varies by recording.

## Personalize Home

In **Settings → Recommendations**, choose **Recommended Song Language** and **Preferred artists**. Search by name, tap results to add them, tap selected chips to remove them and choose **Save**. Up to 12 artists are stored on the phone. Home also has shortcuts to both settings. Search and listening history stay independent of these filters.

**For you**, **Love songs**, **Melodies**, **Party** and **Chill** use real catalog searches. Tapping a playlist or an artist opens details. Tapping a song starts playback. **View all** opens a grid of the loaded entries. The refresh button cycles the playlist seed and the featured artist. To keep network usage low, Home requests songs for one selected artist per refresh. No official personalized feed or community membership is assumed.

## Lyrics

Open **Now Playing → Lyrics**. By default only JioSaavn is contacted. The app clearly labels short excerpts. To look for full lyrics, enable **Settings → Lyrics → LRCLIB lookup**. When the lyrics sheet is open and JioSaavn lacks full lyrics, the app sends title, artist, and available album and duration to [LRCLIB](https://lrclib.net/docs). No listening history, account details, audio or playback URLs are sent. The latest result is kept in memory. A track change replaces it. Valid LRC timestamps drive highlighting. An unmatched or instrumental track may have no lyrics.

## Signed release from GitHub Actions

1. Open [Build Signed Release APK](https://github.com/Saravana0910/personal-music-player/actions/workflows/build.yml).
2. Select **Run workflow**, choose the branch containing these changes and run it. The workflow uses the repository's existing signing secrets. Only pushes to main start it automatically.
3. Download the **personal-music-player-release** artifact from the successful run. Extract the ZIP and open the signed APK on your phone.
4. Install over the previous copy signed with the same key to keep your settings and library. Android may ask you to allow installation from the file manager.

The release workflow runs `assembleRelease`. It does not run JVM tests. On a configured Android SDK, JDK 17 and Gradle 8.9 environment the test command is `gradle :app:testDebugUnitTest`. The catalog and lyrics tests use local mock responses. Check a real device for song availability, playback, gesture navigation, memory and battery usage.

## Physical Phone Performance Testing Checklist
Run on your OnePlus device after installing the signed release (with USB/wireless ADB):
1. **Cold RAM usage:** `adb shell am force-stop com.personal.saavnplayer && adb shell am start -n com.personal.saavnplayer/com.personal.saavnplayer.MainActivity`, wait 5s, check `adb shell dumpsys meminfo com.personal.saavnplayer`.
2. **Active streaming RAM:** Play a track for 5 minutes across Home → Search → Library → Now Playing → Lyrics → Queue, then re-run `dumpsys meminfo` and inspect `TOTAL PSS`, `Graphics`, and `Native Heap` for leaks.
3. **Background / Lock-screen playback:** Lock screen for 15 minutes with Bluetooth headphones connected; confirm no stutter, working pause/skip buttons, and single `MediaSessionService` notification.
4. **Autoplay resilience:** Enable Airplane Mode near the end of the queue; verify playback finishes the buffered queue without crashing when recommendation fetching fails.
5. **Battery usage:** Check **Settings → Battery → App usage** after a 30-minute screen-off session.

## Troubleshooting
- **GitHub Actions fails with `UnknownHost` or missing SDK:** Re-run the workflow; ensure `sdkmanager` accepted licenses in `.github/workflows/build.yml`.
- **Songs play silently or return HTTP 403/404:** Upstream JioSaavn endpoints/headers can change. Inspect `JioSaavnEndpoints.kt`, `SaavnCrypto.kt`, and `JioSaavnMapper.kt` against your local `saavn-extension-main.zip`.
- **No recommendations for a chosen language:** That happens cleanly when upstream omits or mismatches `language` metadata on returned tracks. Manual search still finds songs in every language.
- **Hidden `.github/` folder missing after push:** Always push via `git` (e.g., from Termux) rather than GitHub's drag-and-drop web uploader.
