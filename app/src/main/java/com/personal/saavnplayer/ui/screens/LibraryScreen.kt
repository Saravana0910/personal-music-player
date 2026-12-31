package com.personal.saavnplayer.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personal.saavnplayer.domain.model.Song
import com.personal.saavnplayer.ui.components.EmptyStateBlock
import com.personal.saavnplayer.ui.components.TrackListRow
import com.personal.saavnplayer.ui.theme.CardSurface
import com.personal.saavnplayer.ui.theme.MintAccent
import com.personal.saavnplayer.ui.theme.MintDimContainer
import com.personal.saavnplayer.ui.theme.SubtleCardBorder
import com.personal.saavnplayer.ui.theme.TextPrimary
import com.personal.saavnplayer.ui.theme.TextSecondary

@Composable
fun LibraryScreen(
    favorites: List<Song>,
    recentPlays: List<Song>,
    currentSongId: String?,
    onPlaySong: (Song, List<Song>) -> Unit,
    onPlayNext: (Song) -> Unit,
    onAddToQueue: (Song) -> Unit,
    onStartRadio: (Song) -> Unit
) {
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    val activeList = if (selectedTab == 0) favorites else recentPlays

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.LibraryMusic, contentDescription = null, tint = MintAccent, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(12.dp))
            Text("Library", color = TextPrimary, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
        }

        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            listOf("Favorites (${favorites.size})", "History (${recentPlays.size})").forEachIndexed { idx, label ->
                val selected = selectedTab == idx
                FilterChip(
                    selected = selected,
                    onClick = { selectedTab = idx },
                    label = { Text(label) },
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

        if (activeList.isEmpty()) {
            EmptyStateBlock(
                title = if (selectedTab == 0) "No favorites yet" else "No listening history",
                subtitle = if (selectedTab == 0) {
                    "Tap the heart icon on Now Playing to save songs locally without an account."
                } else {
                    "Songs you play are stored locally on this device."
                }
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 6.dp, bottom = 24.dp)
            ) {
                items(activeList, key = { "lib_${selectedTab}_${it.id}" }) { song ->
                    TrackListRow(
                        song = song,
                        isCurrent = currentSongId == song.id,
                        onClick = { onPlaySong(song, activeList) },
                        onPlayNext = { onPlayNext(song) },
                        onAddToQueue = { onAddToQueue(song) },
                        onStartRadio = { onStartRadio(song) }
                    )
                }
            }
        }
    }
}
