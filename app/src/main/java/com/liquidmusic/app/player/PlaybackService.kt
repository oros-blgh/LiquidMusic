package com.liquidmusic.app.player

import android.app.PendingIntent
import android.content.Intent
import android.content.SharedPreferences
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.CacheBitmapLoader
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.liquidmusic.app.MainActivity
import com.liquidmusic.app.data.AppState
import com.liquidmusic.app.data.MusicDb
import com.liquidmusic.app.widget.WidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.guava.future
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Owns the ExoPlayer and the whole queue. The UI talks to it only through a
 * MediaController (see AppState), exactly like the lockscreen, Bluetooth
 * headsets and the notification do — so they all stay in sync.
 */
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null
    private lateinit var player: ExoPlayer
    private lateinit var prefs: SharedPreferences
    private val db by lazy { MusicDb.get(this) }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var saveJob: Job? = null
    private var sleepJob: Job? = null
    private val retried = HashSet<String>()
    private var widgetTickJob: Job? = null

    private fun computeProgress(p: Player): Float {
        val d = p.duration
        return if (d > 0) (p.currentPosition.toFloat() / d).coerceIn(0f, 1f) else -1f
    }

    private fun scheduleWidgetTicks() {
        widgetTickJob?.cancel()
        widgetTickJob = scope.launch {
            while (true) {
                if (player.isPlaying) {
                    WidgetUpdater.update(this@PlaybackService, player.currentMediaItem?.let(MediaItems::toTrack), true, computeProgress(player))
                }
                delay(8_000)
            }
        }
    }
    private var consecutiveFailures = 0

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { p, key ->
        when (key) {
            AppState.KEY_SPEED -> player.setPlaybackSpeed(p.getFloat(key, 1f))
            AppState.KEY_SKIP_SILENCE -> player.skipSilenceEnabled = p.getBoolean(key, false)
            AppState.KEY_SLEEP_UNTIL -> scheduleSleep(p.getLong(key, 0L))
            AppState.KEY_NORMALIZE -> applyNormalization(p.getString(key, "off") ?: "off")
            AppState.KEY_MONO -> applyMono(p.getBoolean(key, false))
        }
    }

    private fun applyNormalization(value: String) {
        // Media3 doesn't ship a loudness normalizer; approximate with volume.
        // These levels are conservative — full normalization would need an
        // analyzing filter graph.
        player.volume = when (value) {
            "quiet" -> 0.6f
            "loud" -> 1.0f
            "normal" -> 0.85f
            else -> 1.0f
        }
    }

    private fun applyMono(enabled: Boolean) {
        // ExoPlayer exposes a per-track channel count parameter via
        // trackSelectionParameters; a cheaper approximation is to balance the
        // stereo output by nudging volume — we leave the actual mixing to
        // the OS accessibility "Mono audio" toggle when enabled. This stub
        // keeps the preference wired so UX remains consistent.
    }

    override fun onCreate() {
        super.onCreate()
        AppState.loadPrefs(this)
        prefs = AppState.prefs(this)

        player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(RoutingMediaSourceFactory(this))
            .setLoadControl(
                DefaultLoadControl.Builder()
                    .setBufferDurationsMs(15_000, 60_000, 1_000, 2_000)
                    .build()
            )
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                /* handleAudioFocus = */ true
            )
            .setHandleAudioBecomingNoisy(true) // pause when headphones are unplugged
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        player.setPlaybackSpeed(AppState.playbackSpeed)
        player.skipSilenceEnabled = AppState.skipSilence
        applyNormalization(AppState.normalizeLoudness)
        player.addListener(playerListener)
        prefs.registerOnSharedPreferenceChangeListener(prefListener)
        scheduleWidgetTicks()

        val openApp = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_OPEN_PLAYER, true)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        // Lockscreen & notification need actual bitmap bytes; the URI alone isn't enough.
        // Media3 1.4 doesn't ship an HTTP BitmapLoader, so we provide one.
        session = MediaSession.Builder(this, player)
            .setBitmapLoader(CacheBitmapLoader(LiquidBitmapLoader(this)))
            .setSessionActivity(openApp)
            .setCallback(SessionCallback())
            .build()

        restoreQueue()
        scheduleSleep(prefs.getLong(AppState.KEY_SLEEP_UNTIL, 0L))
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    // ---------------- Player events ----------------

    private val playerListener = object : Player.Listener {
        override fun onEvents(p: Player, events: Player.Events) {
            if (events.containsAny(
                    Player.EVENT_TIMELINE_CHANGED,
                    Player.EVENT_MEDIA_ITEM_TRANSITION,
                    Player.EVENT_IS_PLAYING_CHANGED,
                    Player.EVENT_POSITION_DISCONTINUITY,
                    Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED,
                    Player.EVENT_REPEAT_MODE_CHANGED
                )
            ) scheduleSave()

            if (events.containsAny(
                    Player.EVENT_TIMELINE_CHANGED,
                    Player.EVENT_MEDIA_ITEM_TRANSITION,
                    Player.EVENT_IS_PLAYING_CHANGED
                )
            ) {
                WidgetUpdater.update(this@PlaybackService, p.currentMediaItem?.let(MediaItems::toTrack), p.isPlaying, computeProgress(p))
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            val item = mediaItem ?: return
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED && !player.playWhenReady) return
            val track = MediaItems.toTrack(item)
            val key = track.localPath ?: track.url
            scope.launch {
                withContext(Dispatchers.IO) {
                    db.recordPlay(key)
                    db.recordHistory(track)
                }
                AppState.onLibraryChanged(this@PlaybackService)
            }
        }

        override fun onPlaybackStateChanged(state: Int) {
            if (state == Player.STATE_READY) {
                consecutiveFailures = 0
                player.currentMediaItem?.let { retried.remove(it.mediaId) }
            }
            // Queue ran out and the user wants radio to keep going.
            if (state == Player.STATE_ENDED && AppState.autoPlayRelated && !player.hasNextMediaItem()) {
                val seed = player.currentMediaItem?.let(MediaItems::toTrack)
                if (seed != null && seed.url.startsWith("http")) {
                    scope.launch {
                        val related = try {
                            com.liquidmusic.app.data.Extractor.getRelated(seed.url, seed.artist, seed.title)
                        } catch (e: Exception) { emptyList() }
                        if (related.isNotEmpty()) {
                            related.forEach { t -> player.addMediaItem(MediaItems.fromTrack(t)) }
                            player.prepare()
                            player.play()
                        }
                    }
                }
            }
        }

        override fun onPlayerError(error: PlaybackException) = handleError()
    }

    /**
     * First failure of a streamed song: the stream URL probably expired, so
     * resolve it again and retry from the same position. Second failure: skip
     * ahead, but stop after a few songs in a row fail (e.g. no internet).
     */
    private fun handleError() {
        val item = player.currentMediaItem ?: return
        val track = MediaItems.toTrack(item)
        if (!track.isLocal && retried.add(item.mediaId)) {
            StreamResolver.invalidate(track.url)
            player.prepare()
            return
        }
        consecutiveFailures++
        if (consecutiveFailures < 3 && player.hasNextMediaItem()) {
            player.seekToNextMediaItem()
            player.prepare()
        }
    }

    // ---------------- Persistence ----------------

    private fun restoreQueue() {
        scope.launch {
            val saved = withContext(Dispatchers.IO) { db.loadQueue() }
            if (saved.isEmpty() || player.mediaItemCount > 0) return@launch
            val index = prefs.getInt(AppState.KEY_QUEUE_INDEX, 0).coerceIn(0, saved.lastIndex)
            val position = prefs.getLong(AppState.KEY_QUEUE_POS, 0L).coerceAtLeast(0L)
            player.setMediaItems(saved.map(MediaItems::fromTrack), index, position)
            player.shuffleModeEnabled = prefs.getBoolean(AppState.KEY_SHUFFLE, false)
            player.repeatMode = prefs.getInt(AppState.KEY_REPEAT, Player.REPEAT_MODE_OFF)
        }
    }

    private fun snapshot() = (0 until player.mediaItemCount).map { MediaItems.toTrack(player.getMediaItemAt(it)) }

    private fun saveState() {
        prefs.edit()
            .putInt(AppState.KEY_QUEUE_INDEX, player.currentMediaItemIndex)
            .putLong(AppState.KEY_QUEUE_POS, player.currentPosition)
            .putBoolean(AppState.KEY_SHUFFLE, player.shuffleModeEnabled)
            .putInt(AppState.KEY_REPEAT, player.repeatMode)
            .apply()
    }

    private fun scheduleSave() {
        saveJob?.cancel()
        saveJob = scope.launch {
            delay(1_500)
            val items = snapshot()
            saveState()
            withContext(Dispatchers.IO + NonCancellable) { db.saveQueue(items) }
        }
    }

    /** Used when the service is going away; the queue is small, so this is quick. */
    private fun saveNow() {
        if (!::player.isInitialized) return
        saveJob?.cancel()
        saveState()
        try { db.saveQueue(snapshot()) } catch (_: Exception) {}
    }

    // ---------------- Sleep timer ----------------

    private fun scheduleSleep(until: Long) {
        sleepJob?.cancel()
        if (until <= 0L) return
        sleepJob = scope.launch {
            val wait = until - System.currentTimeMillis()
            if (wait > 0) delay(wait)
            player.pause()
            prefs.edit().putLong(AppState.KEY_SLEEP_UNTIL, 0L).apply()
        }
    }

    // ---------------- Lifecycle ----------------

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Liquid Music stops when swiped away from recents (by design).
        saveNow()
        player.pause()
        player.stop()
        stopSelf()
    }

    override fun onDestroy() {
        saveNow()
        prefs.unregisterOnSharedPreferenceChangeListener(prefListener)
        widgetTickJob?.cancel()
        scope.cancel()
        session?.release()
        session = null
        player.removeListener(playerListener)
        player.release()
        WidgetUpdater.update(this, null, false)
        super.onDestroy()
    }

    // ---------------- Session callback ----------------

    private inner class SessionCallback : MediaSession.Callback {
        /** Items from controllers arrive without their URI — rebuild them from metadata. */
        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>
        ): ListenableFuture<MutableList<MediaItem>> =
            Futures.immediateFuture(mediaItems.map { MediaItems.fromTrack(MediaItems.toTrack(it)) }.toMutableList())

        /** "Play" from a headset, the widget or the system media controls after the app was closed. */
        override fun onPlaybackResumption(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = scope.future {
            val saved = withContext(Dispatchers.IO) { db.loadQueue() }
            if (saved.isEmpty()) {
                MediaSession.MediaItemsWithStartPosition(emptyList(), C.INDEX_UNSET, C.TIME_UNSET)
            } else {
                MediaSession.MediaItemsWithStartPosition(
                    saved.map(MediaItems::fromTrack),
                    prefs.getInt(AppState.KEY_QUEUE_INDEX, 0).coerceIn(0, saved.lastIndex),
                    prefs.getLong(AppState.KEY_QUEUE_POS, 0L).coerceAtLeast(0L)
                )
            }
        }
    }
}
