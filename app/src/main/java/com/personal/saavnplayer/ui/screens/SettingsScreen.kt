package com.personal.saavnplayer.ui.screens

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Subject
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personal.saavnplayer.data.prefs.UserSettings
import com.personal.saavnplayer.ui.components.AmoledCard
import com.personal.saavnplayer.ui.components.MintSwitch
import com.personal.saavnplayer.ui.components.SectionDotHeader
import com.personal.saavnplayer.ui.components.SettingsActionRow
import com.personal.saavnplayer.ui.theme.HairlineDivider
import com.personal.saavnplayer.ui.theme.MintAccent
import com.personal.saavnplayer.ui.theme.TextPrimary
import com.personal.saavnplayer.ui.theme.TextSecondary

@Composable
fun SettingsScreen(
    settings: UserSettings,
    onOpenLanguagePicker: () -> Unit,
    onOpenArtistPicker: () -> Unit,
    onToggleLrclib: (Boolean) -> Unit,
    onToggleAutoplay: (Boolean) -> Unit,
    onTogglePreload: (Boolean) -> Unit,
    onOpenQualityPicker: () -> Unit,
    onToggleShuffle: (Boolean) -> Unit,
    onOpenRepeatPicker: () -> Unit,
    onToggleAmoledBlack: (Boolean) -> Unit,
    onClearSearchHistory: () -> Unit,
    onClearListeningHistory: () -> Unit,
    onClearArtworkCache: () -> Unit
) {
    var statusNotice by remember { mutableStateOf<String?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
    ) {
        // Header
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.Settings, contentDescription = null, tint = MintAccent, modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(12.dp))
                Text("Settings", color = TextPrimary, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(14.dp))
        }

        // RECOMMENDATIONS (Mint-bordered card!)
        item {
            AmoledCard(highlighted = true, cornerRadius = 22.dp) {
                SectionDotHeader(
                    label = "RECOMMENDATIONS",
                    modifier = Modifier.padding(start = 18.dp, top = 18.dp, bottom = 6.dp)
                )
                SettingsActionRow(
                    icon = Icons.Rounded.Language,
                    title = "Recommended Song Language",
                    subtitle = settings.recommendedLanguage.displayName,
                    onClick = onOpenLanguagePicker
                )
                HorizontalDivider(color = HairlineDivider, modifier = Modifier.padding(horizontal = 18.dp))
                SettingsActionRow(
                    icon = Icons.Rounded.Person,
                    title = "Preferred artists",
                    subtitle = settings.preferredArtists.joinToString { it.name }
                        .ifBlank { "Choose artists for Home" },
                    onClick = onOpenArtistPicker
                )
                HorizontalDivider(color = HairlineDivider, modifier = Modifier.padding(horizontal = 18.dp))
                SettingsActionRow(
                    icon = Icons.Rounded.Sensors,
                    title = "Autoplay",
                    subtitle = "Add linked radio songs",
                    onClick = { onToggleAutoplay(!settings.autoplayEnabled) },
                    trailing = {
                        MintSwitch(
                            checked = settings.autoplayEnabled,
                            onCheckedChange = onToggleAutoplay
                        )
                    }
                )
                Spacer(Modifier.height(4.dp))
            }
            Spacer(Modifier.height(16.dp))
        }

        // PLAYBACK
        item {
            AmoledCard(highlighted = false, cornerRadius = 22.dp) {
                SectionDotHeader(
                    label = "PLAYBACK",
                    modifier = Modifier.padding(start = 18.dp, top = 18.dp, bottom = 6.dp)
                )
                SettingsActionRow(
                    icon = Icons.Rounded.GraphicEq,
                    title = "Audio quality",
                    subtitle = settings.audioQuality.label,
                    onClick = onOpenQualityPicker
                )
                HorizontalDivider(color = HairlineDivider, modifier = Modifier.padding(horizontal = 18.dp))
                SettingsActionRow(
                    icon = Icons.Rounded.SkipNext,
                    title = "Preload next track",
                    subtitle = "Buffer a few seconds ahead. Uses extra data and memory.",
                    onClick = { onTogglePreload(!settings.preloadNextTrack) },
                    trailing = {
                        MintSwitch(
                            checked = settings.preloadNextTrack,
                            onCheckedChange = onTogglePreload
                        )
                    }
                )
                HorizontalDivider(color = HairlineDivider, modifier = Modifier.padding(horizontal = 18.dp))
                SettingsActionRow(
                    icon = Icons.Rounded.Shuffle,
                    title = "Shuffle",
                    onClick = { onToggleShuffle(!settings.shuffleEnabled) },
                    trailing = {
                        MintSwitch(
                            checked = settings.shuffleEnabled,
                            onCheckedChange = onToggleShuffle
                        )
                    }
                )
                HorizontalDivider(color = HairlineDivider, modifier = Modifier.padding(horizontal = 18.dp))
                SettingsActionRow(
                    icon = Icons.Rounded.Repeat,
                    title = "Repeat",
                    subtitle = settings.repeatMode.label,
                    onClick = onOpenRepeatPicker
                )
                Spacer(Modifier.height(4.dp))
            }
            Spacer(Modifier.height(16.dp))
        }

        item {
            AmoledCard(highlighted = false, cornerRadius = 22.dp) {
                SectionDotHeader(label = "LYRICS", modifier = Modifier.padding(start = 18.dp, top = 18.dp))
                SettingsActionRow(
                    icon = Icons.Rounded.Subject,
                    title = "LRCLIB lookup",
                    onClick = { onToggleLrclib(!settings.lrclibEnabled) },
                    trailing = { MintSwitch(checked = settings.lrclibEnabled, onCheckedChange = onToggleLrclib) }
                )
                Text(
                    "JioSaavn first. If full lyrics are missing, this option sends the song title, " +
                        "artist, album and duration to LRCLIB only while Lyrics is open.",
                    color = TextSecondary, fontSize = 13.sp, lineHeight = 19.sp,
                    modifier = Modifier.padding(start = 18.dp, end = 18.dp, bottom = 18.dp)
                )
            }
            Spacer(Modifier.height(16.dp))
        }

        // APPEARANCE
        item {
            AmoledCard(highlighted = false, cornerRadius = 22.dp) {
                SectionDotHeader(
                    label = "APPEARANCE",
                    modifier = Modifier.padding(start = 18.dp, top = 18.dp, bottom = 6.dp)
                )
                SettingsActionRow(
                    icon = Icons.Rounded.DarkMode,
                    title = "Pure AMOLED black",
                    subtitle = if (settings.amoledPureBlack) "#000000 background active" else "Near-black matte surface",
                    onClick = { onToggleAmoledBlack(!settings.amoledPureBlack) },
                    trailing = {
                        MintSwitch(
                            checked = settings.amoledPureBlack,
                            onCheckedChange = onToggleAmoledBlack
                        )
                    }
                )
                Spacer(Modifier.height(4.dp))
            }
            Spacer(Modifier.height(16.dp))
        }

        // DATA & PROVIDER
        item {
            AmoledCard(highlighted = false, cornerRadius = 22.dp) {
                SectionDotHeader(
                    label = "DATA & PROVIDER",
                    modifier = Modifier.padding(start = 18.dp, top = 18.dp, bottom = 6.dp)
                )
                SettingsActionRow(
                    icon = Icons.Rounded.Info,
                    title = "Provider adapter",
                    subtitle = "JioSaavn • Unofficial API. Lyrics availability varies by song.",
                    onClick = {},
                    trailing = {}
                )
                HorizontalDivider(color = HairlineDivider, modifier = Modifier.padding(horizontal = 18.dp))
                SettingsActionRow(
                    icon = Icons.Rounded.History,
                    title = "Clear listening history",
                    onClick = {
                        onClearListeningHistory()
                        statusNotice = "Listening history cleared."
                    }
                )
                HorizontalDivider(color = HairlineDivider, modifier = Modifier.padding(horizontal = 18.dp))
                SettingsActionRow(
                    icon = Icons.Rounded.DeleteOutline,
                    title = "Clear recent searches & image cache",
                    onClick = {
                        onClearSearchHistory()
                        onClearArtworkCache()
                        statusNotice = "Search history and artwork cache cleared."
                    }
                )
                val notice = statusNotice
                if (notice != null) {
                    Text(
                        text = notice,
                        color = MintAccent,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
                    )
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}
