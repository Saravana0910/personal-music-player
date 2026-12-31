package com.personal.saavnplayer.playback

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.personal.saavnplayer.MainActivity
import com.personal.saavnplayer.MusicApp
import com.personal.saavnplayer.R
import com.personal.saavnplayer.data.provider.jiosaavn.JioSaavnEndpoints
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/**
 * Independent Media3 MediaSessionService owning the single ExoPlayer instance.
 * Handles background playback, lock-screen controls, Bluetooth headset buttons,
 * audio focus, becoming-noisy pauses, and notification lifecycle.
 */
class PlaybackService : MediaSessionService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var preloadListener: Player.Listener? = null
    private var streamMonitor: StreamMonitor? = null
    private var mediaSession: MediaSession? = null
    private var player: ExoPlayer? = null

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel()

        val httpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()

        val dataSourceFactory = OkHttpDataSource.Factory(httpClient)
            .setUserAgent(JioSaavnEndpoints.USER_AGENTS.first())

        val audioAttributes = AudioAttributes.Builder()
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .setUsage(C.USAGE_MEDIA)
            .build()

        // Use the same Media3 progressive extractor and OkHttp data source as before.
        // More frequent loading checks avoid reading a full 1 MiB per audio buffer decision.
        val monitor = StreamMonitor(serviceScope, (application as MusicApp).playbackController)
        val sources = ProgressiveMediaSource.Factory(dataSourceFactory, monitor.factory)
            .setContinueLoadingCheckIntervalBytes(BufferPolicy.CHECK_INTERVAL_BYTES)
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                BufferPolicy.MIN_BUFFER_MS,
                BufferPolicy.MAX_BUFFER_MS,
                DefaultLoadControl.DEFAULT_BUFFER_FOR_PLAYBACK_MS,
                DefaultLoadControl.DEFAULT_BUFFER_FOR_PLAYBACK_AFTER_REBUFFER_MS
            )
            .setTargetBufferBytes(BufferPolicy.TARGET_BYTES)
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()
        val exoPlayer = ExoPlayer.Builder(this)
            .setMediaSourceFactory(sources)
            .setLoadControl(loadControl)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()

        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val sessionActivity = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val session = MediaSession.Builder(this, exoPlayer)
            .setSessionActivity(sessionActivity)
            .build()

        val notificationProvider = DefaultMediaNotificationProvider.Builder(this)
            .setChannelId(CHANNEL_ID)
            .build()
        setMediaNotificationProvider(notificationProvider)

        player = exoPlayer
        streamMonitor = monitor
        monitor.attach(exoPlayer)
        mediaSession = session
        observePreloadPreference(exoPlayer)
    }

    @OptIn(UnstableApi::class)
    private fun observePreloadPreference(exo: ExoPlayer) {
        val enabledConfig = ExoPlayer.PreloadConfiguration(BufferPolicy.NEXT_TRACK_US)
        var enabled = false
        var active = false

        // Media3 chooses the actual successor and defers extra work to current playback.
        // Switching this setting never changes the playlist, playback position or player.
        fun update(orderChanged: Boolean = false) {
            val wanted = BufferPolicy.shouldPreload(
                enabled, exo.isPlaying, exo.repeatMode == Player.REPEAT_MODE_ONE,
                exo.currentMediaItemIndex, exo.nextMediaItemIndex
            )
            if (active && (!wanted || orderChanged)) {
                exo.setPreloadConfiguration(ExoPlayer.PreloadConfiguration.DEFAULT)
                active = false
            }
            if (wanted && !active) {
                exo.setPreloadConfiguration(enabledConfig)
                active = true
            }
        }

        val listener = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                if (!enabled && !active) return
                update(events.contains(Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED) ||
                    events.contains(Player.EVENT_REPEAT_MODE_CHANGED))
            }
        }
        preloadListener = listener
        exo.addListener(listener)
        serviceScope.launch {
            (application as MusicApp).settingsRepository.preloadNextTrackFlow.collect {
                enabled = it
                update()
            }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val currentPlayer = mediaSession?.player
        (application as MusicApp).playbackController.savePosition()
        if (currentPlayer == null || !currentPlayer.playWhenReady || currentPlayer.mediaItemCount == 0 ||
            currentPlayer.playbackState == Player.STATE_ENDED || currentPlayer.playbackState == Player.STATE_IDLE) {
            // stopSelf alone leaves a service alive while its app-scoped controller is bound.
            (application as MusicApp).playbackController.releaseInactiveSession()
            stopSelf()
        }
    }

    override fun onDestroy() {
        serviceScope.cancel()
        preloadListener?.let { player?.removeListener(it) }
        preloadListener = null
        streamMonitor?.detach()
        streamMonitor = null
        player?.release()
        mediaSession?.release()
        mediaSession = null
        player = null
        super.onDestroy()
    }

    private fun ensureNotificationChannel() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        val existing = manager.getNotificationChannel(CHANNEL_ID)
        if (existing == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.playback_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.playback_channel_description)
                setShowBadge(false)
            }
            manager.createNotificationChannel(channel)
        }
    }

    companion object {
        const val CHANNEL_ID = "music_playback_channel"
    }
}
