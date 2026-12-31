package com.personal.saavnplayer.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.personal.saavnplayer.domain.model.ArtistSummary
import com.personal.saavnplayer.domain.model.AudioQualityPreference
import com.personal.saavnplayer.domain.model.LanguageOption
import com.personal.saavnplayer.domain.model.RepeatModeOption
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "player_settings")

data class UserSettings(
    val recommendedLanguage: LanguageOption = LanguageOption.ALL,
    val autoplayEnabled: Boolean = true,
    val audioQuality: AudioQualityPreference = AudioQualityPreference.BEST_AVAILABLE,
    val shuffleEnabled: Boolean = false,
    val repeatMode: RepeatModeOption = RepeatModeOption.OFF,
    val amoledPureBlack: Boolean = true,
    val preferredArtists: List<ArtistSummary> = emptyList(),
    val lrclibEnabled: Boolean = false,
    val preloadNextTrack: Boolean = false
)

class SettingsRepository(private val context: Context) {

    private object Keys {
        val RECOMMENDED_LANGUAGE = stringPreferencesKey("recommended_language")
        val LRCLIB_ENABLED = booleanPreferencesKey("lrclib_enabled")
        val PREFERRED_ARTISTS = stringPreferencesKey("preferred_artists")
        val PRELOAD_NEXT_TRACK = booleanPreferencesKey("preload_next_track")
        val AUTOPLAY_ENABLED = booleanPreferencesKey("autoplay_enabled")
        val AUDIO_QUALITY = stringPreferencesKey("audio_quality")
        val SHUFFLE_ENABLED = booleanPreferencesKey("shuffle_enabled")
        val REPEAT_MODE = stringPreferencesKey("repeat_mode")
        val AMOLED_PURE_BLACK = booleanPreferencesKey("amoled_pure_black")
    }

    // The service needs one boolean. Avoid rebuilding artist cards for this collector.
    val preloadNextTrackFlow: Flow<Boolean> = context.settingsDataStore.data
        .map { it[Keys.PRELOAD_NEXT_TRACK] ?: false }
        .distinctUntilChanged()

    val settingsFlow: Flow<UserSettings> = context.settingsDataStore.data.map { prefs ->
        val langCode = prefs[Keys.RECOMMENDED_LANGUAGE] ?: LanguageOption.ALL_CODE
        val qualityName = prefs[Keys.AUDIO_QUALITY] ?: AudioQualityPreference.BEST_AVAILABLE.name
        val repeatName = prefs[Keys.REPEAT_MODE] ?: RepeatModeOption.OFF.name
        UserSettings(
            recommendedLanguage = LanguageOption.fromCode(langCode),
            preferredArtists = ArtistPreferences.decode(prefs[Keys.PREFERRED_ARTISTS]),
            lrclibEnabled = prefs[Keys.LRCLIB_ENABLED] ?: false,
            autoplayEnabled = prefs[Keys.AUTOPLAY_ENABLED] ?: true,
            preloadNextTrack = prefs[Keys.PRELOAD_NEXT_TRACK] ?: false,
            audioQuality = runCatching { AudioQualityPreference.valueOf(qualityName) }
                .getOrDefault(AudioQualityPreference.BEST_AVAILABLE),
            shuffleEnabled = prefs[Keys.SHUFFLE_ENABLED] ?: false,
            repeatMode = runCatching { RepeatModeOption.valueOf(repeatName) }
                .getOrDefault(RepeatModeOption.OFF),
            amoledPureBlack = prefs[Keys.AMOLED_PURE_BLACK] ?: true
        )
    }

    suspend fun setRecommendedLanguage(language: LanguageOption) {
        context.settingsDataStore.edit { it[Keys.RECOMMENDED_LANGUAGE] = language.code }
    }

    suspend fun setLrclibEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.LRCLIB_ENABLED] = enabled }
    }

    suspend fun setPreferredArtists(artists: List<ArtistSummary>) {
        context.settingsDataStore.edit { prefs ->
            if (artists.isEmpty()) prefs.remove(Keys.PREFERRED_ARTISTS)
            else prefs[Keys.PREFERRED_ARTISTS] = ArtistPreferences.encode(artists)
        }
    }

    suspend fun setPreloadNextTrack(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.PRELOAD_NEXT_TRACK] = enabled }
    }

    suspend fun setAutoplayEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.AUTOPLAY_ENABLED] = enabled }
    }

    suspend fun setAudioQuality(quality: AudioQualityPreference) {
        context.settingsDataStore.edit { it[Keys.AUDIO_QUALITY] = quality.name }
    }

    suspend fun setShuffleEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.SHUFFLE_ENABLED] = enabled }
    }

    suspend fun setRepeatMode(mode: RepeatModeOption) {
        context.settingsDataStore.edit { it[Keys.REPEAT_MODE] = mode.name }
    }

    suspend fun setAmoledPureBlack(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.AMOLED_PURE_BLACK] = enabled }
    }
}
