package com.personal.saavnplayer

import android.app.Application
import android.content.ComponentCallbacks2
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

    @Volatile private var artworkCache: MemoryCache? = null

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

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        // Never instantiate an image loader just to clear it. Disk artwork stays available.
        if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) artworkCache?.clear()
    }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizeBytes(4 * 1024 * 1024)
                    .build().also { artworkCache = it }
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
