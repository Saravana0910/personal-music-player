# API Inspection Report (`saavn-extension-main.zip`)

## Verification scope

The Home, lyrics and radio changes were checked against the uploaded TypeScript source, including `endpoint.constant.ts`, the search and artist use cases, the playlist and song-by-ID use cases, both station calls, the fetch helper and their response models. The table distinguishes the Android implementation from the upstream contracts. The service observes Media3 sample sizes, timestamps and playback errors. The controller waits for usable recommendations before changing the queue. These are source checks. Live catalog responses and device playback have not been verified for this branch.

## Endpoint-to-Feature Mapping

| Repository Module (confirmed in ZIP tree) | Android Adapter Method (`JioSaavnProvider`) | App Feature | Status |
|---|---|---|---|
| `src/modules/search/use-cases/search-all` | `searchAll(query)` (`autocomplete.get` + `search.getResults`) | Global Search ("All") | Implemented |
| `src/modules/search/use-cases/search-songs` | `searchSongs(query, page, limit)` (`search.getResults`) | Song Search & Home Discovery Seed | Implemented |
| `src/modules/search/use-cases/search-albums` | `searchAlbums(query, page, limit)` (`search.getAlbumResults`) | Album Search | Implemented |
| `src/modules/search/use-cases/search-artists` | `searchArtists(query, page, limit)` (`search.getArtistResults`) | Artist search and preferred-artist picker | Implemented |
| `src/modules/search/use-cases/search-playlists` | `searchPlaylists(query, page, limit)` (`search.getPlaylistResults`) | Playlist Search | Implemented |
| `src/modules/songs/use-cases/get-song-by-id` | `getSongById(songId)` (`songs.getDetails`) | Track details + expired URL recovery | Implemented |
| `src/modules/albums/use-cases/get-album-by-id` | `getAlbumById(albumId)` (`content.getAlbumDetails`) | Album Detail Screen | Implemented |
| `src/modules/artists/use-cases/get-artist-by-id` | `getArtistById(artistId)` (`artist.getArtistPageDetails`) | Artist Profile Screen | Implemented |
| `src/modules/artists/use-cases/get-artist-songs` | `getArtistSongs(artistId, page)` (`artist.getArtistMoreSong`) | Artist songs and rotating Home picks | Implemented |
| `src/modules/playlists/use-cases/get-playlist-by-id` | `getPlaylistById(playlistId, page, limit)` (`playlist.getDetails`) | Playlist Detail Screen | Implemented |
| `src/modules/songs/use-cases/create-song-station` + `get-song-suggestions` | `getSongRecommendations(seedSongId, limit, language)` (`webradio.createEntityStation` + `webradio.getSong`) | Song radio and automatic refill | Both calls use Android context. Live availability unverified |
| `src/common/helpers/link.helper.ts` | `SaavnCrypto.kt` (`DES/ECB/PKCS5Padding`, `150x150`/`500x500` artwork) | Stream URL extraction & quality variants | Implemented |
| Search and playlist modules | `searchPlaylists`, `getPlaylistById`, fallback `searchSongs` | Home mixes and playlists | Derived from catalog results |
| `src/modules/songs/models/song.model.ts` | `getLyrics` via `song.getDetails` with `pids` | JioSaavn excerpts | Only if `songs[].id` matches and `more_info.lyrics_snippet` contains text |
| [LRCLIB API](https://lrclib.net/docs.txt) | `GET /api/get` | Optional plain or line-synchronized lyrics | Off by default |

## Song credits and audio information

The info sheet reuses the existing singular `song.getDetails` call with `pids` and matches `songs[].id`. The uploaded `song.model.ts` and `artist-map.model.ts` supply the catalog contract. The parser reads `more_info.artistMap` entries by name and role across `artists`, `primary_artists` and `featured_artists`. It also uses `music`, `album`, `label`, `release_date`, `copyright_text` and the song year when present. Each name is listed once per role. A primary artist with no writing credit is never inferred to be an author.

The requested quality is a catalog selection. Media3 provides format information for the selected audio track. A separate local observation totals compressed audio sample sizes and divides their bit count by the elapsed presentation time. The interval ends at the start of the last sample, so its bytes are excluded. The reading is an estimate for a short segment. Network speed, container bytes, artwork and other requests are excluded. No diagnostic requests go to a separate service.

Playback failures are classified at the service where the original HTTP status is available. The player offers a same-position retry on connection loss. Only an explicit HTTP 404 can trigger one quality reduction. A metadata refresh cannot change tiers.

## Song radio

The previous adapter forced `ctx=web6dot0` and sent a language cookie when a language was selected. The two TypeScript station use cases explicitly choose `ApiContextEnum.ANDROID`. The old UI showed the same error for every provider failure, so the exact server response on the affected phone is unknown.

| Step | Request | Fields used |
|---|---|---|
| Create station | `webradio.createEntityStation`, `ctx=android`, `entity_type=queue`, `entity_id` as a JSON array containing one URI-encoded song ID | `stationid` |
| Fetch suggestions | `webradio.getSong`, `ctx=android`, `stationid`, `k` | Station entries containing `song`, including `id`, `title` and `language` |
| Complete incomplete records | At most one `song.getDetails` request with comma-separated `pids` and the default `ctx=web6dot0` | Only matching `songs[].id` records can fill missing details |
| Optional artist mix | `artist.getArtistMoreSong` using the selected song’s primary artist ID, or `search.getResults` with the lead artist name when the ID is missing | `topSongs.songs` or search results with an exact artist credit |

The two station requests follow `fetch.helper.ts` with `_format=json`, `_marker=0` and `api_version=4`. Neither sends a language cookie. The app checks song metadata locally. For a specific language, missing or mismatched language data does not qualify. The metadata request is skipped when enough complete songs are available. The artist mix is an app fallback only for an explicit request. The UI labels it separately from station results.

An explicit request asks for up to 15 songs. Automatic refill asks for 10. The app drops duplicates, the seed and entries with no available playback variant. The previous queue survives an empty or failed lookup. Starting radio on the active track changes the surrounding Media3 items in place. Selecting another song, editing the queue or changing recommendation language cancels a pending radio selection.

## Home data and limits

The extension lists `content.getBrowseModules` and `content.getTrending` constants. It does not provide the authenticated app's Home ranking or a community feed contract. This branch uses the existing `q`, `p` and `n` playlist search contract, reads `more_info.language` and keeps language-matched covers. An untagged playlist may seed the song row only after each song passes the language check. A second request gets up to 24 tracks, keeping up to 12 distinct recommendations. Three language and mood combinations are cached for 30 minutes. A previous selection may stay visible on a refresh error for up to two hours.

Preferred artists use `search.getArtistResults`. DataStore stores up to 12 small artist summaries. Home reads one artist's `topSongs.songs` with `artist.getArtistMoreSong` and filters these by the same language. Playback, manual search and the radio queue do not depend on artist choices.

## Lyrics availability and privacy

The [upstream project removed its full-lyrics endpoint](https://github.com/sumitkolhe/jiosaavn-api/commit/a34bfea8e7fcec96964a39e91eef8d7fa61c263c). A constant for `lyrics.getLyrics` remains. Neither that constant nor a `has_lyrics` flag proves full text is available. The separate metadata request follows the extension's singular `song.getDetails` spelling. The pre-existing playback resolver still uses `songs.getDetails`.

Only if enabled, when the sheet is open and full lyrics are missing, the app queries LRCLIB with `track_name`, `artist_name`, and optional `album_name` and `duration`. One additional attempt can remove a film credit or reduce multiple artist credits on a miss with known duration. A result with mismatched artist, title or duration is rejected. If available, `syncedLyrics` supplies LRC timing. Otherwise `plainLyrics` is displayed without highlighting. A JioSaavn excerpt survives a failed lookup. There is no import feature, background library scan or persistent lyrics cache.
