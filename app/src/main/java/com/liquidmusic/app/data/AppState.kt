package com.liquidmusic.app.data

import android.content.ComponentName
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A song whose action sheet is open. Playlist info enables "Remove from this playlist". */
data class SheetRequest(
    val track: Track,
    val libraryTrack: LibraryTrack? = null,
    val playlistId: Long? = null,
    val playlistPosition: Int? = null
)

/**
 * App-wide UI state.
 *
 * - **Library**: which songs are downloaded or liked, and a version counter
 *   screens watch to know when to reload.
 * - **Playback**: a mirror of the [PlaybackService] player, kept in sync through
 *   a MediaController. Every playback command goes through that controller.
 * - **UI requests**: global sheets (song menu, new playlist…) and snackbar messages.
 *
 * All state here is Compose state and must be written on the main thread.
 * User preferences live in [Settings].
 */
object AppState {
    /** Saved playback state (not user settings). */
    object Key {
        const val SLEEP_UNTIL = "sleep_until"
        const val QUEUE_INDEX = "queue_index"
        const val QUEUE_POSITION = "queue_pos"
        const val SHUFFLE = "shuffle"
        const val REPEAT = "repeat_mode"
        const val RECENT_SEARCHES = "recent_searches_ordered"
        const val PERMISSIONS_ASKED = "perms_asked"
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    // =====================================================================
    // Library
    // =====================================================================

    /** Source URL → local path of every downloaded song. */
    val downloaded = mutableStateMapOf<String, String>()

    /** Paths and URLs of liked songs. */
    var likedKeys by mutableStateOf<Set<String>>(emptySet()); private set

    /** Bumped whenever the library changes, so screens know to reload. */
    var libraryVersion by mutableIntStateOf(0); private set

    fun isLiked(t: Track): Boolean =
        t.url in likedKeys || (t.localPath != null && t.localPath in likedKeys)

    fun downloadedPath(url: String): String? = downloaded[url]

    /** Swaps in the downloaded copy of a streamed song when there is one. */
    fun withLocal(t: Track): Track =
        if (t.localPath.isNullOrBlank()) downloaded[t.url]?.let { t.copy(localPath = it) } ?: t else t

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

    // These run here, not in the sheet that asks: the sheet closes at once,
    // and work started in its own scope would be cancelled with it.

    fun removeFromPlaylist(context: Context, playlistId: Long, position: Int) {
        val app = context.applicationContext
        scope.launch {
            withContext(Dispatchers.IO) { MusicDb.get(app).removeFromPlaylist(playlistId, position) }
            onLibraryChanged(app)
            toast("Removed from playlist")
        }
    }

    fun removeFromLibrary(context: Context, tracks: List<LibraryTrack>) {
        val app = context.applicationContext
        scope.launch {
            withContext(Dispatchers.IO) { tracks.forEach { MusicDb.get(app).deleteTrack(app, it) } }
            repairQueue()
            onLibraryChanged(app)
            toast(if (tracks.size == 1) "Removed from library" else "Removed ${tracks.size} songs")
        }
    }

    /** Reloads library-derived state. Safe to call from workers and the service. */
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

    // =====================================================================
    // UI requests
    // =====================================================================

    /** Short message shown in a snackbar. */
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

    /** Song whose action sheet is open. */
    var sheet by mutableStateOf<SheetRequest?>(null)

    fun openSheet(track: Track, libraryTrack: LibraryTrack? = null, playlistId: Long? = null, playlistPosition: Int? = null) {
        sheet = SheetRequest(track, libraryTrack, playlistId, playlistPosition)
    }

    /** Songs for the "New playlist" sheet (empty list = a blank playlist). */
    var createPlaylistRequest by mutableStateOf<List<Track>?>(null)

    fun createPlaylist(withSongs: List<Track> = emptyList()) {
        createPlaylistRequest = withSongs
    }

    /** Songs for the "Save to playlist" sheet. */
    var addToPlaylistRequest by mutableStateOf<List<Track>?>(null)

    fun addToPlaylist(tracks: List<Track>) {
        if (tracks.isNotEmpty()) addToPlaylistRequest = tracks
    }

    /** Text (a shared link, an artist name…) waiting for the Search screen to pick it up. */
    var pendingQuery by mutableStateOf<String?>(null)

    /** Hides the mini player until something new starts playing. */
    var miniPlayerDismissed by mutableStateOf(false)

    // =====================================================================
    // Playback state (mirrors the service)
    // =====================================================================

    val queue = mutableStateListOf<Track>()
    var currentIndex by mutableIntStateOf(-1); private set
    /** 1-based place of the current song in play order (which differs from [currentIndex] when shuffling). */
    var playPosition by mutableIntStateOf(0); private set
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

    /** For the stats overlay: codec, bitrate and sample rate of the playing stream. */
    var streamInfo by mutableStateOf<String?>(null); private set
    var bufferedMs by mutableLongStateOf(0L); private set

    /** The player's audio session, for the system equalizer. Set by the service. */
    @Volatile var audioSessionId: Int = C.AUDIO_SESSION_ID_UNSET

    val progress: Float
        get() = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f

    // =====================================================================
    // Sleep timer (runs in the service; this is just the display)
    // =====================================================================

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
        Settings.prefs(context).edit().putLong(Key.SLEEP_UNTIL, until).apply()
    }

    // =====================================================================
    // Controller connection
    // =====================================================================

    private var controller: MediaController? = null
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private val pending = ArrayList<(MediaController) -> Unit>()
    private var tickJob: Job? = null

    /** Call from the activity's onStart. Commands issued before it connects are queued. */
    fun connect(context: Context) {
        if (controller != null || controllerFuture != null) return
        val app = context.applicationContext
        Settings.load(app)
        sleepUntil = Settings.prefs(app).getLong(Key.SLEEP_UNTIL, 0L)
        val token = SessionToken(app, ComponentName(app, PlaybackService::class.java))
        val future = MediaController.Builder(app, token).buildAsync()
        controllerFuture = future
        future.addListener({
            if (controllerFuture !== future) return@addListener // disconnected meanwhile
            controllerFuture = null
            val c = try {
                future.get()
            } catch (e: Exception) {
                null
            }
            if (c == null) {
                pending.clear()
                return@addListener
            }
            controller = c
            c.addListener(listener)
            sync(c, fullQueue = true)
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
            sync(player, fullQueue = events.contains(Player.EVENT_TIMELINE_CHANGED))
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

    private fun sync(p: Player, fullQueue: Boolean) {
        if (fullQueue || queue.size != p.mediaItemCount) {
            val fresh = List(p.mediaItemCount) { MediaItems.toTrack(p.getMediaItemAt(it)) }
            if (fresh != queue.toList()) {
                queue.clear()
                queue.addAll(fresh)
            }
        }
        currentIndex = if (p.mediaItemCount == 0) -1 else p.currentMediaItemIndex
        current = queue.getOrNull(currentIndex)
        playPosition = if (current == null) 0 else playOrder(p, false).size + 1
        nextTrack = p.nextMediaItemIndex.let { if (it == C.INDEX_UNSET) null else queue.getOrNull(it) }
        isPlaying = p.isPlaying
        showPauseButton = !Util.shouldShowPlayButton(p)
        buffering = p.playbackState == Player.STATE_BUFFERING && p.playWhenReady
        if (p.playbackState == Player.STATE_READY) playError = null
        shuffle = p.shuffleModeEnabled
        repeatMode = p.repeatMode
        streamInfo = describeAudioFormat(p)
        updatePosition(p)
    }

    /** "opus · 160 kbps · 48 kHz" for the stats overlay, or null if unknown. */
    private fun describeAudioFormat(p: Player): String? {
        val group = p.currentTracks.groups.firstOrNull { it.type == C.TRACK_TYPE_AUDIO && it.isSelected } ?: return null
        val index = (0 until group.length).firstOrNull { group.isTrackSelected(it) } ?: return null
        val f = group.getTrackFormat(index)
        val bitrate = listOf(f.bitrate, f.averageBitrate, f.peakBitrate).firstOrNull { it > 0 }
        return listOfNotNull(
            (f.codecs ?: f.sampleMimeType?.substringAfter('/')),
            bitrate?.let { "${it / 1000} kbps" },
            f.sampleRate.takeIf { it > 0 }?.let { "${it / 1000.0} kHz" }
        ).joinToString(" · ").ifBlank { null }
    }

    private fun updatePosition(p: Player) {
        positionMs = p.currentPosition.coerceAtLeast(0L)
        bufferedMs = p.totalBufferedDuration.coerceAtLeast(0L)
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
                    if (left <= 0) {
                        sleepUntil = 0
                        sleepRemainingSec = 0
                    } else {
                        sleepRemainingSec = left
                    }
                }
                delay(500)
            }
        }
    }

    // =====================================================================
    // Playback commands
    // =====================================================================

    private fun start(c: Player) {
        miniPlayerDismissed = false
        playError = null
        if (c.playbackState == Player.STATE_IDLE) {
            c.prepare()
        } else if (c.playbackState == Player.STATE_ENDED) {
            c.seekToDefaultPosition()
        }
        c.play()
    }

    /**
     * A tap on one song in a list of suggestions or results (Home, Search, Related).
     * What happens to the queue is the user's choice, see [TapBehavior].
     */
    fun playSong(list: List<Track>, index: Int) {
        val track = list.getOrNull(index) ?: return
        when (Prefs.tapBehavior.value) {
            TapBehavior.LIST -> playQueue(list, index)
            TapBehavior.INSERT -> playNow(track)
            // Tapping what's already on keeps its queue. Files on the phone have no
            // "similar songs" to fetch, so the list they're in is the queue.
            TapBehavior.FRESH -> when {
                track.url == current?.url -> withController { start(it) }
                !track.url.startsWith("http") -> playQueue(list, index)
                else -> playFresh(list, index)
            }
        }
    }

    /** Jumps to the song if it's queued, otherwise inserts it after the current one. */
    private fun playNow(track: Track) {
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

    private var fillJob: Job? = null

    /**
     * A new queue that starts with this song; similar songs follow if that setting
     * is on. If none can be fetched (offline, say), the rest of the list follows.
     */
    private fun playFresh(list: List<Track>, index: Int) {
        val track = list[index]
        playQueue(listOf(track))
        if (Settings.autoPlayRelated) fillWithRelated(track, fallback = list.drop(index + 1), report = false)
    }

    private fun fillWithRelated(seed: Track, fallback: List<Track>, report: Boolean) {
        fillJob?.cancel()
        fillJob = scope.launch {
            val related = try {
                Extractor.getRelated(seed.url, seed.artist, seed.title)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                emptyList()
            }
            if (related.isEmpty() && report) toast("Couldn't find related songs")
            val next = related.ifEmpty { fallback }
            if (next.isEmpty()) return@launch
            withController { c ->
                // Only if the queue is still just the song we started from.
                if (c.mediaItemCount == 1 && c.currentMediaItem?.let(MediaItems::toTrack)?.url == seed.url) {
                    c.addMediaItems(next.map { MediaItems.fromTrack(withLocal(it)) })
                }
            }
        }
    }

    /** Replaces the queue with [tracks] and starts at [startIndex] (or a random song when shuffling). */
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

    /** Plays a song followed by related songs. */
    fun startRadio(track: Track) {
        playQueue(listOf(track))
        toast("Starting radio…")
        fillWithRelated(track, fallback = emptyList(), report = true)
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

    // ---- Clearing. Each returns what it removed, so the queue sheet can offer Undo. ----

    /** Indices that come after (or before) the current song in the order they actually play. */
    private fun playOrder(p: Player, forward: Boolean): List<Int> {
        val timeline = p.currentTimeline
        if (timeline.isEmpty) return emptyList()
        val out = ArrayList<Int>()
        var i = p.currentMediaItemIndex
        while (out.size < p.mediaItemCount) {
            i = if (forward) timeline.getNextWindowIndex(i, Player.REPEAT_MODE_OFF, p.shuffleModeEnabled)
            else timeline.getPreviousWindowIndex(i, Player.REPEAT_MODE_OFF, p.shuffleModeEnabled)
            if (i == C.INDEX_UNSET) break
            out.add(i)
        }
        return out
    }

    private fun removeIndices(pick: (MediaController) -> Collection<Int>, done: (List<Pair<Int, Track>>) -> Unit) =
        withController { c ->
            val indices = pick(c).filter { it in 0 until c.mediaItemCount }.distinct().sorted()
            val removed = indices.map { it to MediaItems.toTrack(c.getMediaItemAt(it)) }
            // Neighbouring songs go in one command.
            runs(indices).asReversed().forEach { c.removeMediaItems(it.first, it.last + 1) }
            done(removed)
        }

    fun clearUpcoming(done: (List<Pair<Int, Track>>) -> Unit) = removeIndices({ playOrder(it, true) }, done)

    fun clearPlayed(done: (List<Pair<Int, Track>>) -> Unit) = removeIndices({ playOrder(it, false) }, done)

    fun removeDuplicates(done: (List<Pair<Int, Track>>) -> Unit) = removeIndices({ c ->
        val current = c.currentMediaItemIndex
        val seen = HashSet<String>()
        queue.getOrNull(current)?.let { seen.add(it.url) }
        queue.indices.filter { it != current && !seen.add(queue[it].url) }
    }, done)

    /** Puts songs removed by one of the functions above back where they were. */
    fun restore(removed: List<Pair<Int, Track>>) = withController { c ->
        val byIndex = removed.toMap()
        runs(removed.map { it.first }).forEach { run ->
            c.addMediaItems(run.first.coerceAtMost(c.mediaItemCount), run.map { MediaItems.fromTrack(byIndex.getValue(it)) })
        }
    }

    /** [sorted] indices grouped into unbroken stretches. */
    private fun runs(sorted: List<Int>): List<IntRange> {
        val out = ArrayList<IntRange>()
        for (i in sorted) {
            if (out.isNotEmpty() && out.last().last == i - 1) out[out.lastIndex] = out.last().first..i
            else out.add(i..i)
        }
        return out
    }

    /** Empties the queue and stops. [done] gets an "undo" that brings it all back, paused. */
    fun clearQueue(done: (undo: () -> Unit) -> Unit = {}) = withController { c ->
        val tracks = List(c.mediaItemCount) { MediaItems.toTrack(c.getMediaItemAt(it)) }
        val index = c.currentMediaItemIndex
        val position = c.currentPosition
        fillJob?.cancel()
        c.pause()
        c.clearMediaItems()
        done {
            withController { again ->
                again.setMediaItems(tracks.map { MediaItems.fromTrack(it) }, index, position)
                again.prepare()
            }
        }
    }

    /**
     * After downloaded files are deleted: queued songs that pointed at them switch
     * back to streaming, and imported files that are gone leave the queue.
     */
    fun repairQueue() = withController { c ->
        for (i in c.mediaItemCount - 1 downTo 0) {
            val t = MediaItems.toTrack(c.getMediaItemAt(i))
            val local = t.localPath ?: continue
            if (!local.startsWith("/") || java.io.File(local).exists()) continue
            if (t.url.startsWith("http")) c.replaceMediaItem(i, MediaItems.fromTrack(t.copy(localPath = null)))
            else c.removeMediaItem(i)
        }
    }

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

    /** Mini player swipe-down: stop playback and hide the mini player. */
    fun close() {
        miniPlayerDismissed = true
        withController { c ->
            c.pause()
            c.stop()
        }
    }

    fun seekBy(deltaMs: Long) = withController { c ->
        val d = c.duration
        val target = (c.currentPosition + deltaMs).coerceAtLeast(0L).let { if (d > 0) it.coerceAtMost(d) else it }
        c.seekTo(target)
        positionMs = target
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
