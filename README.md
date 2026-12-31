# Personal Music Player (Android / Kotlin / Jetpack Compose / Media3)

A lightweight, personal-use AMOLED dark + mint-accent Android music player powered directly by an isolated `JioSaavnProvider` adapter inspired by `saavn-extension-main.zip` — no Cloudflare Worker or external backend required.

## Tech Stack
- **Language / UI:** Kotlin 2.1.0, Jetpack Compose (BOM `2024.12.01`), Material 3
- **Playback:** AndroidX Media3 `1.5.1` (`ExoPlayer`, `MediaSessionService`, `OkHttpDataSource`)
- **Networking / Parsing:** OkHttp `4.12.0`, Kotlinx Serialization JSON `1.7.3` (tolerant `JsonObject` parsing)
- **Images:** Coil `2.7.0` (4 MiB decoded artwork cache, 50 MiB disk cache, up to 500 × 500 source artwork)
- **Persistence:** Room `2.6.1` (favorites, listening history, search history), Preferences DataStore `1.1.1` (Recommended Song Language, autoplay, audio quality, shuffle, repeat, AMOLED pure black)
- **SDK:** `minSdk = 26`, `compileSdk = 35`, `targetSdk = 35`, Gradle `8.9`, JDK `17`

## Feature Status
- **Implemented:** AMOLED Home/Now Playing/Settings/Search/Library/Detail UI, Media3 background playback & lock-screen/Bluetooth controls, notification permission request (Android 13+), queue management (play next, add, reorder, remove, clear), autoplay radio refill with dedup & non-blocking failure handling, one-step quality fallback for HTTP 404, same-quality link refresh, playback retry and song credits with stream diagnostics, Recommended Song Language preference (DataStore, live Home refresh, metadata-based filtering, manual search unrestricted), Room Favorites/History/Recent Searches, unit tests (JVM + MockWebServer), GitHub Actions APK build workflow.
- Home shows playlist covers, mood filters, song recommendations, selected artist profiles, one rotating artist song row and recent plays. The mini-player stays above navigation while a track is loaded.
- JioSaavn supplies an excerpt on some tracks. Optional LRCLIB lookups can supply synchronized or plain lyrics. Availability varies by recording.

## Personalize Home

In **Settings → Recommendations**, choose **Recommended Song Language** and **Preferred artists**. Search by name, tap results to add them, tap selected chips to remove them and choose **Save**. Up to 12 artists are stored on the phone. Home also has shortcuts to both settings. Search and listening history stay independent of these filters.

**For you**, **Love songs**, **Melodies**, **Party** and **Chill** use real catalog searches. Tapping a playlist or an artist opens details. Tapping a different song starts playback. Tapping the current song opens Now Playing without replacing the queue. **View all** opens a grid of the loaded entries. The refresh button cycles the playlist seed and the featured artist. To keep network usage low, Home requests songs for one selected artist per refresh. No official personalized feed or community membership is assumed.

## Playback and resume

- **Settings → Playback → Preload next track** is off by default. When enabled, the existing Media3 player targets four seconds of the next queued track while playing. The player uses its own playback order, including shuffle. Pausing, Repeat One, switching the option off or reaching the last item disables the extra preload. Media3 may still buffer across a transition during normal playback. The target is approximate and can consume additional data. There is no second player, offline audio file or background download service.
- Tapping the title or artwork in Now Playing leaves playback unchanged. Picking the active row in Queue closes the sheet. Select another row to start it. **Play all** replaces the queue. **Start song radio** waits for recommendations before replacing it.
- The app saves a song ID, position and duration when the track changes, on pause, on seek, when leaving the app and approximately every 10 seconds during playback. A cold launch reads the matching Room history row and restores that one song paused. Press Play to continue. A running background session continues uninterrupted. The first position is recorded after playing with this version.
- An abrupt process kill can lose progress since the last completed write. Completed songs reopen at the start. **Clear queue** erases the saved position. Removing listening history can also make the matching track unavailable for restoration. Offline playback and full queue restoration after process death are outside this feature.
- Radio keeps up to 40 automatically added items. As more arrive in normal order, older radio items before the current track can drop out. Manually queued or repositioned items are protected. During shuffle or repeat, automatic additions pause at the limit to preserve order. This does not limit the length of your own playlists.

## Song and stream information

Open **Now Playing → ⋮ → Song & stream info**. The title, artist and available playback details appear immediately. The sheet requests album information, credited writers, composers, vocalists, label and release details from JioSaavn on demand. The last successful credit lookup is held in memory. A missing writer credit stays blank and a network error leaves the existing information visible.

| Reading | Meaning |
|---|---|
| Requested quality | The quality selected for the current item. The badge uses this label even before the stream opens. |
| Measured bitrate | Approximate compressed audio rate over one continuous window of about eight seconds. Buffering can supply that window before eight seconds of playback have elapsed. This is a sample, and the rest of a variable-rate track can differ. |
| Reported average and peak | Values from the selected Media3 format when present. Unknown values are never filled with the quality label. |
| Codec, audio type, container, sample rate and channels | Input format information supplied by Media3. This describes the stream before phone or Bluetooth output processing. |

Media3 passes each sample through normally. The monitor uses encoded sample lengths and audio timestamps, without copying payloads, downloading a second stream or timing network transfers. A seek during an incomplete window starts the window over. The reading may be unavailable for short clips, multiple audio tracks or missing timestamps. At most three readings stay in memory so preloading another stream cannot replace the displayed reading.

## Connection loss

If playback runs out of buffered audio after a disconnect, reconnect and press **Retry** or **Play**. Both keep the current quality and saved position. Timeouts, service overload, unknown errors and network failures skip quality fallback. A confirmed HTTP 404 can cause one automatic step down. A fresh link, when available, must match the current quality. The app waits for your retry after a connection error.

The **Lyrics**, **Quality** and **Queue** actions stay at the bottom of Now Playing with a minimum touch height of 56 dp. The artwork fits the space above the controls. Short screens allow the middle area to scroll.

## Start song radio

Open a song’s menu and choose **Start song radio**. You can cancel while the app looks up similar songs on JioSaavn. This works even if automatic queue refill is off.

- **Song radio** means JioSaavn returned station recommendations. Tap **Queue** to see up to 15 upcoming songs.
- **Artist mix** means the station returned no usable matches or failed and the app found songs by the selected artist on JioSaavn. Both paths respect **Recommended Song Language** and skip duplicates and the selected song.
- If the selected song is already playing or paused in Media3, it keeps its position and play state. A successful request replaces the rest of the queue. Selecting a different song starts it after the recommendations arrive.
- If the lookup fails, the app leaves the queue alone. A connection error or rate limit stops the request without an artist lookup. Automatic refill uses station suggestions only.

## Memory and artwork

The catalog image helper offers 50, 150 and 500 pixel squares. Covers use the best available URL. Small rows use density-aware decoding. Higher-quality artwork can cost additional network data. The 4 MiB limit covers Coil's decoded cache only. Visible images, Media3, the Android runtime, graphics buffers and other allocations also use memory.

The app binds to the player on demand. The seek bar timer only runs while its UI is visible and the track is playing. The audio buffer targets 20–30 seconds and 2 MiB, with loading decisions every 64 KiB for progressive audio. These are targets. Unstable networks may rebuffer sooner than with the older 50-second buffer.

## Lyrics

Open **Now Playing → Lyrics**. By default only JioSaavn is contacted. The app clearly labels short excerpts. To look for full lyrics, enable **Settings → Lyrics → LRCLIB lookup**. When the lyrics sheet is open and JioSaavn lacks full lyrics, the app sends title, artist, and available album and duration to [LRCLIB](https://lrclib.net/docs). No listening history, account details, audio or playback URLs are sent. The latest result is kept in memory. A track change replaces it. Valid LRC timestamps drive highlighting. An unmatched or instrumental track may have no lyrics.

## Signed release from GitHub Actions

1. Open [Build Signed Release APK](https://github.com/Saravana0910/personal-music-player/actions/workflows/build.yml).
2. Select **Run workflow**, choose **stream-info-network-fix** and run it. The workflow uses the repository's existing signing secrets. Only pushes to main start it automatically.
3. Download the **personal-music-player-release** artifact from the successful run. Extract the ZIP and open the signed APK on your phone.
4. Install over the previous copy signed with the same key to keep your settings and library. Android may ask you to allow installation from the file manager.

The release workflow runs `assembleRelease`. It does not run JVM tests. On a configured Android SDK, JDK 17 and Gradle 8.9 environment the test command is `gradle :app:testDebugUnitTest`. The catalog, radio request and lyrics tests use local mock responses. SongRadioTest also covers the artist fallback, filtering, cancellation and the queue limit. Check a real device for song availability, playback, gesture navigation, memory and battery usage.

## Check the signed build on a phone

1. Play a song for a minute. Tap the title, cover and blank spaces in Now Playing. The elapsed time should continue forward. Tap the active song in Home, Search, Library and Queue. Confirm that the queue and time remain unchanged.
2. Pause at a recognizable time, wait for the position to save, swipe away the app and reopen it. Verify the paused mini-player and time. Repeat after a cold process restart. Check that clearing the queue prevents restoration.
3. Test preload off and on with at least two queued songs. Repeat with shuffle, Repeat One, Play next and a reordered queue. Check normal transitions, lock-screen controls and Bluetooth on both Wi-Fi and mobile data.
4. With USB debugging and Android platform tools, run **adb shell dumpsys meminfo com.personal.saavnplayer**. Record **TOTAL PSS**, Java heap, native heap and graphics at idle, during playback, with the screen locked, and after clearing the queue.
5. Repeat the same Home → Search → Now Playing → Queue → Home sequence 10 times with the same songs. Return to the same screen, wait 30 seconds and take another reading. Compare several rounds under the same conditions with preloading off, then on. Use the same measurement on both builds. A stable plateau and persistent growth are different signals. Investigate persistent growth with a heap dump from a debuggable build before calling it a leak.

See [Android memory diagnostics](https://developer.android.com/tools/dumpsys#meminfo) and [heap dumps](https://developer.android.com/studio/profile/capture-heap-dump).

## Check stream information and recovery on a phone

1. Open the info sheet while playing. Check the requested quality, sample rate, channels and measured bitrate after eight seconds of audio have loaded. A sample can differ from the selected tier.
2. Change quality, skip a track and test again with preloading enabled. Check the displayed song, credits and measurements after each transition.
3. Turn off both Wi-Fi and mobile data during playback. Wait for the buffer to run out. Confirm that the original quality stays selected and **Lyrics** remains accessible. Reconnect and tap **Retry**. Check that the same song continues at the interruption point.
4. Check the footer in portrait and landscape with a larger system font and a visible error. Try opening and closing Lyrics, Queue and the info sheet.

## Check radio on a phone

1. Start a song in the middle of a playlist. Pause around one minute in, start radio and open **Queue**. The time and pause state should stay the same. The message identifies the source and count.
2. Press Play and try again while playing. With shuffle and repeat off, **Next** should play the first recommendation. Check the language of upcoming tracks.
3. Start radio again and tap **Cancel** or choose a different track immediately. A late response should leave the newer selection alone.
4. With playback paused, disconnect from the network and start radio. Check for a connection message and confirm the queue and position stay intact. Reconnect and retry.

## Troubleshooting
- **GitHub Actions fails with `UnknownHost` or missing SDK:** Re-run the workflow; ensure `sdkmanager` accepted licenses in `.github/workflows/build.yml`.
- **Songs play silently or return HTTP 403/404:** Upstream JioSaavn endpoints/headers can change. Inspect `JioSaavnEndpoints.kt`, `SaavnCrypto.kt`, and `JioSaavnMapper.kt` against your local `saavn-extension-main.zip`.
- **No recommendations for a chosen language:** That happens cleanly when upstream omits or mismatches `language` metadata on returned tracks. Manual search still finds songs in every language.
- **Hidden `.github/` folder missing after push:** Always push via `git` (e.g., from Termux) rather than GitHub's drag-and-drop web uploader.
