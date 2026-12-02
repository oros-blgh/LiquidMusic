package com.liquidmusic.app.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import okhttp3.Request
import java.io.File
import java.util.Collections

/**
 * YouTube hands out small cover links (often 120 px). The same servers hold much
 * larger versions; this works out where they are.
 */
object Covers {
    /** One thing to try. [trimBars]: a 4:3 YouTube thumbnail with black bars above and below. */
    data class Candidate(val url: String, val trimBars: Boolean = false)

    private val VIDEO_THUMB = Regex("""^https?://(?:i\d?\.ytimg\.com|img\.youtube\.com)/vi(?:_webp)?/([A-Za-z0-9_-]{11})/""")
    private val BOX_SIZE = Regex("""=w(\d+)-h(\d+)""")
    private val EDGE_SIZE = Regex("""=s(\d+)""")

    /** Links that answered "not found", so they aren't asked again this session. */
    val missing: MutableSet<String> = Collections.synchronizedSet(HashSet())

    /**
     * Links to try, best first, for showing [url] at about [targetPx] pixels.
     * The original link is always the last resort.
     */
    fun candidates(url: String, targetPx: Int, quality: CoverQuality = Prefs.coverQuality.value): List<Candidate> {
        val want = targetPx.coerceIn(120, quality.maxPx)
        val original = Candidate(url)
        val video = VIDEO_THUMB.find(url)
        val list = when {
            video != null -> {
                val base = "https://i.ytimg.com/vi/${video.groupValues[1]}"
                // Covers are shown square, so the usable resolution is the picture's height.
                val mq = Candidate("$base/mqdefault.jpg")                 // 180 px tall
                val hq = Candidate("$base/hqdefault.jpg", trimBars = true) // 270 px
                val sd = Candidate("$base/sddefault.jpg", trimBars = true) // 360 px
                val hd = Candidate("$base/hq720.jpg")                      // 720 px
                val max = Candidate("$base/maxresdefault.jpg")             // 720 px or more
                when {
                    want <= 180 -> listOf(mq, hq)
                    want <= 270 || quality == CoverQuality.SAVER -> listOf(hq, mq)
                    quality == CoverQuality.MAX || want > 360 -> listOf(max, hd, sd, hq)
                    else -> listOf(sd, hq)
                }
            }
            url.contains("googleusercontent.com/") || url.contains("ggpht.com/") -> {
                // Round up to a few fixed sizes so the cache gets reused.
                val px = listOf(226, 544, 1080, 1600).firstOrNull { it >= want } ?: 1600
                val size = minOf(px, quality.maxPx)
                val bigger = when {
                    BOX_SIZE.containsMatchIn(url) -> BOX_SIZE.replace(url) { m ->
                        val w = m.groupValues[1].toInt().coerceAtLeast(1)
                        val h = m.groupValues[2].toInt().coerceAtLeast(1)
                        val edge = maxOf(w, h)
                        "=w${size * w / edge}-h${size * h / edge}"
                    }
                    EDGE_SIZE.containsMatchIn(url) -> EDGE_SIZE.replace(url, "=s$size")
                    else -> url
                }
                listOf(Candidate(bigger))
            }
            else -> emptyList()
        }
        return (list + original).filter { it.url == url || it.url !in missing }.distinctBy { it.url }
    }

    /** Removes the black bars of a 4:3 YouTube thumbnail, leaving the 16:9 picture. */
    fun trimBars(b: Bitmap): Bitmap {
        val h = b.width * 9 / 16
        return if (h <= 0 || h >= b.height) b else Bitmap.createBitmap(b, 0, (b.height - h) / 2, b.width, h)
    }

    private fun square(b: Bitmap): Bitmap {
        val edge = minOf(b.width, b.height)
        return if (b.width == b.height) b else Bitmap.createBitmap(b, (b.width - edge) / 2, (b.height - edge) / 2, edge, edge)
    }

    /** Downloads the sharpest square version of a cover. Blocking; null if nothing loads. */
    fun fetchSquare(url: String, targetPx: Int): Bitmap? {
        for (c in candidates(url, targetPx)) {
            try {
                val request = Request.Builder().url(c.url).header("User-Agent", Http.MOBILE_UA).build()
                Http.client.newCall(request).execute().use { resp ->
                    if (resp.code == 404) missing.add(c.url)
                    val bytes = if (resp.isSuccessful) resp.body?.bytes() else null
                    val bmp = bytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
                    if (bmp != null) return square(if (c.trimBars) trimBars(bmp) else bmp)
                }
            } catch (_: Exception) {
                // Try the next one.
            }
        }
        return null
    }

    /** Saves the sharpest version of [url] to [file] as a JPEG. The old file survives a failure. */
    fun save(url: String, file: File): Boolean = try {
        val bmp = fetchSquare(url, CoverQuality.MAX.maxPx)
        if (bmp == null) false else {
            file.parentFile?.mkdirs()
            val part = File(file.parentFile, file.name + ".part")
            part.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 94, it) }
            part.renameTo(file)
        }
    } catch (e: Exception) {
        false
    }

    /**
     * Re-fetches the covers saved with downloads made by older versions.
     * Returns how many got sharper. Blocking.
     */
    fun sharpenDownloads(db: MusicDb): Int {
        var improved = 0
        for (t in db.getTracks()) {
            val cover = t.cover ?: continue
            val id = t.sourceUrl?.let(::youtubeVideoId) ?: continue
            val file = File(cover)
            if (!cover.startsWith("/") || !file.exists()) continue
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(cover, bounds)
            val have = minOf(bounds.outWidth, bounds.outHeight)
            if (have >= 540) continue
            val fresh = fetchSquare("https://i.ytimg.com/vi/$id/hqdefault.jpg", CoverQuality.MAX.maxPx) ?: continue
            if (fresh.width <= have) continue
            val part = File(file.parentFile, file.name + ".part")
            part.outputStream().use { fresh.compress(Bitmap.CompressFormat.JPEG, 94, it) }
            if (part.renameTo(file)) improved++
        }
        return improved
    }
}
