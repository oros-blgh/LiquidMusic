package com.liquidmusic.app.data

/**
 * A playable song. [url] is the YouTube page URL for streamed songs, or the
 * local file path / content:// URI for local ones. [localPath] is set when a
 * downloaded copy exists, and always wins for playback.
 */
data class Track(
    val title: String,
    val artist: String,
    val url: String,
    val thumbnail: String = "",
    val duration: Int = 0, // seconds
    val localPath: String? = null
) {
    val isLocal: Boolean get() = !localPath.isNullOrBlank() || isLocalUri(url)

    /** What the player actually loads. */
    val playUri: String get() = localPath?.takeIf { it.isNotBlank() } ?: url
}

data class AudioSource(val url: String, val ext: String, val bitrate: Int)

fun isLocalUri(u: String): Boolean =
    u.startsWith("/") || u.startsWith("file:") || u.startsWith("content:")

/** Normalises a cover string (http URL, absolute path, file:// or content://) into something Coil can load. */
fun coverModel(raw: String?): String? = when {
    raw.isNullOrBlank() -> null
    raw.startsWith("/") -> "file://$raw"
    else -> raw
}

/** Formats milliseconds as m:ss (or h:mm:ss). */
fun formatTime(ms: Long): String {
    if (ms <= 0) return "0:00"
    val total = ms / 1000
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

enum class LibrarySort(val label: String, val orderBy: String) {
    TITLE("Title", "title COLLATE NOCASE"),
    ARTIST("Artist", "artist COLLATE NOCASE, title COLLATE NOCASE"),
    RECENTLY_ADDED("Recently added", "added_at DESC"),
    MOST_PLAYED("Most played", "play_count DESC, last_played DESC"),
    RECENTLY_PLAYED("Recently played", "last_played DESC")
}

/** The 11-character YouTube video id in a watch, youtu.be or shorts URL, or null. */
fun youtubeVideoId(url: String): String? =
    Regex("(?:v=|youtu\\.be/|/shorts/)([A-Za-z0-9_-]{11})").find(url)?.groupValues?.get(1)
