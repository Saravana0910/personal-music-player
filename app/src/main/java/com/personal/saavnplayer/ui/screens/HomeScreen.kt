package com.personal.saavnplayer.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personal.saavnplayer.domain.model.LanguageOption
import com.personal.saavnplayer.domain.model.Song
import com.personal.saavnplayer.ui.HomeUiState
import com.personal.saavnplayer.ui.components.AmoledCard
import com.personal.saavnplayer.ui.components.ArtworkImage
import com.personal.saavnplayer.ui.components.ErrorBanner
import com.personal.saavnplayer.ui.components.SectionDotHeader
import com.personal.saavnplayer.ui.components.SettingsActionRow
import com.personal.saavnplayer.ui.components.TrackListRow
import com.personal.saavnplayer.ui.components.TrackOptionsMenu
import com.personal.saavnplayer.ui.theme.PureBlack
import com.personal.saavnplayer.ui.theme.HairlineDivider
import com.personal.saavnplayer.ui.theme.MintAccent
import com.personal.saavnplayer.ui.theme.ResumeButtonBg
import com.personal.saavnplayer.ui.theme.ResumeButtonContent
import com.personal.saavnplayer.ui.theme.TextPrimary
import com.personal.saavnplayer.ui.theme.TextSecondary

/**
 * Matches Screen 1 of the reference UI:
 * - Minimal header (mint waveform + "Music Player" + settings gear)
 * - Highlighted mint-bordered hero card with Resume button
 * - "Discover" grouped dark card (Search JioSaavn + Recommended Song Language)
 * - Horizontal language-filtered recommendations
 * - "Recently played" list
 */
@Composable
fun HomeScreen(
    currentSong: Song?,
    isPlaying: Boolean,
    recentPlays: List<Song>,
    homeState: HomeUiState,
    selectedLanguage: LanguageOption,
    onOpenSettings: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenLanguagePicker: () -> Unit,
    onOpenNowPlaying: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onPlaySong: (Song, List<Song>) -> Unit,
    onPlayNext: (Song) -> Unit,
    onAddToQueue: (Song) -> Unit,
    onStartRadio: (Song) -> Unit,
    onRefreshRecommendations: () -> Unit
) {
    val heroSong = currentSong ?: recentPlays.firstOrNull()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        // Header
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 18.dp, end = 8.dp, top = 12.dp, bottom = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.GraphicEq,
                    contentDescription = null,
                    tint = MintAccent,
                    modifier = Modifier.size(26.dp)
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = "Music Player",
                    color = TextPrimary,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onOpenSettings) {
                    Icon(
                        imageVector = Icons.Outlined.Settings,
                        contentDescription = "Settings",
                        tint = TextSecondary,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }

        // Mint-bordered Hero Card
        item {
            AmoledCard(
                highlighted = true,
                cornerRadius = 22.dp,
                contentPadding = PaddingValues(18.dp),
                modifier = Modifier.padding(horizontal = 16.dp)
            ) {
                SectionDotHeader(
                    label = if (currentSong != null) "ON THIS DEVICE" else "READY TO PLAY"
                )
                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ArtworkImage(
                        url = heroSong?.bestArtwork(large = false),
                        contentDescription = heroSong?.title,
                        modifier = Modifier.size(74.dp),
                        cornerRadius = 14.dp,
                        targetSizePx = 180
                    )
                    Spacer(Modifier.width(16.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = heroSong?.title ?: "No track playing",
                            color = TextPrimary,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = heroSong?.artistNames ?: "Search JioSaavn to begin",
                            color = TextSecondary,
                            fontSize = 14.sp,
                            fontStyle = FontStyle.Italic,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(Modifier.height(18.dp))
                Button(
                    onClick = {
                        when {
                            currentSong != null && isPlaying -> onOpenNowPlaying()
                            currentSong != null -> onTogglePlayPause()
                            heroSong != null -> onPlaySong(heroSong, recentPlays)
                            else -> onOpenSearch()
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ResumeButtonBg,
                        contentColor = ResumeButtonContent
                    )
                ) {
                    Icon(
                        imageVector = when {
                            currentSong != null && isPlaying -> Icons.Rounded.Pause
                            else -> Icons.Rounded.PlayArrow
                        },
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = when {
                            currentSong != null && isPlaying -> "Now playing"
                            heroSong != null -> "Resume"
                            else -> "Search music"
                        },
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        // Discover Section
        item {
            Spacer(Modifier.height(26.dp))
            Text(
                text = "Discover",
                color = TextPrimary,
                fontSize = 19.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
            )
            AmoledCard(
                highlighted = false,
                cornerRadius = 20.dp,
                modifier = Modifier.padding(horizontal = 16.dp)
            ) {
                SettingsActionRow(
                    icon = Icons.Rounded.Search,
                    title = "Search JioSaavn",
                    subtitle = "Songs, albums, artists and playlists",
                    onClick = onOpenSearch
                )
                HorizontalDivider(
                    color = HairlineDivider,
                    thickness = 1.dp,
                    modifier = Modifier.padding(horizontal = 18.dp)
                )
                SettingsActionRow(
                    icon = Icons.Rounded.Language,
                    title = "Recommended Song Language",
                    subtitle = selectedLanguage.displayName,
                    onClick = onOpenLanguagePicker
                )
            }
        }

        // Language-filtered discovery recommendations
        item {
            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = homeState.emptyLanguageMessage ?: when {
                        selectedLanguage.isAll -> "Recommended for you"
                        else -> "Recommended · ${selectedLanguage.displayName}"
                    },
                    color = TextSecondary,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    modifier = Modifier.weight(1f)
                )
                if (homeState.isLoading) {
                    CircularProgressIndicator(
                        color = MintAccent,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(18.dp)
                    )
                } else if (homeState.error == null) {
                    IconButton(onClick = onRefreshRecommendations, modifier = Modifier.size(32.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Refresh recommendations",
                            tint = TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
            if (homeState.error != null) {
                ErrorBanner(
                    message = homeState.error,
                    onRetry = onRefreshRecommendations,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
        }

        if (homeState.recommendations.isNotEmpty()) {
            item(key = "recommendations_${selectedLanguage.code}") {
                val songs = homeState.recommendations
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(songs, key = { it.id }) { song ->
                        RecommendationTile(
                            song = song,
                            isCurrent = currentSong?.id == song.id,
                            onPlay = { onPlaySong(song, recommendationQueue(song, songs)) },
                            onPlayNext = { onPlayNext(song) },
                            onAddToQueue = { onAddToQueue(song) },
                            onStartRadio = { onStartRadio(song) }
                        )
                    }
                }
            }
        }

        // Recently played section
        item {
            Spacer(Modifier.height(18.dp))
            Text(
                text = "Recently played",
                color = TextPrimary,
                fontSize = 19.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp)
            )
        }

        if (recentPlays.isEmpty()) {
            item {
                Text(
                    text = "Tracks you play will appear here for quick access.",
                    color = TextSecondary,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp)
                )
            }
        } else {
            items(recentPlays.take(10), key = { "recent_${it.id}" }) { song ->
                TrackListRow(
                    song = song,
                    isCurrent = currentSong?.id == song.id,
                    onClick = { onPlaySong(song, recentPlays) },
                    onPlayNext = { onPlayNext(song) },
                    onAddToQueue = { onAddToQueue(song) },
                    onStartRadio = { onStartRadio(song) }
                )
            }
        }
    }
}

// The existing player resolves a summary on tap. Keep unrelated unresolved items
// out of its queue so Media3 and the visible list have the same indices.
internal fun recommendationQueue(selected: Song, songs: List<Song>): List<Song> =
    songs.filter { it.id == selected.id || it.streamVariants.isNotEmpty() }

@Composable
private fun RecommendationTile(
    song: Song,
    isCurrent: Boolean,
    onPlay: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    onStartRadio: () -> Unit
) {
    Column(
        modifier = Modifier.width(126.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClickLabel = "Play ${song.title}", onClick = onPlay)
    ) {
        Box {
            ArtworkImage(
                url = song.bestArtwork(large = false),
                contentDescription = null,
                modifier = Modifier.size(126.dp),
                cornerRadius = 12.dp,
                targetSizePx = 150
            )
            TrackOptionsMenu(
                onPlayNext, onAddToQueue, onStartRadio,
                modifier = Modifier.align(Alignment.TopEnd).padding(6.dp)
                    .size(32.dp).background(PureBlack.copy(alpha = 0.78f), CircleShape)
            )
        }
        Spacer(Modifier.height(7.dp))
        Text(
            song.title, color = if (isCurrent) MintAccent else TextPrimary,
            fontSize = 14.sp, fontWeight = FontWeight.Medium,
            maxLines = 1, overflow = TextOverflow.Ellipsis
        )
        Text(
            song.artistNames, color = TextSecondary, fontSize = 12.sp,
            maxLines = 1, overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(3.dp))
    }
}
