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

enum class SearchFilter(val label: String) { ALL("All"), SONGS("Songs"), PLAYLISTS("Playlists") }

data class SearchResults(val tracks: List<Track>, val playlists: List<PlaylistRef>)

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
     * Playable audio streams for a video page, best match for the quality setting first.
     * Throws if the page can't be extracted.
     */
    suspend fun audioSources(pageUrl: String, preferM4a: Boolean = false): List<AudioSource> =
        withContext(Dispatchers.IO) {
            init()
            val info = StreamInfo.getInfo(pageUrl)
            val target = when (AppState.mediaQuality) {
                "low" -> 64
                "high" -> 256
                else -> 128
            }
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

    suspend fun getRelated(url: String, artist: String = "", title: String = ""): List<Track> =
        withContext(Dispatchers.IO) {
            init()
            val results = mutableListOf<Track>()
            val seen = mutableSetOf(url)
            val cleanTitle = title.lowercase().replace(Regex("\\(.*?\\)|\\[.*?\\]"), "").trim()

            fun addIfGood(t: Track) {
                if (t.url.isBlank() || !seen.add(t.url)) return
                val tl = t.title.lowercase()
                if (tl.contains("podcast") || tl.contains("episode") || t.artist.lowercase().contains("podcast")) return
                if (t.duration > 0 && (t.duration < 60 || t.duration > 900)) return
                if (cleanTitle.length > 4 && tl.contains(cleanTitle.take(20))) return // covers/remixes of the same song
                results.add(t)
            }

            if (artist.isNotBlank() && artist != "Unknown") {
                try { search(artist).forEach(::addIfGood) } catch (e: CancellationException) { throw e } catch (_: Exception) {}
            }
            if (results.size < 8 && url.startsWith("http")) {
                try {
                    StreamInfo.getInfo(url).relatedItems
                        .filterIsInstance<StreamInfoItem>()
                        .forEach { addIfGood(it.toTrack()) }
                } catch (e: CancellationException) { throw e } catch (_: Exception) {}
            }
            results.shuffled().take(10)
        }
}
