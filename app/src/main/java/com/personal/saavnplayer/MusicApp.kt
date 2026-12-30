package com.personal.saavnplayer

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.personal.saavnplayer.data.local.AppDatabase
import com.personal.saavnplayer.data.local.LocalLibraryRepository
import com.personal.saavnplayer.data.prefs.SettingsRepository
import com.personal.saavnplayer.data.provider.jiosaavn.JioSaavnProvider
import com.personal.saavnplayer.domain.provider.MusicProvider
import com.personal.saavnplayer.playback.PlaybackController

class MusicApp : Application(), ImageLoaderFactory {

    lateinit var musicProvider: MusicProvider
        private set
    lateinit var libraryRepository: LocalLibraryRepository
        private set
    lateinit var settingsRepository: SettingsRepository
        private set
    lateinit var playbackController: PlaybackController
        private set

    override fun onCreate() {
        super.onCreate()
        val database = AppDatabase.getInstance(this)
        musicProvider = JioSaavnProvider()
        libraryRepository = LocalLibraryRepository(database.libraryDao())
        settingsRepository = SettingsRepository(this)
        playbackController = PlaybackController(
            context = this,
            musicProvider = musicProvider,
            libraryRepository = libraryRepository,
            settingsRepository = settingsRepository
        )
    }

    /**
     * Lightweight Coil image caching: bounded RAM (18%) and 50 MB disk cache.
     */
    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.18)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("artwork_cache"))
                    .maxSizeBytes(50L * 1024L * 1024L)
                    .build()
            }
            .crossfade(180)
            .respectCacheHeaders(false)
            .build()
    }
}
