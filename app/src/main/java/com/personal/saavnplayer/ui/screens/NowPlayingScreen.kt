package com.personal.saavnplayer.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Subject
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personal.saavnplayer.domain.model.AppResult
import com.personal.saavnplayer.domain.model.SongCredits
import com.personal.saavnplayer.domain.model.DetailTarget
import com.personal.saavnplayer.domain.model.RepeatModeOption
import com.personal.saavnplayer.domain.model.Song
import com.personal.saavnplayer.playback.PlaybackUiState
import com.personal.saavnplayer.ui.components.ArtworkImage
import com.personal.saavnplayer.ui.components.ErrorBanner
import com.personal.saavnplayer.ui.components.formatTimeMs
import com.personal.saavnplayer.ui.theme.CardSurfaceElevated
import com.personal.saavnplayer.ui.theme.MintAccent
import com.personal.saavnplayer.ui.theme.MintDimContainer
import com.personal.saavnplayer.ui.theme.MintOnAccent
import com.personal.saavnplayer.ui.theme.MintThumbLight
import com.personal.saavnplayer.ui.theme.PureBlack
import com.personal.saavnplayer.ui.theme.TextPrimary
import com.personal.saavnplayer.ui.theme.TextSecondary

/**
 * Matches Screen 2 of the reference UI:
 * - Down chevron | "Now playing" | overflow menu
 * - Large rounded artwork with subtle play/pause scale transition
 * - Title + mint artist name | mint heart button
 * - Mint seekbar + elapsed / negative remaining timestamps
 * - Shuffle | Prev | Large Mint Circle Play/Pause | Next | Repeat
 * - Bottom bar: Lyrics | Active Quality Badge | Queue
 */
@Composable
fun NowPlayingScreen(
    state: PlaybackUiState,
    isFavorite: Boolean,
    onDismiss: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onToggleFavorite: (Song) -> Unit,
    onOpenQueue: () -> Unit,
    onOpenLyrics: () -> Unit,
    onOpenQualityPicker: () -> Unit,
    onStartRadio: (Song) -> Unit,
    onOpenDetail: (DetailTarget) -> Unit,
    onRetryPlayback: () -> Unit,
    loadCredits: suspend (String) -> AppResult<SongCredits>,
    onClearError: () -> Unit
) {
    val song = state.currentSong
    var menuExpanded by remember { mutableStateOf(false) }
    var showInfo by rememberSaveable { mutableStateOf(false) }
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }

    val durationMs = state.durationMs.coerceAtLeast(1L)
    val currentFraction = if (isDragging) dragFraction else (state.positionMs.toFloat() / durationMs).coerceIn(0f, 1f)
    val displayedElapsedMs = if (isDragging) (dragFraction * durationMs).toLong() else state.positionMs
    val remainingMs = (state.durationMs - displayedElapsedMs).coerceAtLeast(0L)
    val artScale by animateFloatAsState(
        targetValue = if (state.isPlaying) 1f else 0.94f,
        animationSpec = tween(260),
        label = "artworkScale"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PureBlack)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Top Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onDismiss) {
                Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Close", tint = TextPrimary, modifier = Modifier.size(28.dp))
            }
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Text("Now playing", color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Medium)
            }
            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = "More options", tint = TextPrimary)
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                    containerColor = CardSurfaceElevated
                ) {
                    if (song != null) {
                        DropdownMenuItem(
                            text = { Text("Song & stream info", color = TextPrimary) },
                            leadingIcon = { Icon(Icons.Rounded.Info, null, tint = MintAccent) },
                            onClick = {
                                menuExpanded = false
                                showInfo = true
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Start song radio", color = TextPrimary) },
                            leadingIcon = { Icon(Icons.Rounded.Radio, null, tint = MintAccent) },
                            onClick = { menuExpanded = false; onStartRadio(song) }
                        )
                        if (!song.albumId.isNullOrBlank()) {
                            DropdownMenuItem(
                                text = { Text("Open album", color = TextPrimary) },
                                leadingIcon = { Icon(Icons.Rounded.Album, null, tint = MintAccent) },
                                onClick = {
                                    menuExpanded = false
                                    onDismiss()
                                    onOpenDetail(DetailTarget.Album(song.albumId, song.albumName ?: "Album"))
                                }
                            )
                        }
                    }
                }
            }
        }

        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            // In landscape and with large accessibility text, the middle area
            // can scroll independently of the always-visible utility buttons.
            val fontScale = LocalDensity.current.fontScale
            val compact = maxHeight < 270.dp + 100.dp * fontScale
            val scroll = rememberScrollState()
            Column(
                modifier = Modifier.fillMaxSize().then(
                    if (compact) Modifier.verticalScroll(scroll) else Modifier
                ),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (state.errorMessage != null) {
                    ErrorBanner(
                        message = state.errorMessage,
                        onRetry = if (state.canRetry) onRetryPlayback else null,
                        onDismiss = onClearError,
                        modifier = Modifier.padding(bottom = 6.dp)
                    )
                }

                // Reserve space for controls first. Only the cover shrinks when an error appears.
                BoxWithConstraints(
                    modifier = if (compact) Modifier.fillMaxWidth().height(124.dp)
                        else Modifier.fillMaxWidth().weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    val edge = minOf(maxWidth * 0.95f, (maxHeight - 16.dp).coerceAtLeast(0.dp))
                    if (edge > 0.dp) {
                        ArtworkImage(
                            url = song?.bestArtwork(large = true),
                            contentDescription = song?.title,
                            cornerRadius = 20.dp,
                            targetSizePx = 500,
                            modifier = Modifier.size(edge).scale(artScale)
                        )
                    }
                }

                // Title + Artist + Favorite Heart
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = song?.title ?: "Nothing playing",
                            color = TextPrimary,
                            fontSize = 23.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = song?.artistNames ?: "Select a song to start",
                            color = MintAccent,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (song != null) {
                        IconButton(onClick = { onToggleFavorite(song) }) {
                            Icon(
                                imageVector = if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                contentDescription = if (isFavorite) "Remove favorite" else "Favorite",
                                tint = MintAccent,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))

                // Seek Bar
                Slider(
                    value = currentFraction,
                    onValueChange = {
                        isDragging = true
                        dragFraction = it
                    },
                    onValueChangeFinished = {
                        isDragging = false
                        onSeekTo((dragFraction * durationMs).toLong())
                    },
                    colors = SliderDefaults.colors(
                        thumbColor = MintThumbLight,
                        activeTrackColor = MintAccent,
                        inactiveTrackColor = Color(0xFF282F2D)
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(formatTimeMs(displayedElapsedMs), color = TextSecondary, fontSize = 12.sp)
                    Text("-${formatTimeMs(remainingMs)}", color = TextSecondary, fontSize = 12.sp)
                }

                Spacer(Modifier.height(10.dp))

                // Playback Controls Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onToggleShuffle) {
                        Icon(
                            imageVector = Icons.Rounded.Shuffle,
                            contentDescription = "Shuffle",
                            tint = if (state.shuffleEnabled) MintAccent else TextPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    IconButton(onClick = onPrevious) {
                        Icon(
                            imageVector = Icons.Rounded.SkipPrevious,
                            contentDescription = "Previous",
                            tint = TextPrimary,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(68.dp)
                            .clip(CircleShape)
                            .background(MintAccent)
                            .clickable(onClick = onTogglePlayPause),
                        contentAlignment = Alignment.Center
                    ) {
                        if (state.isBuffering) {
                            CircularProgressIndicator(color = MintOnAccent, strokeWidth = 3.dp, modifier = Modifier.size(28.dp))
                        } else {
                            Icon(
                                imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (state.isPlaying) "Pause" else "Play",
                                tint = MintOnAccent,
                                modifier = Modifier.size(34.dp)
                            )
                        }
                    }
                    IconButton(onClick = onNext) {
                        Icon(
                            imageVector = Icons.Rounded.SkipNext,
                            contentDescription = "Next",
                            tint = TextPrimary,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                    IconButton(onClick = onCycleRepeat) {
                        val icon = if (state.repeatMode == RepeatModeOption.ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat
                        val tint = if (state.repeatMode == RepeatModeOption.OFF) TextPrimary else MintAccent
                        Icon(
                            imageVector = icon,
                            contentDescription = "Repeat mode",
                            tint = tint,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PlayerAction("Lyrics", Icons.Rounded.Subject, Modifier.weight(1f), onOpenLyrics)
            Box(
                Modifier.weight(1f).heightIn(min = 56.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MintDimContainer)
                    .clickable(role = Role.Button, onClickLabel = "Change quality", onClick = onOpenQualityPicker)
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Quality", color = MintAccent, fontSize = 12.sp)
                    Text(state.activeVariant?.qualityLabel ?: "Stream", color = TextPrimary,
                        fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                }
            }
            PlayerAction("Queue", Icons.Rounded.QueueMusic, Modifier.weight(1f), onOpenQueue)
        }
    }
    if (showInfo && song != null) {
        SongInfoSheet(
            song = song,
            requested = state.activeVariant?.qualityLabel,
            durationMs = state.durationMs,
            stream = state.streamInfo,
            loadCredits = loadCredits,
            onDismiss = { showInfo = false }
        )
    }
}

@Composable
private fun PlayerAction(label: String, icon: ImageVector, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.heightIn(min = 56.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(icon, contentDescription = null, tint = MintAccent, modifier = Modifier.size(24.dp))
        Spacer(Modifier.height(3.dp))
        Text(label, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
    }
}
