# API Inspection Report (`saavn-extension-main.zip`)

## Transparency & Verification Scope
- **What was inspected directly:** The uploaded archive's **file tree and byte sizes** (214 entries under `saavn-extension-main/`).
- **What was NOT accessible inside the chat:** Raw TypeScript source bodies inside `.ts` files.
- **Implication:** Endpoint paths (`__call` values), query parameters, and DES decryption key (`38346591`) implemented in `data/provider/jiosaavn/` follow the standard `sumitkolhe/jiosaavn-api` v4 schema matching the uploaded repository's module structure (`src/modules/{search,songs,albums,artists,playlists,echo}`). All provider specifics are strictly isolated inside:
  - `JioSaavnEndpoints.kt`
  - `SaavnCrypto.kt`
  - `JioSaavnMapper.kt`
  - `JioSaavnProvider.kt`
  If your local copy of `saavn-extension-main.zip` customized any `__call` parameter or JSON field name, update only those files without touching UI or Media3 playback.

## Endpoint-to-Feature Mapping

| Repository Module (confirmed in ZIP tree) | Android Adapter Method (`JioSaavnProvider`) | App Feature | Status |
|---|---|---|---|
| `src/modules/search/use-cases/search-all` | `searchAll(query)` (`autocomplete.get` + `search.getResults`) | Global Search ("All") | Implemented |
| `src/modules/search/use-cases/search-songs` | `searchSongs(query, page, limit)` (`search.getResults`) | Song Search & Home Discovery Seed | Implemented |
| `src/modules/search/use-cases/search-albums` | `searchAlbums(query, page, limit)` (`search.getAlbumResults`) | Album Search | Implemented |
| `src/modules/search/use-cases/search-artists` | `searchArtists(query, page, limit)` (`search.getArtistResults`) | Artist Search | Implemented |
| `src/modules/search/use-cases/search-playlists` | `searchPlaylists(query, page, limit)` (`search.getPlaylistResults`) | Playlist Search | Implemented |
| `src/modules/songs/use-cases/get-song-by-id` | `getSongById(songId)` (`songs.getDetails`) | Track details + expired URL recovery | Implemented |
| `src/modules/albums/use-cases/get-album-by-id` | `getAlbumById(albumId)` (`content.getAlbumDetails`) | Album Detail Screen | Implemented |
| `src/modules/artists/use-cases/get-artist-by-id` | `getArtistById(artistId)` (`artist.getArtistPageDetails`) | Artist Profile Screen | Implemented |
| `src/modules/artists/use-cases/get-artist-songs` | `getArtistSongs(artistId, page)` (`artist.getArtistMoreSong`) | Artist Songs Pagination | Implemented |
| `src/modules/playlists/use-cases/get-playlist-by-id` | `getPlaylistById(playlistId, page, limit)` (`playlist.getDetails`) | Playlist Detail Screen | Implemented |
| `src/modules/songs/use-cases/create-song-station` + `get-song-suggestions` | `getSongRecommendations(seedSongId, limit, language)` (`webradio.createEntityStation` + `webradio.getSong`) | Song Radio & Autoplay Queue | Implemented |
| `src/common/helpers/link.helper.ts` | `SaavnCrypto.kt` (`DES/ECB/PKCS5Padding`, `150x150`/`500x500` artwork) | Stream URL extraction & quality variants | Implemented |
| *(No `home`/`trending`/`charts` module in ZIP tree)* | `getDiscoveryRecommendations(language, limit)` | Home Discovery Feed | Partial (language-seeded search + metadata filter) |
| *(No `lyrics` module in ZIP tree)* | `getLyrics(songId)` | Lyrics Sheet | Blocked in source repo (honest `Unavailable` state; no fabricated lyrics) |
