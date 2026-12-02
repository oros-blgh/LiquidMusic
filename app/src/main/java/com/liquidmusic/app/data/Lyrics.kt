package com.liquidmusic.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import org.json.JSONArray

/** Lyrics from LRCLIB (https://lrclib.net) — free, open, no API key. */
object Lyrics {
    data class Line(val timeMs: Long, val text: String)
    data class Result(val synced: List<Line>, val plain: String?) {
        val isEmpty get() = synced.isEmpty() && plain.isNullOrBlank()
    }

    private val cache = HashMap<String, Result>()

    suspend fun fetch(track: Track): Result? = withContext(Dispatchers.IO) {
        val key = track.url
        synchronized(cache) { cache[key]?.let { return@withContext it } }
        val (artist, title) = guessArtistTitle(track.title, track.artist)
        val result = search(title, artist, track.duration) ?: search(title, null, track.duration)
        if (result != null) synchronized(cache) { cache[key] = result }
        result
    }

    /** YouTube titles are often "Artist - Song (Official Video)"; channel names are often "Artist - Topic". */
    fun guessArtistTitle(rawTitle: String, rawArtist: String): Pair<String, String> {
        val noise = Regex(
            "\\((official|lyric|lyrics|audio|video|music video|hd|hq|4k|visualizer|explicit)[^)]*\\)|\\[[^\\]]*\\]|" +
                "\\b(official (music )?video|official audio|lyrics?)\\b",
            RegexOption.IGNORE_CASE
        )
        val title = rawTitle.replace(noise, "").replace(Regex("\\s+"), " ").trim()
        val artist = Extractor.cleanArtist(rawArtist)
        val dash = title.indexOf(" - ")
        return if (dash > 0) {
            title.substring(0, dash).trim() to title.substring(dash + 3).trim()
        } else artist to title
    }

    private fun search(title: String, artist: String?, durationSec: Int): Result? {
        val url = "https://lrclib.net/api/search".toHttpUrl().newBuilder()
            .addQueryParameter("track_name", title)
            .apply { if (!artist.isNullOrBlank()) addQueryParameter("artist_name", artist) }
            .build()
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "LiquidMusic/2.0 (open-source Android music player)")
            .build()
        val body = try {
            Http.client.newCall(request).execute().use { if (it.isSuccessful) it.body?.string() else null }
        } catch (e: Exception) { null } ?: return null

        val arr = try { JSONArray(body) } catch (e: Exception) { return null }
        var best: Result? = null
        var bestScore = Int.MIN_VALUE
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (o.optBoolean("instrumental")) continue
            val synced = o.optString("syncedLyrics").takeIf { it.isNotBlank() && it != "null" }
            val plain = o.optString("plainLyrics").takeIf { it.isNotBlank() && it != "null" }
            if (synced == null && plain == null) continue
            val d = o.optDouble("duration", 0.0).toInt()
            var score = if (synced != null) 50 else 0
            if (durationSec > 0 && d > 0) score -= kotlin.math.abs(d - durationSec) * 2
            if (score > bestScore) {
                bestScore = score
                best = Result(synced?.let(::parseLrc) ?: emptyList(), plain)
            }
        }
        return best
    }

    private val stamp = Regex("\\[(\\d+):(\\d+(?:\\.\\d+)?)]")

    fun parseLrc(lrc: String): List<Line> =
        lrc.lines().flatMap { line ->
            val stamps = stamp.findAll(line).toList()
            if (stamps.isEmpty()) return@flatMap emptyList()
            val text = line.substring(stamps.last().range.last + 1).trim()
            stamps.map { m ->
                val ms = m.groupValues[1].toLong() * 60_000 + (m.groupValues[2].toDouble() * 1000).toLong()
                Line(ms, text)
            }
        }.sortedBy { it.timeMs }
}
