package com.personal.saavnplayer.ui.screens

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personal.saavnplayer.domain.model.LanguageOption
import com.personal.saavnplayer.domain.model.Song
import com.personal.saavnplayer.playback.PlaybackUiState
import com.personal.saavnplayer.ui.HomeUiState
import com.personal.saavnplayer.ui.components.AmoledCard
import com.personal.saavnplayer.ui.components.ArtworkImage
import com.personal.saavnplayer.ui.components.ErrorBanner
import com.personal.saavnplayer.ui.components.SectionDotHeader
import com.personal.saavnplayer.ui.components.SettingsActionRow
import com.personal.saavnplayer.ui.components.TrackListRow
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
 * - Helper prompt / live discovery recommendations
 * - "Recently played" list
 */
@Composable
fun HomeScreen(
    playbackState: PlaybackUiState,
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
    val heroSong = playbackState.currentSong ?: recentPlays.firstOrNull()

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
                    label = if (playbackState.currentSong != null) "ON THIS DEVICE" else "READY TO PLAY"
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
                            playbackState.currentSong != null && playbackState.isPlaying -> onOpenNowPlaying()
                            playbackState.currentSong != null -> onTogglePlayPause()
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
                            playbackState.currentSong != null && playbackState.isPlaying -> Icons.Rounded.Pause
                            else -> Icons.Rounded.PlayArrow
                        },
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = when {
                            playbackState.currentSong != null && playbackState.isPlaying -> "Now playing"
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

        // Helper caption & Language-filtered discovery recommendations
        item {
            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (homeState.recommendations.isEmpty()) {
                        homeState.emptyLanguageMessage
                            ?: "Start song radio from a catalog track to see recommendations here."
                    } else {
                        "Recommended (${selectedLanguage.displayName})"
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
                } else {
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
            items(homeState.recommendations.take(6), key = { "rec_${it.id}" }) { song ->
                TrackListRow(
                    song = song,
                    isCurrent = playbackState.currentSong?.id == song.id,
                    onClick = { onPlaySong(song, homeState.recommendations) },
                    onPlayNext = { onPlayNext(song) },
                    onAddToQueue = { onAddToQueue(song) },
                    onStartRadio = { onStartRadio(song) }
                )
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
                    isCurrent = playbackState.currentSong?.id == song.id,
                    onClick = { onPlaySong(song, recentPlays) },
                    onPlayNext = { onPlayNext(song) },
                    onAddToQueue = { onAddToQueue(song) },
                    onStartRadio = { onStartRadio(song) }
                )
            }
        }
    }
}
