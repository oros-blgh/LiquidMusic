package com.liquidmusic.app.player

import android.net.Uri
import com.liquidmusic.app.data.Extractor
import com.liquidmusic.app.data.Settings
import kotlinx.coroutines.runBlocking
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

/**
 * Turns a YouTube page URL into a direct audio stream URL at the moment the
 * player needs it. Stream URLs expire after a few hours, so resolving lazily
 * (and re-resolving on a 403) is what keeps long queues playable.
 */
object StreamResolver {
    private data class Entry(val url: String, val expiresAt: Long)
    private val cache = ConcurrentHashMap<String, Entry>()

    fun isResolvable(uri: Uri?): Boolean {
        if (uri == null) return false
        val host = uri.host?.lowercase() ?: return false
        return (uri.scheme == "https" || uri.scheme == "http") &&
            (host == "youtu.be" || host == "youtube.com" || host.endsWith(".youtube.com"))
    }

    /** Blocking — called on ExoPlayer's loader thread. */
    fun resolve(pageUrl: String): String {
        val now = System.currentTimeMillis()
        // The chosen quality is part of the key: changing it must not reuse the old stream.
        val key = "$pageUrl|${Settings.audioQuality.id}"
        cache[key]?.let { if (it.expiresAt > now + 60_000) return it.url }
        val best = try {
            runBlocking { Extractor.audioSources(pageUrl) }.firstOrNull()
        } catch (e: Exception) {
            throw IOException("Couldn't load this song: ${e.message}", e)
        } ?: throw IOException("No playable audio")
        val expire = Uri.parse(best.url).getQueryParameter("expire")?.toLongOrNull()?.times(1000)
            ?: (now + 3 * 60 * 60 * 1000L)
        cache[key] = Entry(best.url, expire)
        return best.url
    }

    fun invalidate(pageUrl: String) {
        cache.keys.removeAll { it.startsWith("$pageUrl|") }
    }

    fun clear() = cache.clear()
}
