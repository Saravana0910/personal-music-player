package com.personal.saavnplayer.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personal.saavnplayer.domain.model.AppResult
import com.personal.saavnplayer.domain.model.Song
import com.personal.saavnplayer.domain.model.SongCredits
import com.personal.saavnplayer.playback.StreamInfo
import com.personal.saavnplayer.ui.components.ArtworkImage
import com.personal.saavnplayer.ui.components.formatTimeMs
import com.personal.saavnplayer.ui.theme.CardSurface
import com.personal.saavnplayer.ui.theme.CardSurfaceElevated
import com.personal.saavnplayer.ui.theme.HairlineDivider
import com.personal.saavnplayer.ui.theme.MintAccent
import com.personal.saavnplayer.ui.theme.TextPrimary
import com.personal.saavnplayer.ui.theme.TextSecondary
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SongInfoSheet(
    song: Song,
    requested: String?,
    durationMs: Long,
    stream: StreamInfo?,
    loadCredits: suspend (String) -> AppResult<SongCredits>,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = CardSurface
    ) {
        key(song.id) {
            var result by remember { mutableStateOf<AppResult<SongCredits>?>(null) }
            var attempt by remember { mutableIntStateOf(0) }
            LaunchedEffect(song.id, attempt) {
                result = null
                result = loadCredits(song.id)
            }
            val extra = (result as? AppResult.Success<SongCredits>)?.data
            val error = result as? AppResult.Error
            val length = durationMs.takeIf { it > 0 } ?: (song.durationSec * 1_000L)
            Column(
                Modifier.fillMaxWidth().heightIn(max = 700.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp).padding(bottom = 24.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Song & stream info", color = TextPrimary, fontSize = 20.sp,
                        fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close", tint = TextSecondary)
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ArtworkImage(song.bestArtwork(true), null, Modifier.size(58.dp), 10.dp, 160)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(song.title, color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
                        Text(song.artistNames, color = MintAccent, fontSize = 15.sp)
                    }
                }
                SectionTitle("Audio stream")
                StreamReadout(requested, stream)
                SectionTitle("Song credits")
                InfoLine("Album", extra?.album ?: song.albumName)
                InfoLine("Artists", song.artistNames)
                extra?.peopleByRole?.forEach { (role, people) -> InfoLine(role, people) }
                InfoLine("Released", extra?.release ?: song.year)
                InfoLine("Language", song.language?.replaceFirstChar { it.uppercase() })
                InfoLine("Duration", length.takeIf { it > 0L }?.let(::formatTimeMs))
                InfoLine("Label", extra?.label)
                InfoLine("Source", "JioSaavn")
                if (result == null) {
                    Text("Loading credits…", color = TextSecondary, fontSize = 14.sp)
                } else if (error != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(error.message, color = TextSecondary, fontSize = 14.sp, modifier = Modifier.weight(1f))
                        TextButton(onClick = { attempt++ }) { Text("Retry", color = MintAccent) }
                    }
                }
                extra?.copyright?.let {
                    Text(it, color = TextSecondary, fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp))
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(label: String) {
    Text(label, color = MintAccent, fontWeight = FontWeight.SemiBold, fontSize = 15.sp,
        modifier = Modifier.padding(top = 20.dp, bottom = 10.dp))
}

private fun kbps(bps: Long): String = String.format(Locale.ROOT, "%.1f kbps", bps / 1000.0)

private fun codecLabel(mime: String?, codec: String?): String = when (mime) {
    "audio/mp4a-latm", "audio/aac" -> "AAC"
    "audio/mpeg" -> "MP3"
    "audio/opus" -> "Opus"
    "audio/flac" -> "FLAC"
    "audio/vorbis" -> "Vorbis"
    "audio/raw" -> "PCM"
    else -> codec ?: mime ?: "Unknown"
}

@Composable
private fun StreamReadout(requested: String?, stream: StreamInfo?) {
    val sample = stream?.reading
    Column(
        Modifier.fillMaxWidth().background(CardSurfaceElevated, RoundedCornerShape(16.dp))
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        InfoLine("Requested quality", requested ?: "Unknown")
        InfoLine("Measured bitrate", sample?.let { "≈ ${kbps(it.measuredBps)}" } ?: "Unavailable", true)
        Text(
            when {
                stream == null -> "Play this track to read its audio format."
                sample == null -> "A measurement needs eight continuous seconds of encoded audio."
                else -> "Based on ${sample.windowUs / 1_000_000L} seconds of encoded audio. Bitrate can vary across the track."
            },
            color = TextSecondary, fontSize = 13.sp, lineHeight = 18.sp,
            modifier = Modifier.padding(bottom = 10.dp)
        )
        HorizontalDivider(color = HairlineDivider)
        Spacer(Modifier.height(6.dp))
        InfoLine("Reported average", stream?.reportedBps?.let { kbps(it.toLong()) } ?: "Unknown")
        InfoLine("Reported peak", stream?.peakBps?.let { kbps(it.toLong()) })
        val codec = codecLabel(stream?.mime, stream?.codec)
        InfoLine("Codec", codec)
        InfoLine("Codec ID", stream?.codec?.takeIf { it != codec })
        InfoLine("Audio type", stream?.mime?.takeIf { it != codec })
        InfoLine("Container", stream?.container)
        InfoLine("Sample rate", stream?.sampleRateHz?.let { "$it Hz" } ?: "Unknown")
        InfoLine("Channels", when (val count = stream?.channels) {
            1 -> "Mono · 1"
            2 -> "Stereo · 2"
            null -> "Unknown"
            else -> count.toString()
        })
    }
}

@Composable
private fun InfoLine(label: String, value: String?, highlight: Boolean = false) {
    if (value.isNullOrBlank()) return
    Row(
        Modifier.fillMaxWidth().padding(vertical = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(label, color = TextSecondary, fontSize = 14.sp, modifier = Modifier.weight(0.44f))
        Text(value, color = if (highlight) MintAccent else TextPrimary, fontSize = 15.sp,
            fontWeight = if (highlight) FontWeight.SemiBold else FontWeight.Medium,
            textAlign = TextAlign.End, modifier = Modifier.weight(0.56f))
    }
}
