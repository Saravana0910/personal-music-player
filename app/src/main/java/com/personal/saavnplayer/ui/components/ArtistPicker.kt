package com.personal.saavnplayer.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personal.saavnplayer.data.prefs.ArtistPreferences
import com.personal.saavnplayer.domain.model.AppResult
import com.personal.saavnplayer.domain.model.ArtistSummary
import com.personal.saavnplayer.ui.theme.*
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArtistPicker(
    selected: List<ArtistSummary>,
    search: suspend (String) -> AppResult<List<ArtistSummary>>,
    onSave: (List<ArtistSummary>) -> Unit,
    onDismiss: () -> Unit
) {
    var query by rememberSaveable { mutableStateOf("") }
    var draft by rememberSaveable { mutableStateOf(ArtistPreferences.encode(selected)) }
    val artists = remember(draft) { ArtistPreferences.decode(draft) }
    val term = query.trim()
    var attempt by remember { mutableIntStateOf(0) }
    var result by remember(term, attempt) { mutableStateOf<AppResult<List<ArtistSummary>>?>(null) }
    // Cancels on dismissal or edits. Never writes to Search history or changes its results.
    LaunchedEffect(term, attempt) {
        if (term.length >= 2) {
            delay(380)
            result = search(term)
        }
    }

    fun remove(id: String) {
        draft = ArtistPreferences.encode(artists.filterNot { it.id == id })
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = CardSurface
    ) {
        Column(Modifier.fillMaxWidth().imePadding().padding(horizontal = 18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Preferred artists", color = TextPrimary, fontSize = 19.sp,
                    fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                TextButton(onClick = onDismiss) { Text("Cancel", color = TextSecondary) }
                TextButton(onClick = { onSave(artists) }) { Text("Save", color = MintAccent) }
            }
            OutlinedTextField(
                value = query,
                onValueChange = { query = it.take(100) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Search artists") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = {
                    if (query.isNotEmpty()) IconButton(onClick = { query = "" }) {
                        Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                    }
                },
                shape = RoundedCornerShape(14.dp)
            )
            Text(
                "${artists.size} of ${ArtistPreferences.MAX_ARTISTS} selected for Home",
                color = TextSecondary, fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp)
            )
            if (artists.isNotEmpty()) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(artists, key = { it.id }) { artist ->
                        InputChip(
                            selected = true, onClick = { remove(artist.id) },
                            label = { Text(artist.name, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.widthIn(max = 160.dp)) },
                            trailingIcon = {
                                Icon(Icons.Rounded.Close, "Remove ${artist.name}", Modifier.size(16.dp))
                            }
                        )
                    }
                }
            }
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 360.dp), contentPadding = PaddingValues(vertical = 12.dp)) {
                val response = result
                when {
                    term.length < 2 -> item {
                        Text("Enter at least two characters to find an artist.", color = TextSecondary)
                    }
                    response == null -> item {
                        CircularProgressIndicator(Modifier.size(22.dp), color = MintAccent, strokeWidth = 2.dp)
                    }
                    response is AppResult.Error -> item {
                        ErrorBanner("Couldn’t load artists.", onRetry = { attempt++ })
                    }
                    response is AppResult.Success -> {
                        if (response.data.isEmpty()) item { Text("No artists found.", color = TextSecondary) }
                        items(response.data, key = { it.id }) { artist ->
                            val chosen = artists.any { it.id == artist.id }
                            val enabled = chosen || artists.size < ArtistPreferences.MAX_ARTISTS
                            Row(
                                Modifier.fillMaxWidth().clickable(enabled = enabled) {
                                    if (chosen) remove(artist.id)
                                    else draft = ArtistPreferences.encode(artists + artist)
                                }.padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                ArtworkImage(artist.artworkLargeUrl ?: artist.artworkSmallUrl, null, Modifier.size(44.dp), 22.dp, 120)
                                Text(artist.name, color = if (enabled) TextPrimary else TextMuted,
                                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f).padding(horizontal = 12.dp))
                                Checkbox(checked = chosen, onCheckedChange = null, enabled = enabled)
                            }
                        }
                    }
                }
            }
        }
    }
}
