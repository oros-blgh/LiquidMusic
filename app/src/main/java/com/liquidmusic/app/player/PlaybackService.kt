package com.liquidmusic.app.player

import android.app.PendingIntent
import android.content.Intent
import android.content.SharedPreferences
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.audiofx.AudioEffect
import android.os.Build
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
import com.liquidmusic.app.data.Extractor
import com.liquidmusic.app.data.RelatedFilter
import com.liquidmusic.app.data.MusicDb
import com.liquidmusic.app.data.Prefs
import com.liquidmusic.app.data.Settings
import com.liquidmusic.app.widget.WidgetUpdater
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.guava.future
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Owns the ExoPlayer and the queue.
 *
 * The app's UI talks to it only through a MediaController (see AppState), the
 * same way the lockscreen, notification, Bluetooth devices and widget do, so
 * all of them stay in sync.
 */
class PlaybackService : MediaSessionService() {
    private lateinit var player: ExoPlayer
    private lateinit var prefs: SharedPreferences
    private var session: MediaSession? = null
    private val db by lazy { MusicDb.get(this) }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var saveJob: Job? = null
    private var sleepJob: Job? = null
    private var widgetJob: Job? = null
    private var relatedJob: Job? = null

    /** Media IDs that already got one "re-resolve the stream URL" retry. */
    private val retried = HashSet<String>()
    private var consecutiveFailures = 0

    // =====================================================================
    // Lifecycle
    // =====================================================================

    override fun onCreate() {
        super.onCreate()
        Settings.load(this)
        prefs = Settings.prefs(this)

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
            .setHandleAudioBecomingNoisy(Settings.pauseOnDisconnect)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        player.setPlaybackSpeed(Settings.playbackSpeed)
        player.skipSilenceEnabled = Settings.skipSilence
        player.addListener(playerListener)
        prefs.registerOnSharedPreferenceChangeListener(prefListener)

        val openPlayer = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_OPEN_PLAYER, true)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        session = MediaSession.Builder(this, player)
            // The lockscreen and notification need artwork bytes, not just a URL.
            .setBitmapLoader(CacheBitmapLoader(LiquidBitmapLoader(this)))
            .setSessionActivity(openPlayer)
            .setCallback(SessionCallback())
            .build()

        openAudioEffectSession(player.audioSessionId)
        getSystemService(AudioManager::class.java).registerAudioDeviceCallback(headphoneCallback, null)
        restoreQueue()
        scheduleSleep(prefs.getLong(AppState.Key.SLEEP_UNTIL, 0L))
        startWidgetUpdates()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Liquid Music stops when it's swiped away from recents (by design).
        saveNow()
        player.pause()
        player.stop()
        stopSelf()
    }

    override fun onDestroy() {
        saveNow()
        prefs.unregisterOnSharedPreferenceChangeListener(prefListener)
        getSystemService(AudioManager::class.java).unregisterAudioDeviceCallback(headphoneCallback)
        closeAudioEffectSession(player.audioSessionId)
        scope.cancel()
        session?.release()
        session = null
        player.removeListener(playerListener)
        player.release()
        WidgetUpdater.update(this, null, false)
        super.onDestroy()
    }

    // =====================================================================
    // Settings that affect the player
    // =====================================================================

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { p, key ->
        when (key) {
            Settings.Key.SPEED -> player.setPlaybackSpeed(p.getFloat(key, 1f))
            Settings.Key.SKIP_SILENCE -> player.skipSilenceEnabled = p.getBoolean(key, false)
            Settings.Key.PAUSE_ON_DISCONNECT -> player.setHandleAudioBecomingNoisy(p.getBoolean(key, true))
            // (A removed key reads as its default, which is what "Reset settings" wants.)
            AppState.Key.SLEEP_UNTIL -> scheduleSleep(p.getLong(key, 0L))
        }
    }

    // =====================================================================
    // Player events
    // =====================================================================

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
            ) {
                scheduleSave()
            }
            if (events.containsAny(
                    Player.EVENT_TIMELINE_CHANGED,
                    Player.EVENT_MEDIA_ITEM_TRANSITION,
                    Player.EVENT_IS_PLAYING_CHANGED
                )
            ) {
                updateWidget()
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            val item = mediaItem ?: return
            // Restoring the queue at startup isn't a "play".
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED && !player.playWhenReady) return
            val track = MediaItems.toTrack(item)
            scope.launch {
                withContext(Dispatchers.IO) {
                    db.recordPlay(track.localPath ?: track.url)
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
            if (state == Player.STATE_ENDED) continueWithRelatedSongs()
        }

        override fun onAudioSessionIdChanged(audioSessionId: Int) {
            openAudioEffectSession(audioSessionId)
        }

        override fun onPlayerError(error: PlaybackException) = handleError()
    }

    /**
     * First failure of a streamed song: its stream URL probably expired, so
     * resolve it again and retry. After that, skip ahead — but give up after
     * three songs fail in a row (e.g. there's no internet).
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

    /** "Keep playing similar songs": when the queue runs out, append related songs. */
    private fun continueWithRelatedSongs() {
        if (!Settings.autoPlayRelated || player.hasNextMediaItem() || relatedJob?.isActive == true) return
        val seed = player.currentMediaItem?.let(MediaItems::toTrack) ?: return
        if (!seed.url.startsWith("http")) return
        relatedJob = scope.launch {
            val related = try {
                Extractor.getRelated(seed.url, seed.artist, seed.title)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                emptyList()
            }
            // Don't repeat anything this session already queued.
            val queued = (0 until player.mediaItemCount).map { MediaItems.toTrack(player.getMediaItemAt(it)) }
            val fresh = RelatedFilter.excluding(related, queued)
            if (fresh.isEmpty()) return@launch
            // The user may have queued or started something else while this loaded.
            if (player.playbackState != Player.STATE_ENDED || player.currentMediaItem?.mediaId != seed.url) return@launch
            trimPlayed()
            val firstNew = player.mediaItemCount
            player.addMediaItems(fresh.map { MediaItems.fromTrack(AppState.withLocal(it)) })
            player.seekToDefaultPosition(firstNew)
            player.prepare()
            player.play()
        }
    }

    /** Keeps an endless radio queue from growing forever, per the "played songs to keep" setting. */
    private fun trimPlayed() {
        val keep = Prefs.keepPlayed.value
        if (keep < 0 || player.shuffleModeEnabled || player.repeatMode != Player.REPEAT_MODE_OFF) return
        val extra = player.currentMediaItemIndex + 1 - keep
        if (extra <= 0) return
        // The current (finished) song can only go once the new ones are in, so never remove it here.
        player.removeMediaItems(0, minOf(extra, player.currentMediaItemIndex))
    }

    // =====================================================================
    // Headphones: resume on connect
    // =====================================================================

    private val headphoneTypes = buildSet {
        add(AudioDeviceInfo.TYPE_WIRED_HEADSET)
        add(AudioDeviceInfo.TYPE_WIRED_HEADPHONES)
        add(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP)
        add(AudioDeviceInfo.TYPE_USB_HEADSET)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) add(AudioDeviceInfo.TYPE_BLE_HEADSET)
    }

    private val headphoneCallback = object : AudioDeviceCallback() {
        // The callback reports already-connected devices when registered; ignore that first call.
        private var primed = false

        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
            if (!primed) {
                primed = true
                return
            }
            val isHeadphones = addedDevices.any { it.isSink && it.type in headphoneTypes }
            if (isHeadphones && Settings.resumeOnConnect && player.mediaItemCount > 0 && !player.isPlaying) {
                if (player.playbackState == Player.STATE_IDLE) player.prepare()
                player.play()
            }
        }
    }

    // =====================================================================
    // System equalizer
    // =====================================================================

    /** Lets the system equalizer (and EQ apps) attach to the player's audio. */
    private fun openAudioEffectSession(id: Int) {
        if (id == C.AUDIO_SESSION_ID_UNSET) return
        AppState.audioSessionId = id
        sendBroadcast(
            Intent(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION)
                .putExtra(AudioEffect.EXTRA_AUDIO_SESSION, id)
                .putExtra(AudioEffect.EXTRA_PACKAGE_NAME, packageName)
                .putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
        )
    }

    private fun closeAudioEffectSession(id: Int) {
        if (id == C.AUDIO_SESSION_ID_UNSET) return
        sendBroadcast(
            Intent(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION)
                .putExtra(AudioEffect.EXTRA_AUDIO_SESSION, id)
                .putExtra(AudioEffect.EXTRA_PACKAGE_NAME, packageName)
        )
    }

    // =====================================================================
    // Home-screen widget
    // =====================================================================

    private fun progressFraction(): Float {
        val d = player.duration
        return if (d > 0) (player.currentPosition.toFloat() / d).coerceIn(0f, 1f) else -1f
    }

    private fun updateWidget() {
        WidgetUpdater.update(this, player.currentMediaItem?.let(MediaItems::toTrack), player.isPlaying, progressFraction())
    }

    /** Refreshes the widget's progress bar every few seconds while playing. */
    private fun startWidgetUpdates() {
        widgetJob = scope.launch {
            while (isActive) {
                delay(8_000)
                if (player.isPlaying) updateWidget()
            }
        }
    }

    // =====================================================================
    // Saving and restoring the queue
    // =====================================================================

    private fun restoreQueue() {
        scope.launch {
            val saved = withContext(Dispatchers.IO) { db.loadQueue() }
            if (saved.isEmpty() || player.mediaItemCount > 0) return@launch
            val index = prefs.getInt(AppState.Key.QUEUE_INDEX, 0).coerceIn(0, saved.lastIndex)
            val position = prefs.getLong(AppState.Key.QUEUE_POSITION, 0L).coerceAtLeast(0L)
            player.setMediaItems(saved.map(MediaItems::fromTrack), index, position)
            player.shuffleModeEnabled = prefs.getBoolean(AppState.Key.SHUFFLE, false)
            player.repeatMode = prefs.getInt(AppState.Key.REPEAT, Player.REPEAT_MODE_OFF)
        }
    }

    private fun queueSnapshot() = (0 until player.mediaItemCount).map { MediaItems.toTrack(player.getMediaItemAt(it)) }

    private fun savePosition() {
        prefs.edit()
            .putInt(AppState.Key.QUEUE_INDEX, player.currentMediaItemIndex)
            .putLong(AppState.Key.QUEUE_POSITION, player.currentPosition)
            .putBoolean(AppState.Key.SHUFFLE, player.shuffleModeEnabled)
            .putInt(AppState.Key.REPEAT, player.repeatMode)
            .apply()
    }

    /** Debounced save: many events arrive in bursts. */
    private fun scheduleSave() {
        saveJob?.cancel()
        saveJob = scope.launch {
            delay(1_500)
            val items = queueSnapshot()
            savePosition()
            withContext(Dispatchers.IO + NonCancellable) { db.saveQueue(items) }
        }
    }

    /** Immediate save when the service is going away. The queue is small, so this is quick. */
    private fun saveNow() {
        if (!::player.isInitialized) return
        saveJob?.cancel()
        savePosition()
        try {
            db.saveQueue(queueSnapshot())
        } catch (_: Exception) {
            // Best effort while shutting down.
        }
    }

    // =====================================================================
    // Sleep timer
    // =====================================================================

    private fun scheduleSleep(until: Long) {
        sleepJob?.cancel()
        if (until <= 0L) return
        sleepJob = scope.launch {
            val wait = until - System.currentTimeMillis()
            if (wait > 0) delay(wait)
            player.pause()
            prefs.edit().putLong(AppState.Key.SLEEP_UNTIL, 0L).apply()
        }
    }

    // =====================================================================
    // Session callback
    // =====================================================================

    private inner class SessionCallback : MediaSession.Callback {
        /** Items from controllers arrive without their URI, so rebuild them from metadata. */
        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>
        ): ListenableFuture<MutableList<MediaItem>> =
            Futures.immediateFuture(mediaItems.map { MediaItems.fromTrack(MediaItems.toTrack(it)) }.toMutableList())

        /** "Play" from a headset, the widget or system media controls after the app was closed. */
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
                    prefs.getInt(AppState.Key.QUEUE_INDEX, 0).coerceIn(0, saved.lastIndex),
                    prefs.getLong(AppState.Key.QUEUE_POSITION, 0L).coerceAtLeast(0L)
                )
            }
        }
    }
}
