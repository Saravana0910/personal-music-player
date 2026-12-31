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
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personal.saavnplayer.data.provider.lyrics.LineTimings
import com.personal.saavnplayer.domain.model.LyricLine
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
    onSelectIndex: (Int, String) -> Unit,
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
                                .clickable { onSelectIndex(index, song.id) }
                                .padding(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ArtworkImage(song.bestArtwork(true), song.title, Modifier.size(42.dp), 8.dp, 120)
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
    trackTitle: String,
    currentPositionMs: () -> Long,
    lrclibEnabled: Boolean,
    onRetry: () -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = CardSurface
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().heightIn(max = 560.dp)
                .padding(horizontal = 22.dp).padding(bottom = 24.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Lyrics", color = TextPrimary, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
                    Text(trackTitle, color = TextSecondary, fontSize = 13.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (lyricsState.isLoading) {
                    CircularProgressIndicator(Modifier.size(20.dp), color = MintAccent, strokeWidth = 2.dp)
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close", tint = TextSecondary)
                }
            }
            HorizontalDivider(color = HairlineDivider, modifier = Modifier.padding(vertical = 14.dp))
            val result = lyricsState.result
            val source = when {
                result is LyricsResult.Excerpt -> "JioSaavn · Excerpt only"
                result is LyricsResult.Plain || result is LyricsResult.Synced ->
                    if (lyricsState.fromLrclib) "LRCLIB" else "JioSaavn"
                else -> null
            }
            if (source != null) {
                Text(source, color = MintAccent, fontSize = 13.sp, modifier = Modifier.padding(bottom = 10.dp))
            }
            if (lyricsState.notice != null) {
                Text(lyricsState.notice, color = TextSecondary, fontSize = 14.sp, modifier = Modifier.padding(bottom = 8.dp))
            }
            if (lyricsState.error != null || result is LyricsResult.Unavailable) {
                val message = lyricsState.error ?: (result as? LyricsResult.Unavailable)?.reason.orEmpty()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(message, color = TextSecondary, fontSize = 14.sp,
                        lineHeight = 21.sp, modifier = Modifier.weight(1f))
                    TextButton(onClick = onRetry) { Text("Retry", color = MintAccent) }
                }
            }
            if (!lrclibEnabled && !lyricsState.isLoading &&
                result !is LyricsResult.Plain && result !is LyricsResult.Synced) {
                Text("For a full lyrics lookup, enable LRCLIB in Settings → Lyrics.",
                    color = TextSecondary, fontSize = 13.sp, lineHeight = 19.sp,
                    modifier = Modifier.padding(vertical = 10.dp))
            }
            key(lyricsState.songId) {
                when (result) {
                    is LyricsResult.Synced -> TimedLines(result.lines, currentPositionMs)
                    is LyricsResult.Plain -> PlainLines(result.text)
                    is LyricsResult.Excerpt -> PlainLines(result.text)
                    else -> Unit
                }
            }
        }
    }
}

@Composable
private fun PlainLines(text: String) {
    val lines = remember(text) { text.lines() }
    LazyColumn(Modifier.fillMaxWidth()) {
        itemsIndexed(lines) { _, line ->
            Text(line, color = TextPrimary, fontSize = 16.sp, lineHeight = 25.sp,
                modifier = Modifier.padding(vertical = 2.dp))
        }
    }
}

@Composable
private fun TimedLines(lines: List<LyricLine>, position: () -> Long) {
    val scroll = rememberLazyListState()
    val clock by rememberUpdatedState(position)
    val active by remember(lines) {
        derivedStateOf { LineTimings.activeIndex(lines, clock()) }
    }
    LaunchedEffect(active) {
        val target = (active - 1).coerceAtLeast(0)
        if (kotlin.math.abs(scroll.firstVisibleItemIndex - target) > 5) scroll.scrollToItem(target)
        else scroll.animateScrollToItem(target)
    }
    LazyColumn(Modifier.fillMaxWidth(), state = scroll) {
        itemsIndexed(lines) { index, line ->
            val highlight = index == active
            Text(
                line.text, color = if (highlight) MintAccent else TextMuted,
                fontSize = 17.sp, lineHeight = 24.sp,
                fontWeight = if (highlight) FontWeight.SemiBold else FontWeight.Normal,
                modifier = Modifier.padding(vertical = 7.dp)
            )
        }
    }
}
