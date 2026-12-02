package com.liquidmusic.app.data

import android.content.ComponentName
import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.Util
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.liquidmusic.app.player.MediaItems
import com.liquidmusic.app.player.PlaybackService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * UI-facing state. Playback state mirrors the PlaybackService's player via a
 * MediaController; every playback command goes through that controller.
 * All state here is Compose state and must be written on the main thread.
 */
/** Song whose action sheet is open; playlist info enables "Remove from this playlist". */
data class SheetRequest(
    val track: Track,
    val libraryTrack: LibraryTrack? = null,
    val playlistId: Long? = null,
    val playlistPosition: Int? = null
)

object AppState {
    // ---------- Preference keys ----------
    const val PREFS = "liquid_prefs"
    const val KEY_ACCENT = "accent_hex"
    const val KEY_SPEED = "playback_speed"
    const val KEY_SKIP_SILENCE = "skip_silence"
    const val KEY_OFFLINE_BADGE = "offline_badge"
    const val KEY_QUALITY = "media_quality"
    const val KEY_WIFI_ONLY = "wifi_only_downloads"
    const val KEY_SLEEP_UNTIL = "sleep_until"
    const val KEY_QUEUE_INDEX = "queue_index"
    const val KEY_QUEUE_POS = "queue_pos"
    const val KEY_SHUFFLE = "shuffle"
    const val KEY_REPEAT = "repeat_mode"
    const val KEY_RECENT = "recent_searches_ordered"
    const val KEY_PERMS_ASKED = "perms_asked"
    const val KEY_THEME_VARIANT = "theme_variant"
    const val KEY_NORMALIZE = "normalize_loudness"
    const val KEY_RESUME_HEADPHONES = "resume_headphones"
    const val KEY_HAPTICS = "haptics"
    const val KEY_MONO = "mono_audio"
    const val KEY_LYRICS_ON_OPEN = "lyrics_default_open"
    const val KEY_DOWNLOAD_QUALITY = "download_quality"
    const val KEY_CACHE_MB = "cache_mb"
    const val KEY_STATS_HUD = "stats_hud"
    const val KEY_AUTO_PLAY_RELATED = "auto_play_related"

    fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    // ---------- Settings ----------
    var accentColor by mutableStateOf(com.liquidmusic.app.ui.theme.LiquidColors.Mercury); private set
    var playbackSpeed by mutableFloatStateOf(1f); private set
    var skipSilence by mutableStateOf(false); private set
    var showOfflineBadge by mutableStateOf(true); private set
    var mediaQuality by mutableStateOf("medium"); private set // low / medium / high
    var wifiOnlyDownloads by mutableStateOf(false); private set

    // --- Extended settings ---
    /** Surface theme: "deep" (default inky navy), "midnight" (pure black), "ink" (warm sepia-dark). */
    var themeVariant by mutableStateOf("deep"); private set
    /** Loudness normalization: "off", "quiet", "normal", "loud". Sets ExoPlayer target gain. */
    var normalizeLoudness by mutableStateOf("off"); private set
    /** Auto-resume playback when headphones reconnect. */
    var resumeOnHeadphones by mutableStateOf(false); private set
    var hapticsEnabled by mutableStateOf(true); private set
    var monoAudio by mutableStateOf(false); private set
    /** Show lyrics by default when opening the full player if they exist. */
    var lyricsOnOpen by mutableStateOf(false); private set
    /** "low" / "medium" / "high" / "same" (match streaming). */
    var downloadQuality by mutableStateOf("same"); private set
    /** Stream cache size in megabytes (default 512). */
    var cacheMb by mutableFloatStateOf(512f); private set
    /** Technical HUD on the player (codec, bitrate, buffer). */
    var statsHud by mutableStateOf(false); private set
    /** Automatically queue related songs when the queue runs out. */
    var autoPlayRelated by mutableStateOf(true); private set

    @Volatile private var prefsLoaded = false

    /** Safe to call from anywhere (activity, service, worker); only loads once. */
    fun loadPrefs(context: Context) {
        if (prefsLoaded) return
        val p = prefs(context)
        accentColor = parseHex(p.getString(KEY_ACCENT, null)) ?: com.liquidmusic.app.ui.theme.LiquidColors.Mercury
        playbackSpeed = p.getFloat(KEY_SPEED, 1f)
        skipSilence = p.getBoolean(KEY_SKIP_SILENCE, false)
        showOfflineBadge = p.getBoolean(KEY_OFFLINE_BADGE, true)
        mediaQuality = p.getString(KEY_QUALITY, "medium") ?: "medium"
        wifiOnlyDownloads = p.getBoolean(KEY_WIFI_ONLY, false)
        sleepUntil = p.getLong(KEY_SLEEP_UNTIL, 0L)
        themeVariant = p.getString(KEY_THEME_VARIANT, "deep") ?: "deep"
        normalizeLoudness = p.getString(KEY_NORMALIZE, "off") ?: "off"
        resumeOnHeadphones = p.getBoolean(KEY_RESUME_HEADPHONES, false)
        hapticsEnabled = p.getBoolean(KEY_HAPTICS, true)
        monoAudio = p.getBoolean(KEY_MONO, false)
        lyricsOnOpen = p.getBoolean(KEY_LYRICS_ON_OPEN, false)
        downloadQuality = p.getString(KEY_DOWNLOAD_QUALITY, "same") ?: "same"
        cacheMb = p.getFloat(KEY_CACHE_MB, 512f)
        statsHud = p.getBoolean(KEY_STATS_HUD, false)
        autoPlayRelated = p.getBoolean(KEY_AUTO_PLAY_RELATED, true)
        prefsLoaded = true
    }

    private fun parseHex(hex: String?): Color? =
        try { hex?.let { Color(android.graphics.Color.parseColor("#$it")) } } catch (e: Exception) { null }

    fun setAccent(context: Context, color: Color) {
        accentColor = color
        val hex = String.format("%06X", color.toArgb() and 0xFFFFFF)
        prefs(context).edit().putString(KEY_ACCENT, hex).apply()
    }

    /** The service picks up speed / skip-silence changes through its preference listener. */
    fun setSpeed(context: Context, speed: Float) {
        playbackSpeed = speed
        prefs(context).edit().putFloat(KEY_SPEED, speed).apply()
    }

    fun setSkipSilence(context: Context, enabled: Boolean) {
        skipSilence = enabled
        prefs(context).edit().putBoolean(KEY_SKIP_SILENCE, enabled).apply()
    }

    fun setOfflineBadge(context: Context, enabled: Boolean) {
        showOfflineBadge = enabled
        prefs(context).edit().putBoolean(KEY_OFFLINE_BADGE, enabled).apply()
    }

    fun setMediaQuality(context: Context, quality: String) {
        mediaQuality = quality
        prefs(context).edit().putString(KEY_QUALITY, quality).apply()
    }

    fun setWifiOnlyDownloads(context: Context, enabled: Boolean) {
        wifiOnlyDownloads = enabled
        prefs(context).edit().putBoolean(KEY_WIFI_ONLY, enabled).apply()
    }

    fun setThemeVariant(context: Context, value: String) {
        themeVariant = value
        prefs(context).edit().putString(KEY_THEME_VARIANT, value).apply()
    }

    fun setNormalizeLoudness(context: Context, value: String) {
        normalizeLoudness = value
        prefs(context).edit().putString(KEY_NORMALIZE, value).apply()
    }

    fun setResumeOnHeadphones(context: Context, enabled: Boolean) {
        resumeOnHeadphones = enabled
        prefs(context).edit().putBoolean(KEY_RESUME_HEADPHONES, enabled).apply()
    }

    fun setHaptics(context: Context, enabled: Boolean) {
        hapticsEnabled = enabled
        prefs(context).edit().putBoolean(KEY_HAPTICS, enabled).apply()
    }

    fun setMono(context: Context, enabled: Boolean) {
        monoAudio = enabled
        prefs(context).edit().putBoolean(KEY_MONO, enabled).apply()
    }

    fun setLyricsOnOpen(context: Context, enabled: Boolean) {
        lyricsOnOpen = enabled
        prefs(context).edit().putBoolean(KEY_LYRICS_ON_OPEN, enabled).apply()
    }

    fun setDownloadQuality(context: Context, value: String) {
        downloadQuality = value
        prefs(context).edit().putString(KEY_DOWNLOAD_QUALITY, value).apply()
    }

    fun setCacheMb(context: Context, mb: Float) {
        cacheMb = mb
        prefs(context).edit().putFloat(KEY_CACHE_MB, mb).apply()
    }

    fun setStatsHud(context: Context, enabled: Boolean) {
        statsHud = enabled
        prefs(context).edit().putBoolean(KEY_STATS_HUD, enabled).apply()
    }

    fun setAutoPlayRelated(context: Context, enabled: Boolean) {
        autoPlayRelated = enabled
        prefs(context).edit().putBoolean(KEY_AUTO_PLAY_RELATED, enabled).apply()
    }

    // ---------- Library ----------

    /** Source URL → local path of every downloaded song. Used for "saved" icons and offline playback. */
    val downloaded = mutableStateMapOf<String, String>()

    /** Paths/URLs of liked songs. */
    var likedKeys by mutableStateOf<Set<String>>(emptySet()); private set

    fun isLiked(t: Track): Boolean =
        t.url in likedKeys || (t.localPath != null && t.localPath in likedKeys)

    fun toggleLike(context: Context, t: Track) {
        val app = context.applicationContext
        val like = !isLiked(t)
        likedKeys = if (like) likedKeys + t.url else likedKeys - t.url - (t.localPath ?: "")
        scope.launch {
            withContext(Dispatchers.IO) { MusicDb.get(app).setLiked(t, like) }
            toast(if (like) "Added to Liked songs" else "Removed from Liked songs")
            onLibraryChanged(app)
        }
    }

    /** Bumped whenever the library changes, so screens know to reload. */
    var libraryVersion by mutableIntStateOf(0); private set

    fun downloadedPath(url: String): String? = downloaded[url]

    /** Swaps in the downloaded copy of a streamed song when we have one. */
    fun withLocal(t: Track): Track =
        if (t.localPath.isNullOrBlank()) downloaded[t.url]?.let { t.copy(localPath = it) } ?: t else t

    /** Thread-safe: call from workers or the UI after anything changes the library. */
    fun onLibraryChanged(context: Context) {
        val app = context.applicationContext
        scope.launch {
            val (map, liked) = withContext(Dispatchers.IO) {
                val db = MusicDb.get(app)
                db.downloadedUrls() to db.likedKeys()
            }
            downloaded.clear()
            downloaded.putAll(map)
            likedKeys = liked
            libraryVersion++
        }
    }

    // ---------- Transient messages (shown as a snackbar) ----------
    var message by mutableStateOf<String?>(null); private set
    private var messageJob: Job? = null

    fun toast(text: String) {
        message = text
        messageJob?.cancel()
        messageJob = scope.launch {
            delay(2_500)
            message = null
        }
    }

    // ---------- Playback state (mirrors the service) ----------
    val queue = mutableStateListOf<Track>()
    var currentIndex by mutableIntStateOf(-1); private set
    var current by mutableStateOf<Track?>(null); private set
    var nextTrack by mutableStateOf<Track?>(null); private set
    var isPlaying by mutableStateOf(false); private set
    var showPauseButton by mutableStateOf(false); private set
    var buffering by mutableStateOf(false); private set
    var playError by mutableStateOf<String?>(null); private set
    var positionMs by mutableLongStateOf(0L); private set
    var durationMs by mutableLongStateOf(0L); private set
    var shuffle by mutableStateOf(false); private set
    var repeatMode by mutableIntStateOf(Player.REPEAT_MODE_OFF); private set
    var miniPlayerDismissed by mutableStateOf(false)

    /** Song whose action sheet (play next, like, download…) is open. */
    var sheet by mutableStateOf<SheetRequest?>(null)

    fun openSheet(track: Track, libraryTrack: LibraryTrack? = null, playlistId: Long? = null, playlistPosition: Int? = null) {
        sheet = SheetRequest(track, libraryTrack, playlistId, playlistPosition)
    }

    /** Opens the "New playlist" sheet (optionally pre-filled with songs). Hosted by MainActivity. */
    var createPlaylistRequest by mutableStateOf<List<Track>?>(null)
    fun createPlaylist(withSongs: List<Track> = emptyList()) {
        createPlaylistRequest = withSongs
    }

    /** Opens the "Save to playlist" sheet for these songs. Hosted by MainActivity. */
    var addToPlaylistRequest by mutableStateOf<List<Track>?>(null)
    fun addToPlaylist(tracks: List<Track>) {
        if (tracks.isNotEmpty()) addToPlaylistRequest = tracks
    }

    /** Plays a song followed by related songs ("radio"). */
    fun startRadio(track: Track) {
        playQueue(listOf(track))
        toast("Starting radio…")
        scope.launch {
            val related = try { Extractor.getRelated(track.url, track.artist, track.title) } catch (e: Exception) { emptyList() }
            if (related.isEmpty()) toast("Couldn't find related songs")
            else withController { c -> c.addMediaItems(related.map { MediaItems.fromTrack(withLocal(it)) }) }
        }
    }

    /** Text (a shared link, an artist name…) waiting for the Search screen to pick it up. */
    var pendingQuery by mutableStateOf<String?>(null)

    val progress: Float get() = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f

    // ---------- Sleep timer (runs in the service; this is just the display) ----------
    var sleepUntil by mutableLongStateOf(0L); private set
    var sleepRemainingSec by mutableIntStateOf(0); private set

    fun setSleepTimer(context: Context, minutes: Int) {
        val until = if (minutes <= 0) 0L else System.currentTimeMillis() + minutes * 60_000L
        setSleepUntil(context, until)
        if (minutes > 0) toast("Pausing in $minutes min")
    }

    fun sleepAtEndOfTrack(context: Context) {
        val c = controller ?: return
        val dur = c.duration
        if (dur <= 0) return
        val remaining = ((dur - c.currentPosition) / c.playbackParameters.speed).toLong()
        setSleepUntil(context, System.currentTimeMillis() + remaining - 250)
        toast("Pausing after this song")
    }

    private fun setSleepUntil(context: Context, until: Long) {
        sleepUntil = until
        sleepRemainingSec = if (until > 0) ((until - System.currentTimeMillis()) / 1000).toInt() else 0
        prefs(context).edit().putLong(KEY_SLEEP_UNTIL, until).apply()
    }

    // ---------- Controller connection ----------
    private var controller: MediaController? = null
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private val pending = ArrayList<(MediaController) -> Unit>()
    private var tickJob: Job? = null

    /** Call from the activity's onStart. Commands issued before it connects are queued. */
    fun connect(context: Context) {
        if (controller != null || controllerFuture != null) return
        val app = context.applicationContext
        loadPrefs(app)
        val token = SessionToken(app, ComponentName(app, PlaybackService::class.java))
        val future = MediaController.Builder(app, token).buildAsync()
        controllerFuture = future
        future.addListener({
            if (controllerFuture !== future) return@addListener // disconnected meanwhile
            controllerFuture = null
            val c = try { future.get() } catch (e: Exception) { null }
            if (c == null) {
                pending.clear()
                return@addListener
            }
            controller = c
            c.addListener(listener)
            sync(c, full = true)
            val queued = pending.toList()
            pending.clear()
            queued.forEach { it(c) }
            startTicker()
        }, ContextCompat.getMainExecutor(app))
    }

    /** Call from the activity's onStop. Playback continues in the service. */
    fun disconnect() {
        tickJob?.cancel()
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
        controller?.removeListener(listener)
        controller?.release()
        controller = null
    }

    private fun withController(block: (MediaController) -> Unit) {
        val c = controller
        if (c != null) block(c) else pending.add(block)
    }

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            sync(player, full = events.contains(Player.EVENT_TIMELINE_CHANGED))
        }

        override fun onPlayerError(error: PlaybackException) {
            playError = when (error.errorCode) {
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT -> "No internet connection"
                PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND -> "File not found"
                else -> "Couldn't play this song"
            }
        }
    }

    private fun sync(p: Player, full: Boolean) {
        if (full || queue.size != p.mediaItemCount) {
            val fresh = List(p.mediaItemCount) { MediaItems.toTrack(p.getMediaItemAt(it)) }
            if (fresh != queue.toList()) {
                queue.clear()
                queue.addAll(fresh)
            }
        }
        currentIndex = if (p.mediaItemCount == 0) -1 else p.currentMediaItemIndex
        current = queue.getOrNull(currentIndex)
        nextTrack = p.nextMediaItemIndex.let { if (it == C.INDEX_UNSET) null else queue.getOrNull(it) }
        isPlaying = p.isPlaying
        showPauseButton = !Util.shouldShowPlayButton(p)
        buffering = p.playbackState == Player.STATE_BUFFERING && p.playWhenReady
        if (p.playbackState == Player.STATE_READY) playError = null
        shuffle = p.shuffleModeEnabled
        repeatMode = p.repeatMode
        updatePosition(p)
    }

    private fun updatePosition(p: Player) {
        positionMs = p.currentPosition.coerceAtLeast(0L)
        val d = p.duration
        durationMs = if (d > 0) d else (current?.duration ?: 0) * 1000L
    }

    private fun startTicker() {
        tickJob?.cancel()
        tickJob = scope.launch {
            while (isActive) {
                controller?.let { updatePosition(it) }
                if (sleepUntil > 0) {
                    val left = ((sleepUntil - System.currentTimeMillis()) / 1000).toInt()
                    if (left <= 0) { sleepUntil = 0; sleepRemainingSec = 0 } else sleepRemainingSec = left
                }
                delay(500)
            }
        }
    }

    // ---------- Commands ----------

    private fun start(c: Player) {
        miniPlayerDismissed = false
        playError = null
        if (c.playbackState == Player.STATE_IDLE) c.prepare()
        else if (c.playbackState == Player.STATE_ENDED) c.seekToDefaultPosition()
        c.play()
    }

    /** Plays a song right away, inserting it after the current one (or jumping to it if already queued). */
    fun playNow(track: Track) {
        val t = withLocal(track)
        withController { c ->
            val existing = queue.indexOfFirst { it.url == t.url }
            when {
                existing >= 0 -> c.seekToDefaultPosition(existing)
                c.mediaItemCount == 0 -> c.setMediaItem(MediaItems.fromTrack(t))
                else -> {
                    val at = c.currentMediaItemIndex + 1
                    c.addMediaItem(at, MediaItems.fromTrack(t))
                    c.seekToDefaultPosition(at)
                }
            }
            start(c)
        }
    }

    /** Replaces the queue with [tracks] and starts at [startIndex] (random start when shuffling). */
    fun playQueue(tracks: List<Track>, startIndex: Int = 0, shuffled: Boolean = false) {
        if (tracks.isEmpty()) return
        val items = tracks.map { MediaItems.fromTrack(withLocal(it)) }
        val first = if (shuffled) tracks.indices.random() else startIndex.coerceIn(0, tracks.lastIndex)
        withController { c ->
            c.shuffleModeEnabled = shuffled
            c.setMediaItems(items, first, 0L)
            start(c)
        }
    }

    fun addToQueue(track: Track) = addAllToQueue(listOf(track))

    fun addAllToQueue(tracks: List<Track>) {
        if (tracks.isEmpty()) return
        withController { c -> c.addMediaItems(tracks.map { MediaItems.fromTrack(withLocal(it)) }) }
        toast(if (tracks.size == 1) "Added to queue" else "Added ${tracks.size} songs to queue")
    }

    fun playNextInQueue(track: Track) {
        withController { c ->
            val item = MediaItems.fromTrack(withLocal(track))
            if (c.mediaItemCount == 0) c.addMediaItem(item) else c.addMediaItem(c.currentMediaItemIndex + 1, item)
        }
        toast("Playing next")
    }

    fun moveInQueue(from: Int, to: Int) = withController { c ->
        if (from in 0 until c.mediaItemCount && to in 0 until c.mediaItemCount) c.moveMediaItem(from, to)
    }

    fun removeFromQueue(index: Int) = withController { c ->
        if (index in 0 until c.mediaItemCount) c.removeMediaItem(index)
    }

    fun insertInQueue(index: Int, track: Track) = withController { c ->
        c.addMediaItem(index.coerceIn(0, c.mediaItemCount), MediaItems.fromTrack(withLocal(track)))
    }

    fun clearQueue() = withController { it.clearMediaItems() }

    fun skipTo(index: Int) = withController { c ->
        if (index in 0 until c.mediaItemCount) {
            c.seekToDefaultPosition(index)
            start(c)
        }
    }

    fun toggle() = withController { c ->
        if (Util.shouldShowPlayButton(c)) start(c) else c.pause()
    }

    fun next() = withController { it.seekToNext() }
    fun prev() = withController { it.seekToPrevious() }

    fun seekTo(fraction: Float) = withController { c ->
        val d = c.duration
        if (d > 0) {
            val pos = (d * fraction.coerceIn(0f, 1f)).toLong()
            c.seekTo(pos)
            positionMs = pos
        }
    }

    /** Mini-player close button: pause, release audio resources, hide the mini player. */
    fun close() {
        miniPlayerDismissed = true
        withController { c ->
            c.pause()
            c.stop()
        }
    }

    fun toggleShuffle() = withController { it.shuffleModeEnabled = !it.shuffleModeEnabled }

    fun cycleRepeat() = withController { c ->
        c.repeatMode = when (c.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }
}
