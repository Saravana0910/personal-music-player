package com.personal.saavnplayer.data.local

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first

// Isolate checkpoint writes from user settings so a save cannot trigger UI or player work.
private val Context.bookmarks by preferencesDataStore(name = "last_playback")

internal data class ResumePoint(val songId: String, val positionMs: Long, val durationMs: Long) {
    fun startMs(): Long = when {
        positionMs <= 0L -> 0L
        durationMs > 0L && positionMs >= durationMs -> 0L
        else -> positionMs
    }
}

/** Room already stores the recent song. Keep just its key and progress here. */
internal class PlaybackBookmarks(private val context: Context) {
    private val id = stringPreferencesKey("song_id")
    private val position = longPreferencesKey("position_ms")
    private val duration = longPreferencesKey("duration_ms")

    suspend fun read(): ResumePoint? {
        val snapshot = context.bookmarks.data.first()
        val songId = snapshot[id]?.takeIf { it.isNotBlank() } ?: return null
        return ResumePoint(songId, snapshot[position] ?: 0L, snapshot[duration] ?: 0L)
    }

    suspend fun write(point: ResumePoint?) {
        context.bookmarks.edit { prefs ->
            if (point == null) {
                prefs.clear()
            } else {
                prefs[id] = point.songId
                prefs[position] = point.startMs()
                prefs[duration] = point.durationMs.coerceAtLeast(0L)
            }
        }
    }
}
