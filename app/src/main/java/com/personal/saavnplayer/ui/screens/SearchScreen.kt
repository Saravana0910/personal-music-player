package com.personal.saavnplayer.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personal.saavnplayer.domain.model.AlbumSummary
import com.personal.saavnplayer.domain.model.ArtistSummary
import com.personal.saavnplayer.domain.model.DetailTarget
import com.personal.saavnplayer.domain.model.PlaylistSummary
import com.personal.saavnplayer.domain.model.SearchFilter
import com.personal.saavnplayer.domain.model.Song
import com.personal.saavnplayer.ui.SearchUiState
import com.personal.saavnplayer.ui.components.ArtworkImage
import com.personal.saavnplayer.ui.components.EmptyStateBlock
import com.personal.saavnplayer.ui.components.ErrorBanner
import com.personal.saavnplayer.ui.components.TrackListRow
import com.personal.saavnplayer.ui.theme.CardSurface
import com.personal.saavnplayer.ui.theme.MintAccent
import com.personal.saavnplayer.ui.theme.MintDimContainer
import com.personal.saavnplayer.ui.theme.SubtleCardBorder
import com.personal.saavnplayer.ui.theme.TextPrimary
import com.personal.saavnplayer.ui.theme.TextSecondary

@Composable
fun SearchScreen(
    state: SearchUiState,
    recentSearches: List<String>,
    currentSongId: String?,
    onQueryChange: (String) -> Unit,
    onSubmitQuery: (String) -> Unit,
    onFilterChange: (SearchFilter) -> Unit,
    onDeleteRecent: (String) -> Unit,
    onPlaySong: (Song, List<Song>) -> Unit,
    onPlayNext: (Song) -> Unit,
    onAddToQueue: (Song) -> Unit,
    onStartRadio: (Song) -> Unit,
    onOpenDetail: (DetailTarget) -> Unit
) {
    val keyboard = LocalSoftwareKeyboardController.current

    Column(modifier = Modifier.fillMaxSize()) {
        // Search Input
        OutlinedTextField(
            value = state.query,
            onValueChange = onQueryChange,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            placeholder = { Text("Search songs, albums, artists, playlists", color = TextSecondary, fontSize = 14.sp) },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = MintAccent) },
            trailingIcon = {
                if (state.query.isNotEmpty()) {
                    IconButton(onClick = { onQueryChange("") }) {
                        Icon(Icons.Rounded.Close, contentDescription = "Clear", tint = TextSecondary)
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = CardSurface,
                unfocusedContainerColor = CardSurface,
                focusedBorderColor = MintAccent,
                unfocusedBorderColor = SubtleCardBorder,
                focusedTextColor = TextPrimary,
                unfocusedTextColor = TextPrimary,
                cursorColor = MintAccent
            ),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = {
                keyboard?.hide()
                onSubmitQuery(state.query)
            })
        )

        // Filter Chips
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(SearchFilter.entries) { filter ->
                val selected = state.filter == filter
                FilterChip(
                    selected = selected,
                    onClick = { onFilterChange(filter) },
                    label = { Text(filter.label, fontSize = 13.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = CardSurface,
                        labelColor = TextSecondary,
                        selectedContainerColor = MintDimContainer,
                        selectedLabelColor = MintAccent
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = selected,
                        borderColor = SubtleCardBorder,
                        selectedBorderColor = MintAccent
                    )
                )
            }
        }

        if (state.error != null) {
            ErrorBanner(
                message = state.error,
                onRetry = { onSubmitQuery(state.query) },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
            )
        }

        if (state.isLoading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = MintAccent)
            }
            return@Column
        }

        if (state.query.isBlank()) {
            LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
                if (recentSearches.isNotEmpty()) {
                    item {
                        Text(
                            "Recent searches",
                            color = TextPrimary,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp)
                        )
                    }
                    items(recentSearches, key = { "rs_$it" }) { q ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSubmitQuery(q) }
                                .padding(horizontal = 18.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.History, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(12.dp))
                            Text(q, color = TextPrimary, fontSize = 14.sp, modifier = Modifier.weight(1f))
                            IconButton(onClick = { onDeleteRecent(q) }, modifier = Modifier.size(28.dp)) {
                                Icon(Icons.Rounded.Close, contentDescription = "Remove", tint = TextSecondary, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                } else {
                    item {
                        EmptyStateBlock(
                            title = "Search JioSaavn",
                            subtitle = "Find music in any language — manual search is never restricted by your recommendation language setting."
                        )
                    }
                }
            }
            return@Column
        }

        // Results
        LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
            when (state.filter) {
                SearchFilter.ALL -> {
                    val all = state.allResults
                    val isEmpty = all.songs.isEmpty() && all.albums.isEmpty() && all.artists.isEmpty() && all.playlists.isEmpty()
                    if (isEmpty && state.query.trim().length >= 2) {
                        item { EmptyStateBlock("No matches found", "Try another keyword or switch filter.") }
                    }
                    if (all.songs.isNotEmpty()) {
                        item { SectionLabel("Songs") }
                        items(all.songs, key = { "s_${it.id}" }) { song ->
                            TrackListRow(
                                song = song,
                                isCurrent = currentSongId == song.id,
                                onClick = { onPlaySong(song, all.songs) },
                                onPlayNext = { onPlayNext(song) },
                                onAddToQueue = { onAddToQueue(song) },
                                onStartRadio = { onStartRadio(song) }
                            )
                        }
                    }
                    if (all.albums.isNotEmpty()) {
                        item { SectionLabel("Albums") }
                        items(all.albums, key = { "al_${it.id}" }) { album ->
                            AlbumRow(album) { onOpenDetail(DetailTarget.Album(album.id, album.title)) }
                        }
                    }
                    if (all.artists.isNotEmpty()) {
                        item { SectionLabel("Artists") }
                        items(all.artists, key = { "ar_${it.id}" }) { artist ->
                            ArtistRow(artist) { onOpenDetail(DetailTarget.Artist(artist.id, artist.name)) }
                        }
                    }
                    if (all.playlists.isNotEmpty()) {
                        item { SectionLabel("Playlists") }
                        items(all.playlists, key = { "pl_${it.id}" }) { playlist ->
                            PlaylistRow(playlist) { onOpenDetail(DetailTarget.Playlist(playlist.id, playlist.title)) }
                        }
                    }
                }
                SearchFilter.SONGS -> {
                    if (state.songs.isEmpty()) item { EmptyStateBlock("No songs found", "Try a different query.") }
                    items(state.songs, key = { "so_${it.id}" }) { song ->
                        TrackListRow(
                            song = song,
                            isCurrent = currentSongId == song.id,
                            onClick = { onPlaySong(song, state.songs) },
                            onPlayNext = { onPlayNext(song) },
                            onAddToQueue = { onAddToQueue(song) },
                            onStartRadio = { onStartRadio(song) }
                        )
                    }
                }
                SearchFilter.ALBUMS -> {
                    if (state.albums.isEmpty()) item { EmptyStateBlock("No albums found", "Try a different query.") }
                    items(state.albums, key = { "alb_${it.id}" }) { album ->
                        AlbumRow(album) { onOpenDetail(DetailTarget.Album(album.id, album.title)) }
                    }
                }
                SearchFilter.ARTISTS -> {
                    if (state.artists.isEmpty()) item { EmptyStateBlock("No artists found", "Try a different query.") }
                    items(state.artists, key = { "art_${it.id}" }) { artist ->
                        ArtistRow(artist) { onOpenDetail(DetailTarget.Artist(artist.id, artist.name)) }
                    }
                }
                SearchFilter.PLAYLISTS -> {
                    if (state.playlists.isEmpty()) item { EmptyStateBlock("No playlists found", "Try a different query.") }
                    items(state.playlists, key = { "ply_${it.id}" }) { playlist ->
                        PlaylistRow(playlist) { onOpenDetail(DetailTarget.Playlist(playlist.id, playlist.title)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        color = TextPrimary,
        fontSize = 16.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(start = 18.dp, top = 16.dp, bottom = 6.dp)
    )
}

@Composable
private fun AlbumRow(album: AlbumSummary, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ArtworkImage(album.artworkLargeUrl ?: album.artworkSmallUrl, album.title, Modifier.size(48.dp), 10.dp, 150)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(album.title, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("Album • ${album.subtitle}", color = TextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(Icons.Rounded.Album, null, tint = TextSecondary, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun ArtistRow(artist: ArtistSummary, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ArtworkImage(artist.artworkLargeUrl ?: artist.artworkSmallUrl, artist.name, Modifier.size(48.dp), 24.dp, 150)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(artist.name, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("Artist • ${artist.role}", color = TextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(Icons.Rounded.Person, null, tint = TextSecondary, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun PlaylistRow(playlist: PlaylistSummary, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ArtworkImage(playlist.artworkLargeUrl ?: playlist.artworkSmallUrl, playlist.title, Modifier.size(48.dp), 10.dp, 150)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(playlist.title, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("Playlist • ${playlist.subtitle}", color = TextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(Icons.Rounded.PlaylistPlay, null, tint = TextSecondary, modifier = Modifier.size(20.dp))
    }
}
