package com.personal.saavnplayer.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personal.saavnplayer.domain.model.ArtistSummary
import com.personal.saavnplayer.domain.model.DetailTarget
import com.personal.saavnplayer.domain.model.Song
import com.personal.saavnplayer.ui.ArtistPicks
import com.personal.saavnplayer.ui.HomeMix
import com.personal.saavnplayer.ui.HomeUiState
import com.personal.saavnplayer.ui.components.ArtworkImage
import com.personal.saavnplayer.ui.components.ErrorBanner
import com.personal.saavnplayer.ui.components.TrackOptionsMenu
import com.personal.saavnplayer.ui.theme.*

@Composable
fun HomeScreen(
    currentSongId: String?,
    recentPlays: List<Song>,
    homeState: HomeUiState,
    preferredArtists: List<ArtistSummary>,
    artistPicks: ArtistPicks,
    onOpenSettings: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenLanguagePicker: () -> Unit,
    onOpenArtistPicker: () -> Unit,
    onOpenDetail: (DetailTarget) -> Unit,
    onSelectMix: (HomeMix) -> Unit,
    onPlaySong: (Song, List<Song>) -> Unit,
    onPlayNext: (Song) -> Unit,
    onAddToQueue: (Song) -> Unit,
    onStartRadio: (Song) -> Unit,
    onRefreshRecommendations: () -> Unit,
    onRefreshArtist: () -> Unit
) {
    val language = homeState.language
    val artist = artistPicks.artist?.takeIf { artistPicks.language == language && it in preferredArtists }
    val recent = remember(recentPlays) { recentPlays.distinctBy { it.id }.take(24) }
    val shelfKey = "${language.code}-${homeState.mix.name}"
    val label = if (language.isAll) "" else "${language.displayName} "
    val trackTile: @Composable (Song) -> Unit = { song ->
        CoverTile(song.title, song.artistNames, song.bestArtwork(true), currentSongId == song.id) {
            TrackOptionsMenu(
                onPlayNext = { onPlayNext(song) },
                onAddToQueue = { onAddToQueue(song) },
                onStartRadio = { onStartRadio(song) },
                modifier = Modifier.align(Alignment.TopEnd).padding(6.dp)
                    .size(34.dp).background(PureBlack.copy(alpha = 0.78f), CircleShape)
            )
        }
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item("header") {
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp, top = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.GraphicEq, null, tint = MintAccent, modifier = Modifier.size(26.dp))
                Spacer(Modifier.width(8.dp))
                Text("Music Player", color = TextPrimary, fontSize = 21.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                IconButton(onClick = onOpenSearch) { Icon(Icons.Rounded.Search, "Search", tint = TextPrimary) }
                IconButton(onClick = onOpenSettings) { Icon(Icons.Outlined.Settings, "Settings", tint = TextPrimary) }
            }
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                items(HomeMix.entries, key = { it.name }) { mix ->
                    FilterChip(
                        selected = homeState.mix == mix,
                        onClick = { if (homeState.mix != mix) onSelectMix(mix) },
                        label = { Text(mix.label, fontWeight = FontWeight.SemiBold) },
                        border = null,
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = CardSurfaceElevated, labelColor = TextPrimary,
                            selectedContainerColor = MintAccent, selectedLabelColor = MintOnAccent
                        )
                    )
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onOpenLanguagePicker, modifier = Modifier.weight(1f, fill = false)) {
                    Icon(Icons.Rounded.Language, null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(language.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Icon(Icons.Rounded.ArrowDropDown, null, modifier = Modifier.size(18.dp))
                }
                TextButton(onClick = onOpenArtistPicker) {
                    Icon(Icons.Rounded.Person, null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (preferredArtists.isEmpty()) "Choose artists" else "Edit artists")
                }
                Spacer(Modifier.weight(0.1f))
                IconButton(onClick = onRefreshRecommendations, enabled = !homeState.isLoading) {
                    if (homeState.isLoading) {
                        CircularProgressIndicator(Modifier.size(18.dp), color = MintAccent, strokeWidth = 2.dp)
                    } else Icon(Icons.Rounded.Refresh, "Refresh Home", tint = TextSecondary)
                }
            }
        }
        if (homeState.error != null) item("error") {
            ErrorBanner(homeState.error, onRetry = onRefreshRecommendations,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        }
        if (homeState.emptyLanguageMessage != null) item("empty") {
            HomeNotice(homeState.emptyLanguageMessage)
        }
        if (homeState.playlists.isNotEmpty()) item("lists-$shelfKey") {
            CoverShelf(
                title = if (language.isAll) "Playlists for you" else "${label}playlists",
                entries = homeState.playlists, id = { it.id },
                onClick = { onOpenDetail(DetailTarget.Playlist(it.id, it.title)) }
            ) { playlist ->
                val subtitle = when (playlist.songCount) {
                    0 -> playlist.subtitle
                    1 -> "1 song"
                    else -> "${playlist.songCount} songs"
                }
                CoverTile(playlist.title, subtitle, playlist.artworkLargeUrl ?: playlist.artworkSmallUrl)
            }
        }
        if (homeState.recommendations.isNotEmpty()) item("songs-$shelfKey") {
            val songs = homeState.recommendations
            CoverShelf(
                title = if (homeState.mix == HomeMix.PICKS) "Picked for you" else homeState.mix.label,
                entries = songs, id = { it.id },
                onClick = { onPlaySong(it, recommendationQueue(it, songs)) },
                tile = trackTile
            )
        }
        if (artist != null) item("spotlight-${artist.id}-${language.code}") {
            val songs = artistPicks.songs
            val heading = "From ${artist.name}"
            if (songs.isNotEmpty()) {
                CoverShelf(
                    title = heading, entries = songs, id = { it.id },
                    onClick = { onPlaySong(it, recommendationQueue(it, songs)) },
                    onRotate = if (preferredArtists.size > 1) onRefreshArtist else null,
                    tile = trackTile
                )
            } else if (artistPicks.isLoading) {
                HomeNotice("Finding songs by ${artist.name}…")
            } else {
                val message = if (artistPicks.failed) "Couldn’t load songs by ${artist.name}."
                    else "No ${label}songs found for ${artist.name}."
                Row(Modifier.fillMaxWidth().padding(end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    HomeNotice(message, Modifier.weight(1f))
                    TextButton(onClick = onRefreshArtist) {
                        Text(if (preferredArtists.size > 1) "Next artist" else "Retry")
                    }
                }
            }
        }
        if (preferredArtists.isNotEmpty()) item("artists") {
            CoverShelf(
                title = "Your artists", entries = preferredArtists, id = { it.id },
                onClick = { onOpenDetail(DetailTarget.Artist(it.id, it.name)) }
            ) {
                CoverTile(it.name, it.role.ifBlank { "Artist" }, it.artworkLargeUrl ?: it.artworkSmallUrl)
            }
        }
        if (recent.isNotEmpty()) item("recent") {
            CoverShelf(
                title = "Recently played", entries = recent, id = { it.id },
                onClick = { onPlaySong(it, recommendationQueue(it, recent)) },
                tile = trackTile
            )
        }
    }
}

@Composable
private fun HomeNotice(text: String, modifier: Modifier = Modifier) {
    Text(text, color = TextSecondary, fontSize = 14.sp, lineHeight = 21.sp,
        modifier = modifier.padding(horizontal = 18.dp, vertical = 12.dp))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T : Any> CoverShelf(
    title: String,
    entries: List<T>,
    id: (T) -> String,
    onClick: (T) -> Unit,
    onRotate: (() -> Unit)? = null,
    tile: @Composable (T) -> Unit
) {
    val width = (LocalConfiguration.current.screenWidthDp * 0.38f).coerceIn(126f, 174f).dp
    var expanded by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp).heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, Modifier.weight(1f), color = TextPrimary, fontSize = 20.sp,
            fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (onRotate != null) {
            IconButton(onClick = onRotate) { Icon(Icons.Rounded.Refresh, "Next artist", tint = MintAccent) }
        }
        if (entries.size > 2) {
            TextButton(onClick = { expanded = true }) {
                Text("View all", color = TextPrimary, fontSize = 13.sp)
                Icon(Icons.Rounded.KeyboardArrowRight, null, Modifier.size(18.dp), tint = TextPrimary)
            }
        }
    }
    LazyRow(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        items(entries, key = id) { entry ->
            Box(Modifier.width(width).clip(RoundedCornerShape(9.dp)).clickable { onClick(entry) }) {
                tile(entry)
            }
        }
    }
    if (expanded) {
        ModalBottomSheet(
            onDismissRequest = { expanded = false }, containerColor = CardSurface,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f), color = TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                IconButton(onClick = { expanded = false }) { Icon(Icons.Rounded.Close, "Close") }
            }
            LazyVerticalGrid(
                columns = GridCells.Adaptive(130.dp), modifier = Modifier.fillMaxWidth().heightIn(max = 560.dp),
                contentPadding = PaddingValues(16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                gridItems(entries, key = id) { entry ->
                    Box(Modifier.clip(RoundedCornerShape(9.dp)).clickable {
                        expanded = false
                        onClick(entry)
                    }) {
                        tile(entry)
                    }
                }
            }
        }
    }
}

@Composable
private fun CoverTile(
    title: String,
    subtitle: String,
    image: String?,
    current: Boolean = false,
    overlay: @Composable BoxScope.() -> Unit = {}
) {
    Column(Modifier.fillMaxWidth()) {
        Box {
            ArtworkImage(image, null, Modifier.fillMaxWidth().aspectRatio(1f), cornerRadius = 9.dp, targetSizePx = 500)
            overlay()
        }
        Spacer(Modifier.height(7.dp))
        Text(title, color = if (current) MintAccent else TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(subtitle, color = TextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

// Media3 resolves the tapped summary. Keep other unresolved items out of the visible queue.
internal fun recommendationQueue(selected: Song, songs: List<Song>): List<Song> =
    songs.filter { it.id == selected.id || it.streamVariants.isNotEmpty() }
