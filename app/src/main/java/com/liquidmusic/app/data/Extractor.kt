package com.liquidmusic.app.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.StreamingService
import org.schabi.newpipe.extractor.channel.ChannelInfoItem
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.playlist.PlaylistInfo
import org.schabi.newpipe.extractor.playlist.PlaylistInfoItem
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import java.io.IOException
import org.schabi.newpipe.extractor.downloader.Request as NpRequest

/** A YouTube playlist found by search. */
data class PlaylistRef(val title: String, val url: String, val thumbnail: String, val uploader: String, val count: Long)

/** An artist (YouTube Music artist channel) found by search. */
data class ArtistRef(val name: String, val url: String, val thumbnail: String, val subscribers: Long)

enum class SearchFilter(val label: String) { ALL("All"), SONGS("Songs"), ARTISTS("Artists"), PLAYLISTS("Playlists") }

data class SearchResults(
    val tracks: List<Track>,
    val playlists: List<PlaylistRef>,
    val artists: List<ArtistRef> = emptyList()
)

/** Result of resolving a pasted or shared link. */
data class LinkResult(
    val title: String?,
    val tracks: List<Track>,
    val isPlaylist: Boolean,
    val thumbnail: String = "",
    val uploader: String = ""
)

object Extractor {
    private val searchCache = object : LinkedHashMap<String, List<Track>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<Track>>?) = size > 30
    }

    @Volatile private var initialised = false

    fun init() {
        if (initialised) return
        synchronized(this) {
            if (initialised) return
            NewPipe.init(object : Downloader() {
                @Throws(IOException::class, ReCaptchaException::class)
                override fun execute(request: NpRequest): Response {
                    val builder = Request.Builder()
                        .url(request.url())
                        .header("User-Agent", Http.DESKTOP_UA)
                        .header("Accept-Language", "en-US,en;q=0.9")
                    request.headers().forEach { (key, values) ->
                        builder.removeHeader(key)
                        values.forEach { value -> builder.addHeader(key, value) }
                    }
                    val body = request.dataToSend()
                    when (request.httpMethod()) {
                        "POST" -> builder.post((body ?: ByteArray(0)).toRequestBody())
                        "HEAD" -> builder.head()
                        else -> builder.get()
                    }
                    Http.client.newCall(builder.build()).execute().use { resp ->
                        if (resp.code == 429) throw ReCaptchaException("reCaptcha challenge requested", request.url())
                        return Response(
                            resp.code,
                            resp.message,
                            resp.headers.toMultimap(),
                            resp.body?.string() ?: "",
                            resp.request.url.toString()
                        )
                    }
                }
            }, Localization("en", "US"), ContentCountry("US"))
            initialised = true
        }
    }

    private fun StreamInfoItem.toTrack(): Track = Track(
        title = name ?: "Unknown",
        artist = cleanArtist(uploaderName),
        url = url ?: "",
        thumbnail = thumbnails.maxByOrNull { maxOf(it.width, 0) * maxOf(it.height, 0) }?.url ?: "",
        duration = duration.toInt().coerceAtLeast(0)
    )

    /** "Artist - Topic" and "ArtistVEVO" channel names → "Artist". */
    fun cleanArtist(name: String?): String =
        (name ?: "Unknown").removeSuffix(" - Topic").replace(Regex("VEVO$"), "").trim().ifBlank { "Unknown" }

    fun isLink(text: String): Boolean {
        val t = text.trim()
        return t.startsWith("http://") || t.startsWith("https://") || t.startsWith("youtu.be/") || t.startsWith("www.youtube")
    }

    /** Pulls the first URL out of shared text such as "Check this out https://youtu.be/…". */
    fun extractUrl(text: String): String? =
        Regex("https?://\\S+").find(text)?.value?.trimEnd('.', ',', ')')

    suspend fun search(query: String): List<Track> = withContext(Dispatchers.IO) {
        val key = query.trim().lowercase()
        synchronized(searchCache) { searchCache[key]?.let { return@withContext it } }
        init()
        val service = ServiceList.YouTube
        val attempts = listOf(
            { service.searchQHFactory.fromQuery(query, listOf("videos"), "") },
            { service.searchQHFactory.fromQuery(query) }
        )
        var lastError: Throwable? = null
        for (attempt in attempts) {
            try {
                val items = SearchInfo.getInfo(service, attempt()).relatedItems
                    .filterIsInstance<StreamInfoItem>()
                    .take(25)
                    .map { it.toTrack() }
                    .filter { it.url.isNotBlank() }
                    .distinctBy { it.url }
                if (items.isNotEmpty()) {
                    synchronized(searchCache) { searchCache[key] = items }
                    return@withContext items
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = e
            }
        }
        lastError?.let { throw it }
        emptyList()
    }

    private val playlistCache = HashMap<String, List<PlaylistRef>>()
    private val artistCache = HashMap<String, List<ArtistRef>>()

    /** Artist photos seen in search results, by lowercase name, for the artist page header. */
    private val artistPhotos = HashMap<String, String>()

    fun artistPhoto(name: String): String? = synchronized(artistPhotos) { artistPhotos[name.trim().lowercase()] }

    /**
     * Search with a filter. "Songs" uses YouTube Music's song search and falls
     * back to normal video search if music.youtube.com isn't reachable.
     */
    suspend fun search(query: String, filter: SearchFilter): SearchResults = when (filter) {
        SearchFilter.ALL -> SearchResults(search(query), emptyList())
        SearchFilter.SONGS -> withContext(Dispatchers.IO) {
            val key = "songs:" + query.trim().lowercase()
            synchronized(searchCache) { searchCache[key] }?.let { return@withContext SearchResults(it, emptyList()) }
            init()
            val service = ServiceList.YouTube
            val songs = try {
                SearchInfo.getInfo(service, service.searchQHFactory.fromQuery(query, listOf("music_songs"), ""))
                    .relatedItems.filterIsInstance<StreamInfoItem>().map { it.toTrack() }
                    .filter { it.url.isNotBlank() }.distinctBy { it.url }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                emptyList()
            }
            val result = songs.ifEmpty { search(query) }
            synchronized(searchCache) { searchCache[key] = result }
            SearchResults(result, emptyList())
        }
        SearchFilter.ARTISTS -> withContext(Dispatchers.IO) {
            val key = query.trim().lowercase()
            synchronized(artistCache) { artistCache[key] }?.let { return@withContext SearchResults(emptyList(), emptyList(), it) }
            init()
            val service = ServiceList.YouTube
            fun find(filter: String) = SearchInfo.getInfo(service, service.searchQHFactory.fromQuery(query, listOf(filter), ""))
                .relatedItems.filterIsInstance<ChannelInfoItem>()
                .map {
                    ArtistRef(
                        name = cleanArtist(it.name),
                        url = it.url ?: "",
                        thumbnail = it.thumbnails.maxByOrNull { th -> maxOf(th.width, 0) * maxOf(th.height, 0) }?.url ?: "",
                        subscribers = it.subscriberCount
                    )
                }
                .filter { it.url.isNotBlank() && it.name != "Unknown" }
                .distinctBy { it.name.lowercase() }
            // YouTube Music's artist search; plain channel search if music.youtube.com isn't reachable.
            val artists = quietly { find("music_artists") }.orEmpty().ifEmpty { find("channels") }
            synchronized(artistPhotos) {
                artists.forEach { a -> if (a.thumbnail.isNotBlank()) artistPhotos.putIfAbsent(a.name.lowercase(), a.thumbnail) }
            }
            synchronized(artistCache) { artistCache[key] = artists }
            SearchResults(emptyList(), emptyList(), artists)
        }
        SearchFilter.PLAYLISTS -> withContext(Dispatchers.IO) {
            val key = query.trim().lowercase()
            synchronized(playlistCache) { playlistCache[key] }?.let { return@withContext SearchResults(emptyList(), it) }
            init()
            val service = ServiceList.YouTube
            val lists = SearchInfo.getInfo(service, service.searchQHFactory.fromQuery(query, listOf("playlists"), ""))
                .relatedItems.filterIsInstance<PlaylistInfoItem>()
                .map {
                    PlaylistRef(
                        title = it.name ?: "Playlist",
                        url = it.url ?: "",
                        thumbnail = it.thumbnails.maxByOrNull { th -> maxOf(th.width, 0) * maxOf(th.height, 0) }?.url ?: "",
                        uploader = cleanArtist(it.uploaderName),
                        count = it.streamCount
                    )
                }
                .filter { it.url.isNotBlank() }
            synchronized(playlistCache) { playlistCache[key] = lists }
            SearchResults(emptyList(), lists)
        }
    }

    /**
     * An artist's songs from YouTube Music, with songs actually by that artist
     * first (search also returns features and look-alikes).
     */
    suspend fun artistSongs(name: String): List<Track> {
        val songs = search(name, SearchFilter.SONGS).tracks
        val wanted = name.trim().lowercase()
        val (theirs, others) = songs.partition { t ->
            t.artist.lowercase().split(",", "&", " and ", " x ").any { it.trim() == wanted }
        }
        return if (theirs.isEmpty()) songs else theirs + others
    }

    /**
     * Songs for a mood. Searching songs for "sad songs" mostly finds songs *titled*
     * that, so this reads real playlists people made for the mood and mixes them,
     * falling back to song search. Not cached: refreshing gives a new mix.
     */
    suspend fun moodTracks(query: String): List<Track> = withContext(Dispatchers.IO) {
        init()
        val service = ServiceList.YouTube
        fun playlists(filter: String): List<String> =
            SearchInfo.getInfo(service, service.searchQHFactory.fromQuery(query, listOf(filter), ""))
                .relatedItems.filterIsInstance<PlaylistInfoItem>()
                .filter { it.streamCount !in 0L..7L }
                .mapNotNull { it.url }
        val found = quietly { playlists("music_playlists") }.orEmpty()
            .ifEmpty { quietly { playlists("playlists") }.orEmpty() }

        val mixed = ArrayList<Track>()
        var used = 0
        for (url in found.take(8).shuffled()) {
            val songs = quietly { PlaylistInfo.getInfo(service, url).relatedItems.map { it.toTrack() } }.orEmpty()
            val clean = RelatedFilter.songsOnly(songs)
            if (clean.size < 5) continue
            mixed += clean.shuffled().take(20)
            if (++used == 3) break
        }
        val result = RelatedFilter.songsOnly(mixed).shuffled().take(40)
        if (result.size >= 10) result
        else (result + RelatedFilter.songsOnly(search(query, SearchFilter.SONGS).tracks)).distinctBy { it.url }
    }

    /** Resolves a single video link or a whole playlist link into tracks. */
    private val linkCache = HashMap<String, LinkResult>()

    suspend fun resolveLink(rawUrl: String): LinkResult = withContext(Dispatchers.IO) {
        val url = rawUrl.trim().let { if (it.startsWith("http")) it else "https://$it" }
        synchronized(linkCache) { linkCache[url] }?.let { return@withContext it }
        resolveLinkUncached(url).also { r -> synchronized(linkCache) { linkCache[url] = r } }
    }

    private fun resolveLinkUncached(url: String): LinkResult {
        init()
        val service = ServiceList.YouTube
        return when (service.getLinkTypeByUrl(url)) {
            StreamingService.LinkType.STREAM -> {
                val info = StreamInfo.getInfo(service, url)
                val track = Track(
                    title = info.name ?: "Unknown",
                    artist = cleanArtist(info.uploaderName),
                    url = info.url ?: url,
                    thumbnail = info.thumbnails.maxByOrNull { maxOf(it.width, 0) * maxOf(it.height, 0) }?.url ?: "",
                    duration = info.duration.toInt().coerceAtLeast(0)
                )
                LinkResult(null, listOf(track), isPlaylist = false)
            }
            StreamingService.LinkType.PLAYLIST -> {
                val info = PlaylistInfo.getInfo(service, url)
                val tracks = info.relatedItems.map { it.toTrack() }.toMutableList()
                var page: Page? = if (info.hasNextPage()) info.nextPage else null
                var pages = 0
                while (page != null && pages < 9 && tracks.size < 500) {
                    val more = PlaylistInfo.getMoreItems(service, url, page)
                    tracks += more.items.map { it.toTrack() }
                    page = if (more.hasNextPage()) more.nextPage else null
                    pages++
                }
                LinkResult(
                    info.name,
                    tracks.filter { it.url.isNotBlank() }.distinctBy { it.url },
                    isPlaylist = true,
                    thumbnail = info.thumbnails.maxByOrNull { maxOf(it.width, 0) * maxOf(it.height, 0) }?.url
                        ?: tracks.firstOrNull()?.thumbnail ?: "",
                    uploader = cleanArtist(info.uploaderName)
                )
            }
            else -> throw IOException("Unsupported link")
        }
    }

    /**
     * Playable audio streams for a video page, closest to [quality] first.
     * Throws if the page can't be extracted.
     */
    suspend fun audioSources(
        pageUrl: String,
        quality: AudioQuality = Settings.audioQuality,
        preferM4a: Boolean = false
    ): List<AudioSource> =
        withContext(Dispatchers.IO) {
            init()
            val info = StreamInfo.getInfo(pageUrl)
            val target = quality.targetKbps
            info.audioStreams
                .filter { it.isUrl && !it.content.isNullOrBlank() && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP }
                .map { stream ->
                    val ext = stream.format?.suffix ?: "m4a"
                    val kbps = if (stream.averageBitrate > 0) stream.averageBitrate / 1000 else 128
                    var score = 1000 - kotlin.math.abs(kbps - target)
                    // m4a plays everywhere (and is required for good tag support in other players)
                    if (ext == "m4a") score += if (preferM4a) 300 else 20
                    AudioSource(stream.content, ext, stream.averageBitrate) to score
                }
                .sortedByDescending { it.second }
                .map { it.first }
                .distinctBy { it.url }
        }

    /**
     * Songs to play after (or alongside) a song, like a radio station.
     *
     * Uses YouTube's own radio mix for the song (the "Mix" playlists), falling
     * back to the video's related items and then the artist's songs. Everything
     * is cleaned up by [RelatedFilter]: no reuploads or remixes of the same
     * song, nothing that isn't music, and at most three songs per artist.
     */
    suspend fun getRelated(url: String, artist: String = "", title: String = ""): List<Track> =
        withContext(Dispatchers.IO) {
            init()
            val seed = Track(title = title, artist = artist, url = url)
            val candidates = mutableListOf<Track>()
            fun good() = RelatedFilter.filter(seed, candidates)

            val id = youtubeVideoId(url)
            if (id != null) {
                // "RDAMVM" is the YouTube Music radio; "RD" the regular YouTube mix.
                for (list in listOf("RDAMVM$id", "RD$id")) {
                    candidates += quietly { mixTracks(id, list) }.orEmpty()
                    if (good().size >= 15) break
                }
            }
            if (good().size < 8 && url.startsWith("http")) {
                candidates += quietly {
                    StreamInfo.getInfo(url).relatedItems.filterIsInstance<StreamInfoItem>().map { it.toTrack() }
                }.orEmpty()
            }
            if (good().size < 8 && artist.isNotBlank() && artist != "Unknown") {
                candidates += quietly { search(artist, SearchFilter.SONGS).tracks }.orEmpty()
            }
            good()
        }

    /** The first one or two pages of a YouTube mix playlist. */
    private fun mixTracks(videoId: String, listId: String): List<Track> {
        val service = ServiceList.YouTube
        val url = "https://www.youtube.com/watch?v=$videoId&list=$listId"
        val info = PlaylistInfo.getInfo(service, url)
        val tracks = info.relatedItems.map { it.toTrack() }.toMutableList()
        if (tracks.size < 40 && info.hasNextPage()) {
            tracks += PlaylistInfo.getMoreItems(service, url, info.nextPage).items.map { it.toTrack() }
        }
        return tracks
    }

    /** Runs [block], returning null on failure (but still honouring cancellation). */
    private inline fun <T> quietly(block: () -> T): T? =
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
}
