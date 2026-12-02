package com.liquidmusic.app.data

/**
 * Cleans up a list of "related songs" so it reads like a radio station, not a
 * YouTube sidebar. Pure Kotlin (no Android), so it can be tested on its own.
 *
 * Removes:
 * - the seed song itself, and other uploads or versions of it;
 * - remixes, sped-up, slowed, nightcore, covers, karaoke… (unless the seed is one);
 * - things that aren't songs: podcasts, reactions, tutorials, trailers,
 *   compilations, hour-long loops, very short or very long videos;
 * - duplicates of the same song from different channels.
 * It also caps how many songs one artist can take up.
 */
object RelatedFilter {
    private const val MIN_SECONDS = 60
    private const val MAX_SECONDS = 600

    /** Versions of a song, skipped unless the seed is that kind of version too. */
    private val VARIANT_WORDS = listOf(
        "remix", "sped up", "speed up", "slowed", "reverb", "nightcore", "daycore", "cover",
        "karaoke", "instrumental", "8d", "bass boosted", "acapella", "a cappella", "mashup",
        "edit audio", "tiktok version", "piano version", "lofi version", "lo-fi version", "loop",
        "(live", "[live", "live at", "live from", "live in", "live on", "live session", "concert"
    )

    /** Titles that are almost never a single song. */
    private val NOT_MUSIC_WORDS = listOf(
        "podcast", "episode", "interview", "reaction", "reacts", "reacting", "tutorial", "lesson",
        "how to", "explained", "review", "trailer", "teaser", "gameplay", "full album", "compilation",
        "live stream", "livestream", "behind the scenes", "documentary", "vlog", "unboxing", "#shorts",
        "1 hour", "10 hours", "hour version", "playlist", "top 10", "top 20", "top 50", "top 100",
        "best of", "greatest hits", "mixtape", "non stop", "nonstop"
    )

    private val BRACKETS = Regex("""\([^)]*\)|\[[^\]]*]|【[^】]*】|「[^」]*」""")
    private val FEATURING = Regex("""\s(feat\.?|ft\.?|featuring|prod\.?)\s.*""", RegexOption.IGNORE_CASE)
    private val FILLER = Regex(
        """\b(official|music|video|audio|lyrics?|lyric|visuali[sz]er|hd|hq|4k|mv|m/v|clip|officiel)\b""",
        RegexOption.IGNORE_CASE
    )
    private val NON_WORD = Regex("""[^\p{L}\p{N}]+""")

    /** Lowercase, no brackets, no "feat. …", no "Official Video", only letters and digits. */
    fun normalize(text: String): String =
        text.lowercase()
            .replace(BRACKETS, " ")
            .replace(FEATURING, " ")
            .replace(FILLER, " ")
            .replace(NON_WORD, " ")
            .trim()
            .replace(Regex("\\s+"), " ")

    /** Splits "Artist - Song" titles; otherwise the channel is the artist. */
    fun artistAndSong(t: Track): Pair<String, String> {
        val title = t.title.replace(BRACKETS, " ")
        for (dash in listOf(" - ", " – ", " — ", " | ")) {
            val i = title.indexOf(dash)
            if (i > 0) return title.substring(0, i).trim() to title.substring(i + dash.length).trim()
        }
        return t.artist to t.title
    }

    fun filter(seed: Track, candidates: List<Track>, limit: Int = 25, maxPerArtist: Int = 3): List<Track> {
        val seedTitle = seed.title.lowercase()
        val seedSong = normalize(artistAndSong(seed).second)
        val seedId = youtubeVideoId(seed.url)

        val seenSongs = mutableSetOf<String>()
        if (seedSong.isNotEmpty()) seenSongs += seedSong
        val perArtist = HashMap<String, Int>()
        val out = ArrayList<Track>()

        for (c in candidates) {
            if (out.size >= limit) break
            if (c.url.isBlank() || c.url == seed.url) continue
            if (seedId != null && youtubeVideoId(c.url) == seedId) continue
            if (c.duration > 0 && c.duration !in MIN_SECONDS..MAX_SECONDS) continue

            val title = c.title.lowercase()
            if (NOT_MUSIC_WORDS.any { hasWord(title, it) }) continue
            if (VARIANT_WORDS.any { hasWord(title, it) && !hasWord(seedTitle, it) }) continue

            val (artist, songTitle) = artistAndSong(c)
            val song = normalize(songTitle)
            if (song.isEmpty()) continue
            if (isSameSong(song, seedSong)) continue
            if (seenSongs.any { isSameSong(song, it) }) continue

            // Count both the artist in the title and the uploading channel.
            val artistKeys = setOf(normalize(artist), normalize(c.artist)) - ""
            if (artistKeys.any { (perArtist[it] ?: 0) >= maxPerArtist }) continue

            artistKeys.forEach { perArtist[it] = (perArtist[it] ?: 0) + 1 }
            seenSongs += song
            out += c
        }
        return out
    }

    /** Drops things that aren't single songs, and repeats of the same song. */
    fun songsOnly(list: List<Track>): List<Track> {
        val seen = HashSet<String>()
        return list.filter { t ->
            if (t.url.isBlank() || (t.duration > 0 && t.duration !in MIN_SECONDS..MAX_SECONDS)) return@filter false
            val title = t.title.lowercase()
            if (NOT_MUSIC_WORDS.any { hasWord(title, it) }) return@filter false
            val song = normalize(artistAndSong(t).second).ifEmpty { t.url }
            seen.add(song)
        }
    }

    /** [candidates] without anything already in [played] (same video or the same song from another upload). */
    fun excluding(candidates: List<Track>, played: List<Track>): List<Track> {
        val urls = played.mapTo(HashSet()) { it.url }
        val songs = played.map { normalize(artistAndSong(it).second) }.filter { it.isNotEmpty() }
        return candidates.filter { c ->
            if (c.url in urls) return@filter false
            val song = normalize(artistAndSong(c).second)
            songs.none { isSameSong(song, it) }
        }
    }

    /** Equal, or one contains the other (catches "Song" vs "Song Extended" style reuploads). */
    private fun isSameSong(a: String, b: String): Boolean {
        if (a.isEmpty() || b.isEmpty()) return false
        if (a == b) return true
        val shorter = if (a.length <= b.length) a else b
        val longer = if (a.length <= b.length) b else a
        return shorter.length >= 5 && hasWord(longer, shorter)
    }

    private fun hasWord(text: String, word: String): Boolean =
        Regex("(?<![\\p{L}\\p{N}])" + Regex.escape(word) + "(?![\\p{L}\\p{N}])").containsMatchIn(text)
}
