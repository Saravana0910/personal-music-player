package com.personal.saavnplayer.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.ClearAll
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personal.saavnplayer.domain.model.LyricsResult
import com.personal.saavnplayer.playback.PlaybackUiState
import com.personal.saavnplayer.ui.LyricsUiState
import com.personal.saavnplayer.ui.components.ArtworkImage
import com.personal.saavnplayer.ui.theme.CardSurface
import com.personal.saavnplayer.ui.theme.HairlineDivider
import com.personal.saavnplayer.ui.theme.MintAccent
import com.personal.saavnplayer.ui.theme.TextMuted
import com.personal.saavnplayer.ui.theme.TextPrimary
import com.personal.saavnplayer.ui.theme.TextSecondary

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QueueBottomSheet(
    state: PlaybackUiState,
    onDismiss: () -> Unit,
    onSelectIndex: (Int) -> Unit,
    onMoveItem: (Int, Int) -> Unit,
    onRemoveItem: (Int) -> Unit,
    onClearQueue: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = CardSurface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 520.dp)
                .padding(bottom = 24.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Queue (${state.queue.size})", color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                    if (state.isFetchingAutoplay) {
                        Text("Loading radio recommendations…", color = MintAccent, fontSize = 11.sp)
                    }
                }
                if (state.queue.isNotEmpty()) {
                    TextButton(onClick = onClearQueue) {
                        Icon(Icons.Rounded.ClearAll, null, tint = MintAccent, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Clear", color = MintAccent)
                    }
                }
            }
            HorizontalDivider(color = HairlineDivider)

            if (state.queue.isEmpty()) {
                Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                    Text("Queue is empty.", color = TextSecondary)
                }
            } else {
                LazyColumn(modifier = Modifier.fillMaxWidth()) {
                    itemsIndexed(state.queue, key = { idx, item -> "q_${idx}_${item.id}" }) { index, song ->
                        val isCurrent = index == state.currentIndex
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectIndex(index) }
                                .padding(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ArtworkImage(song.bestArtwork(false), song.title, Modifier.size(42.dp), 8.dp, 120)
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    song.title,
                                    color = if (isCurrent) MintAccent else TextPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    song.artistNames,
                                    color = TextSecondary,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (index > 0) {
                                IconButton(onClick = { onMoveItem(index, index - 1) }, modifier = Modifier.size(32.dp)) {
                                    Icon(Icons.Rounded.ArrowUpward, "Move up", tint = TextSecondary, modifier = Modifier.size(16.dp))
                                }
                            }
                            if (index < state.queue.lastIndex) {
                                IconButton(onClick = { onMoveItem(index, index + 1) }, modifier = Modifier.size(32.dp)) {
                                    Icon(Icons.Rounded.ArrowDownward, "Move down", tint = TextSecondary, modifier = Modifier.size(16.dp))
                                }
                            }
                            IconButton(onClick = { onRemoveItem(index) }, modifier = Modifier.size(32.dp)) {
                                Icon(Icons.Rounded.DeleteOutline, "Remove", tint = TextSecondary, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LyricsBottomSheet(
    lyricsState: LyricsUiState,
    currentPositionMs: Long,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = CardSurface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 520.dp)
                .padding(horizontal = 22.dp)
                .padding(bottom = 28.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Lyrics", color = TextPrimary, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close", tint = TextSecondary)
                }
            }
            HorizontalDivider(color = HairlineDivider, modifier = Modifier.padding(bottom = 16.dp))

            when {
                lyricsState.isLoading -> {
                    Box(modifier = Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = MintAccent)
                    }
                }
                lyricsState.error != null -> {
                    Text(lyricsState.error, color = TextSecondary, fontSize = 14.sp)
                }
                lyricsState.result is LyricsResult.Synced -> {
                    val lines = lyricsState.result.lines
                    val activeIndex = lines.indexOfLast { it.timestampMs <= currentPositionMs }.coerceAtLeast(0)
                    Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                        lines.forEachIndexed { idx, line ->
                            val isActive = idx == activeIndex
                            Text(
                                text = line.text,
                                color = if (isActive) MintAccent else TextMuted,
                                fontSize = if (isActive) 18.sp else 15.sp,
                                fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
                                modifier = Modifier.padding(vertical = 6.dp)
                            )
                        }
                    }
                }
                lyricsState.result is LyricsResult.Plain -> {
                    Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                        Text(
                            text = lyricsState.result.text,
                            color = TextPrimary,
                            fontSize = 15.sp,
                            lineHeight = 24.sp
                        )
                    }
                }
                lyricsState.result is LyricsResult.Unavailable -> {
                    Text(
                        text = lyricsState.result.reason,
                        color = TextSecondary,
                        fontSize = 14.sp,
                        lineHeight = 21.sp
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "No lyric text or timestamps have been fabricated.",
                        color = TextMuted,
                        fontSize = 12.sp
                    )
                }
                else -> {
                    Text("No lyrics available for this track.", color = TextSecondary, fontSize = 14.sp)
                }
            }
        }
    }
}
